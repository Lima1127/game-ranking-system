package com.gameranking.service;

import com.gameranking.common.exception.BusinessException;
import com.gameranking.domain.enums.CompletionStatus;
import com.gameranking.domain.enums.UserRole;
import com.gameranking.domain.model.Completion;
import com.gameranking.domain.model.Edition;
import com.gameranking.domain.model.Game;
import com.gameranking.domain.model.PlatinumProof;
import com.gameranking.domain.model.User;
import com.gameranking.notification.PortalNotifications;
import com.gameranking.repository.CompletionRepository;
import com.gameranking.repository.EditionRepository;
import com.gameranking.repository.ObligationRepository;
import com.gameranking.repository.ScoreEventRepository;
import com.gameranking.repository.UserRepository;
import com.gameranking.service.scoring.ScoringEngine;
import com.gameranking.web.dto.completion.CreateCompletionRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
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

/** Edicao de um pedido de registro ainda pendente (tela "Editar solicitacao"). */
class CompletionServiceUpdatePendingTest {

    private final CompletionRepository completionRepository = mock(CompletionRepository.class);
    private final EditionRepository editionRepository = mock(EditionRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final GameService gameService = mock(GameService.class);
    private final PlatinumProofService platinumProofService = mock(PlatinumProofService.class);
    private final CompletionService service = new CompletionService(
            completionRepository,
            editionRepository,
            userRepository,
            gameService,
            mock(ScoreEventRepository.class),
            mock(ObligationRepository.class),
            mock(ScoringEngine.class),
            platinumProofService,
            mock(AdminAuditLogService.class),
            mock(ObligationService.class),
            mock(RotativeListService.class),
            mock(SteamVerificationService.class),
            mock(EditionScoreRecalculationService.class),
            mock(PortalNotifications.class));

    private final LocalDate hoje = LocalDate.now();
    private final Edition edition = Edition.builder().id(UUID.randomUUID()).name("Reviradao")
            .startsAt(hoje.minusMonths(1)).endsAt(hoje.plusMonths(1)).active(true).build();
    private final User dono = User.builder().id(UUID.randomUUID()).displayName("Huttz").role(UserRole.USER).build();
    private final Game bioshock = Game.builder().id(UUID.randomUUID()).name("BioShock").build();
    private final Game inside = Game.builder().id(UUID.randomUUID()).name("INSIDE").build();
    private final UUID imagemPrincipal = UUID.randomUUID();
    private Completion pedido;

    @BeforeEach
    void pedidoPendente() {
        pedido = Completion.builder()
                .id(UUID.randomUUID())
                .edition(edition)
                .user(dono)
                .game(bioshock)
                .status(CompletionStatus.PENDING)
                .proof(PlatinumProof.builder().id(imagemPrincipal).build())
                .build();
        when(editionRepository.findByActiveTrue()).thenReturn(Optional.of(edition));
        when(userRepository.findById(dono.getId())).thenReturn(Optional.of(dono));
        when(completionRepository.findByIdAndEditionId(pedido.getId(), edition.getId())).thenReturn(Optional.of(pedido));
        when(gameService.getById(bioshock.getId())).thenReturn(bioshock);
        when(gameService.getById(inside.getId())).thenReturn(inside);
    }

    @Test
    void trocarOJogoDeUmRegistroEmGrupoEBloqueado() {
        pedido.setCoopGroupId(UUID.randomUUID());

        assertThatThrownBy(() -> service.updatePending(dono.getId(), pedido.getId(), pedidoCom(inside, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("registro em grupo");
        assertThat(pedido.getGame()).isEqualTo(bioshock);
    }

    @Test
    void trocarParaUmJogoQueOJogadorJaRegistrouEBloqueado() {
        when(completionRepository.existsByUserIdAndGameIdAndEditionIdAndStatusNot(
                dono.getId(), inside.getId(), edition.getId(), CompletionStatus.CANCELLED)).thenReturn(true);

        assertThatThrownBy(() -> service.updatePending(dono.getId(), pedido.getId(), pedidoCom(inside, null)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("Huttz ja tem um registro de INSIDE");
    }

    @Test
    void trocarOJogoSemConflitoFunciona() {
        service.updatePending(dono.getId(), pedido.getId(), pedidoCom(inside, null));

        assertThat(pedido.getGame()).isEqualTo(inside);
    }

    @Test
    void novaSegundaImagemEntraNoLugarDaAntigaQueEApagada() {
        UUID antiga = UUID.randomUUID();
        UUID nova = UUID.randomUUID();
        pedido.setExtraProofId(antiga);

        service.updatePending(dono.getId(), pedido.getId(), pedidoCom(bioshock, nova));

        assertThat(pedido.getExtraProofId()).isEqualTo(nova);
        verify(platinumProofService).ensureAvailableAsExtra(nova, imagemPrincipal);
        verify(platinumProofService).deleteById(antiga);
    }

    @Test
    void tirarASegundaImagemApagaOArquivo() {
        UUID antiga = UUID.randomUUID();
        pedido.setExtraProofId(antiga);

        service.updatePending(dono.getId(), pedido.getId(), pedidoCom(bioshock, null));

        assertThat(pedido.getExtraProofId()).isNull();
        verify(platinumProofService).deleteById(antiga);
    }

    @Test
    void manterASegundaImagemNaoApagaNada() {
        UUID atual = UUID.randomUUID();
        pedido.setExtraProofId(atual);

        service.updatePending(dono.getId(), pedido.getId(), pedidoCom(bioshock, atual));

        assertThat(pedido.getExtraProofId()).isEqualTo(atual);
        verify(platinumProofService, never()).deleteById(any());
        verify(platinumProofService, never()).ensureAvailableAsExtra(any(), any());
    }

    @Test
    void segundaImagemJaUsadaEmOutroRegistroEBloqueada() {
        UUID usada = UUID.randomUUID();
        when(completionRepository.existsByExtraProofId(usada)).thenReturn(true);

        assertThatThrownBy(() -> service.updatePending(dono.getId(), pedido.getId(), pedidoCom(bioshock, usada)))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("ja foi usada");
        assertThat(pedido.getExtraProofId()).isNull();
    }

    private CreateCompletionRequest pedidoCom(Game jogo, UUID segundaImagem) {
        return new CreateCompletionRequest(
                jogo.getId(),
                hoje,
                new BigDecimal("12.5"),
                false,
                false,
                false,
                imagemPrincipal,
                false,
                null,
                false,
                false,
                false,
                null,
                List.of(),
                List.of(),
                segundaImagem);
    }
}
