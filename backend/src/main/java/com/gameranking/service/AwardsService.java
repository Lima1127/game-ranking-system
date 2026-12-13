package com.gameranking.service;

import com.gameranking.common.exception.BusinessException;
import com.gameranking.common.exception.NotFoundException;
import com.gameranking.domain.model.CommunityAwardCategory;
import com.gameranking.domain.model.CommunityAwardVote;
import com.gameranking.domain.model.CommunityAwardVoting;
import com.gameranking.domain.model.Completion;
import com.gameranking.domain.model.Edition;
import com.gameranking.domain.model.Obligation;
import com.gameranking.domain.model.ScoreEvent;
import com.gameranking.domain.model.User;
import com.gameranking.notification.PortalNotifications;
import com.gameranking.repository.CommunityAwardCategoryRepository;
import com.gameranking.repository.CommunityAwardVoteRepository;
import com.gameranking.repository.CommunityAwardVotingRepository;
import com.gameranking.repository.CompletionRepository;
import com.gameranking.repository.EditionRepository;
import com.gameranking.repository.ObligationRepository;
import com.gameranking.repository.ScoreEventRepository;
import com.gameranking.repository.UserRepository;
import com.gameranking.web.dto.awards.AwardsResponse;
import com.gameranking.web.dto.awards.RetrospectivaDados;
import com.gameranking.web.dto.edition.EditionResponse;
import com.gameranking.web.dto.ranking.RankingRowResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

/**
 * Awards do Reviradao: a cerimonia de fim de edicao. So a equipe prepara e apresenta (sem spoiler).
 * <ul>
 *   <li>Categorias calculadas: AwardsCalculator, direto dos registros da edicao.</li>
 *   <li>Categorias da Comunidade: a equipe cria, abre a votacao e os jogadores votam no site
 *       (ver AwardsVotingService). O resultado e a contagem de votos.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class AwardsService {

    static final int MAX_CATEGORIAS_COMUNIDADE = 12;
    static final int MAX_OPCOES = 30;

    public record CategoriaComunidadeRequest(UUID id, String emoji, String titulo, List<String> opcoes) {
    }

    private final EditionRepository editionRepository;
    private final CompletionRepository completionRepository;
    private final ScoreEventRepository scoreEventRepository;
    private final ObligationRepository obligationRepository;
    private final UserRepository userRepository;
    private final CommunityAwardCategoryRepository categoryRepository;
    private final CommunityAwardVoteRepository voteRepository;
    private final CommunityAwardVotingRepository votingRepository;
    private final PortalNotifications portalNotifications;
    private final com.gameranking.repository.EditionRetrospectiveRepository retrospectiveRepository;

    /** Sem edicao escolhida: a ultima encerrada (o Awards e apresentado depois da virada). */
    @Transactional(readOnly = true)
    public AwardsResponse calcular(UUID requesterId, UUID editionId) {
        ensureStaff(requesterId);
        return montar(carregar(escolherEdicao(editionId)));
    }

    /** Tudo que o Awards e a Retrospectiva precisam de uma edicao. */
    record Carregado(
            Edition edicao,
            List<Completion> aprovados,
            List<ScoreEvent> eventos,
            List<Obligation> obrigacoes,
            List<RankingRowResponse> ranking,
            Map<UUID, User> usuarios
    ) {
    }

    Carregado carregar(Edition edicao) {
        List<Completion> aprovados = completionRepository.listApprovedEntitiesByEditionId(edicao.getId());
        List<ScoreEvent> eventos = scoreEventRepository.findAllByEditionIdWithCompletion(edicao.getId());
        List<Obligation> obrigacoes = obligationRepository.findAllByEditionId(edicao.getId());
        List<RankingRowResponse> ranking = scoreEventRepository.getRanking(edicao.getId());

        Set<UUID> ids = new HashSet<>();
        aprovados.forEach(c -> ids.add(c.getUser().getId()));
        eventos.forEach(e -> ids.add(e.getUser().getId()));
        obrigacoes.forEach(o -> {
            ids.add(o.getAssignedBy().getId());
            ids.add(o.getAssignedTo().getId());
        });
        ranking.forEach(r -> ids.add(r.userId()));
        Map<UUID, User> usuarios = userRepository.findAllById(ids).stream()
                .collect(Collectors.toMap(User::getId, Function.identity()));
        return new Carregado(edicao, aprovados, eventos, obrigacoes, ranking, usuarios);
    }

    AwardsResponse montar(Carregado c) {
        Edition edicao = c.edicao();
        AwardsCalculator.Resultado resultado = AwardsCalculator.calcular(
                new AwardsCalculator.Dados(edicao.getYear(), c.aprovados(), c.eventos(), c.obrigacoes(), c.ranking(), c.usuarios()));

        // Categorias da Comunidade: viram categorias da apresentacao (bloco COMUNIDADE) pela contagem de votos.
        List<CommunityAwardCategory> daComunidade = categoryRepository.findAllByEditionIdOrderByOrdemAsc(edicao.getId());
        List<CommunityAwardVote> votos = voteRepository.findAllByCategoryEditionId(edicao.getId());
        Map<UUID, User> todosOsJogadores = userRepository.findAll().stream().collect(Collectors.toMap(User::getId, Function.identity()));
        List<AwardsResponse.Categoria> categorias = new ArrayList<>(resultado.categorias());
        daComunidade.forEach(cat -> categorias.add(AwardsCalculator.comunidade(cat, votos, todosOsJogadores)));

        String proxima = editionRepository.findAllByOrderByStartsAtDesc().stream()
                .filter(e -> e.getStartsAt().isAfter(edicao.getStartsAt()))
                .min(Comparator.comparing(Edition::getStartsAt))
                .map(Edition::getName)
                .orElse(null);

        return new AwardsResponse(
                EditionResponse.from(edicao),
                proxima,
                resultado.numeros(),
                categorias,
                resultado.podio(),
                comunidade(edicao.getId(), daComunidade, votos),
                retrospectiveRepository.findById(edicao.getId()).map(r -> r.getPublicadaEm()).orElse(null)
        );
    }

    /** Monta a "foto" da Retrospectiva publica (ver RetrospectivaService). */
    @Transactional(readOnly = true)
    public RetrospectivaDados montarRetrospectiva(UUID editionId, OffsetDateTime publicadaEm) {
        Edition edicao = editionRepository.findById(editionId).orElseThrow(() -> new NotFoundException("Edicao nao encontrada"));
        Carregado carregado = carregar(edicao);
        AwardsResponse awards = montar(carregado);
        // Na retrospectiva so entram as categorias com resultado, na ordem da noite.
        List<AwardsResponse.Categoria> categorias = new ArrayList<>();
        for (String bloco : List.of("RESENHA", "COMUNIDADE", "PRINCIPAL")) {
            awards.categorias().stream().filter(cat -> cat.bloco().equals(bloco) && !cat.indicados().isEmpty()).forEach(categorias::add);
        }
        return new RetrospectivaDados(
                awards.edicao(),
                publicadaEm,
                awards.numeros(),
                awards.podio(),
                categorias,
                RetrospectivaCalculator.meuAno(carregado.aprovados(), carregado.eventos(), carregado.ranking(), carregado.usuarios(), categorias),
                RetrospectivaCalculator.galeria(carregado.aprovados(), carregado.usuarios())
        );
    }

    /**
     * Cria, altera e remove Categorias da Comunidade (lista completa, na ordem). Categorias removidas
     * perdem os votos; votos em opcoes que sairam da lista sao apagados.
     */
    @Transactional
    public AwardsResponse.Comunidade salvarCategoriasDaComunidade(UUID requesterId, UUID editionId, List<CategoriaComunidadeRequest> pedido) {
        ensureStaff(requesterId);
        Edition edicao = editionRepository.findById(editionId).orElseThrow(() -> new NotFoundException("Edicao nao encontrada"));
        List<CategoriaComunidadeRequest> lista = pedido == null ? List.of() : pedido;
        if (lista.size() > MAX_CATEGORIAS_COMUNIDADE) {
            throw new BusinessException("No maximo " + MAX_CATEGORIAS_COMUNIDADE + " categorias da comunidade");
        }

        Map<UUID, CommunityAwardCategory> existentes = categoryRepository.findAllByEditionIdOrderByOrdemAsc(edicao.getId()).stream()
                .collect(Collectors.toMap(CommunityAwardCategory::getId, Function.identity()));
        Set<UUID> mantidas = new HashSet<>();
        int ordem = 0;
        for (CategoriaComunidadeRequest item : lista) {
            String titulo = limpar(item.titulo(), 80);
            if (titulo.isEmpty()) {
                throw new BusinessException("Toda categoria precisa de um nome");
            }
            List<String> opcoes = new ArrayList<>(new LinkedHashSet<>((item.opcoes() == null ? List.<String>of() : item.opcoes()).stream()
                    .map(o -> limpar(o, 120)).filter(o -> !o.isEmpty()).toList()));
            if (opcoes.size() < 2) {
                throw new BusinessException("A categoria \"" + titulo + "\" precisa de pelo menos 2 opções de voto");
            }
            if (opcoes.size() > MAX_OPCOES) {
                throw new BusinessException("A categoria \"" + titulo + "\" pode ter no maximo " + MAX_OPCOES + " opções");
            }
            String emoji = limpar(item.emoji(), 16).isEmpty() ? "🗳️" : limpar(item.emoji(), 16);

            CommunityAwardCategory categoria = item.id() != null ? existentes.get(item.id()) : null;
            if (categoria == null) {
                categoria = CommunityAwardCategory.builder().id(UUID.randomUUID()).edition(edicao).build();
            } else {
                // Votos em opcoes que nao existem mais deixam de valer.
                voteRepository.deleteAll(voteRepository.findAllByCategoryIdAndOpcaoNotIn(categoria.getId(), opcoes));
            }
            categoria.setOrdem(ordem++);
            categoria.setEmoji(emoji);
            categoria.setTitulo(titulo);
            categoria.setOpcoes(String.join("\n", opcoes));
            categoryRepository.save(categoria);
            mantidas.add(categoria.getId());
        }
        existentes.values().stream().filter(c -> !mantidas.contains(c.getId())).forEach(categoryRepository::delete);
        categoryRepository.flush();

        return comunidade(edicao.getId(), categoryRepository.findAllByEditionIdOrderByOrdemAsc(edicao.getId()),
                voteRepository.findAllByCategoryEditionId(edicao.getId()));
    }

    /** Abre ou fecha a votacao da edicao. Ao abrir, avisa a galera no Discord. */
    @Transactional
    public AwardsResponse.Comunidade definirVotacao(UUID requesterId, UUID editionId, boolean aberta) {
        ensureStaff(requesterId);
        Edition edicao = editionRepository.findById(editionId).orElseThrow(() -> new NotFoundException("Edicao nao encontrada"));
        List<CommunityAwardCategory> categorias = categoryRepository.findAllByEditionIdOrderByOrdemAsc(edicao.getId());
        if (aberta && categorias.isEmpty()) {
            throw new BusinessException("Crie pelo menos uma categoria antes de abrir a votação");
        }

        CommunityAwardVoting votacao = votingRepository.findById(edicao.getId())
                .orElse(CommunityAwardVoting.builder().editionId(edicao.getId()).build());
        boolean estavaAberta = Boolean.TRUE.equals(votacao.getAberta());
        votacao.setAberta(aberta);
        votacao.setAtualizadoEm(OffsetDateTime.now());
        votingRepository.save(votacao);
        if (aberta && !estavaAberta) {
            portalNotifications.votacaoDoAwardsAberta(edicao.getName(), categorias.size());
        }
        return comunidade(edicao.getId(), categorias, voteRepository.findAllByCategoryEditionId(edicao.getId()));
    }

    private AwardsResponse.Comunidade comunidade(UUID editionId, List<CommunityAwardCategory> categorias, List<CommunityAwardVote> votos) {
        boolean aberta = votingRepository.findById(editionId).map(v -> Boolean.TRUE.equals(v.getAberta())).orElse(false);
        List<AwardsResponse.CategoriaComunidade> lista = categorias.stream()
                .map(c -> new AwardsResponse.CategoriaComunidade(c.getId(), c.getEmoji(), c.getTitulo(),
                        c.listaDeOpcoes().stream()
                                .map(opcao -> new AwardsResponse.Contagem(opcao, votos.stream()
                                        .filter(v -> v.getCategory().getId().equals(c.getId()) && v.getOpcao().equals(opcao))
                                        .count()))
                                .toList()))
                .toList();
        long votantes = votos.stream().map(v -> v.getUser().getId()).distinct().count();
        return new AwardsResponse.Comunidade(aberta, votantes, lista);
    }

    private Edition escolherEdicao(UUID editionId) {
        if (editionId != null) {
            return editionRepository.findById(editionId).orElseThrow(() -> new NotFoundException("Edicao nao encontrada"));
        }
        List<Edition> edicoes = editionRepository.findAllByOrderByStartsAtDesc();
        return edicoes.stream()
                .filter(e -> !Boolean.TRUE.equals(e.getActive()))
                .findFirst()
                .or(() -> edicoes.stream().findFirst())
                .orElseThrow(() -> new NotFoundException("Nenhuma edicao encontrada"));
    }

    private void ensureStaff(UUID userId) {
        User user = userRepository.findById(userId).orElseThrow(() -> new NotFoundException("Usuario nao encontrado"));
        if (!user.getRole().isStaff()) {
            throw new BusinessException("O Awards e so para a equipe (sem spoiler!)");
        }
    }

    static String limpar(String texto, int limite) {
        if (texto == null) {
            return "";
        }
        String limpo = texto.trim().replaceAll("\\s+", " ");
        return limpo.length() <= limite ? limpo : limpo.substring(0, limite);
    }
}
