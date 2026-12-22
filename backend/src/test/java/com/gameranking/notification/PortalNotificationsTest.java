package com.gameranking.notification;

import com.gameranking.repository.CompletionRepository;
import com.gameranking.repository.ObligationRepository;
import com.gameranking.repository.ScoreEventRepository;
import com.gameranking.web.dto.ranking.RankingRowResponse;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

class PortalNotificationsTest {

    private final DiscordNotifier notifier = mock(DiscordNotifier.class);
    private final PodiumWatcher podiumWatcher = mock(PodiumWatcher.class);
    private final PortalNotifications notifications = new PortalNotifications(
            notifier, podiumWatcher, mock(CompletionRepository.class), mock(ScoreEventRepository.class),
            mock(ObligationRepository.class), "https://reviradao.onrender.com/");

    @Test
    void jogoZeradoMostraPontosRegrasHorasEObrigacao() {
        DiscordMessage mensagem = notifications.textoDeRegistroAprovado(new DiscordMessage.Pessoa("Ana", "123456789012345678"), "Hollow Knight", 367520,
                List.of("GAME_COMPLETED", "FIRST_IN_EDITION", "TIME_VALUABLE_BLOCK", "OBLIGATION_COMPLETED"), 8,
                new BigDecimal("32.50"), "Bia");

        assertThat(mensagem.titulo()).isEqualTo("🏁 Ana zerou Hollow Knight!");
        assertThat(mensagem.descricao())
                .contains("**+8 pts**", "🎮 Jogo fechado · 🚀 Primeiro no Reviradão · ⏱️ Tempo valioso", "32,5h jogadas",
                        "obrigação dada por **Bia**");
        assertThat(mensagem.miniatura()).isEqualTo("https://cdn.akamai.steamstatic.com/steam/apps/367520/header.jpg");
        assertThat(mensagem.link()).isEqualTo("https://reviradao.onrender.com/ranking");
        assertThat(mensagem.marcados()).containsExactly("123456789012345678");
    }

    @Test
    void platinaTemTituloProprio() {
        DiscordMessage mensagem = notifications.textoDeRegistroAprovado(DiscordMessage.Pessoa.semDiscord("Ana"), "Celeste", null,
                List.of("GAME_COMPLETED", "PLATINUM"), 4, new BigDecimal("30.00"), null);

        assertThat(mensagem.titulo()).isEqualTo("🏆 Ana platinou Celeste!");
        assertThat(mensagem.descricao()).contains("30h jogadas").doesNotContain("obrigação");
        assertThat(mensagem.miniatura()).isNull();
        assertThat(mensagem.marcados()).isEmpty();
    }

    @Test
    void soParticipacaoNoHypeNaoDizQueZerou() {
        DiscordMessage mensagem = notifications.textoDeRegistroAprovado(DiscordMessage.Pessoa.semDiscord("Caio"), "Elden Ring", null,
                List.of("HYPE_PARTICIPATION"), 1, BigDecimal.ZERO, null);

        assertThat(mensagem.titulo()).isEqualTo("🔥 Caio participou do Hype de Elden Ring!");
        assertThat(mensagem.descricao()).doesNotContain("jogadas");
    }

    @Test
    void acoesSensiveisEPedidosVaoParaAdministracao() {
        assertThat(notifications.mensagemParaAdministracao("USER_ROLE_CHANGED", "Ana", "Bia", null, "Cargo alterado de USER para ADMIN."))
                .hasValueSatisfying(m -> {
                    assertThat(m.titulo()).isEqualTo("🛡️ Cargo alterado");
                    assertThat(m.descricao()).contains("**Ana** alterou o cargo de **Bia**", "USER para ADMIN");
                    assertThat(m.chamarFundadores()).isTrue();
                });
        assertThat(notifications.mensagemParaAdministracao("PASSWORD_RESET_REQUESTED", "Caio", "Caio", null, null))
                .hasValueSatisfying(m -> assertThat(m.chamarFundadores()).isTrue());
        // Coisas do dia a dia nao viram aviso.
        assertThat(notifications.mensagemParaAdministracao("USER_PASSWORD_CHANGED", "Ana", "Ana", null, null)).isEmpty();
        assertThat(notifications.mensagemParaAdministracao("REQUEST_APPROVED", "Ana", "Bia", "Jogo", null)).isEmpty();
    }

    @Test
    void acaoQueMexeEmPontosConfereOPodio() {
        notifications.acaoRegistradaNoLog("REQUEST_APPROVED", "Ana", "Bia", "Jogo", "");
        verify(podiumWatcher).verificarDepois();
        verify(notifier, never()).enviar(eq(DiscordNotifier.Canal.ADMIN), any());
    }

    @Test
    void pedidoNovoChamaOsFundadoresComLinkParaSolicitacoes() {
        notifications.pedidoDeRegistroCriado("Ana", "Hades", List.of("Bia"), List.of(), false);

        ArgumentCaptor<DiscordMessage> captor = ArgumentCaptor.forClass(DiscordMessage.class);
        verify(notifier).enviar(eq(DiscordNotifier.Canal.ADMIN), captor.capture());
        assertThat(captor.getValue().chamarFundadores()).isTrue();
        assertThat(captor.getValue().link()).isEqualTo("https://reviradao.onrender.com/requests");
        assertThat(captor.getValue().descricao()).contains("**Ana** enviou **Hades**", "Coop com Bia");
    }

    @Test
    void obrigacaoAceitaVaiParaOCanalPublico() {
        notifications.obrigacaoAceita(DiscordMessage.Pessoa.semDiscord("Bia"), "Hades", new DiscordMessage.Pessoa("Ana", "111111111111111111"));

        ArgumentCaptor<DiscordMessage> captor = ArgumentCaptor.forClass(DiscordMessage.class);
        verify(notifier).enviar(eq(DiscordNotifier.Canal.PUBLICO), captor.capture());
        assertThat(captor.getValue().titulo()).isEqualTo("✅ Obrigação aceita");
        assertThat(captor.getValue().descricao()).contains("**Bia** topou zerar **Hades** (obrigação de Ana)");
        // Aceite e uma resposta para quem deu a obrigacao: ela e marcada.
        assertThat(captor.getValue().marcados()).containsExactly("111111111111111111");
    }

    @Test
    void obrigacaoCriadaMarcaQuemRecebeu() {
        notifications.obrigacaoCriada(new DiscordMessage.Pessoa("Ana", "111111111111111111"), new DiscordMessage.Pessoa("Bia", "222222222222222222"), "Hades");

        ArgumentCaptor<DiscordMessage> captor = ArgumentCaptor.forClass(DiscordMessage.class);
        verify(notifier).enviar(eq(DiscordNotifier.Canal.PUBLICO), captor.capture());
        assertThat(captor.getValue().descricao()).contains("**Ana** obrigou **Bia** a zerar **Hades**");
        assertThat(captor.getValue().marcados()).containsExactly("222222222222222222");
    }

    @Test
    void trocaNaListaRotativaMostraQuemSaiuEQuemEntrou() {
        notifications.jogoDaListaRotativaTrocado(3, "Celeste", "Hades");

        ArgumentCaptor<DiscordMessage> captor = ArgumentCaptor.forClass(DiscordMessage.class);
        verify(notifier).enviar(eq(DiscordNotifier.Canal.PUBLICO), captor.capture());
        assertThat(captor.getValue().titulo()).isEqualTo("🔄 Troca na lista rotativa #3");
        assertThat(captor.getValue().descricao()).contains("~~Celeste~~ saiu e **Hades** entrou");
    }

    @Test
    void obrigacaoCanceladaPorQuemDeuMarcaQuemRecebeu() {
        notifications.obrigacaoCanceladaPorQuemDeu(new DiscordMessage.Pessoa("Ana", "111111111111111111"),
                new DiscordMessage.Pessoa("Bia", "222222222222222222"), "Hades");

        ArgumentCaptor<DiscordMessage> captor = ArgumentCaptor.forClass(DiscordMessage.class);
        verify(notifier).enviar(eq(DiscordNotifier.Canal.PUBLICO), captor.capture());
        assertThat(captor.getValue().titulo()).isEqualTo("🚫 Obrigação cancelada");
        assertThat(captor.getValue().descricao()).contains("**Ana** cancelou a obrigação de **Bia** zerar **Hades**");
        assertThat(captor.getValue().marcados()).containsExactly("222222222222222222");
    }

    @Test
    void pedidoRetiradoPeloJogadorAvisaSoAAdministracao() {
        notifications.pedidoCancelado(new DiscordMessage.Pessoa("Ana", "111111111111111111"), "Hades", "Ana", false, false);

        ArgumentCaptor<DiscordMessage> captor = ArgumentCaptor.forClass(DiscordMessage.class);
        verify(notifier).enviar(eq(DiscordNotifier.Canal.ADMIN), captor.capture());
        verify(notifier, never()).enviar(eq(DiscordNotifier.Canal.PUBLICO), any());
        assertThat(captor.getValue().titulo()).isEqualTo("↩️ Pedido retirado");
        assertThat(captor.getValue().descricao()).contains("**Ana** cancelou o pedido de **Hades**");
        assertThat(captor.getValue().marcados()).isEmpty();
    }

    @Test
    void pedidoCanceladoPelaEquipeAvisaOJogadorNoCanalPublico() {
        notifications.pedidoCancelado(new DiscordMessage.Pessoa("Ana", "111111111111111111"), "Hades", "Equipe", true, true);

        ArgumentCaptor<DiscordMessage> captor = ArgumentCaptor.forClass(DiscordMessage.class);
        verify(notifier).enviar(eq(DiscordNotifier.Canal.PUBLICO), captor.capture());
        verify(notifier, never()).enviar(eq(DiscordNotifier.Canal.ADMIN), any());
        assertThat(captor.getValue().titulo()).isEqualTo("❌ Pedido de atualização cancelado");
        assertThat(captor.getValue().descricao()).contains("pedido de atualização de **Ana** para **Hades** foi cancelado por **Equipe**");
        assertThat(captor.getValue().marcados()).containsExactly("111111111111111111");
    }

    @Test
    void viradaDeEdicaoAnunciaCampeaoEPodio() {
        List<RankingRowResponse> ranking = List.of(
                new RankingRowResponse(UUID.randomUUID(), "Ana", 50L, 0L, false, null, null),
                new RankingRowResponse(UUID.randomUUID(), "Bia", 40L, 0L, false, null, null));

        DiscordMessage mensagem = notifications.textoDeEdicaoVirada("Reviradao 2026", ranking, "Reviradao 2027",
                LocalDate.of(2027, 1, 1), LocalDate.of(2027, 12, 31));

        assertThat(mensagem.titulo()).isEqualTo("🗓️ Reviradao 2026 encerrado!");
        assertThat(mensagem.descricao()).contains("Campeão: **Ana**", "🥈 Bia — 40 pts", "**Reviradao 2027** começou! (01/01/2027 a 31/12/2027)");
    }
}
