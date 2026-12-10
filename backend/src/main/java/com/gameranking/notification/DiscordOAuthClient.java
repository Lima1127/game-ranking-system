package com.gameranking.notification;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * Conversa com o Discord no login "Autorizar" (OAuth2, permissao "identify": so quem e a pessoa).
 * O token recebido e usado uma unica vez para saber o ID da conta e depois descartado (nunca salvo).
 */
@Slf4j
@Component
public class DiscordOAuthClient {

    public static final String AUTHORIZE_URL = "https://discord.com/oauth2/authorize";
    static final String API = "https://discord.com/api/v10";
    // IDs do Discord ("snowflakes") sao numeros de 17 a 20 digitos.
    static final Pattern DISCORD_ID = Pattern.compile("^\\d{17,20}$");

    public record DiscordUser(String id, String username) {
    }

    private final RestClient restClient;
    private final String clientId;
    private final String clientSecret;

    public DiscordOAuthClient(
            @Value("${app.discord.client-id:}") String clientId,
            @Value("${app.discord.client-secret:}") String clientSecret
    ) {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(10));
        this.restClient = RestClient.builder().requestFactory(requestFactory).build();
        this.clientId = clientId == null ? "" : clientId.trim();
        this.clientSecret = clientSecret == null ? "" : clientSecret.trim();
    }

    public boolean configurado() {
        return !clientId.isEmpty() && !clientSecret.isEmpty();
    }

    /** Endereco da tela "Autorizar" do Discord. */
    public String authorizeUrl(String redirectUri, String state) {
        Map<String, String> params = new LinkedHashMap<>();
        params.put("response_type", "code");
        params.put("client_id", clientId);
        params.put("scope", "identify");
        params.put("redirect_uri", redirectUri);
        params.put("state", state);
        params.put("prompt", "consent");
        return AUTHORIZE_URL + "?" + params.entrySet().stream()
                .map(entry -> entry.getKey() + "=" + URLEncoder.encode(entry.getValue(), StandardCharsets.UTF_8))
                .collect(Collectors.joining("&"));
    }

    /** Troca o codigo devolvido pelo Discord pela identidade da pessoa. Vazio = falhou. */
    public Optional<DiscordUser> identificar(String code, String redirectUri) {
        try {
            // Formulario pronto, com tamanho conhecido (sem envio "em pedacos").
            byte[] form = ("grant_type=authorization_code"
                    + "&code=" + URLEncoder.encode(code, StandardCharsets.UTF_8)
                    + "&redirect_uri=" + URLEncoder.encode(redirectUri, StandardCharsets.UTF_8))
                    .getBytes(StandardCharsets.UTF_8);
            JsonNode token = restClient.post()
                    .uri(API + "/oauth2/token")
                    .headers(headers -> headers.setBasicAuth(clientId, clientSecret, StandardCharsets.UTF_8))
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .contentLength(form.length)
                    .body(form)
                    .retrieve()
                    .body(JsonNode.class);
            String accessToken = token == null ? null : token.path("access_token").asText(null);
            if (accessToken == null || accessToken.isBlank()) {
                return Optional.empty();
            }

            JsonNode me = restClient.get()
                    .uri(API + "/users/@me")
                    .headers(headers -> headers.setBearerAuth(accessToken))
                    .retrieve()
                    .body(JsonNode.class);
            return paraUsuario(me);
        } catch (RestClientException ex) {
            log.warn("Discord recusou o vinculo: {}", ex.getMessage());
            return Optional.empty();
        }
    }

    static Optional<DiscordUser> paraUsuario(JsonNode me) {
        if (me == null) {
            return Optional.empty();
        }
        String id = me.path("id").asText("");
        if (!DISCORD_ID.matcher(id).matches()) {
            return Optional.empty();
        }
        // global_name = nome de exibicao; username = @usuario. Mostramos o @usuario (unico no Discord).
        String username = me.path("username").asText("");
        return Optional.of(new DiscordUser(id, username.isBlank() ? id : username));
    }
}
