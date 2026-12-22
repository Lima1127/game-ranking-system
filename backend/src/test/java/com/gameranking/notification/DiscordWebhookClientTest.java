package com.gameranking.notification;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class DiscordWebhookClientTest {

    @Test
    void semPessoasNaoMarcaNinguem() {
        DiscordMessage mensagem = DiscordMessage.builder().titulo("Oi @everyone").descricao("texto").chamarFundadores(true).build();

        Map<String, Object> corpo = DiscordWebhookClient.montarCorpo(mensagem);

        assertThat(corpo).doesNotContainKey("content");
        assertThat(corpo.get("allowed_mentions")).isEqualTo(Map.of("parse", List.of()));
    }

    @Test
    void marcaSoAsPessoasPedidasEIgnoraIdInvalido() {
        DiscordMessage mensagem = DiscordMessage.builder().titulo("Zerou")
                .marcar("123456789012345678").marcar("123456789012345678").marcar("@everyone").build();

        Map<String, Object> corpo = DiscordWebhookClient.montarCorpo(mensagem);

        assertThat(corpo.get("content")).isEqualTo("<@123456789012345678>");
        assertThat(corpo.get("allowed_mentions")).isEqualTo(Map.of("parse", List.of(), "users", List.of("123456789012345678")));
    }

    @Test
    @SuppressWarnings("unchecked")
    void textosLongosSaoCortadosNoLimiteDoDiscord() {
        DiscordMessage mensagem = DiscordMessage.builder()
                .titulo("x".repeat(500))
                .descricao("y".repeat(5000))
                .campo(new DiscordMessage.Campo("nome", "z".repeat(2000), false))
                .build();

        Map<String, Object> embed = ((List<Map<String, Object>>) DiscordWebhookClient.montarCorpo(mensagem).get("embeds")).get(0);

        assertThat((String) embed.get("title")).hasSize(DiscordWebhookClient.MAX_TITULO).endsWith("…");
        assertThat((String) embed.get("description")).hasSize(DiscordWebhookClient.MAX_DESCRICAO);
        List<Map<String, Object>> campos = (List<Map<String, Object>>) embed.get("fields");
        assertThat((String) campos.get(0).get("value")).hasSize(DiscordWebhookClient.MAX_CAMPO_VALOR);
    }
}
