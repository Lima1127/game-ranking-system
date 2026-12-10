package com.gameranking.web.controller;

import com.gameranking.security.AuthenticatedUser;
import com.gameranking.service.DiscordAccountService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.Map;

@Slf4j
@RestController
@RequestMapping("/api/v1/discord")
@RequiredArgsConstructor
public class DiscordAccountController {

    private final DiscordAccountService discordAccountService;

    /** Situacao do vinculo do proprio jogador (e se o servidor tem o "Conectar Discord" configurado). */
    @GetMapping("/me")
    public DiscordAccountService.Status status(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return discordAccountService.status(currentUser.userId());
    }

    /** Devolve o endereco do "Autorizar" do Discord; o site leva a pessoa para la na mesma aba. */
    @PostMapping("/link/start")
    public Map<String, String> startLink(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        return Map.of("redirectUrl", discordAccountService.startLink(currentUser.userId()));
    }

    @DeleteMapping("/link")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void unlink(@AuthenticationPrincipal AuthenticatedUser currentUser) {
        discordAccountService.unlink(currentUser.userId());
    }

    public record MentionsRequest(boolean enabled) {
    }

    @PutMapping("/mentions")
    public DiscordAccountService.Status setMentions(
            @AuthenticationPrincipal AuthenticatedUser currentUser,
            @RequestBody MentionsRequest request
    ) {
        return discordAccountService.setMentions(currentUser.userId(), request.enabled());
    }

    /**
     * Retorno do Discord (publico: o navegador chega aqui vindo do Discord, sem o token do site).
     * Sempre termina mandando a pessoa de volta para a tela Menu com o resultado.
     */
    @GetMapping("/callback")
    public ResponseEntity<Void> callback(
            @RequestParam(required = false) String state,
            @RequestParam(required = false) String code,
            @RequestParam(required = false) String error
    ) {
        DiscordAccountService.LinkResult result;
        try {
            result = discordAccountService.completeLink(state, code, error);
        } catch (RuntimeException ex) {
            log.error("Erro ao concluir o vinculo com o Discord", ex);
            result = DiscordAccountService.LinkResult.NOT_CONFIRMED;
        }
        return ResponseEntity.status(HttpStatus.FOUND)
                .location(URI.create(discordAccountService.screenUrlFor(result)))
                .build();
    }
}
