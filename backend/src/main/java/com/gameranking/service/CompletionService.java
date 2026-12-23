package com.gameranking.service;

import com.gameranking.notification.DiscordMessage.Pessoa;
import com.gameranking.notification.PortalNotifications;

import com.gameranking.common.exception.BusinessException;
import com.gameranking.common.exception.NotFoundException;
import com.gameranking.domain.enums.CompletionStatus;
import com.gameranking.domain.enums.ObligationStatus;
import com.gameranking.domain.enums.UserRole;
import com.gameranking.domain.model.Completion;
import com.gameranking.domain.model.Edition;
import com.gameranking.domain.model.Game;
import com.gameranking.domain.model.Obligation;
import com.gameranking.domain.model.ScoreEvent;
import com.gameranking.domain.model.User;
import com.gameranking.repository.CompletionRepository;
import com.gameranking.repository.EditionRepository;
import com.gameranking.repository.ObligationRepository;
import com.gameranking.repository.ScoreEventRepository;
import com.gameranking.repository.UserRepository;
import com.gameranking.service.scoring.CafeComLeite;
import com.gameranking.service.scoring.ScoringEngine;
import com.gameranking.web.dto.completion.CompletionResponse;
import com.gameranking.web.dto.completion.CompletionListItemResponse;
import com.gameranking.web.dto.completion.CompletionRequestResponse;
import com.gameranking.web.dto.completion.CreateCompletionRequest;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class CompletionService {

    private final CompletionRepository completionRepository;
    private final EditionRepository editionRepository;
    private final UserRepository userRepository;
    private final GameService gameService;
    private final ScoreEventRepository scoreEventRepository;
    private final ObligationRepository obligationRepository;
    private final ScoringEngine scoringEngine;
    private final PlatinumProofService platinumProofService;
    private final AdminAuditLogService adminAuditLogService;
    private final ObligationService obligationService;
    private final RotativeListService rotativeListService;
    private final SteamVerificationService steamVerificationService;
    private final EditionScoreRecalculationService editionScoreRecalculationService;
    private final PortalNotifications portalNotifications;

    @Transactional
    public CompletionResponse create(UUID userId, CreateCompletionRequest request) {
        Edition edition = editionRepository.findByActiveTrue()
                .orElseThrow(() -> new NotFoundException("Edicao ativa nao encontrada"));

        User user = userRepository.findById(userId)
                .orElseThrow(() -> new NotFoundException("Usuario nao encontrado"));

        Game game = gameService.getById(request.gameId());
        List<User> coopParticipants = resolveCoopParticipants(user, request);
        List<User> hypeParticipants = resolveHypeParticipants(user, request);
        int coopPlayersCount = request.coop() ? coopParticipants.size() + 1 : 0;
        boolean hypeParticipationOnly = request.hypeParticipation() && !request.hypeCompletedBonus();
        UUID coopGroupId = request.coop() ? UUID.randomUUID() : null;
        // Grupo de Hype: os registros aparecem e sao aprovados juntos em Solicitacoes (mesmo campo do grupo coop).
        if (coopGroupId == null && !hypeParticipants.isEmpty()) {
            coopGroupId = UUID.randomUUID();
        }
        Set<UUID> involvedUserIds = java.util.stream.Stream.of(
                        java.util.stream.Stream.of(user.getId()),
                        coopParticipants.stream().map(User::getId),
                        hypeParticipants.stream().map(User::getId))
                .flatMap(ids -> ids)
                .collect(Collectors.toSet());

        List<String> duplicatedUsers = involvedUserIds.stream()
                .map(involvedUserId -> userRepository.findById(involvedUserId).orElse(null))
                .filter(involvedUser -> involvedUser != null && completionRepository.existsByUserIdAndGameIdAndEditionIdAndStatusNot(involvedUser.getId(), game.getId(), edition.getId(), CompletionStatus.CANCELLED))
                .map(User::getDisplayName)
                .toList();
        if (!duplicatedUsers.isEmpty()) {
            throw new BusinessException("Ja existe conclusao registrada para este jogo nesta edicao para: " + String.join(", ", duplicatedUsers));
        }

        if (request.platinumProofId() == null) {
            throw new BusinessException("Toda solicitacao exige um anexo");
        }
        if (request.extraProofId() != null) {
            platinumProofService.ensureAvailableAsExtra(request.extraProofId(), request.platinumProofId());
            if (completionRepository.existsByExtraProofId(request.extraProofId())) {
                throw new BusinessException("Essa imagem ja foi usada em outro registro");
            }
        }

        CompletionDateRules.validate(edition, request.completedAt());

        if (!request.coop() && request.coopPlayers() != null) {
            throw new BusinessException("Quantidade de jogadores cooperativos so deve ser informada quando coop for verdadeiro");
        }

        if (request.hypeCompletedBonus() && !request.hypeParticipation()) {
            throw new BusinessException("Bonus de conclusao do hype exige participacao do hype");
        }

        if (hypeParticipationOnly && request.coop()) {
            throw new BusinessException("Participacao de hype sem conclusao nao permite cooperativo");
        }

        if (request.coop() && coopPlayersCount < 2) {
            throw new BusinessException("Informe ao menos um jogador para o cooperativo");
        }

        Completion requesterCompletion = Completion.builder()
                .id(UUID.randomUUID())
                .edition(edition)
                .user(user)
                .game(game)
                .completedAt(request.completedAt() == null ? LocalDate.now() : request.completedAt())
                .hoursPlayed(request.hoursPlayed())
                .firstTimeEver(request.firstTimeEver())
                .firstInEdition(false)
                .underdogAwarded(false)
                .completedInReleaseYear(request.completedInReleaseYear())
                .platinum(request.platinum())
                .coop(request.coop())
                .coopPlayers(request.coop() ? coopPlayersCount : null)
                .coopGroupId(coopGroupId)
                .hypeParticipation(request.hypeParticipation())
                .hypeCompletedBonus(request.hypeCompletedBonus())
                .rotativeList(request.rotativeList() || rotativeListService.isGameInActiveList(edition.getId(), game.getId()))
                .notes(request.notes())
                .extraProofId(request.extraProofId())
                .status(CompletionStatus.PENDING)
                .build();

        Completion saved = completionRepository.save(requesterCompletion);

        platinumProofService.attachToCompletion(request.platinumProofId(), saved);
        List<UUID> createdIds = new ArrayList<>(List.of(saved.getId()));

        if (request.coop()) {
            List<Completion> additionalRequests = new ArrayList<>();
            for (User participant : coopParticipants) {
                additionalRequests.add(Completion.builder()
                        .id(UUID.randomUUID())
                        .edition(edition)
                        .user(participant)
                        .game(game)
                        .completedAt(request.completedAt() == null ? LocalDate.now() : request.completedAt())
                        .hoursPlayed(request.hoursPlayed())
                        .firstTimeEver(request.firstTimeEver())
                        .firstInEdition(false)
                        .underdogAwarded(false)
                        .completedInReleaseYear(request.completedInReleaseYear())
                        .platinum(request.platinum())
                        .coop(true)
                        .coopPlayers(coopPlayersCount)
                        .coopGroupId(coopGroupId)
                        .hypeParticipation(request.hypeParticipation())
                        .hypeCompletedBonus(request.hypeCompletedBonus())
                        .rotativeList(request.rotativeList() || rotativeListService.isGameInActiveList(edition.getId(), game.getId()))
                        .notes("Conclusao de coop registrada por " + user.getDisplayName())
                        .status(CompletionStatus.PENDING)
                        .build());
            }
            completionRepository.saveAll(additionalRequests);
            additionalRequests.forEach(additional -> createdIds.add(additional.getId()));
        }

        // Outros participantes do Hype: so participacao (+1), sem horas nem outros bonus.
        if (!hypeParticipants.isEmpty()) {
            List<Completion> hypeRequests = new ArrayList<>();
            for (User participant : hypeParticipants) {
                hypeRequests.add(Completion.builder()
                        .id(UUID.randomUUID())
                        .edition(edition)
                        .user(participant)
                        .game(game)
                        .completedAt(request.completedAt() == null ? LocalDate.now() : request.completedAt())
                        .hoursPlayed(BigDecimal.ZERO)
                        .firstTimeEver(false)
                        .firstInEdition(false)
                        .underdogAwarded(false)
                        .completedInReleaseYear(false)
                        .platinum(false)
                        .coop(false)
                        .coopGroupId(coopGroupId)
                        .hypeParticipation(true)
                        .hypeCompletedBonus(false)
                        .rotativeList(false)
                        .notes("Participacao no Hype registrada por " + user.getDisplayName())
                        .status(CompletionStatus.PENDING)
                        .build());
            }
            completionRepository.saveAll(hypeRequests);
            hypeRequests.forEach(additional -> createdIds.add(additional.getId()));
        }

        // Cada jogador do coop e conferido no proprio perfil Steam. Roda depois de salvar, em segundo plano.
        steamVerificationService.verifyAfterCommit(createdIds);
        portalNotifications.pedidoDeRegistroCriado(
                user.getDisplayName(),
                game.getName(),
                coopParticipants.stream().map(User::getDisplayName).toList(),
                hypeParticipants.stream().map(User::getDisplayName).toList(),
                hypeParticipationOnly
        );
        return new CompletionResponse(saved.getId(), user.getId(), game.getId(), 0, CompletionStatus.PENDING);
    }

    @Transactional
    public CompletionResponse updatePending(UUID requesterId, UUID completionId, CreateCompletionRequest request) {
        Edition edition = resolveEdition(null);
        User requester = userRepository.findById(requesterId)
                .orElseThrow(() -> new NotFoundException("Usuario nao encontrado"));

        Completion completion = completionRepository.findByIdAndEditionId(completionId, edition.getId())
                .orElseThrow(() -> new NotFoundException("Solicitacao nao encontrada"));

        boolean ownsRequest = completion.getUser().getId().equals(requesterId);
        boolean isAdmin = requester.getRole().isStaff();

        if (!ownsRequest && !isAdmin) {
            throw new BusinessException("Voce nao pode editar esta solicitacao");
        }

        if (completion.getStatus() != CompletionStatus.PENDING) {
            throw new BusinessException("Apenas solicitacoes pendentes podem ser editadas");
        }

        if (request.platinumProofId() == null) {
            throw new BusinessException("Toda solicitacao exige um anexo");
        }

        CompletionDateRules.validate(edition, request.completedAt());

        if (!request.coop() && request.coopPlayers() != null) {
            throw new BusinessException("Quantidade de jogadores cooperativos so deve ser informada quando coop for verdadeiro");
        }

        if (request.hypeCompletedBonus() && !request.hypeParticipation()) {
            throw new BusinessException("Bonus de conclusao do hype exige participacao do hype");
        }

        if (request.hypeParticipation() && !request.hypeCompletedBonus() && request.coop()) {
            throw new BusinessException("Participacao de hype sem conclusao nao permite cooperativo");
        }

        if (request.coop() && request.coopPlayers() == null) {
            throw new BusinessException("Informe quantidade de jogadores para cooperativo");
        }

        if (request.coopPlayerUserIds() != null && !request.coopPlayerUserIds().isEmpty()) {
            throw new BusinessException("Nao e permitido alterar participantes de coop nesta solicitacao");
        }

        if (request.coop() != completion.isCoop()
                || (request.coop() && !java.util.Objects.equals(request.coopPlayers(), completion.getCoopPlayers()))) {
            throw new BusinessException("Nao e permitido alterar o cooperativo nesta solicitacao. Cancele e registre novamente.");
        }

        Game game = gameService.getById(request.gameId());
        if (!game.getId().equals(completion.getGame().getId())) {
            // Os outros do grupo continuariam no jogo antigo: o grupo ficaria dividido.
            if (completion.getCoopGroupId() != null) {
                throw new BusinessException("Nao e permitido trocar o jogo de um registro em grupo (coop ou Hype). Cancele e registre novamente.");
            }
            if (completionRepository.existsByUserIdAndGameIdAndEditionIdAndStatusNot(
                    completion.getUser().getId(), game.getId(), edition.getId(), CompletionStatus.CANCELLED)) {
                throw new BusinessException(completion.getUser().getDisplayName() + " ja tem um registro de "
                        + game.getName() + " nesta edicao");
            }
        }

        UUID segundaImagemAnterior = completion.getExtraProofId();
        UUID segundaImagemNova = request.extraProofId();
        boolean trocouSegundaImagem = !java.util.Objects.equals(segundaImagemAnterior, segundaImagemNova);
        if (trocouSegundaImagem && segundaImagemNova != null) {
            platinumProofService.ensureAvailableAsExtra(segundaImagemNova, request.platinumProofId());
            if (completionRepository.existsByExtraProofId(segundaImagemNova)) {
                throw new BusinessException("Essa imagem ja foi usada em outro registro");
            }
        }

        completion.setGame(game);
        completion.setCompletedAt(request.completedAt() == null ? LocalDate.now() : request.completedAt());
        completion.setHoursPlayed(request.hoursPlayed());
        completion.setFirstTimeEver(request.firstTimeEver());
        completion.setCompletedInReleaseYear(request.completedInReleaseYear());
        completion.setPlatinum(request.platinum());
        completion.setCoop(request.coop());
        completion.setCoopPlayers(request.coopPlayers());
        completion.setHypeParticipation(request.hypeParticipation());
        completion.setHypeCompletedBonus(request.hypeCompletedBonus());
        completion.setRotativeList(request.rotativeList() || rotativeListService.isGameInActiveList(edition.getId(), game.getId()));
        completion.setNotes(request.notes());

        if (completion.getProof() == null) {
            platinumProofService.attachToCompletion(request.platinumProofId(), completion);
        } else if (!completion.getProof().getId().equals(request.platinumProofId())) {
            platinumProofService.replaceCompletionProof(request.platinumProofId(), completion);
        }

        if (trocouSegundaImagem) {
            completion.setExtraProofId(segundaImagemNova);
            if (segundaImagemAnterior != null) {
                // A imagem antiga so era usada aqui: grava a troca antes de apagar o arquivo.
                completionRepository.flush();
                platinumProofService.deleteById(segundaImagemAnterior);
            }
        }

        // O jogo pode ter sido trocado: confere de novo na Steam.
        steamVerificationService.verifyAfterCommit(List.of(completion.getId()));
        return new CompletionResponse(completion.getId(), completion.getUser().getId(), completion.getGame().getId(), 0, completion.getStatus());
    }

    private List<User> resolveHypeParticipants(User requester, CreateCompletionRequest request) {
        List<UUID> ids = request.hypePlayerUserIds() == null
                ? List.of()
                : request.hypePlayerUserIds().stream().distinct().toList();
        if (ids.isEmpty()) {
            return List.of();
        }
        if (!request.hypeParticipation()) {
            throw new BusinessException("Outros participantes so podem ser informados na participacao do Hype");
        }
        if (request.coop()) {
            throw new BusinessException("Use o cooperativo ou os participantes do Hype, nao os dois no mesmo registro");
        }
        if (ids.contains(requester.getId())) {
            throw new BusinessException("Nao inclua voce mesmo na lista do Hype");
        }

        List<User> participants = userRepository.findAllById(ids).stream()
                .filter(candidate -> Boolean.TRUE.equals(candidate.getActive()))
                .toList();
        if (participants.size() != ids.size()) {
            throw new BusinessException("Um ou mais jogadores selecionados nao foram encontrados");
        }
        return participants;
    }

    @Transactional(readOnly = true)
    public List<UUID> listRegisteredUserIds(UUID gameId) {
        UUID editionId = editionRepository.findByActiveTrue()
                .orElseThrow(() -> new NotFoundException("Edicao ativa nao encontrada"))
                .getId();
        return completionRepository.listUserIdsByGameIdAndEditionIdAndStatusNot(gameId, editionId, CompletionStatus.CANCELLED);
    }

    private List<User> resolveCoopParticipants(User requester, CreateCompletionRequest request) {
        if (!request.coop()) {
            if (request.coopPlayerUserIds() != null && !request.coopPlayerUserIds().isEmpty()) {
                throw new BusinessException("Nao informe jogadores quando o jogo nao for cooperativo");
            }
            return List.of();
        }

        List<UUID> participantIds = request.coopPlayerUserIds() == null
                ? List.of()
                : request.coopPlayerUserIds().stream().distinct().toList();

        if (participantIds.isEmpty()) {
            throw new BusinessException("Selecione os jogadores do cooperativo");
        }

        if (participantIds.contains(requester.getId())) {
            throw new BusinessException("Nao inclua voce mesmo na lista do coop");
        }

        if (participantIds.size() + 1 > 4) {
            throw new BusinessException("Cooperativo permite no maximo 4 jogadores contando com voce");
        }

        List<User> participants = userRepository.findAllById(participantIds).stream()
                .filter(candidate -> Boolean.TRUE.equals(candidate.getActive()))
                .toList();

        if (participants.size() != participantIds.size()) {
            throw new BusinessException("Um ou mais jogadores selecionados nao foram encontrados");
        }

        return participants;
    }

    @Transactional(readOnly = true)
    public List<CompletionListItemResponse> list(UUID editionId) {
        UUID effectiveEditionId = editionId;
        if (effectiveEditionId == null) {
            effectiveEditionId = editionRepository.findByActiveTrue()
                    .orElseThrow(() -> new NotFoundException("Edicao ativa nao encontrada"))
                    .getId();
        }

        List<CompletionListItemResponse> completions = completionRepository.listByEditionId(effectiveEditionId);
        if (completions.isEmpty()) {
            return completions;
        }

        List<UUID> completionIds = completions.stream()
                .map(CompletionListItemResponse::completionId)
                .toList();

        Map<UUID, List<String>> ruleCodesByCompletionId = new LinkedHashMap<>();
        scoreEventRepository.listRuleCodesByCompletionIds(completionIds).forEach(projection ->
                ruleCodesByCompletionId
                        .computeIfAbsent(projection.getCompletionId(), ignored -> new java.util.ArrayList<>())
                        .add(projection.getRuleCode())
        );

        return completions.stream()
                .map(completion -> new CompletionListItemResponse(
                        completion.completionId(),
                        completion.userId(),
                        completion.userDisplayName(),
                        completion.gameId(),
                        completion.gameName(),
                        completion.completedAt(),
                        completion.hoursPlayed(),
                        completion.platinum(),
                        completion.fromObligation(),
                        ruleCodesByCompletionId.getOrDefault(completion.completionId(), Collections.emptyList())
                ))
                .toList();
    }

    @Transactional(readOnly = true)
    public List<CompletionRequestResponse> listRequests(UUID requesterId, UUID editionId) {
        Edition edition = resolveEdition(editionId);
        User requester = userRepository.findById(requesterId)
                .orElseThrow(() -> new NotFoundException("Usuario nao encontrado"));

        List<CompletionRequestResponse> requests;
        if (requester.getRole().isStaff()) {
            requests = completionRepository.listRequestsByEditionId(edition.getId());
        } else {
            requests = completionRepository.listRequestsByEditionIdAndUserId(edition.getId(), requesterId);
        }

        if (requests.isEmpty()) {
            return requests;
        }

        Map<UUID, Completion> completionById = completionRepository.findAllById(
                        requests.stream().map(CompletionRequestResponse::completionId).toList()
                )
                .stream()
                .collect(Collectors.toMap(Completion::getId, completion -> completion));

        List<UUID> completionIds = requests.stream()
                .map(CompletionRequestResponse::completionId)
                .toList();

        Map<UUID, List<String>> ruleCodesByCompletionId = new LinkedHashMap<>();
        scoreEventRepository.listRuleCodesByCompletionIds(completionIds).forEach(projection ->
                ruleCodesByCompletionId
                        .computeIfAbsent(projection.getCompletionId(), ignored -> new java.util.ArrayList<>())
                        .add(projection.getRuleCode())
        );

        return requests.stream()
                .map(request -> {
                    Completion completion = completionById.get(request.completionId());
                    List<String> persistedRuleCodes = ruleCodesByCompletionId.getOrDefault(request.completionId(), Collections.emptyList());
                    List<String> previewRuleCodes = request.status() == CompletionStatus.PENDING && completion != null
                            ? buildPreviewRuleCodes(edition, completion)
                            : persistedRuleCodes;
                    boolean fromObligation = request.fromObligation() || (request.status() == CompletionStatus.PENDING && completion != null && isPendingObligationCompletion(completion));

                    return new CompletionRequestResponse(
                            request.completionId(),
                            request.userId(),
                            request.userDisplayName(),
                            request.gameId(),
                            request.gameName(),
                            request.completedAt(),
                            request.hoursPlayed(),
                            request.platinum(),
                            fromObligation,
                            request.status(),
                            request.createdAt(),
                            request.approvedAt(),
                            request.proofId(),
                            request.proofContentType(),
                            request.coopGroupId(),
                            previewRuleCodes,
                            request.completedInReleaseYear()
                    );
                })
                .toList();
    }

    @Transactional
    public CompletionResponse approve(UUID approverId, UUID completionId) {
        Edition edition = resolveEdition(null);
        User approver = userRepository.findById(approverId)
                .orElseThrow(() -> new NotFoundException("Usuario nao encontrado"));

        if (!approver.getRole().isStaff()) {
            throw new BusinessException("Apenas usuarios ADMIN podem aprovar solicitacoes");
        }

        // Serializa aprovacoes da edicao: sem isso, aprovacoes simultaneas enxergam o mesmo
        // estado e distribuem bonus exclusivos (primeiro na edicao, lista rotativa) em dobro.
        editionRepository.lockById(edition.getId());

        Completion completion = completionRepository.findByIdAndEditionId(completionId, edition.getId())
                .orElseThrow(() -> new NotFoundException("Solicitacao nao encontrada"));

        if (completion.getStatus() != CompletionStatus.PENDING) {
            throw new BusinessException("A solicitacao nao esta pendente");
        }

        boolean firstInEdition = isFirstInEdition(edition.getId(), completion);

        completion.setFirstInEdition(firstInEdition);
        completion.setStatus(CompletionStatus.APPROVED);
        completion.setApprovedBy(approver);
        completion.setApprovedAt(java.time.OffsetDateTime.now());

        // Check if there's an obligation for this user/game and link it
        Optional<Obligation> linkedObligation = obligationRepository
                .findFirstByEditionIdAndAssignedToIdAndGameIdAndStatusInOrderByCreatedAtAsc(
                        edition.getId(),
                        completion.getUser().getId(),
                        completion.getGame().getId(),
                        List.of(ObligationStatus.PENDING, ObligationStatus.ACCEPTED, ObligationStatus.REVIEW_PENDING_COMPLETION)
                );

        if (linkedObligation.isPresent()) {
            completion.setFromObligation(true);
            linkedObligation.get().setLinkedCompletion(completion);
            obligationRepository.save(linkedObligation.get());
        }

        boolean underdogBonus = hasUnderdogPreview(edition.getId(), completion.getUser().getId(), completion.getCompletedAt());
        completion.setUnderdogAwarded(underdogBonus);
        boolean rotativeConsumed = rotativeListService.consumeIfActive(edition.getId(), completion.getGame().getId())
                || coopGroupAlreadyReceivedRotativeBonus(completion);
        completion.setRotativeList(rotativeConsumed);

        List<ScoreEvent> events = scoringEngine.buildCompletionEvents(completion, edition, completion.getUser(), underdogBonus);
        scoreEventRepository.saveAll(events);
        
        Completion saved = completionRepository.save(completion);
        obligationService.resolveWithApprovedCompletion(saved);
        // Cafe com leite e pelo dia do jogo: um jogo antigo aprovado agora muda o placar dos dias
        // seguintes, entao os jogos mais novos sao refeitos.
        editionScoreRecalculationService.recalculateEdition(edition);

        int total = events.stream().mapToInt(ScoreEvent::getPoints).sum();
        // Antes do log: o "zerou" chega no Discord antes do aviso de mudanca no podio.
        portalNotifications.registroAprovado(completion.getId());
        adminAuditLogService.log(
                approver,
                "REQUEST_APPROVED",
                completion,
                "Solicitacao aprovada pelo admin. Pontos gerados: " + total + "."
        );
        return new CompletionResponse(completion.getId(), completion.getUser().getId(), completion.getGame().getId(), total, completion.getStatus());
    }

    @Transactional
    public CompletionResponse cancel(UUID requesterId, UUID completionId) {
        Edition edition = resolveEdition(null);
        User requester = userRepository.findById(requesterId)
                .orElseThrow(() -> new NotFoundException("Usuario nao encontrado"));

        Completion completion = completionRepository.findByIdAndEditionId(completionId, edition.getId())
                .orElseThrow(() -> new NotFoundException("Solicitacao nao encontrada"));

        boolean ownsRequest = completion.getUser().getId().equals(requesterId);
        boolean isAdmin = requester.getRole().isStaff();

        if (!ownsRequest && !isAdmin) {
            throw new BusinessException("Voce nao pode cancelar esta solicitacao");
        }

        if (completion.getStatus() != CompletionStatus.PENDING) {
            throw new BusinessException("Apenas solicitacoes pendentes podem ser canceladas");
        }

        completion.setStatus(CompletionStatus.CANCELLED);
        completion.setCancelledAt(java.time.OffsetDateTime.now());
        adminAuditLogService.log(
                requester,
                "REQUEST_CANCELLED",
                completion,
                isAdmin
                        ? "Solicitacao cancelada por um admin."
                        : "Solicitacao cancelada pelo proprio usuario."
        );
        portalNotifications.pedidoCancelado(
                Pessoa.de(completion.getUser()), completion.getGame().getName(), requester.getDisplayName(), !ownsRequest, false);

        return new CompletionResponse(completion.getId(), completion.getUser().getId(), completion.getGame().getId(), 0, completion.getStatus());
    }

    private Edition resolveEdition(UUID editionId) {
        if (editionId != null) {
            return editionRepository.findById(editionId)
                    .orElseThrow(() -> new NotFoundException("Edicao nao encontrada"));
        }

        return editionRepository.findByActiveTrue()
                .orElseThrow(() -> new NotFoundException("Edicao ativa nao encontrada"));
    }

    private boolean isPendingObligationCompletion(Completion completion) {
        return obligationRepository.findFirstByEditionIdAndAssignedToIdAndGameIdAndStatusInOrderByCreatedAtAsc(
                        completion.getEdition().getId(),
                        completion.getUser().getId(),
                        completion.getGame().getId(),
                        List.of(ObligationStatus.ACCEPTED, ObligationStatus.REVIEW_PENDING_COMPLETION)
                )
                .isPresent();
    }

    private List<String> buildPreviewRuleCodes(Edition edition, Completion completion) {
        List<String> preview = new ArrayList<>();
        boolean hypeParticipationOnly = completion.isHypeParticipation() && !completion.isHypeCompletedBonus();

        if (!hypeParticipationOnly) {
            preview.add("GAME_COMPLETED");
        }
        if (!hypeParticipationOnly && completion.isFirstTimeEver()) {
            preview.add("FIRST_EXPERIENCE");
        }
        if (!hypeParticipationOnly && isFirstInEditionPreview(edition.getId(), completion)) {
            preview.add("FIRST_IN_EDITION");
        }
        if (!hypeParticipationOnly && completion.isCompletedInReleaseYear()) {
            preview.add("IN_RELEASE_YEAR");
        }
        if (!hypeParticipationOnly) {
            int blocks = completion.getHoursPlayed()
                    .divide(java.math.BigDecimal.valueOf(25), 0, java.math.RoundingMode.DOWN)
                    .intValue();
            for (int i = 0; i < blocks; i++) {
                preview.add("TIME_VALUABLE_BLOCK");
            }
        }
        if (!hypeParticipationOnly && completion.isPlatinum()) {
            preview.add("PLATINUM");
        }
        if (!hypeParticipationOnly && completion.isCoop() && completion.getCoopPlayers() != null && completion.getCoopPlayers() <= 4) {
            preview.add("COOP_RIGHT_HAND");
        }
        if (completion.isHypeParticipation()) {
            preview.add("HYPE_PARTICIPATION");
        }
        if (completion.isHypeCompletedBonus()) {
            preview.add("HYPE_COMPLETION_BONUS");
        }
        if (!hypeParticipationOnly && completion.isRotativeList()) {
            preview.add("ROTATIVE_LIST_BONUS");
        }
        if (!hypeParticipationOnly && hasUnderdogPreview(edition.getId(), completion.getUser().getId(), completion.getCompletedAt())) {
            // Um unico evento de +3, igual ao que o ScoringEngine grava na aprovacao.
            preview.add("UNDERDOG_BONUS");
        }
        if (isPendingObligationCompletion(completion)) {
            preview.add("OBLIGATION_COMPLETED");
        }

        return preview;
    }

    private boolean isFirstInEditionPreview(UUID editionId, Completion completion) {
        return isFirstInEdition(editionId, completion);
    }

    /**
     * Primeiro na edicao = primeiro registro aprovado do jogo na edicao (mesma ordem usada no
     * recalculo). Membros do mesmo grupo coop compartilham o bonus. Registros que sao so
     * participacao no Hype nao contam: nao zeraram o jogo, entao nao podem ser "o primeiro".
     */
    private boolean isFirstInEdition(UUID editionId, Completion completion) {
        if (!EditionScoreRecalculationService.contaParaPrimeiroNaEdicao(completion)) {
            return false;
        }
        return completionRepository
                .listApprovedCountingForFirstInEdition(editionId, completion.getGame().getId())
                .stream()
                .findFirst()
                .map(first -> EditionScoreRecalculationService.firstInEditionOwner(first)
                        .equals(EditionScoreRecalculationService.firstInEditionOwner(completion)))
                .orElse(true);
    }

    /** Bonus da lista rotativa e compartilhado pelo grupo coop que consumiu a entrada. */
    private boolean coopGroupAlreadyReceivedRotativeBonus(Completion completion) {
        return completion.getCoopGroupId() != null
                && completionRepository.existsByCoopGroupIdAndStatusAndRotativeListTrue(
                        completion.getCoopGroupId(),
                        CompletionStatus.APPROVED
                );
    }

    /** Cafe com leite pelo placar do dia em que o jogo foi zerado (ver CafeComLeite). */
    private boolean hasUnderdogPreview(UUID editionId, UUID userId, java.time.LocalDate completedAt) {
        java.time.LocalDate dia = completedAt == null ? java.time.LocalDate.now() : completedAt;
        return CafeComLeite.temDireito(scoreEventRepository.findAllByEditionIdWithCompletion(editionId), userId, dia);
    }
}

