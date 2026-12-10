package com.gameranking.notification;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class DiscordOAuthClientTest {

    private final ObjectMapper json = new ObjectMapper();

    @Test
    void enderecoDoAutorizarPedeSoAIdentidade() {
        DiscordOAuthClient client = new DiscordOAuthClient("42", "segredo");

        String url = client.authorizeUrl("https://reviradao.onrender.com/api/v1/discord/callback", "abc");

        assertThat(url).startsWith("https://discord.com/oauth2/authorize?")
                .contains("client_id=42", "scope=identify", "state=abc",
                        "redirect_uri=https%3A%2F%2Freviradao.onrender.com%2Fapi%2Fv1%2Fdiscord%2Fcallback")
                .doesNotContain("segredo");
        assertThat(client.configurado()).isTrue();
        assertThat(new DiscordOAuthClient("", "").configurado()).isFalse();
    }

    @Test
    void leOIdEONomeDeUsuario() throws Exception {
        var usuario = DiscordOAuthClient.paraUsuario(json.readTree("{\"id\":\"123456789012345678\",\"username\":\"ana.gamer\",\"global_name\":\"Ana\"}"));

        assertThat(usuario).hasValueSatisfying(u -> {
            assertThat(u.id()).isEqualTo("123456789012345678");
            assertThat(u.username()).isEqualTo("ana.gamer");
        });
    }

    @Test
    void recusaRespostaSemIdValido() throws Exception {
        assertThat(DiscordOAuthClient.paraUsuario(json.readTree("{\"id\":\"abc\",\"username\":\"x\"}"))).isEmpty();
        assertThat(DiscordOAuthClient.paraUsuario(json.readTree("{}"))).isEmpty();
        assertThat(DiscordOAuthClient.paraUsuario(null)).isEmpty();
    }
}
