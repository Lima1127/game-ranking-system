package com.gameranking.service;

import com.gameranking.common.exception.BusinessException;
import com.gameranking.common.exception.NotFoundException;
import com.gameranking.domain.model.DiscordLinkRequest;
import com.gameranking.domain.model.User;
import com.gameranking.notification.DiscordOAuthClient;
import com.gameranking.repository.DiscordLinkRequestRepository;
import com.gameranking.repository.UserRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.security.SecureRandom;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Base64;
import java.util.Optional;
import java.util.UUID;

/**
 * Vinculo da conta do Reviradao com uma conta do Discord (botao "Conectar Discord").
 *
 * 1. O jogador logado pede para vincular: criamos um codigo aleatorio de uso unico (10 minutos,
 *    guardado so como hash) e devolvemos o endereco da tela "Autorizar" do Discord.
 * 2. A pessoa autoriza NO SITE DO DISCORD (o Reviradao nunca ve a senha do Discord).
 * 3. O Discord devolve a pessoa para o nosso retorno. Quem iniciou e descoberto pelo codigo de uso
 *    unico; a identidade vem direto do Discord, trocando o codigo recebido.
 *
 * Serve so para marcar a pessoa (@nome) nos avisos do Discord. NAO permite entrar no Reviradao.
 */
@Slf4j
@Service
public class DiscordAccountService {

    /** Resultado do retorno do Discord; o codigo vai no endereco da tela (?discord=...). */
    public enum LinkResult {
        LINKED("vinculado"),
        EXPIRED("expirado"),
        INVALID("invalido"),
        CANCELLED("cancelado"),
        NOT_CONFIRMED("nao-confirmado"),
        IN_USE("em-uso");

        private final String code;

        LinkResult(String code) {
            this.code = code;
        }

        public String code() {
            return code;
        }
    }

    public record Status(boolean disponivel, String discordUsername, boolean marcacoes) {
    }

    static final Duration LINK_VALIDITY = Duration.ofMinutes(10);
    static final String CALLBACK_PATH = "/api/v1/discord/callback";
    private static final SecureRandom RANDOM = new SecureRandom();

    private final DiscordLinkRequestRepository linkRequestRepository;
    private final UserRepository userRepository;
    private final DiscordOAuthClient oauthClient;
    private final AdminAuditLogService auditLogService;
    private final String publicUrl;

    public DiscordAccountService(
            DiscordLinkRequestRepository linkRequestRepository,
            UserRepository userRepository,
            DiscordOAuthClient oauthClient,
            AdminAuditLogService auditLogService,
            @Value("${app.public-url:}") String publicUrl
    ) {
        this.linkRequestRepository = linkRequestRepository;
        this.userRepository = userRepository;
        this.oauthClient = oauthClient;
        this.auditLogService = auditLogService;
        this.publicUrl = publicUrl == null ? "" : publicUrl.trim().replaceAll("/+$", "");
    }

    @Transactional(readOnly = true)
    public Status status(UUID userId) {
        User user = findUser(userId);
        return new Status(disponivel(), user.getDiscordUsername(), !Boolean.FALSE.equals(user.getDiscordMentions()));
    }

    /** Inicia o vinculo e devolve o endereco do "Autorizar" do Discord. Tentativas anteriores deixam de valer. */
    @Transactional
    public String startLink(UUID userId) {
        if (!disponivel()) {
            throw new BusinessException("A conexao com o Discord nao esta configurada neste servidor.");
        }
        User user = userRepository.findById(userId)
                .filter(User::getActive)
                .orElseThrow(() -> new NotFoundException("Usuario nao encontrado"));

        OffsetDateTime now = OffsetDateTime.now();
        linkRequestRepository.findAllByUserIdAndUsedAtIsNull(userId).forEach(old -> old.setUsedAt(now));

        String state = randomState();
        linkRequestRepository.save(DiscordLinkRequest.builder()
                .id(UUID.randomUUID())
                .user(user)
                .stateHash(PasswordResetService.hash(state))
                .createdAt(now)
                .expiresAt(now.plus(LINK_VALIDITY))
                .build());
        return oauthClient.authorizeUrl(callbackUrl(), state);
    }

    /**
     * Retorno do Discord (endereco publico, sem login: o navegador chega aqui vindo do Discord).
     * Quem iniciou o vinculo e descoberto pelo codigo de uso unico, nunca por dados do Discord.
     */
    @Transactional
    public LinkResult completeLink(String state, String code, String error) {
        if (state == null || state.isBlank()) {
            return LinkResult.INVALID;
        }
        Optional<DiscordLinkRequest> found = linkRequestRepository.findByStateHash(PasswordResetService.hash(state));
        OffsetDateTime now = OffsetDateTime.now();
        if (found.isEmpty() || found.get().getUsedAt() != null || now.isAfter(found.get().getExpiresAt())) {
            return LinkResult.EXPIRED;
        }
        DiscordLinkRequest request = found.get();
        // Uso unico: o codigo e gasto agora, mesmo que o resto falhe.
        request.setUsedAt(now);

        if (error != null && !error.isBlank()) {
            // Ex.: a pessoa clicou em "Cancelar" na tela do Discord (access_denied).
            return LinkResult.CANCELLED;
        }
        if (code == null || code.isBlank()) {
            return LinkResult.INVALID;
        }

        Optional<DiscordOAuthClient.DiscordUser> discordUser = oauthClient.identificar(code, callbackUrl());
        if (discordUser.isEmpty()) {
            return LinkResult.NOT_CONFIRMED;
        }

        User user = request.getUser();
        if (!Boolean.TRUE.equals(user.getActive())) {
            return LinkResult.INVALID;
        }
        Optional<User> owner = userRepository.findByDiscordUserId(discordUser.get().id());
        if (owner.isPresent() && !owner.get().getId().equals(user.getId())) {
            return LinkResult.IN_USE;
        }

        String anterior = user.getDiscordUsername();
        user.setDiscordUserId(discordUser.get().id());
        user.setDiscordUsername(discordUser.get().username());
        user.setDiscordLinkedAt(now);
        user.setDiscordMentions(true);
        auditLogService.logAboutUser(user, "DISCORD_LINKED", user, anterior == null
                ? "Conta do Discord @" + discordUser.get().username()
                : "Conta do Discord trocada de @" + anterior + " para @" + discordUser.get().username());
        return LinkResult.LINKED;
    }

    @Transactional
    public void unlink(UUID userId) {
        User user = findUser(userId);
        if (user.getDiscordUserId() == null) {
            return;
        }
        String anterior = user.getDiscordUsername();
        user.setDiscordUserId(null);
        user.setDiscordUsername(null);
        user.setDiscordLinkedAt(null);
        user.setDiscordMentions(true);
        auditLogService.logAboutUser(user, "DISCORD_UNLINKED", user, "Conta do Discord @" + anterior);
    }

    /** Liga ou desliga as marcacoes (@nome) nos avisos, sem desvincular. */
    @Transactional
    public Status setMentions(UUID userId, boolean ligadas) {
        User user = findUser(userId);
        if (user.getDiscordUserId() == null) {
            throw new BusinessException("Conecte sua conta do Discord primeiro");
        }
        user.setDiscordMentions(ligadas);
        return new Status(disponivel(), user.getDiscordUsername(), ligadas);
    }

    /** Para onde o navegador volta depois do Discord (sempre a tela Menu do proprio site). */
    public String screenUrlFor(LinkResult result) {
        return publicUrl + "/menu?discord=" + result.code();
    }

    String callbackUrl() {
        return publicUrl + CALLBACK_PATH;
    }

    private boolean disponivel() {
        return !publicUrl.isEmpty() && oauthClient.configurado();
    }

    private User findUser(UUID userId) {
        return userRepository.findById(userId).orElseThrow(() -> new NotFoundException("Usuario nao encontrado"));
    }

    private static String randomState() {
        byte[] bytes = new byte[32];
        RANDOM.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
