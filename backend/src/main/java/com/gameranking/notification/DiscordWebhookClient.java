package com.gameranking.notification;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Envia mensagens para um webhook do Discord.
 * Nunca lanca erro: se o Discord falhar, so registra no log (o portal continua funcionando).
 */
@Slf4j
@Component
public class DiscordWebhookClient {

    // Limites do Discord para cada parte do embed.
    static final int MAX_TITULO = 256;
    static final int MAX_DESCRICAO = 4000;
    static final int MAX_CAMPO_NOME = 256;
    static final int MAX_CAMPO_VALOR = 1024;
    static final int MAX_CAMPOS = 25;

    private final RestClient restClient;
    private final ObjectMapper json = new ObjectMapper();

    public DiscordWebhookClient() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(10));
        this.restClient = RestClient.builder().requestFactory(requestFactory).build();
    }

    public void enviar(String webhookUrl, DiscordMessage mensagem, String cargoEquipeId) {
        byte[] corpo;
        try {
            // Corpo pronto com tamanho conhecido: alguns servidores recusam envio "em pedacos" (chunked).
            corpo = json.writeValueAsBytes(montarCorpo(mensagem, cargoEquipeId));
        } catch (JsonProcessingException ex) {
            log.warn("Mensagem \"{}\" nao pode ser montada para o Discord: {}", mensagem.titulo(), ex.getMessage());
            return;
        }
        try {
            postar(webhookUrl, corpo);
        } catch (HttpClientErrorException.TooManyRequests ex) {
            // Muitas mensagens seguidas: o Discord pede para esperar um pouco. Tenta mais uma vez.
            esperar(ex.getResponseHeaders() != null ? ex.getResponseHeaders().getFirst("Retry-After") : null);
            try {
                postar(webhookUrl, corpo);
            } catch (RestClientException retry) {
                log.warn("Discord recusou a mensagem \"{}\" depois de esperar: {}", mensagem.titulo(), retry.getMessage());
            }
        } catch (RestClientException ex) {
            log.warn("Falha ao enviar a mensagem \"{}\" ao Discord: {}", mensagem.titulo(), ex.getMessage());
        }
    }

    private void postar(String webhookUrl, byte[] corpo) {
        restClient.post()
                .uri(webhookUrl)
                .contentType(MediaType.APPLICATION_JSON)
                .contentLength(corpo.length)
                .body(corpo)
                .retrieve()
                .onStatus(HttpStatusCode::is5xxServerError, (request, response) -> {
                    throw new RestClientException("Discord respondeu " + response.getStatusCode());
                })
                .toBodilessEntity();
    }

    static Map<String, Object> montarCorpo(DiscordMessage mensagem, String cargoEquipeId) {
        Map<String, Object> embed = new LinkedHashMap<>();
        embed.put("title", cortar(mensagem.titulo(), MAX_TITULO));
        if (mensagem.descricao() != null) {
            embed.put("description", cortar(mensagem.descricao(), MAX_DESCRICAO));
        }
        if (mensagem.cor() != null) {
            embed.put("color", mensagem.cor());
        }
        if (mensagem.link() != null) {
            embed.put("url", mensagem.link());
        }
        if (mensagem.miniatura() != null) {
            embed.put("thumbnail", Map.of("url", mensagem.miniatura()));
        }
        List<Map<String, Object>> campos = new ArrayList<>();
        for (DiscordMessage.Campo campo : mensagem.campos().stream().limit(MAX_CAMPOS).toList()) {
            campos.add(Map.of(
                    "name", cortar(campo.nome(), MAX_CAMPO_NOME),
                    "value", cortar(campo.valor(), MAX_CAMPO_VALOR),
                    "inline", campo.emLinha()
            ));
        }
        if (!campos.isEmpty()) {
            embed.put("fields", campos);
        }
        embed.put("timestamp", OffsetDateTime.now().toString());

        Map<String, Object> corpo = new LinkedHashMap<>();
        corpo.put("username", "Reviradão");
        boolean marcarCargo = mensagem.chamarEquipe() && cargoEquipeId != null && !cargoEquipeId.isBlank();
        // So marca IDs com formato de ID do Discord, sem repetir (limite do Discord: 100).
        List<String> pessoas = mensagem.marcados().stream()
                .filter(id -> id != null && DiscordOAuthClient.DISCORD_ID.matcher(id).matches())
                .distinct()
                .limit(100)
                .toList();

        // A marcacao so notifica quando esta no texto da mensagem (fora do cartao/embed).
        List<String> marcacoes = new ArrayList<>();
        if (marcarCargo) {
            marcacoes.add("<@&" + cargoEquipeId.trim() + ">");
        }
        pessoas.forEach(id -> marcacoes.add("<@" + id + ">"));
        if (!marcacoes.isEmpty()) {
            corpo.put("content", String.join(" ", marcacoes));
        }

        // Nunca deixa o texto marcar @everyone ou alguem sem querer: so o cargo e as pessoas pedidas.
        Map<String, Object> permitidas = new LinkedHashMap<>();
        permitidas.put("parse", List.of());
        if (marcarCargo) {
            permitidas.put("roles", List.of(cargoEquipeId.trim()));
        }
        if (!pessoas.isEmpty()) {
            permitidas.put("users", pessoas);
        }
        corpo.put("allowed_mentions", permitidas);
        corpo.put("embeds", List.of(embed));
        return corpo;
    }

    static String cortar(String texto, int limite) {
        if (texto == null || texto.isBlank()) {
            return "-";
        }
        return texto.length() <= limite ? texto : texto.substring(0, limite - 1) + "…";
    }

    private static void esperar(String retryAfter) {
        long segundos = 2;
        try {
            if (retryAfter != null) {
                segundos = Math.min(10, (long) Math.ceil(Double.parseDouble(retryAfter)));
            }
            Thread.sleep(Duration.ofSeconds(Math.max(1, segundos)));
        } catch (NumberFormatException ignored) {
            // usa a espera padrao
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }
}
