package com.gameranking.web.controller;

import com.gameranking.security.AuthenticatedUser;
import com.gameranking.service.AwardsService;
import com.gameranking.service.AwardsVotingService;
import com.gameranking.web.dto.awards.AwardsResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class AwardsController {

    private final AwardsService awardsService;
    private final AwardsVotingService votingService;

    // ------------------------------------------------------------ equipe

    /** Categorias calculadas + da comunidade de uma edicao (sem editionId: a ultima encerrada). */
    @GetMapping("/admin/awards")
    public AwardsResponse calcular(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestParam(required = false) UUID editionId
    ) {
        return awardsService.calcular(currentUser.userId(), editionId);
    }

    @PutMapping("/admin/awards/{editionId}/comunidade")
    public AwardsResponse.Comunidade salvarCategoriasDaComunidade(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID editionId,
            @RequestBody List<AwardsService.CategoriaComunidadeRequest> categorias
    ) {
        return awardsService.salvarCategoriasDaComunidade(currentUser.userId(), editionId, categorias);
    }

    public record VotacaoRequest(boolean aberta) {
    }

    @PutMapping("/admin/awards/{editionId}/votacao")
    public AwardsResponse.Comunidade definirVotacao(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID editionId,
            @RequestBody VotacaoRequest request
    ) {
        return awardsService.definirVotacao(currentUser.userId(), editionId, request.aberta());
    }

    // ------------------------------------------------------------ jogadores

    /** Votacao aberta agora; 204 (sem conteudo) quando nao ha votacao. */
    @GetMapping("/awards/votacao")
    public ResponseEntity<AwardsVotingService.VotacaoResponse> votacao(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return votingService.votacaoAberta(currentUser.userId())
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.noContent().build());
    }

    public record VotoRequest(String opcao) {
    }

    @PutMapping("/awards/votacao/{categoriaId}")
    public AwardsVotingService.CategoriaParaVotar votar(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID categoriaId,
            @RequestBody VotoRequest request
    ) {
        return votingService.votar(currentUser.userId(), categoriaId, request.opcao());
    }
}
