package com.gameranking.service;

import com.gameranking.common.exception.BusinessException;
import com.gameranking.domain.enums.UserRole;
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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AwardsVotingServiceTest {

    private final CommunityAwardVotingRepository votingRepository = mock(CommunityAwardVotingRepository.class);
    private final CommunityAwardCategoryRepository categoryRepository = mock(CommunityAwardCategoryRepository.class);
    private final CommunityAwardVoteRepository voteRepository = mock(CommunityAwardVoteRepository.class);
    private final EditionRepository editionRepository = mock(EditionRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final AwardsVotingService service = new AwardsVotingService(
            votingRepository, categoryRepository, voteRepository, editionRepository, userRepository);

    private final Edition edicao = Edition.builder().id(UUID.randomUUID()).name("Reviradao 2026").year(2026)
            .startsAt(LocalDate.of(2026, 1, 1)).endsAt(LocalDate.of(2026, 12, 31)).active(false).build();
    private final User ana = User.builder().id(UUID.randomUUID()).displayName("Ana").role(UserRole.USER).active(true).build();
    private CommunityAwardCategory categoria;

    @BeforeEach
    void setUp() {
        categoria = CommunityAwardCategory.builder().id(UUID.randomUUID()).edition(edicao).ordem(0).emoji("🎮")
                .titulo("Jogo do Ano").opcoes("Hades\nCeleste\nAna").build();
        when(userRepository.findById(ana.getId())).thenReturn(Optional.of(ana));
        when(categoryRepository.findById(categoria.getId())).thenReturn(Optional.of(categoria));
        when(categoryRepository.findAllByEditionIdOrderByOrdemAsc(edicao.getId())).thenReturn(List.of(categoria));
        when(editionRepository.findById(edicao.getId())).thenReturn(Optional.of(edicao));
        when(voteRepository.findByCategoryIdAndUserId(categoria.getId(), ana.getId())).thenReturn(Optional.empty());
        abrir(true);
    }

    @Test
    void votaNumaOpcaoDaCategoria() {
        var resultado = service.votar(ana.getId(), categoria.getId(), " Hades ");

        ArgumentCaptor<CommunityAwardVote> salvo = ArgumentCaptor.forClass(CommunityAwardVote.class);
        verify(voteRepository).save(salvo.capture());
        assertThat(salvo.getValue().getOpcao()).isEqualTo("Hades");
        assertThat(salvo.getValue().getUser()).isEqualTo(ana);
        assertThat(resultado.meuVoto()).isEqualTo("Hades");
    }

    @Test
    void trocarOVotoAtualizaOMesmoRegistro() {
        CommunityAwardVote anterior = CommunityAwardVote.builder().id(UUID.randomUUID()).category(categoria).user(ana)
                .opcao("Celeste").votedAt(OffsetDateTime.now().minusDays(1)).build();
        when(voteRepository.findByCategoryIdAndUserId(categoria.getId(), ana.getId())).thenReturn(Optional.of(anterior));

        service.votar(ana.getId(), categoria.getId(), "Hades");

        assertThat(anterior.getOpcao()).isEqualTo("Hades");
        verify(voteRepository).save(anterior);
    }

    @Test
    void naoVotaComAVotacaoFechadaEmOpcaoInventadaOuEmSiMesmo() {
        assertThatThrownBy(() -> service.votar(ana.getId(), categoria.getId(), "Zelda"))
                .isInstanceOf(BusinessException.class).hasMessageContaining("opções");
        assertThatThrownBy(() -> service.votar(ana.getId(), categoria.getId(), "Ana"))
                .isInstanceOf(BusinessException.class).hasMessageContaining("si mesmo");

        abrir(false);
        assertThatThrownBy(() -> service.votar(ana.getId(), categoria.getId(), "Hades"))
                .isInstanceOf(BusinessException.class).hasMessageContaining("fechada");
        verify(voteRepository, never()).save(any());
    }

    @Test
    void mostraAVotacaoAbertaComOVotoDoJogador() {
        when(votingRepository.findAllByAbertaTrue()).thenReturn(List.of(
                CommunityAwardVoting.builder().editionId(edicao.getId()).aberta(true).atualizadoEm(OffsetDateTime.now()).build()));
        when(voteRepository.findByCategoryIdAndUserId(categoria.getId(), ana.getId())).thenReturn(Optional.of(
                CommunityAwardVote.builder().opcao("Celeste").build()));

        var votacao = service.votacaoAberta(ana.getId()).orElseThrow();

        assertThat(votacao.edicao().name()).isEqualTo("Reviradao 2026");
        assertThat(votacao.categorias()).hasSize(1);
        assertThat(votacao.categorias().get(0).opcoes()).containsExactly("Hades", "Celeste", "Ana");
        assertThat(votacao.categorias().get(0).meuVoto()).isEqualTo("Celeste");
    }

    @Test
    void semVotacaoAbertaNaoMostraNada() {
        when(votingRepository.findAllByAbertaTrue()).thenReturn(List.of());

        assertThat(service.votacaoAberta(ana.getId())).isEmpty();
    }

    private void abrir(boolean aberta) {
        when(votingRepository.findById(edicao.getId())).thenReturn(Optional.of(
                CommunityAwardVoting.builder().editionId(edicao.getId()).aberta(aberta).atualizadoEm(OffsetDateTime.now()).build()));
    }
}
