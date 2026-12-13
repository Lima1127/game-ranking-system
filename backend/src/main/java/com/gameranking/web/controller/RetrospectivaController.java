package com.gameranking.web.controller;

import com.gameranking.security.AuthenticatedUser;
import com.gameranking.service.RetrospectivaService;
import com.gameranking.web.dto.awards.RetrospectivaDados;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1")
@RequiredArgsConstructor
public class RetrospectivaController {

    private final RetrospectivaService retrospectivaService;

    /** Retrospectivas publicadas, da mais nova para a mais antiga (todos os jogadores). */
    @GetMapping("/retrospectivas")
    public List<RetrospectivaDados.Resumo> listar() {
        return retrospectivaService.listar();
    }

    @GetMapping(value = "/retrospectivas/{editionId}", produces = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<String> ver(@PathVariable UUID editionId) {
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_JSON).body(retrospectivaService.dados(editionId));
    }

    /** Publica (ou atualiza) a retrospectiva da edicao. So a equipe. */
    @PostMapping("/admin/awards/{editionId}/retrospectiva")
    public Map<String, OffsetDateTime> publicar(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID editionId
    ) {
        return Map.of("publicadaEm", retrospectivaService.publicar(currentUser.userId(), editionId));
    }

    @DeleteMapping("/admin/awards/{editionId}/retrospectiva")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void despublicar(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @PathVariable UUID editionId
    ) {
        retrospectivaService.despublicar(currentUser.userId(), editionId);
    }
}
