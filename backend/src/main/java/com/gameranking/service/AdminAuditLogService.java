package com.gameranking.service;

import com.gameranking.domain.model.AdminAuditLog;
import com.gameranking.domain.model.Completion;
import com.gameranking.domain.model.User;
import com.gameranking.notification.PortalNotifications;
import com.gameranking.repository.AdminAuditLogRepository;
import com.gameranking.web.dto.admin.AdminAuditLogResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
@RequiredArgsConstructor
public class AdminAuditLogService {

    private final AdminAuditLogRepository adminAuditLogRepository;
    // Avisos no Discord: toda acao do log passa por aqui (ver PortalNotifications).
    private final PortalNotifications portalNotifications;

    @Transactional
    public void log(User actor, String actionCode, Completion completion, String details) {
        adminAuditLogRepository.save(AdminAuditLog.builder()
                .id(UUID.randomUUID())
                .actorUserId(actor.getId())
                .actorDisplayName(actor.getDisplayName())
                .actorRole(actor.getRole().name())
                .actionCode(actionCode)
                .subjectCompletionId(completion != null ? completion.getId() : null)
                .subjectUserId(completion != null ? completion.getUser().getId() : null)
                .subjectDisplayName(completion != null ? completion.getUser().getDisplayName() : null)
                .gameName(completion != null ? completion.getGame().getName() : null)
                .details(details)
                .createdAt(OffsetDateTime.now())
                .build());
        portalNotifications.acaoRegistradaNoLog(
                actionCode,
                actor.getDisplayName(),
                completion != null ? completion.getUser().getDisplayName() : null,
                completion != null ? completion.getGame().getName() : null,
                details
        );
    }

    /** Registra uma acao sobre um jogo (lista rotativa, catalogo): o nome aparece na coluna "jogo" do Log. */
    @Transactional
    public void logAboutGame(User actor, String actionCode, String gameName, String details) {
        adminAuditLogRepository.save(AdminAuditLog.builder()
                .id(UUID.randomUUID())
                .actorUserId(actor.getId())
                .actorDisplayName(actor.getDisplayName())
                .actorRole(actor.getRole().name())
                .actionCode(actionCode)
                .gameName(gameName)
                .details(details)
                .createdAt(OffsetDateTime.now())
                .build());
        portalNotifications.acaoRegistradaNoLog(actionCode, actor.getDisplayName(), null, gameName, details);
    }

    /** Id fixo do "autor" das acoes automaticas (ninguem clicou: foi o proprio portal). */
    public static final UUID SISTEMA_ID = new UUID(0L, 0L);

    /** Registra uma acao automatica do portal (ex.: sorteio trimestral da lista rotativa). */
    @Transactional
    public void logDoSistema(String actionCode, String details) {
        adminAuditLogRepository.save(AdminAuditLog.builder()
                .id(UUID.randomUUID())
                .actorUserId(SISTEMA_ID)
                .actorDisplayName("Sistema (automático)")
                .actorRole("SISTEMA")
                .actionCode(actionCode)
                .details(details)
                .createdAt(OffsetDateTime.now())
                .build());
        portalNotifications.acaoRegistradaNoLog(actionCode, "Sistema (automático)", null, null, details);
    }

    /** Registra uma acao feita sobre um usuario (cargo, nome, senha). */
    @Transactional
    public void logAboutUser(User actor, String actionCode, User subject, String details) {
        adminAuditLogRepository.save(AdminAuditLog.builder()
                .id(UUID.randomUUID())
                .actorUserId(actor.getId())
                .actorDisplayName(actor.getDisplayName())
                .actorRole(actor.getRole().name())
                .actionCode(actionCode)
                .subjectUserId(subject.getId())
                .subjectDisplayName(subject.getDisplayName())
                .details(details)
                .createdAt(OffsetDateTime.now())
                .build());
        portalNotifications.acaoRegistradaNoLog(actionCode, actor.getDisplayName(), subject.getDisplayName(), null, details);
    }

    @Transactional(readOnly = true)
    public List<AdminAuditLogResponse> list() {
        return adminAuditLogRepository.findAllByOrderByCreatedAtDesc().stream()
                .map(log -> new AdminAuditLogResponse(
                        log.getId(),
                        log.getActorUserId(),
                        log.getActorDisplayName(),
                        log.getActorRole(),
                        log.getActionCode(),
                        log.getSubjectCompletionId(),
                        log.getSubjectUserId(),
                        log.getSubjectDisplayName(),
                        log.getGameName(),
                        log.getDetails(),
                        log.getCreatedAt()
                ))
                .toList();
    }
}
