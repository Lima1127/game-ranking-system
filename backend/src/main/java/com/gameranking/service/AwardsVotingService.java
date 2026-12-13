package com.gameranking.service;

import com.gameranking.common.exception.BusinessException;
import com.gameranking.common.exception.NotFoundException;
import com.gameranking.domain.model.CommunityAwardCategory;
import com.gameranking.domain.model.CommunityAwardVote;
import com.gameranking.domain.model.CommunityAwardVoting;
import com.gameranking.domain.model.Edition;
import com.gameranking.domain.model.User;
import com.gameranking.repository.CommunityAwardCategoryRepository;
import com.gameranking.repository.CommunityAwardVoteRepository;
import com.gameranking.repository.CommunityAwardVotingRepository;
import com.gameranking.repository.EditionRepository;
import com.gameranking.repository.UserRepository;
import com.gameranking.web.dto.edition.EditionResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

/**
 * Votacao das Categorias da Comunidade, do lado do jogador.
 * <ul>
 *   <li>Um voto por categoria; pode trocar enquanto a votacao estiver aberta.</li>
 *   <li>Ninguem ve o resultado nem em quem os outros votaram: so a equipe ve a contagem, no Awards.</li>
 *   <li>Nao vale votar em si mesmo (opcao com o proprio nome).</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class AwardsVotingService {

    public record CategoriaParaVotar(UUID id, String emoji, String titulo, List<String> opcoes, String meuVoto) {
    }

    public record VotacaoResponse(EditionResponse edicao, List<CategoriaParaVotar> categorias) {
    }

    private final CommunityAwardVotingRepository votingRepository;
    private final CommunityAwardCategoryRepository categoryRepository;
    private final CommunityAwardVoteRepository voteRepository;
    private final EditionRepository editionRepository;
    private final UserRepository userRepository;

    /** Votacao aberta agora (a da edicao mais recente), ou vazio se nao houver. */
    @Transactional(readOnly = true)
    public Optional<VotacaoResponse> votacaoAberta(UUID userId) {
        User user = findUser(userId);
        return votingRepository.findAllByAbertaTrue().stream()
                .map(v -> editionRepository.findById(v.getEditionId()))
                .flatMap(Optional::stream)
                .max(Comparator.comparing(Edition::getStartsAt))
                .map(edicao -> new VotacaoResponse(EditionResponse.from(edicao),
                        categoryRepository.findAllByEditionIdOrderByOrdemAsc(edicao.getId()).stream()
                                .map(c -> paraVotar(c, user))
                                .toList()));
    }

    @Transactional
    public CategoriaParaVotar votar(UUID userId, UUID categoriaId, String opcao) {
        User user = findUser(userId);
        CommunityAwardCategory categoria = categoryRepository.findById(categoriaId)
                .orElseThrow(() -> new NotFoundException("Categoria nao encontrada"));
        boolean aberta = votingRepository.findById(categoria.getEdition().getId())
                .map(CommunityAwardVoting::getAberta)
                .orElse(false);
        if (!aberta) {
            throw new BusinessException("A votação desta categoria está fechada");
        }
        String escolhida = AwardsService.limpar(opcao, 120);
        if (!categoria.listaDeOpcoes().contains(escolhida)) {
            throw new BusinessException("Escolha uma das opções da categoria");
        }
        if (AwardsCalculator.normalizar(escolhida).equals(AwardsCalculator.normalizar(user.getDisplayName()))) {
            throw new BusinessException("Não vale votar em si mesmo 😄");
        }

        CommunityAwardVote voto = voteRepository.findByCategoryIdAndUserId(categoria.getId(), user.getId())
                .orElse(CommunityAwardVote.builder().id(UUID.randomUUID()).category(categoria).user(user).build());
        voto.setOpcao(escolhida);
        voto.setVotedAt(OffsetDateTime.now());
        voteRepository.save(voto);
        return new CategoriaParaVotar(categoria.getId(), categoria.getEmoji(), categoria.getTitulo(), categoria.listaDeOpcoes(), escolhida);
    }

    private CategoriaParaVotar paraVotar(CommunityAwardCategory categoria, User user) {
        String meuVoto = voteRepository.findByCategoryIdAndUserId(categoria.getId(), user.getId())
                .map(CommunityAwardVote::getOpcao)
                .orElse(null);
        return new CategoriaParaVotar(categoria.getId(), categoria.getEmoji(), categoria.getTitulo(), categoria.listaDeOpcoes(), meuVoto);
    }

    private User findUser(UUID userId) {
        return userRepository.findById(userId)
                .filter(User::getActive)
                .orElseThrow(() -> new NotFoundException("Usuario nao encontrado"));
    }
}
