package com.gameranking.service;

import com.gameranking.domain.enums.CompletionStatus;
import com.gameranking.domain.enums.ObligationStatus;
import com.gameranking.domain.enums.UserRole;
import com.gameranking.domain.model.CommunityAwardCategory;
import com.gameranking.domain.model.CommunityAwardVote;
import com.gameranking.domain.model.Completion;
import com.gameranking.domain.model.Game;
import com.gameranking.domain.model.Obligation;
import com.gameranking.domain.model.ScoreEvent;
import com.gameranking.domain.model.User;
import com.gameranking.web.dto.awards.AwardsResponse.Categoria;
import com.gameranking.web.dto.awards.AwardsResponse.Indicado;
import com.gameranking.web.dto.ranking.RankingRowResponse;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Collectors;

import static org.assertj.core.api.Assertions.assertThat;

class AwardsCalculatorTest {

    private final User ana = user("Ana");
    private final User bia = user("Bia");
    private final User caio = user("Caio");
    private final User duda = user("Duda");
    private final Map<UUID, User> usuarios = List.of(ana, bia, caio, duda).stream().collect(Collectors.toMap(User::getId, Function.identity()));

    private final Game hades = game("Hades", 2020);
    private final Game zelda = game("Zelda", 1998);
    private final Game celeste = game("Celeste", 2018);
    private final Game ittakes = game("It Takes Two", 2021);

    private final List<Completion> aprovados = new ArrayList<>();
    private final List<ScoreEvent> eventos = new ArrayList<>();
    private final List<Obligation> obrigacoes = new ArrayList<>();

    @Test
    void contaSoJogosZeradosEIgnoraParticipacaoNoHype() {
        zerou(ana, hades, "10", LocalDate.of(2026, 3, 1));
        zerou(ana, celeste, "8", LocalDate.of(2026, 3, 2));
        zerou(bia, hades, "12", LocalDate.of(2026, 4, 1));
        Completion soHype = zerou(bia, celeste, "0", LocalDate.of(2026, 4, 2));
        soHype.setHypeParticipation(true);

        Categoria maratonista = categoria(calcular(List.of()), "MARATONISTA");

        assertThat(maratonista.indicados()).extracting(this::nomes).containsExactly("Ana", "Bia");
        assertThat(maratonista.indicados().get(0).valor()).isEqualTo("2 jogos");
        assertThat(maratonista.indicados().get(0).vencedor()).isTrue();
        assertThat(maratonista.indicados().get(1).vencedor()).isFalse();
    }

    @Test
    void empateNoPrimeiroLugarDaDoisVencedores() {
        zerou(ana, hades, "10", LocalDate.of(2026, 3, 1));
        zerou(bia, celeste, "10", LocalDate.of(2026, 3, 2));

        Categoria horas = categoria(calcular(List.of()), "SEM_VIDA_SOCIAL");

        // Empatados ficam juntos na mesma posicao, como no "Caio & Davizao — 2 platinas".
        assertThat(horas.indicados()).hasSize(1);
        assertThat(nomes(horas.indicados().get(0))).isEqualTo("Ana & Bia");
        assertThat(horas.indicados().get(0).valor()).isEqualTo("10 horas");
        assertThat(horas.indicados().get(0).vencedor()).isTrue();
    }

    @Test
    void categoriasPorRegistroMostramOJogo() {
        zerou(ana, hades, "120", LocalDate.of(2026, 3, 1));
        zerou(bia, celeste, "2.5", LocalDate.of(2026, 3, 2));
        zerou(caio, zelda, "30", LocalDate.of(2026, 3, 3));

        var resultado = calcular(List.of());

        Indicado infinito = categoria(resultado, "FOCADO").indicados().get(0);
        assertThat(nomes(infinito)).isEqualTo("Ana");
        assertThat(infinito.valor()).isEqualTo("120h");
        assertThat(infinito.detalhe()).isEqualTo("Hades");

        Indicado speed = categoria(resultado, "SPEEDRUNNER").indicados().get(0);
        assertThat(speed.valor()).isEqualTo("2,5h");
        assertThat(speed.detalhe()).isEqualTo("Celeste");

        Indicado arqueologo = categoria(resultado, "ARQUEOLOGO").indicados().get(0);
        assertThat(nomes(arqueologo)).isEqualTo("Caio");
        assertThat(arqueologo.valor()).isEqualTo("lançado em 1998");
    }

    @Test
    void duplaDinamicaContaJogosEmCoopJuntos() {
        UUID grupo1 = UUID.randomUUID();
        UUID grupo2 = UUID.randomUUID();
        coop(grupo1, ana, ittakes);
        coop(grupo1, bia, ittakes);
        coop(grupo2, ana, hades);
        coop(grupo2, bia, hades);

        Indicado dupla = categoria(calcular(List.of()), "DUPLA_DINAMICA").indicados().get(0);

        assertThat(dupla.pessoas()).extracting(p -> p.nome()).containsExactlyInAnyOrder("Ana", "Bia");
        assertThat(dupla.valor()).isEqualTo("2 jogos juntos");
        assertThat(dupla.vencedor()).isTrue();
    }

    @Test
    void obrigacoesCarrascoArregaoEPalavraDeHonra() {
        obrigacao(ana, bia, ObligationStatus.REFUSED, 3, true);
        obrigacao(ana, caio, ObligationStatus.COMPLETED, 0, true);
        obrigacao(ana, bia, ObligationStatus.CANCELLED, 3, true);   // Bia desistiu depois de aceitar
        obrigacao(caio, bia, ObligationStatus.CANCELLED, 0, false); // Caio cancelou antes: nao conta como dada

        var resultado = calcular(List.of());

        Indicado carrasco = categoria(resultado, "CARRASCO").indicados().get(0);
        assertThat(nomes(carrasco)).isEqualTo("Ana");
        assertThat(carrasco.valor()).isEqualTo("3 obrigações dadas");
        assertThat(categoria(resultado, "CARRASCO").indicados()).hasSize(1);

        Indicado arregao = categoria(resultado, "ARREGAO").indicados().get(0);
        assertThat(nomes(arregao)).isEqualTo("Bia");
        assertThat(arregao.valor()).isEqualTo("2 jogos recusados");

        assertThat(nomes(categoria(resultado, "PALAVRA_DE_HONRA").indicados().get(0))).isEqualTo("Caio");
    }

    @Test
    void podioUsaORankingFinal() {
        var resultado = calcular(List.of(row(ana, 50), row(bia, 41), row(caio, 40), row(duda, 10)));

        assertThat(resultado.podio()).extracting(this::nomes).containsExactly("Ana", "Bia", "Caio");
        assertThat(resultado.podio().get(0).vencedor()).isTrue();
        assertThat(resultado.podio().get(2).detalhe()).isEqualTo("3º lugar");
    }

    @Test
    void ultrapassadorRefazOAnoPelaDataDosJogos() {
        // 01/03 Ana faz 5. 02/03 Bia faz 3. 03/03 Bia faz +4 (7) e passa a Ana. 04/03 Caio faz 8 e passa as duas.
        evento(zerou(ana, hades, "5", LocalDate.of(2026, 3, 1)), 5);
        evento(zerou(bia, celeste, "3", LocalDate.of(2026, 3, 2)), 3);
        evento(zerou(bia, zelda, "4", LocalDate.of(2026, 3, 3)), 4);
        evento(zerou(caio, ittakes, "8", LocalDate.of(2026, 3, 4)), 8);

        Categoria ultrapassador = categoria(calcular(List.of()), "ULTRAPASSADOR");

        assertThat(ultrapassador.indicados()).extracting(this::nomes).containsExactly("Caio", "Bia");
        assertThat(ultrapassador.indicados().get(0).valor()).isEqualTo("2 ultrapassagens");
        assertThat(ultrapassador.indicados().get(1).valor()).isEqualTo("1 ultrapassagem");
    }

    @Test
    void numerosDaAbertura() {
        zerou(ana, hades, "10.5", LocalDate.of(2026, 7, 1));
        zerou(bia, hades, "12", LocalDate.of(2026, 7, 9));
        zerou(caio, celeste, "8", LocalDate.of(2026, 2, 1));

        var numeros = calcular(List.of(row(ana, 5), row(bia, 4), row(caio, 3))).numeros();

        assertThat(numeros.jogadores()).isEqualTo(3);
        assertThat(numeros.jogosZerados()).isEqualTo(3);
        assertThat(numeros.horas()).isEqualTo(30);
        assertThat(numeros.jogoMaisZerado()).isEqualTo("Hades");
        assertThat(numeros.pessoasNoJogoMaisZerado()).isEqualTo(2);
        assertThat(numeros.mesMaisProdutivo()).isEqualTo("julho de 2026");
        assertThat(numeros.jogosNoMesMaisProdutivo()).isEqualTo(2);
    }

    @Test
    void ordemDasCategoriasNaNoite() {
        var categorias = calcular(List.of()).categorias();

        assertThat(categorias.stream().filter(c -> c.bloco().equals("RESENHA")).map(Categoria::titulo))
                .containsExactly("Carrasco", "Arregão do Ano", "Arqueólogo", "Speedrunner", "Ultrapassador Serial", "Café com Leite de Ouro");
        assertThat(categorias.stream().filter(c -> c.bloco().equals("PRINCIPAL")).map(Categoria::titulo))
                .containsExactly("Hype Master", "Palavra de Honra", "Dupla Dinâmica", "Dono da Roleta", "Old School", "Antenado",
                        "Focado", "Caçador de Troféus", "Sem Vida Social", "Maratonista");
    }

    @Test
    void edicaoVaziaNaoQuebraECategoriasFicamSemIndicados() {
        var resultado = calcular(List.of());

        assertThat(resultado.categorias()).allMatch(c -> c.indicados().isEmpty());
        assertThat(resultado.podio()).isEmpty();
        assertThat(resultado.numeros().jogoMaisZerado()).isNull();
    }

    @Test
    void noMaximoTresPosicoes() {
        zerou(ana, hades, "1", LocalDate.of(2026, 3, 1));
        zerou(ana, celeste, "1", LocalDate.of(2026, 3, 1));
        zerou(ana, zelda, "1", LocalDate.of(2026, 3, 1));
        zerou(bia, hades, "1", LocalDate.of(2026, 3, 1));
        zerou(bia, celeste, "1", LocalDate.of(2026, 3, 1));
        zerou(caio, hades, "1", LocalDate.of(2026, 3, 1));
        zerou(duda, hades, "1", LocalDate.of(2026, 3, 1));

        Categoria maratonista = categoria(calcular(List.of()), "MARATONISTA");

        assertThat(maratonista.indicados()).extracting(Indicado::valor).containsExactly("3 jogos", "2 jogos", "1 jogo");
        assertThat(nomes(maratonista.indicados().get(2))).isEqualTo("Caio & Duda");
    }

    @Test
    void antenadoEOldSchoolUsamOAnoDeLancamento() {
        Game lancamento = game("Lançamento", 2026);
        zerou(ana, lancamento, "10", LocalDate.of(2026, 3, 1));
        Completion marcadoEmDia = zerou(bia, game("Sem ano no catálogo", 0), "10", LocalDate.of(2026, 3, 1));
        marcadoEmDia.getGame().setReleaseYear(null);
        marcadoEmDia.setCompletedInReleaseYear(true);
        zerou(caio, game("Clássico", 2005), "10", LocalDate.of(2026, 3, 1));
        zerou(caio, game("Clássico 2", 2010), "10", LocalDate.of(2026, 3, 1));
        zerou(caio, game("Recente", 2011), "10", LocalDate.of(2026, 3, 1));

        var resultado = calcular(List.of());

        Categoria antenado = categoria(resultado, "ANTENADO");
        assertThat(antenado.criterio()).isEqualTo("Jogos lançados em 2026");
        assertThat(nomes(antenado.indicados().get(0))).isEqualTo("Ana & Bia");

        Indicado oldSchool = categoria(resultado, "OLD_SCHOOL").indicados().get(0);
        assertThat(nomes(oldSchool)).isEqualTo("Caio");
        assertThat(oldSchool.valor()).isEqualTo("2 jogos");
    }

    @Test
    void categoriaDaComunidadeContaVotosEMostraAFotoSeForUmJogador() {
        CommunityAwardCategory categoria = CommunityAwardCategory.builder().id(UUID.randomUUID()).emoji("🌟").titulo("Revelação")
                .opcoes("Ana\nBia\nHades").build();
        List<CommunityAwardVote> votos = List.of(
                voto(categoria, "Ana"), voto(categoria, "Ana"), voto(categoria, "Ana"),
                voto(categoria, "Bia"), voto(categoria, "Hades"), voto(categoria, "Bia"));

        Categoria resultado = AwardsCalculator.comunidade(categoria, votos, usuarios);

        assertThat(resultado.bloco()).isEqualTo("COMUNIDADE");
        assertThat(resultado.indicados()).extracting(this::nomes).containsExactly("Ana", "Bia", "Hades");
        assertThat(resultado.indicados()).extracting(Indicado::valor).containsExactly("3 votos", "2 votos", "1 voto");
        assertThat(resultado.indicados().get(0).pessoas().get(0).id()).isEqualTo(ana.getId());
        assertThat(resultado.indicados().get(2).pessoas().get(0).id()).isNull();
    }

    private CommunityAwardVote voto(CommunityAwardCategory categoria, String opcao) {
        return CommunityAwardVote.builder().id(UUID.randomUUID()).category(categoria).user(duda).opcao(opcao).build();
    }

    @Test
    void maximoDeTresIndicadosMasEmpateNoTerceiroEntra() {
        for (User u : List.of(ana, bia, caio, duda)) {
            zerou(u, hades, "10", LocalDate.of(2026, 3, 1));
        }
        zerou(ana, celeste, "10", LocalDate.of(2026, 3, 2));

        Categoria maratonista = categoria(calcular(List.of()), "MARATONISTA");

        // 1o: Ana (2). 2o: Bia, Caio e Duda juntos (1).
        assertThat(maratonista.indicados()).extracting(this::nomes).containsExactly("Ana", "Bia & Caio & Duda");
        assertThat(maratonista.indicados()).filteredOn(Indicado::vencedor).extracting(this::nomes).containsExactly("Ana");
    }

    // ------------------------------------------------------------------ ajudantes

    private AwardsCalculator.Resultado calcular(List<RankingRowResponse> ranking) {
        return AwardsCalculator.calcular(new AwardsCalculator.Dados(2026, aprovados, eventos, obrigacoes, ranking, usuarios));
    }

    private Categoria categoria(AwardsCalculator.Resultado resultado, String codigo) {
        return resultado.categorias().stream().filter(c -> c.codigo().equals(codigo)).findFirst().orElseThrow();
    }

    private String nomes(Indicado indicado) {
        return indicado.pessoas().stream().map(p -> p.nome()).collect(Collectors.joining(" & "));
    }

    private Completion zerou(User user, Game game, String horas, LocalDate data) {
        Completion c = Completion.builder()
                .id(UUID.randomUUID()).user(user).game(game).hoursPlayed(new BigDecimal(horas)).completedAt(data)
                .status(CompletionStatus.APPROVED).build();
        aprovados.add(c);
        return c;
    }

    private void coop(UUID grupo, User user, Game game) {
        Completion c = zerou(user, game, "10", LocalDate.of(2026, 5, 1));
        c.setCoop(true);
        c.setCoopGroupId(grupo);
    }

    private void evento(Completion completion, int pontos) {
        eventos.add(ScoreEvent.builder().id(UUID.randomUUID()).user(completion.getUser()).completion(completion)
                .ruleCode("GAME_COMPLETED").points(pontos).createdAt(OffsetDateTime.now()).build());
    }

    private void obrigacao(User deu, User recebeu, ObligationStatus status, int penalidade, boolean slotConsumido) {
        obrigacoes.add(Obligation.builder().id(UUID.randomUUID()).assignedBy(deu).assignedTo(recebeu).game(hades)
                .status(status).penaltyPoints(penalidade).slotConsumed(slotConsumido).createdAt(OffsetDateTime.now()).build());
    }

    private RankingRowResponse row(User user, long pontos) {
        return new RankingRowResponse(user.getId(), user.getDisplayName(), pontos, 0L, false, null, null);
    }

    private static User user(String nome) {
        return User.builder().id(UUID.randomUUID()).displayName(nome).role(UserRole.USER).build();
    }

    private static Game game(String nome, int ano) {
        return Game.builder().id(UUID.randomUUID()).name(nome).releaseYear(ano).build();
    }
}
