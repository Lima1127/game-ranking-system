package com.gameranking.service;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.gameranking.common.exception.BusinessException;
import com.gameranking.common.exception.NotFoundException;
import com.gameranking.domain.model.Edition;
import com.gameranking.domain.model.EditionRetrospective;
import com.gameranking.domain.model.User;
import com.gameranking.notification.PortalNotifications;
import com.gameranking.repository.EditionRepository;
import com.gameranking.repository.EditionRetrospectiveRepository;
import com.gameranking.repository.UserRepository;
import com.gameranking.web.dto.awards.RetrospectivaDados;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

/**
 * Retrospectiva publica da edicao (decidido em 13/12/2026).
 * <ul>
 *   <li>A equipe publica no Awards DEPOIS da cerimonia (antes disso seria spoiler).</li>
 *   <li>Publicar guarda uma "foto" congelada em JSON; publicar de novo atualiza a foto.</li>
 *   <li>Todos os jogadores logados veem as retrospectivas publicadas (aba Retrospectiva).</li>
 *   <li>A edicao ativa nao pode ser publicada: so edicoes encerradas.</li>
 * </ul>
 */
@Service
@RequiredArgsConstructor
public class RetrospectivaService {

    private final EditionRetrospectiveRepository repository;
    private final EditionRepository editionRepository;
    private final UserRepository userRepository;
    private final AwardsService awardsService;
    private final PortalNotifications portalNotifications;
    private final ObjectMapper objectMapper;

    @Transactional
    public OffsetDateTime publicar(UUID requesterId, UUID editionId) {
        User equipe = ensureStaff(requesterId);
        Edition edicao = editionRepository.findById(editionId).orElseThrow(() -> new NotFoundException("Edicao nao encontrada"));
        if (Boolean.TRUE.equals(edicao.getActive())) {
            throw new BusinessException("A edição ainda está em andamento: faça a virada de edição antes de publicar a retrospectiva");
        }
        boolean primeiraVez = !repository.existsById(edicao.getId());
        OffsetDateTime agora = OffsetDateTime.now();
        RetrospectivaDados dados = awardsService.montarRetrospectiva(edicao.getId(), agora);
        String json;
        try {
            json = objectMapper.writeValueAsString(dados);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Nao foi possivel guardar a retrospectiva", ex);
        }
        repository.save(EditionRetrospective.builder()
                .editionId(edicao.getId())
                .dados(json)
                .publicadaEm(agora)
                .publicadaPor(equipe.getDisplayName())
                .build());
        if (primeiraVez) {
            portalNotifications.retrospectivaPublicada(edicao.getName(), edicao.getId());
        }
        return agora;
    }

    @Transactional
    public void despublicar(UUID requesterId, UUID editionId) {
        ensureStaff(requesterId);
        repository.deleteById(editionId);
    }

    @Transactional(readOnly = true)
    public List<RetrospectivaDados.Resumo> listar() {
        return repository.findAll().stream()
                .map(r -> editionRepository.findById(r.getEditionId())
                        .map(e -> new RetrospectivaDados.Resumo(e.getId(), e.getName(), e.getYear(), r.getPublicadaEm()))
                        .orElse(null))
                .filter(java.util.Objects::nonNull)
                .sorted(Comparator.comparing(RetrospectivaDados.Resumo::ano, Comparator.nullsLast(Comparator.reverseOrder())))
                .toList();
    }

    /** O JSON congelado, do jeito que foi publicado. */
    @Transactional(readOnly = true)
    public String dados(UUID editionId) {
        return repository.findById(editionId)
                .map(EditionRetrospective::getDados)
                .orElseThrow(() -> new NotFoundException("Retrospectiva nao publicada"));
    }

    private User ensureStaff(UUID userId) {
        User user = userRepository.findById(userId).orElseThrow(() -> new NotFoundException("Usuario nao encontrado"));
        if (!user.getRole().isStaff()) {
            throw new BusinessException("Apenas a equipe pode publicar a retrospectiva");
        }
        return user;
    }
}
