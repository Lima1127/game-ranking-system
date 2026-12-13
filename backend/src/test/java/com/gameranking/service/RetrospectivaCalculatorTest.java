package com.gameranking.service;

import com.gameranking.domain.enums.CompletionStatus;
import com.gameranking.domain.enums.UserRole;
import com.gameranking.domain.model.Completion;
import com.gameranking.domain.model.Game;
import com.gameranking.domain.model.ScoreEvent;
import com.gameranking.domain.model.User;
import com.gameranking.web.dto.awards.AwardsResponse;
import com.gameranking.web.dto.awards.RetrospectivaDados.JogoZerado;
import com.gameranking.web.dto.awards.RetrospectivaDados.MeuAno;
import com.gameranking.web.dto.ranking.RankingRowResponse;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

class RetrospectivaCalculatorTest {

    private final User ana = User.builder().id(UUID.randomUUID()).displayName("Ana").role(UserRole.USER).build();
    private final User bia = User.builder().id(UUID.randomUUID()).displayName("Bia").role(UserRole.USER).build();
    private final Map<UUID, User> usuarios = Map.of(ana.getId(), ana, bia.getId(), bia);

    @Test
    void meuAnoResumeCadaJogadorNaOrdemDoRanking() {
        Completion hades = zerou(ana, "Hades", "40", LocalDate.of(2026, 5, 1));
        Completion celeste = zerou(ana, "Celeste", "10", LocalDate.of(2026, 2, 1));
        Completion zelda = zerou(bia, "Zelda", "60", LocalDate.of(2026, 3, 1));
        Completion soHype = zerou(bia, "Lançamento", "0", LocalDate.of(2026, 4, 1));
        soHype.setHypeParticipation(true);
        ScoreEvent platina = ScoreEvent.builder().id(UUID.randomUUID()).user(ana).completion(hades).ruleCode("PLATINUM").points(3).build();
        List<RankingRowResponse> ranking = List.of(row(bia, 12), row(ana, 20));
        AwardsResponse.Categoria maratonista = new AwardsResponse.Categoria("MARATONISTA", "PRINCIPAL", "🎮", "Maratonista", "",
                List.of(new AwardsResponse.Indicado(List.of(new AwardsResponse.Pessoa(ana.getId(), "Ana", false, null)), "2 jogos", null, true)));

        List<MeuAno> cartoes = RetrospectivaCalculator.meuAno(List.of(hades, celeste, zelda, soHype), List.of(platina), ranking, usuarios, List.of(maratonista));

        assertThat(cartoes).extracting(c -> c.jogador().nome()).containsExactly("Ana", "Bia");
        MeuAno anaAno = cartoes.get(0);
        assertThat(anaAno.posicao()).isEqualTo(1);
        assertThat(anaAno.pontos()).isEqualTo(20);
        assertThat(anaAno.jogos()).isEqualTo(2);
        assertThat(anaAno.horas()).isEqualTo(50);
        assertThat(anaAno.platinas()).isEqualTo(1);
        assertThat(anaAno.jogoMaisLongo()).isEqualTo("Hades");
        assertThat(anaAno.horasNoJogoMaisLongo()).isEqualTo("40h");
        assertThat(anaAno.primeiroJogo()).isEqualTo("Celeste");
        assertThat(anaAno.premios()).containsExactly("🎮 Maratonista");

        MeuAno biaAno = cartoes.get(1);
        assertThat(biaAno.posicao()).isEqualTo(2);
        assertThat(biaAno.jogos()).isEqualTo(1);   // so participacao no Hype nao conta como zerado
        assertThat(biaAno.premios()).isEmpty();
    }

    @Test
    void galeriaEmOrdemDeDataSemParticipacaoNoHype() {
        Completion hades = zerou(ana, "Hades", "40", LocalDate.of(2026, 5, 1));
        Completion celeste = zerou(bia, "Celeste", "10.5", LocalDate.of(2026, 2, 1));
        Completion soHype = zerou(bia, "Lançamento", "0", LocalDate.of(2026, 1, 1));
        soHype.setHypeParticipation(true);

        List<JogoZerado> galeria = RetrospectivaCalculator.galeria(List.of(hades, celeste, soHype), usuarios);

        assertThat(galeria).extracting(JogoZerado::jogo).containsExactly("Celeste", "Hades");
        assertThat(galeria.get(0).horas()).isEqualTo("10,5h");
        assertThat(galeria.get(0).jogador().nome()).isEqualTo("Bia");
    }

    private Completion zerou(User user, String jogo, String horas, LocalDate data) {
        return Completion.builder().id(UUID.randomUUID()).user(user)
                .game(Game.builder().id(UUID.randomUUID()).name(jogo).build())
                .hoursPlayed(new BigDecimal(horas)).completedAt(data).status(CompletionStatus.APPROVED).build();
    }

    private RankingRowResponse row(User user, long pontos) {
        return new RankingRowResponse(user.getId(), user.getDisplayName(), pontos, 0L, false, null, null);
    }
}
