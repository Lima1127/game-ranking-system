package com.gameranking.notification;

import com.gameranking.domain.enums.CompletionStatus;
import com.gameranking.domain.enums.CompletionUpdateStatus;
import com.gameranking.domain.enums.ObligationStatus;
import com.gameranking.repository.CompletionRepository;
import com.gameranking.repository.CompletionUpdateRequestRepository;
import com.gameranking.repository.ObligationRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * Lembrete diario (12h, horario de Brasilia) no canal da administracao quando ha pedidos parados
 * ha mais de 24h. Atencao: no Render gratis o servidor "dorme" sem visitas; o lembrete so sai se ele
 * estiver acordado nesse horario (ver "Evitar a espera de 1 minuto" em docs/deploy.md).
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class PendingReminderJob {

    private final DiscordNotifier notifier;
    private final PortalNotifications notifications;
    private final CompletionRepository completionRepository;
    private final CompletionUpdateRequestRepository updateRequestRepository;
    private final ObligationRepository obligationRepository;

    // Sem @Transactional de proposito: o try/catch abaixo precisa pegar qualquer erro do banco.
    @Scheduled(cron = "${app.discord.reminder-cron:0 0 12 * * *}", zone = "America/Sao_Paulo")
    public void lembrar() {
        if (!notifier.ativo(DiscordNotifier.Canal.ADMIN)) {
            return;
        }
        try {
            OffsetDateTime limite = OffsetDateTime.now().minusHours(24);
            notifications.lembreteDePendencias(
                    completionRepository.countByStatusAndCreatedAtBefore(CompletionStatus.PENDING, limite),
                    updateRequestRepository.countByStatusAndCreatedAtBefore(CompletionUpdateStatus.PENDING, limite),
                    obligationRepository.countByStatusIn(List.of(
                            ObligationStatus.REVIEW_PENDING_PARTIAL,
                            ObligationStatus.REVIEW_PENDING_COMPLETION))
            );
        } catch (RuntimeException ex) {
            log.warn("Lembrete de pendencias nao enviado: {}", ex.getMessage());
        }
    }
}
