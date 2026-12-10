package com.gameranking.notification;

import com.gameranking.domain.model.Edition;
import com.gameranking.repository.EditionRepository;
import com.gameranking.repository.ScoreEventRepository;
import com.gameranking.web.dto.ranking.RankingRowResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Guarda a foto do podio (lider e top 3 da edicao ativa) e avisa no canal publico quando muda.
 * <ul>
 *   <li>Empates contam juntos: dois empatados no 1o lugar sao ambos "lideres".</li>
 *   <li>A foto fica na memoria. Quando o servidor liga (ou acorda), ela e tirada de novo do banco,
 *       sem avisar nada.</li>
 *   <li>Edicao nova (virada) = foto zerada, sem aviso.</li>
 * </ul>
 */
@Slf4j
@Component
public class PodiumWatcher {

    private final EditionRepository editionRepository;
    private final ScoreEventRepository scoreEventRepository;
    private final DiscordNotifier notifier;
    private final String linkRanking;

    private Foto ultima;

    public PodiumWatcher(
            EditionRepository editionRepository,
            ScoreEventRepository scoreEventRepository,
            DiscordNotifier notifier,
            @org.springframework.beans.factory.annotation.Value("${app.public-url:}") String publicUrl
    ) {
        this.editionRepository = editionRepository;
        this.scoreEventRepository = scoreEventRepository;
        this.notifier = notifier;
        this.linkRanking = publicUrl == null || publicUrl.isBlank() ? null : publicUrl.replaceAll("/+$", "") + "/ranking";
    }

    /**
     * Sem @Transactional de proposito: um erro aqui (ex.: banco fora do ar) nao pode derrubar a
     * inicializacao do servidor. Cada consulta roda na propria transacao do repositorio.
     */
    @EventListener(ApplicationReadyEvent.class)
    public void tirarPrimeiraFoto() {
        if (!notifier.ativo(DiscordNotifier.Canal.PUBLICO)) {
            return;
        }
        try {
            fotoAtual().ifPresent(this::guardar);
        } catch (RuntimeException ex) {
            log.warn("Nao foi possivel ler o podio ao iniciar: {}", ex.getMessage());
        }
    }

    /** Chamado depois de qualquer acao que mexe em pontos. */
    public void verificarDepois() {
        notifier.enviarDepois(DiscordNotifier.Canal.PUBLICO, this::compararComAnterior);
    }

    private synchronized Optional<DiscordMessage> compararComAnterior() {
        Optional<Foto> atual = fotoAtual();
        if (atual.isEmpty()) {
            return Optional.empty();
        }
        Foto anterior = ultima;
        ultima = atual.get();
        if (anterior == null || !anterior.editionId().equals(atual.get().editionId())) {
            return Optional.empty();
        }
        return mudanca(anterior, atual.get(), linkRanking);
    }

    private synchronized void guardar(Foto foto) {
        ultima = foto;
    }

    private Optional<Foto> fotoAtual() {
        return editionRepository.findByActiveTrue()
                .map(Edition::getId)
                .map(editionId -> Foto.de(editionId, scoreEventRepository.getRanking(editionId)));
    }

    /** Compara duas fotos da mesma edicao. Regra separada para poder testar sem banco. */
    static Optional<DiscordMessage> mudanca(Foto antes, Foto depois, String link) {
        boolean novaLideranca = !depois.lideres().isEmpty() && !depois.lideres().equals(antes.lideres());
        Set<UUID> entraram = new LinkedHashSet<>(depois.top3());
        entraram.removeAll(antes.top3());
        Set<UUID> sairam = new LinkedHashSet<>(antes.top3());
        sairam.removeAll(depois.top3());

        if (!novaLideranca && entraram.isEmpty()) {
            return Optional.empty();
        }

        List<String> linhas = new ArrayList<>();
        String titulo;
        if (novaLideranca) {
            List<String> nomes = depois.lideres().stream().map(depois::nome).toList();
            titulo = nomes.size() == 1
                    ? "👑 " + nomes.get(0) + " assumiu a liderança!"
                    : "👑 Empate na liderança: " + juntar(nomes) + "!";
            linhas.add("Agora com **" + depois.pontos(depois.lideres().iterator().next()) + " pts**.");
        } else {
            titulo = "📈 Mudança no pódio!";
        }
        entraram.stream()
                .filter(id -> !depois.lideres().contains(id))
                .forEach(id -> linhas.add("🥉 **" + depois.nome(id) + "** entrou no top 3 (" + depois.pontos(id) + " pts)."));
        sairam.forEach(id -> linhas.add("⬇️ " + antes.nome(id) + " saiu do top 3."));

        linhas.add("");
        linhas.add(depois.podioEmTexto());

        return Optional.of(DiscordMessage.builder()
                .titulo(titulo)
                .descricao(String.join("\n", linhas))
                .cor(DiscordMessage.Cores.DOURADO)
                .link(link)
                .build());
    }

    static String juntar(List<String> nomes) {
        if (nomes.size() <= 1) {
            return nomes.isEmpty() ? "" : nomes.get(0);
        }
        return String.join(", ", nomes.subList(0, nomes.size() - 1)) + " e " + nomes.get(nomes.size() - 1);
    }

    /**
     * Foto do podio.
     *
     * @param lideres quem tem a maior pontuacao (mais de um em caso de empate)
     * @param top3    quem tem pontuacao maior ou igual a do 3o colocado (empates entram juntos)
     */
    record Foto(UUID editionId, Set<UUID> lideres, Set<UUID> top3, Map<UUID, String> nomes, Map<UUID, Long> pontosPorJogador,
                List<UUID> ordem) {

        static Foto de(UUID editionId, List<RankingRowResponse> ranking) {
            List<RankingRowResponse> comPontos = ranking.stream()
                    .filter(row -> row.totalPoints() != null && row.totalPoints() > 0)
                    .toList();
            Map<UUID, String> nomes = new LinkedHashMap<>();
            Map<UUID, Long> pontos = new LinkedHashMap<>();
            comPontos.forEach(row -> {
                nomes.put(row.userId(), row.displayName());
                pontos.put(row.userId(), row.totalPoints());
            });
            if (comPontos.isEmpty()) {
                return new Foto(editionId, Set.of(), Set.of(), nomes, pontos, List.of());
            }
            long maior = comPontos.get(0).totalPoints();
            long corte = comPontos.get(Math.min(2, comPontos.size() - 1)).totalPoints();
            Set<UUID> lideres = new LinkedHashSet<>();
            Set<UUID> top3 = new LinkedHashSet<>();
            for (RankingRowResponse row : comPontos) {
                if (row.totalPoints() == maior) {
                    lideres.add(row.userId());
                }
                if (row.totalPoints() >= corte) {
                    top3.add(row.userId());
                }
            }
            return new Foto(editionId, lideres, top3, nomes, pontos, comPontos.stream().map(RankingRowResponse::userId).toList());
        }

        String nome(UUID id) {
            return nomes.getOrDefault(id, "?");
        }

        long pontos(UUID id) {
            return pontosPorJogador.getOrDefault(id, 0L);
        }

        /** "🥇 Ana — 30 pts\n🥈 Bia — 25 pts\n🥉 Caio — 20 pts" (empates repetem a medalha). */
        String podioEmTexto() {
            String[] medalhas = {"🥇", "🥈", "🥉"};
            List<String> linhas = new ArrayList<>();
            int posicao = 0;
            Long pontosAnteriores = null;
            for (UUID id : ordem) {
                if (!top3.contains(id)) {
                    break;
                }
                long pts = pontos(id);
                if (pontosAnteriores != null && pts != pontosAnteriores) {
                    posicao = linhas.size();
                }
                linhas.add(medalhas[Math.min(posicao, 2)] + " " + nome(id) + " — " + pts + " pts");
                pontosAnteriores = pts;
            }
            return String.join("\n", linhas);
        }
    }
}
