package com.gameranking.service;

import com.gameranking.domain.enums.ObligationStatus;
import com.gameranking.domain.model.CommunityAwardCategory;
import com.gameranking.domain.model.CommunityAwardVote;
import com.gameranking.domain.model.Completion;
import com.gameranking.domain.model.Obligation;
import com.gameranking.domain.model.ScoreEvent;
import com.gameranking.domain.model.User;
import com.gameranking.web.dto.awards.AwardsResponse.Categoria;
import com.gameranking.web.dto.awards.AwardsResponse.Indicado;
import com.gameranking.web.dto.awards.AwardsResponse.Numeros;
import com.gameranking.web.dto.awards.AwardsResponse.Pessoa;
import com.gameranking.web.dto.ranking.RankingRowResponse;

import java.math.BigDecimal;
import java.text.Normalizer;
import java.time.LocalDate;
import java.time.YearMonth;
import java.time.format.TextStyle;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.function.Function;
import java.util.function.LongFunction;
import java.util.function.Predicate;
import java.util.stream.Collectors;

/**
 * Calcula as categorias do Awards a partir dos dados de UMA edicao (sem acessar o banco: da para
 * testar so com listas). Regras gerais:
 * <ul>
 *   <li>"Jogo zerado" = registro aprovado que nao e so participacao no Hype.</li>
 *   <li>Categorias por pessoa: ate 3 POSICOES (1o, 2o, 3o); quem empata fica junto na mesma posicao
 *       ("Caio & Davizao — 2 platinas").</li>
 *   <li>Categorias por jogo (recorde de horas, speedrun...): ate 3 registros.</li>
 *   <li>Categoria sem nenhum dado na edicao volta sem indicados (a tela pula).</li>
 * </ul>
 */
final class AwardsCalculator {

    static final int POSICOES = 3;
    static final int MAX_INDICADOS = 5;
    /** "Jogo antigo" = lancado neste ano ou antes. */
    static final int ANO_JOGO_ANTIGO = 2010;
    private static final Locale PT_BR = Locale.forLanguageTag("pt-BR");

    /** Dados de uma edicao. */
    record Dados(
            int ano,
            List<Completion> aprovados,
            List<ScoreEvent> eventos,
            List<Obligation> obrigacoes,
            List<RankingRowResponse> ranking,
            Map<UUID, User> usuarios
    ) {
    }

    record Resultado(Numeros numeros, List<Categoria> categorias, List<Indicado> podio) {
    }

    private final Dados dados;
    private final List<Completion> zerados;

    private AwardsCalculator(Dados dados) {
        this.dados = dados;
        this.zerados = dados.aprovados().stream().filter(AwardsCalculator::zerado).toList();
    }

    static Resultado calcular(Dados dados) {
        AwardsCalculator calc = new AwardsCalculator(dados);
        // A ordem desta lista e a ordem dos slides dentro de cada bloco (decidida em 13/12/2026).
        List<Categoria> categorias = List.of(
                // Categorias da Resenha (abrem a noite)
                calc.porPessoa("CARRASCO", "RESENHA", "😈", "Carrasco", "Quem mais deu obrigações",
                        calc.contar(calc.obrigacoesDadas(), Obligation::getAssignedBy), n -> plural(n, "obrigação dada", "obrigações dadas")),
                calc.porPessoa("ARREGAO", "RESENHA", "🏳️", "Arregão do Ano", "Obrigações recusadas ou abandonadas",
                        calc.contar(calc.obrigacoesFugidas(), Obligation::getAssignedTo), n -> plural(n, "jogo recusado", "jogos recusados")),
                calc.porRegistro("ARQUEOLOGO", "RESENHA", "🕰️", "Arqueólogo", "O jogo mais antigo zerado na edição",
                        Comparator.comparing((Completion c) -> c.getGame().getReleaseYear()), c -> "lançado em " + c.getGame().getReleaseYear(),
                        c -> c.getGame().getReleaseYear() != null, c -> c.getGame().getReleaseYear()),
                calc.porRegistro("SPEEDRUNNER", "RESENHA", "⚡", "Speedrunner", "Jogo zerado com menos horas",
                        Comparator.comparing(Completion::getHoursPlayed), c -> horas(c.getHoursPlayed()),
                        c -> c.getHoursPlayed() != null && c.getHoursPlayed().signum() > 0, Completion::getHoursPlayed),
                calc.porPessoa("ULTRAPASSADOR", "RESENHA", "⚔️", "Ultrapassador Serial",
                        "Quem mais passou outros jogadores no ranking ao longo do ano (pela data de cada jogo)",
                        calc.ultrapassagens(), n -> plural(n, "ultrapassagem", "ultrapassagens")),
                calc.porPessoa("CAFE_COM_LEITE", "RESENHA", "🐶", "Café com Leite de Ouro", "Quem mais ganhou o bônus de quem está lá atrás",
                        calc.contarRegra("UNDERDOG_BONUS"), n -> plural(n, "café com leite", "cafés com leite")),

                // Categorias Principais (o podio fecha a noite depois delas)
                calc.porPessoa("HYPE_MASTER", "PRINCIPAL", "🔥", "Hype Master", "Participações no Hype de lançamentos",
                        calc.contarRegra("HYPE_PARTICIPATION"), n -> plural(n, "jogo", "jogos")),
                calc.porPessoa("PALAVRA_DE_HONRA", "PRINCIPAL", "✅", "Palavra de Honra", "Obrigações cumpridas",
                        calc.contar(calc.obrigacoesCumpridas(), Obligation::getAssignedTo), n -> plural(n, "jogo", "jogos")),
                calc.duplaDinamica(),
                calc.porPessoa("DONO_DA_ROLETA", "PRINCIPAL", "🎡", "Dono da Roleta", "Jogos zerados da lista rotativa",
                        calc.contarRegra("ROTATIVE_LIST_BONUS"), n -> plural(n, "jogo", "jogos")),
                calc.porPessoa("OLD_SCHOOL", "PRINCIPAL", "🕹️", "Old School", "Jogos antigos (lançados em " + ANO_JOGO_ANTIGO + " ou antes)",
                        calc.contar(calc.zerados.stream().filter(c -> c.getGame().getReleaseYear() != null
                                && c.getGame().getReleaseYear() <= ANO_JOGO_ANTIGO).toList(), Completion::getUser),
                        n -> plural(n, "jogo", "jogos")),
                calc.porPessoa("ANTENADO", "PRINCIPAL", "🆕", "Antenado", "Jogos lançados em " + dados.ano(),
                        calc.contar(calc.zerados.stream().filter(calc::lancadoNoAno).toList(), Completion::getUser),
                        n -> plural(n, "jogo", "jogos")),
                calc.porRegistro("FOCADO", "PRINCIPAL", "🎯", "Focado", "Recorde de horas em um único jogo",
                        Comparator.comparing(Completion::getHoursPlayed).reversed(), c -> horas(c.getHoursPlayed()),
                        c -> c.getHoursPlayed() != null && c.getHoursPlayed().signum() > 0, Completion::getHoursPlayed),
                calc.porPessoa("CACADOR_DE_TROFEUS", "PRINCIPAL", "🏆", "Caçador de Troféus", "Quantidade de platinas",
                        calc.contarRegra("PLATINUM"), n -> plural(n, "platina", "platinas")),
                calc.porPessoa("SEM_VIDA_SOCIAL", "PRINCIPAL", "⏱️", "Sem Vida Social", "Quantidade de horas jogadas",
                        calc.somarHoras(), n -> plural(n, "hora", "horas")),
                calc.porPessoa("MARATONISTA", "PRINCIPAL", "🎮", "Maratonista", "Quantidade de jogos zerados",
                        calc.contar(calc.zerados, Completion::getUser), n -> plural(n, "jogo", "jogos"))
        );
        return new Resultado(calc.numeros(), categorias, calc.podio());
    }

    /**
     * Categoria da Comunidade: as opcoes mais votadas (ate 3 posicoes, empates juntos). Se a opcao
     * for o nome de um jogador, mostra a foto dele.
     */
    static Categoria comunidade(CommunityAwardCategory categoria, List<CommunityAwardVote> votos, Map<UUID, User> usuarios) {
        Map<String, User> jogadorPorNome = new HashMap<>();
        usuarios.values().forEach(u -> jogadorPorNome.putIfAbsent(normalizar(u.getDisplayName()), u));

        Map<String, Long> contagem = votos.stream()
                .filter(v -> v.getCategory().getId().equals(categoria.getId()))
                .collect(Collectors.groupingBy(CommunityAwardVote::getOpcao, Collectors.counting()));
        List<Indicado> indicados = agruparPorValor(contagem, String.CASE_INSENSITIVE_ORDER,
                opcao -> {
                    User user = jogadorPorNome.get(normalizar(opcao));
                    return user == null ? new Pessoa(null, opcao, false, null)
                            : new Pessoa(user.getId(), opcao, user.getAvatarStorageKey() != null, user.getAvatarUploadedAt());
                },
                n -> plural(n, "voto", "votos"));
        return new Categoria("COMUNIDADE_" + categoria.getId(), "COMUNIDADE", categoria.getEmoji(), categoria.getTitulo(),
                "Votado pela comunidade", indicados);
    }

    // ------------------------------------------------------------------ numeros da abertura

    private Numeros numeros() {
        long horas = zerados.stream().map(Completion::getHoursPlayed).filter(Objects::nonNull)
                .reduce(BigDecimal.ZERO, BigDecimal::add).longValue();

        Map<String, Long> pessoasPorJogo = zerados.stream().collect(Collectors.groupingBy(
                c -> c.getGame().getName(), LinkedHashMap::new,
                Collectors.collectingAndThen(Collectors.mapping(c -> c.getUser().getId(), Collectors.toSet()), s -> (long) s.size())));
        Optional<Map.Entry<String, Long>> jogoMaisZerado = pessoasPorJogo.entrySet().stream().max(Map.Entry.comparingByValue());

        Map<YearMonth, Long> jogosPorMes = zerados.stream().filter(c -> c.getCompletedAt() != null)
                .collect(Collectors.groupingBy(c -> YearMonth.from(c.getCompletedAt()), Collectors.counting()));
        Optional<Map.Entry<YearMonth, Long>> melhorMes = jogosPorMes.entrySet().stream().max(Map.Entry.comparingByValue());

        return new Numeros(
                (int) dados.ranking().stream().filter(r -> r.totalPoints() != null && r.totalPoints() > 0).count(),
                zerados.size(),
                horas,
                (int) contarRegra("PLATINUM").values().stream().mapToLong(Long::longValue).sum(),
                obrigacoesDadas().size(),
                jogoMaisZerado.map(Map.Entry::getKey).orElse(null),
                jogoMaisZerado.map(e -> e.getValue().intValue()).orElse(0),
                melhorMes.map(e -> e.getKey().getMonth().getDisplayName(TextStyle.FULL, PT_BR) + " de " + e.getKey().getYear()).orElse(null),
                melhorMes.map(e -> e.getValue().intValue()).orElse(0)
        );
    }

    /** Podio final: ate o 3o lugar (empates entram juntos, cada pessoa com o seu lugar). */
    private List<Indicado> podio() {
        List<RankingRowResponse> comPontos = dados.ranking().stream()
                .filter(r -> r.totalPoints() != null && r.totalPoints() > 0)
                .sorted(Comparator.comparing(RankingRowResponse::totalPoints).reversed())
                .toList();
        if (comPontos.isEmpty()) {
            return List.of();
        }
        long maior = comPontos.get(0).totalPoints();
        List<Indicado> podio = new ArrayList<>();
        for (RankingRowResponse row : comPontos) {
            int posicao = 1 + (int) comPontos.stream().filter(r -> r.totalPoints() > row.totalPoints()).count();
            if (posicao > 3) {
                break;
            }
            podio.add(new Indicado(List.of(pessoa(row.userId())), row.totalPoints() + " pts", posicao + "º lugar", row.totalPoints() == maior));
        }
        return podio;
    }

    // ------------------------------------------------------------------ categorias especiais

    /** Dupla que mais zerou junta em coop. */
    private Categoria duplaDinamica() {
        Map<UUID, List<User>> grupos = zerados.stream()
                .filter(c -> c.isCoop() && c.getCoopGroupId() != null)
                .collect(Collectors.groupingBy(Completion::getCoopGroupId,
                        Collectors.collectingAndThen(Collectors.mapping(Completion::getUser, Collectors.toList()),
                                lista -> lista.stream().filter(distinctById()).toList())));
        Map<List<UUID>, Long> porDupla = new HashMap<>();
        for (List<User> grupo : grupos.values()) {
            for (int i = 0; i < grupo.size(); i++) {
                for (int j = i + 1; j < grupo.size(); j++) {
                    List<UUID> dupla = List.of(grupo.get(i).getId(), grupo.get(j).getId()).stream().sorted().toList();
                    porDupla.merge(dupla, 1L, Long::sum);
                }
            }
        }
        List<Map.Entry<List<UUID>, Long>> ordenadas = porDupla.entrySet().stream()
                .sorted(Map.Entry.<List<UUID>, Long>comparingByValue().reversed()
                        .thenComparing(e -> nome(e.getKey().get(0)) + nome(e.getKey().get(1))))
                .toList();
        List<Indicado> indicados = cortar(ordenadas, Map.Entry::getValue).stream()
                .map(e -> new Indicado(e.getKey().stream().map(this::pessoa).toList(), plural(e.getValue(), "jogo junto", "jogos juntos"),
                        null, e.getValue().equals(ordenadas.get(0).getValue())))
                .toList();
        return new Categoria("DUPLA_DINAMICA", "PRINCIPAL", "🤝", "Dupla Dinâmica", "A dupla que mais zerou junta em coop", indicados);
    }

    /**
     * Refaz o ano em ordem de data (cada jogo pela data em que foi zerado; obrigacoes pela data em
     * que foram resolvidas) e conta quantas vezes cada um passou alguem: estava ATRAS e ficou NA FRENTE.
     */
    private Map<UUID, Long> ultrapassagens() {
        record Lance(LocalDate data, UUID jogador, long pontos) {
        }
        Map<String, Lance> lances = new LinkedHashMap<>();
        for (ScoreEvent evento : dados.eventos()) {
            String chave = evento.getCompletion() != null ? "c" + evento.getCompletion().getId()
                    : evento.getObligation() != null ? "o" + evento.getObligation().getId() : "e" + evento.getId();
            lances.merge(chave, new Lance(dataDoEvento(evento), evento.getUser().getId(), evento.getPoints()),
                    (a, b) -> new Lance(a.data(), a.jogador(), a.pontos() + b.pontos()));
        }
        List<Lance> ordem = lances.values().stream().sorted(Comparator.comparing(Lance::data)).toList();

        Map<UUID, Long> pontos = new HashMap<>();
        Map<UUID, Long> passadas = new HashMap<>();
        for (Lance lance : ordem) {
            long antes = pontos.getOrDefault(lance.jogador(), 0L);
            long depois = antes + lance.pontos();
            if (lance.pontos() > 0) {
                long passou = pontos.entrySet().stream()
                        .filter(e -> !e.getKey().equals(lance.jogador()))
                        .filter(e -> e.getValue() > 0 && e.getValue() > antes && e.getValue() < depois)
                        .count();
                if (passou > 0) {
                    passadas.merge(lance.jogador(), passou, Long::sum);
                }
            }
            pontos.put(lance.jogador(), depois);
        }
        return passadas;
    }

    private static LocalDate dataDoEvento(ScoreEvent evento) {
        if (evento.getCompletion() != null && evento.getCompletion().getCompletedAt() != null) {
            return evento.getCompletion().getCompletedAt();
        }
        if (evento.getObligation() != null) {
            Obligation o = evento.getObligation();
            return (o.getResolvedAt() != null ? o.getResolvedAt() : o.getCreatedAt()).toLocalDate();
        }
        return evento.getCreatedAt() != null ? evento.getCreatedAt().toLocalDate() : LocalDate.MIN;
    }

    /** Lancado no ano da edicao: pelo ano do catalogo ou pela marcacao "Em dia" aprovada. */
    private boolean lancadoNoAno(Completion c) {
        Integer ano = c.getGame().getReleaseYear();
        return (ano != null && ano == dados.ano()) || c.isCompletedInReleaseYear();
    }

    // ------------------------------------------------------------------ montagem

    /** Ate 3 posicoes; empatados ficam juntos na mesma posicao. */
    private Categoria porPessoa(String codigo, String bloco, String emoji, String titulo, String criterio,
                                Map<UUID, Long> valores, LongFunction<String> formatar) {
        Comparator<UUID> porNome = Comparator.comparing(this::nome, String.CASE_INSENSITIVE_ORDER);
        return new Categoria(codigo, bloco, emoji, titulo, criterio, agruparPorValor(valores, porNome, this::pessoa, formatar));
    }

    static <K> List<Indicado> agruparPorValor(Map<K, Long> valores, Comparator<K> desempate,
                                              Function<K, Pessoa> pessoa, LongFunction<String> formatar) {
        // Do maior valor para o menor; cada valor guarda todos que empataram nele.
        Map<Long, List<K>> porValor = new TreeMap<>(Comparator.reverseOrder());
        for (Map.Entry<K, Long> entrada : valores.entrySet()) {
            if (entrada.getValue() > 0) {
                porValor.computeIfAbsent(entrada.getValue(), v -> new ArrayList<>()).add(entrada.getKey());
            }
        }
        List<Indicado> indicados = new ArrayList<>();
        for (Map.Entry<Long, List<K>> posicao : porValor.entrySet()) {
            if (indicados.size() >= POSICOES) {
                break;
            }
            List<Pessoa> pessoas = posicao.getValue().stream().sorted(desempate).map(pessoa).toList();
            indicados.add(new Indicado(pessoas, formatar.apply(posicao.getKey()), null, indicados.isEmpty()));
        }
        return indicados;
    }

    private <T extends Comparable<T>> Categoria porRegistro(String codigo, String bloco, String emoji, String titulo, String criterio,
                                                           Comparator<Completion> ordem, Function<Completion, String> valor,
                                                           Predicate<Completion> vale, Function<Completion, T> chave) {
        List<Completion> ordenados = zerados.stream().filter(vale).sorted(ordem.thenComparing(c -> c.getUser().getDisplayName())).toList();
        List<Indicado> indicados = cortar(ordenados, chave).stream()
                .map(c -> new Indicado(List.of(pessoa(c.getUser().getId())), valor.apply(c), c.getGame().getName(),
                        chave.apply(c).compareTo(chave.apply(ordenados.get(0))) == 0))
                .toList();
        return new Categoria(codigo, bloco, emoji, titulo, criterio, indicados);
    }

    /** Ate 3 itens; quem empata com o 3o tambem entra (limite de 5). */
    private static <T, K> List<T> cortar(List<T> ordenados, Function<T, K> chave) {
        List<T> resultado = new ArrayList<>();
        for (T item : ordenados) {
            boolean empataComOUltimo = resultado.size() >= POSICOES
                    && Objects.equals(chave.apply(item), chave.apply(resultado.get(resultado.size() - 1)));
            if (resultado.size() >= MAX_INDICADOS || (resultado.size() >= POSICOES && !empataComOUltimo)) {
                break;
            }
            resultado.add(item);
        }
        return resultado;
    }

    private <T> Map<UUID, Long> contar(List<T> itens, Function<T, User> quem) {
        return itens.stream().map(quem).filter(Objects::nonNull)
                .collect(Collectors.groupingBy(User::getId, Collectors.counting()));
    }

    private Map<UUID, Long> contarRegra(String regra) {
        return dados.eventos().stream()
                .filter(e -> regra.equals(e.getRuleCode()))
                .collect(Collectors.groupingBy(e -> e.getUser().getId(), Collectors.counting()));
    }

    private Map<UUID, Long> somarHoras() {
        Map<UUID, BigDecimal> soma = zerados.stream().filter(c -> c.getHoursPlayed() != null)
                .collect(Collectors.groupingBy(c -> c.getUser().getId(),
                        Collectors.reducing(BigDecimal.ZERO, Completion::getHoursPlayed, BigDecimal::add)));
        Map<UUID, Long> horas = new HashMap<>();
        soma.forEach((id, total) -> horas.put(id, total.longValue()));
        return horas;
    }

    /** Obrigacoes que contam como dadas: quem deu e cancelou antes recebe o "slot" de volta e nao conta. */
    private List<Obligation> obrigacoesDadas() {
        return dados.obrigacoes().stream().filter(o -> Boolean.TRUE.equals(o.getSlotConsumed())).toList();
    }

    private List<Obligation> obrigacoesFugidas() {
        return dados.obrigacoes().stream()
                .filter(o -> o.getStatus() == ObligationStatus.REFUSED
                        || (o.getStatus() == ObligationStatus.CANCELLED && o.getPenaltyPoints() != null && o.getPenaltyPoints() > 0))
                .toList();
    }

    private List<Obligation> obrigacoesCumpridas() {
        return dados.obrigacoes().stream().filter(o -> o.getStatus() == ObligationStatus.COMPLETED).toList();
    }

    static boolean zerado(Completion c) {
        return !(c.isHypeParticipation() && !c.isHypeCompletedBonus());
    }

    private Pessoa pessoa(UUID id) {
        User user = dados.usuarios().get(id);
        if (user == null) {
            return new Pessoa(id, "?", false, null);
        }
        return new Pessoa(id, user.getDisplayName(), user.getAvatarStorageKey() != null, user.getAvatarUploadedAt());
    }

    private String nome(UUID id) {
        return pessoa(id).nome();
    }

    private static Predicate<User> distinctById() {
        Set<UUID> vistos = new HashSet<>();
        return user -> vistos.add(user.getId());
    }

    /** Sem acento e sem diferenca de maiusculas (para comparar nomes digitados). */
    static String normalizar(String texto) {
        if (texto == null) {
            return "";
        }
        String semAcento = Normalizer.normalize(texto, Normalizer.Form.NFD).replaceAll("\\p{M}", "");
        return semAcento.trim().replaceAll("\\s+", " ").toLowerCase(PT_BR);
    }

    static String plural(long n, String singular, String plural) {
        return n + " " + (n == 1 ? singular : plural);
    }

    static String horas(BigDecimal horas) {
        return horas.stripTrailingZeros().toPlainString().replace('.', ',') + "h";
    }
}
