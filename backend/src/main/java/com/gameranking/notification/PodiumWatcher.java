package com.gameranking.notification;

import com.gameranking.domain.model.Edition;
import com.gameranking.repository.EditionRepository;
import com.gameranking.repository.ScoreEventRepository;
import com.gameranking.repository.UserRepository;
import com.gameranking.web.dto.ranking.RankingRowResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/**
 * Guarda a foto do ranking da edicao ativa e, quando ela muda, avisa no canal publico:
 * <ul>
 *   <li><b>Podio:</b> novo lider ou alguem entrando no top 3.</li>
 *   <li><b>Ultrapassagem:</b> quem ganhou pontos e passou outros jogadores (em qualquer posicao).
 *       Os ultrapassados sao marcados (@nome) se vincularam o Discord.</li>
 * </ul>
 * Regras: empates contam juntos (empatar nao e ultrapassar); quem tem 0 ponto nao aparece.
 * A foto fica na memoria: quando o servidor liga (ou acorda), ela e tirada de novo do banco, sem
 * avisar nada. Edicao nova (virada) = foto zerada, sem aviso.
 */
@Slf4j
@Component
public class PodiumWatcher {

    private static final String[] ORDINAIS = {"", "1º", "2º", "3º"};

    private final EditionRepository editionRepository;
    private final ScoreEventRepository scoreEventRepository;
    private final UserRepository userRepository;
    private final DiscordNotifier notifier;
    private final String linkRanking;

    private Foto ultima;

    public PodiumWatcher(
            EditionRepository editionRepository,
            ScoreEventRepository scoreEventRepository,
            UserRepository userRepository,
            DiscordNotifier notifier,
            @Value("${app.public-url:}") String publicUrl
    ) {
        this.editionRepository = editionRepository;
        this.scoreEventRepository = scoreEventRepository;
        this.userRepository = userRepository;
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
            log.warn("Nao foi possivel ler o ranking ao iniciar: {}", ex.getMessage());
        }
    }

    /** Chamado depois de qualquer acao que mexe em pontos. */
    public void verificarDepois() {
        notifier.enviarVariasDepois(DiscordNotifier.Canal.PUBLICO, this::compararComAnterior);
    }

    private synchronized List<DiscordMessage> compararComAnterior() {
        Optional<Foto> atual = fotoAtual();
        if (atual.isEmpty()) {
            return List.of();
        }
        Foto anterior = ultima;
        ultima = atual.get();
        if (anterior == null || !anterior.editionId().equals(atual.get().editionId())) {
            return List.of();
        }
        List<DiscordMessage> mensagens = new ArrayList<>();
        mudanca(anterior, atual.get(), linkRanking).ifPresent(mensagens::add);
        ultrapassagens(anterior, atual.get(), linkRanking).ifPresent(mensagens::add);
        return mensagens;
    }

    private synchronized void guardar(Foto foto) {
        ultima = foto;
    }

    private Optional<Foto> fotoAtual() {
        return editionRepository.findByActiveTrue()
                .map(Edition::getId)
                .map(editionId -> {
                    List<RankingRowResponse> ranking = scoreEventRepository.getRanking(editionId);
                    Map<UUID, String> marcar = new HashMap<>();
                    userRepository.findAllById(ranking.stream().map(RankingRowResponse::userId).toList())
                            .forEach(user -> {
                                String id = user.discordMentionId();
                                if (id != null) {
                                    marcar.put(user.getId(), id);
                                }
                            });
                    return Foto.de(editionId, ranking, marcar);
                });
    }

    /** Novo lider ou alguem entrando no top 3. Regra separada para poder testar sem banco. */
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

    /**
     * Quem ganhou pontos e passou outros jogadores: estava ATRAS antes e agora esta NA FRENTE
     * (empatar nao conta). Os ultrapassados sao marcados. Regra separada para poder testar sem banco.
     */
    static Optional<DiscordMessage> ultrapassagens(Foto antes, Foto depois, String link) {
        Map<UUID, List<UUID>> passouQuem = new LinkedHashMap<>();
        for (UUID quemSubiu : depois.ordem()) {
            if (depois.pontos(quemSubiu) <= antes.pontos(quemSubiu)) {
                continue;
            }
            for (UUID outro : antes.ordem()) {
                if (outro.equals(quemSubiu)) {
                    continue;
                }
                boolean estavaAtras = antes.pontos(quemSubiu) < antes.pontos(outro);
                boolean agoraNaFrente = depois.pontos(quemSubiu) > depois.pontos(outro);
                if (estavaAtras && agoraNaFrente) {
                    passouQuem.computeIfAbsent(quemSubiu, id -> new ArrayList<>()).add(outro);
                }
            }
        }
        if (passouQuem.isEmpty()) {
            return Optional.empty();
        }

        List<String> linhas = new ArrayList<>();
        DiscordMessage.DiscordMessageBuilder mensagem = DiscordMessage.builder();
        passouQuem.forEach((quemSubiu, ultrapassados) -> {
            List<String> nomes = ultrapassados.stream()
                    .map(id -> "**" + depois.nome(id) + "** (agora " + ordinal(depois.posicao(id)) + ")")
                    .toList();
            linhas.add("🏎️ **" + depois.nome(quemSubiu) + "** (" + ordinal(depois.posicao(quemSubiu)) + ", "
                    + depois.pontos(quemSubiu) + " pts) passou " + juntar(nomes) + ".");
            ultrapassados.stream()
                    .map(depois::marcarId)
                    .filter(java.util.Objects::nonNull)
                    .forEach(mensagem::marcar);
        });

        return Optional.of(mensagem
                .titulo("⚔️ Ultrapassagem no ranking!")
                .descricao(String.join("\n", linhas))
                .cor(DiscordMessage.Cores.AMBAR)
                .link(link)
                .build());
    }

    static String ordinal(int posicao) {
        return posicao < ORDINAIS.length ? ORDINAIS[posicao] : posicao + "º";
    }

    static String juntar(List<String> nomes) {
        if (nomes.size() <= 1) {
            return nomes.isEmpty() ? "" : nomes.get(0);
        }
        return String.join(", ", nomes.subList(0, nomes.size() - 1)) + " e " + nomes.get(nomes.size() - 1);
    }

    /**
     * Foto do ranking.
     *
     * @param lideres quem tem a maior pontuacao (mais de um em caso de empate)
     * @param top3    quem tem pontuacao maior ou igual a do 3o colocado (empates entram juntos)
     * @param marcar  ID do Discord de quem pode ser marcado (vinculou e deixou as marcacoes ligadas)
     */
    record Foto(UUID editionId, Set<UUID> lideres, Set<UUID> top3, Map<UUID, String> nomes, Map<UUID, Long> pontosPorJogador,
                List<UUID> ordem, Map<UUID, String> marcar) {

        static Foto de(UUID editionId, List<RankingRowResponse> ranking) {
            return de(editionId, ranking, Map.of());
        }

        static Foto de(UUID editionId, List<RankingRowResponse> ranking, Map<UUID, String> marcar) {
            List<RankingRowResponse> comPontos = ranking.stream()
                    .filter(row -> row.totalPoints() != null && row.totalPoints() > 0)
                    .toList();
            Map<UUID, String> nomes = new LinkedHashMap<>();
            Map<UUID, Long> pontos = new LinkedHashMap<>();
            comPontos.forEach(row -> {
                nomes.put(row.userId(), row.displayName());
                pontos.put(row.userId(), row.totalPoints());
            });
            List<UUID> ordem = comPontos.stream().map(RankingRowResponse::userId).toList();
            if (comPontos.isEmpty()) {
                return new Foto(editionId, Set.of(), Set.of(), nomes, pontos, ordem, marcar);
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
            return new Foto(editionId, lideres, top3, nomes, pontos, ordem, marcar);
        }

        String nome(UUID id) {
            return nomes.getOrDefault(id, "?");
        }

        /** Quem nao aparece no ranking tem 0 ponto. */
        long pontos(UUID id) {
            return pontosPorJogador.getOrDefault(id, 0L);
        }

        String marcarId(UUID id) {
            return marcar.get(id);
        }

        /** Posicao com empates: 1 + quantos tem MAIS pontos (dois empatados em 2º ficam ambos em 2º). */
        int posicao(UUID id) {
            long meus = pontos(id);
            return 1 + (int) pontosPorJogador.values().stream().filter(outros -> outros > meus).count();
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
