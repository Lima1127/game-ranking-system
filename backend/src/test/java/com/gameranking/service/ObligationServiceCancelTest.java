package com.gameranking.service;

import com.gameranking.common.exception.BusinessException;
import com.gameranking.domain.enums.CompletionStatus;
import com.gameranking.domain.enums.ObligationStatus;
import com.gameranking.domain.enums.UserRole;
import com.gameranking.domain.model.Edition;
import com.gameranking.domain.model.Game;
import com.gameranking.domain.model.Obligation;
import com.gameranking.domain.model.User;
import com.gameranking.notification.PortalNotifications;
import com.gameranking.repository.CompletionRepository;
import com.gameranking.repository.EditionRepository;
import com.gameranking.repository.ObligationRepository;
import com.gameranking.repository.ScoreEventRepository;
import com.gameranking.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/** Quem enviou a obrigacao so cancela antes de a entrega comecar (nao tira o +3 de quem cumpriu). */
class ObligationServiceCancelTest {

    private final ObligationRepository obligationRepository = mock(ObligationRepository.class);
    private final UserRepository userRepository = mock(UserRepository.class);
    private final CompletionRepository completionRepository = mock(CompletionRepository.class);
    private final ObligationService service = new ObligationService(
            obligationRepository,
            mock(EditionRepository.class),
            userRepository,
            mock(GameService.class),
            completionRepository,
            mock(ScoreEventRepository.class),
            mock(AdminAuditLogService.class),
            mock(PortalNotifications.class));

    private final Edition edition = Edition.builder().id(UUID.randomUUID()).build();
    private final Game game = Game.builder().id(UUID.randomUUID()).name("Hollow Knight").build();
    private final User emissor = User.builder().id(UUID.randomUUID()).displayName("Caio").role(UserRole.USER).build();
    private final User alvo = User.builder().id(UUID.randomUUID()).displayName("Davi").role(UserRole.USER).build();

    @BeforeEach
    void usuarios() {
        when(userRepository.findById(emissor.getId())).thenReturn(Optional.of(emissor));
        when(userRepository.findById(alvo.getId())).thenReturn(Optional.of(alvo));
    }

    @ParameterizedTest
    @EnumSource(value = ObligationStatus.class, names = {"PENDING", "ACCEPTED"})
    void emissorCancelaAntesDaEntrega(ObligationStatus status) {
        Obligation obrigacao = obrigacao(status);

        service.cancel(emissor.getId(), obrigacao.getId());

        assertThat(obrigacao.getStatus()).isEqualTo(ObligationStatus.CANCELLED);
        assertThat(obrigacao.getSlotConsumed()).isFalse();
    }

    @ParameterizedTest
    @EnumSource(value = ObligationStatus.class, names = {"REVIEW_PENDING_COMPLETION", "REVIEW_PENDING_PARTIAL"})
    void emissorNaoCancelaDuranteARevisao(ObligationStatus status) {
        Obligation obrigacao = obrigacao(status);

        assertThatThrownBy(() -> service.cancel(emissor.getId(), obrigacao.getId()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("revisao");
        assertThat(obrigacao.getStatus()).isEqualTo(status);
    }

    @Test
    void emissorNaoCancelaQuandoORegistroDoJogoJaFoiEnviado() {
        Obligation obrigacao = obrigacao(ObligationStatus.ACCEPTED);
        when(completionRepository.existsByUserIdAndGameIdAndEditionIdAndStatus(
                alvo.getId(), game.getId(), edition.getId(), CompletionStatus.PENDING)).thenReturn(true);

        assertThatThrownBy(() -> service.cancel(emissor.getId(), obrigacao.getId()))
                .isInstanceOf(BusinessException.class)
                .hasMessageContaining("aguarda aprovacao");
        assertThat(obrigacao.getStatus()).isEqualTo(ObligationStatus.ACCEPTED);
    }

    private Obligation obrigacao(ObligationStatus status) {
        Obligation obrigacao = Obligation.builder()
                .id(UUID.randomUUID())
                .edition(edition)
                .assignedBy(emissor)
                .assignedTo(alvo)
                .game(game)
                .status(status)
                .slotConsumed(true)
                .build();
        when(obligationRepository.findById(obrigacao.getId())).thenReturn(Optional.of(obrigacao));
        return obrigacao;
    }
}
