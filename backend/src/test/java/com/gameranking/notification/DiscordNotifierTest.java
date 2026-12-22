package com.gameranking.notification;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;

/** No canal da administracao, so os Fundadores sao marcados (e so nos avisos que pedem). */
class DiscordNotifierTest {

    private static final String FUNDADOR = "111111111111111111";
    private static final String JOGADOR = "222222222222222222";

    @Test
    void avisoQueChamaRecebeOsFundadoresSemPerderQuemJaEstavaMarcado() {
        DiscordMessage pedido = DiscordMessage.builder().titulo("Pedido").chamarFundadores(true).marcar(JOGADOR).build();

        List<DiscordMessage> resultado = DiscordNotifier.marcarFundadores(List.of(pedido), () -> List.of(FUNDADOR));

        assertThat(resultado).singleElement().satisfies(m -> {
            assertThat(m.marcados()).containsExactly(JOGADOR, FUNDADOR);
            assertThat(m.titulo()).isEqualTo("Pedido");
        });
    }

    @Test
    void avisoQueNaoChamaFicaIgualESemBuscarOsFundadores() {
        DiscordMessage retirado = DiscordMessage.builder().titulo("Pedido retirado").build();
        AtomicInteger buscas = new AtomicInteger();

        List<DiscordMessage> resultado = DiscordNotifier.marcarFundadores(List.of(retirado), () -> {
            buscas.incrementAndGet();
            return List.of(FUNDADOR);
        });

        assertThat(resultado).containsExactly(retirado);
        assertThat(buscas).hasValue(0);
    }

    @Test
    void semFundadorComDiscordNinguemEMarcado() {
        DiscordMessage sensivel = DiscordMessage.builder().titulo("Cargo alterado").chamarFundadores(true).build();

        List<DiscordMessage> resultado = DiscordNotifier.marcarFundadores(List.of(sensivel), List::of);

        assertThat(resultado).singleElement().satisfies(m -> assertThat(m.marcados()).isEmpty());
        assertThat(DiscordWebhookClient.montarCorpo(resultado.get(0))).doesNotContainKey("content");
    }
}
