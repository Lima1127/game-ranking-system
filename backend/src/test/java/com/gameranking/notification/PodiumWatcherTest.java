package com.gameranking.notification;

import com.gameranking.web.dto.ranking.RankingRowResponse;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class PodiumWatcherTest {

    private final UUID edicao = UUID.randomUUID();
    private final UUID ana = UUID.randomUUID();
    private final UUID bia = UUID.randomUUID();
    private final UUID caio = UUID.randomUUID();
    private final UUID duda = UUID.randomUUID();

    @Test
    void novaLiderancaGeraAviso() {
        var antes = foto(row(ana, "Ana", 30), row(bia, "Bia", 25), row(caio, "Caio", 20));
        var depois = foto(row(bia, "Bia", 32), row(ana, "Ana", 30), row(caio, "Caio", 20));

        Optional<DiscordMessage> mensagem = PodiumWatcher.mudanca(antes, depois, null);

        assertThat(mensagem).isPresent();
        assertThat(mensagem.get().titulo()).isEqualTo("👑 Bia assumiu a liderança!");
        assertThat(mensagem.get().descricao()).contains("🥇 Bia — 32 pts", "🥈 Ana — 30 pts", "🥉 Caio — 20 pts");
    }

    @Test
    void alguemEntrandoNoTop3GeraAvisoEQuemSaiuApareceJunto() {
        var antes = foto(row(ana, "Ana", 30), row(bia, "Bia", 25), row(caio, "Caio", 20), row(duda, "Duda", 10));
        var depois = foto(row(ana, "Ana", 30), row(bia, "Bia", 25), row(duda, "Duda", 22), row(caio, "Caio", 20));

        DiscordMessage mensagem = PodiumWatcher.mudanca(antes, depois, null).orElseThrow();

        assertThat(mensagem.titulo()).isEqualTo("📈 Mudança no pódio!");
        assertThat(mensagem.descricao()).contains("**Duda** entrou no top 3 (22 pts)", "Caio saiu do top 3");
    }

    @Test
    void trocaDeOrdemDentroDoTop3SemMudarOLiderNaoGeraAviso() {
        var antes = foto(row(ana, "Ana", 30), row(bia, "Bia", 25), row(caio, "Caio", 20));
        var depois = foto(row(ana, "Ana", 30), row(caio, "Caio", 27), row(bia, "Bia", 25));

        assertThat(PodiumWatcher.mudanca(antes, depois, null)).isEmpty();
    }

    @Test
    void pontosSubindoSemMudarPosicoesNaoGeraAviso() {
        var antes = foto(row(ana, "Ana", 30), row(bia, "Bia", 25));
        var depois = foto(row(ana, "Ana", 40), row(bia, "Bia", 26));

        assertThat(PodiumWatcher.mudanca(antes, depois, null)).isEmpty();
    }

    @Test
    void empateNaLiderancaAvisaOsDois() {
        var antes = foto(row(ana, "Ana", 30), row(bia, "Bia", 25));
        var depois = foto(row(ana, "Ana", 30), row(bia, "Bia", 30));

        DiscordMessage mensagem = PodiumWatcher.mudanca(antes, depois, null).orElseThrow();

        assertThat(mensagem.titulo()).isEqualTo("👑 Empate na liderança: Ana e Bia!");
        assertThat(mensagem.descricao()).contains("🥇 Ana — 30 pts", "🥇 Bia — 30 pts");
    }

    @Test
    void primeiroPontoDaEdicaoViraLider() {
        var antes = foto();
        var depois = foto(row(ana, "Ana", 3));

        assertThat(PodiumWatcher.mudanca(antes, depois, null).orElseThrow().titulo()).isEqualTo("👑 Ana assumiu a liderança!");
    }

    @Test
    void quemTemZeroOuMenosNaoEntraNoPodio() {
        var foto = foto(row(ana, "Ana", 5), row(bia, "Bia", 0), row(caio, "Caio", -3));

        assertThat(foto.top3()).containsExactly(ana);
    }

    @Test
    void ultrapassagemMarcaQuemFoiPassadoComANovaPosicao() {
        var marcar = java.util.Map.of(bia, "222222222222222222");
        var antes = PodiumWatcher.Foto.de(edicao, List.of(row(ana, "Ana", 30), row(bia, "Bia", 20), row(caio, "Caio", 18), row(duda, "Duda", 10)), marcar);
        var depois = PodiumWatcher.Foto.de(edicao, List.of(row(ana, "Ana", 30), row(duda, "Duda", 21), row(bia, "Bia", 20), row(caio, "Caio", 18)), marcar);

        DiscordMessage mensagem = PodiumWatcher.ultrapassagens(antes, depois, null).orElseThrow();

        assertThat(mensagem.titulo()).isEqualTo("⚔️ Ultrapassagem no ranking!");
        assertThat(mensagem.descricao()).isEqualTo("🏎️ **Duda** (2º, 21 pts) passou **Bia** (agora 3º) e **Caio** (agora 4º).");
        // Caio nao vinculou o Discord: aparece pelo nome, mas so a Bia e marcada.
        assertThat(mensagem.marcados()).containsExactly("222222222222222222");
    }

    @Test
    void empatarNaoEUltrapassar() {
        var antes = foto(row(ana, "Ana", 30), row(bia, "Bia", 20));
        var depois = foto(row(ana, "Ana", 30), row(bia, "Bia", 30));

        assertThat(PodiumWatcher.ultrapassagens(antes, depois, null)).isEmpty();
    }

    @Test
    void quemPerdePontosNaoGeraAvisoDeUltrapassagem() {
        // Bia caiu por penalidade e ficou atras do Caio: o Caio nao "passou" ninguem, entao nada sai.
        var antes = foto(row(bia, "Bia", 20), row(caio, "Caio", 18));
        var depois = foto(row(caio, "Caio", 18), row(bia, "Bia", 17));

        assertThat(PodiumWatcher.ultrapassagens(antes, depois, null)).isEmpty();
    }

    @Test
    void quemEstreiaNoRankingTambemPodeUltrapassar() {
        var antes = foto(row(ana, "Ana", 3));
        var depois = foto(row(bia, "Bia", 5), row(ana, "Ana", 3));

        assertThat(PodiumWatcher.ultrapassagens(antes, depois, null).orElseThrow().descricao())
                .isEqualTo("🏎️ **Bia** (1º, 5 pts) passou **Ana** (agora 2º).");
    }

    private PodiumWatcher.Foto foto(RankingRowResponse... rows) {
        return PodiumWatcher.Foto.de(edicao, List.of(rows));
    }

    private RankingRowResponse row(UUID id, String nome, long pontos) {
        return new RankingRowResponse(id, nome, pontos, 0L, false, null, null);
    }
}
