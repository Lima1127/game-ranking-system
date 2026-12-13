package com.gameranking.service;

import com.gameranking.domain.model.Completion;
import com.gameranking.domain.model.ScoreEvent;
import com.gameranking.domain.model.User;
import com.gameranking.web.dto.awards.AwardsResponse;
import com.gameranking.web.dto.awards.RetrospectivaDados.JogoZerado;
import com.gameranking.web.dto.awards.RetrospectivaDados.MeuAno;
import com.gameranking.web.dto.ranking.RankingRowResponse;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

/** Partes da Retrospectiva alem das categorias: o "Meu ano" de cada jogador e a galeria de jogos. */
final class RetrospectivaCalculator {

    private RetrospectivaCalculator() {
    }

    /** Um cartao por jogador que pontuou ou zerou algo, na ordem do ranking. */
    static List<MeuAno> meuAno(List<Completion> aprovados, List<ScoreEvent> eventos, List<RankingRowResponse> ranking,
                               Map<UUID, User> usuarios, List<AwardsResponse.Categoria> categorias) {
        List<Completion> zerados = aprovados.stream().filter(AwardsCalculator::zerado).toList();
        Map<UUID, Long> pontos = new HashMap<>();
        ranking.forEach(r -> pontos.put(r.userId(), r.totalPoints() == null ? 0L : r.totalPoints()));

        Set<UUID> jogadores = new LinkedHashSet<>();
        ranking.stream().filter(r -> r.totalPoints() != null && r.totalPoints() > 0)
                .sorted(Comparator.comparing(RankingRowResponse::totalPoints).reversed())
                .forEach(r -> jogadores.add(r.userId()));
        zerados.forEach(c -> jogadores.add(c.getUser().getId()));

        List<MeuAno> cartoes = new ArrayList<>();
        for (UUID id : jogadores) {
            User user = usuarios.get(id);
            if (user == null) {
                continue;
            }
            long meusPontos = pontos.getOrDefault(id, 0L);
            int posicao = 1 + (int) pontos.values().stream().filter(p -> p > meusPontos).count();
            List<Completion> meus = zerados.stream().filter(c -> c.getUser().getId().equals(id)).toList();
            long horas = meus.stream().map(Completion::getHoursPlayed).filter(Objects::nonNull)
                    .reduce(BigDecimal.ZERO, BigDecimal::add).longValue();
            int platinas = (int) eventos.stream()
                    .filter(e -> "PLATINUM".equals(e.getRuleCode()) && e.getUser().getId().equals(id)).count();
            Optional<Completion> maisLongo = meus.stream().filter(c -> c.getHoursPlayed() != null)
                    .max(Comparator.comparing(Completion::getHoursPlayed));
            Optional<Completion> primeiro = meus.stream().filter(c -> c.getCompletedAt() != null)
                    .min(Comparator.comparing(Completion::getCompletedAt));
            List<String> premios = categorias.stream()
                    .filter(cat -> cat.indicados().stream()
                            .anyMatch(i -> i.vencedor() && i.pessoas().stream().anyMatch(p -> id.equals(p.id()))))
                    .map(cat -> cat.emoji() + " " + cat.titulo())
                    .toList();
            cartoes.add(new MeuAno(
                    pessoa(user),
                    posicao,
                    meusPontos,
                    meus.size(),
                    horas,
                    platinas,
                    maisLongo.map(c -> c.getGame().getName()).orElse(null),
                    maisLongo.map(c -> AwardsCalculator.horas(c.getHoursPlayed())).orElse(null),
                    primeiro.map(c -> c.getGame().getName()).orElse(null),
                    primeiro.map(Completion::getCompletedAt).orElse(null),
                    premios
            ));
        }
        cartoes.sort(Comparator.comparingInt(MeuAno::posicao).thenComparing(m -> m.jogador().nome(), String.CASE_INSENSITIVE_ORDER));
        return cartoes;
    }

    /** Todos os jogos zerados da edicao, do primeiro ao ultimo do ano. */
    static List<JogoZerado> galeria(List<Completion> aprovados, Map<UUID, User> usuarios) {
        return aprovados.stream()
                .filter(AwardsCalculator::zerado)
                .sorted(Comparator.comparing((Completion c) -> c.getCompletedAt() == null ? LocalDate.MIN : c.getCompletedAt())
                        .thenComparing(c -> c.getGame().getName(), String.CASE_INSENSITIVE_ORDER))
                .map(c -> new JogoZerado(
                        c.getGame().getName(),
                        c.getGame().getSteamAppId(),
                        c.getGame().getReleaseYear(),
                        pessoa(usuarios.getOrDefault(c.getUser().getId(), c.getUser())),
                        c.getHoursPlayed() == null || c.getHoursPlayed().signum() <= 0 ? null : AwardsCalculator.horas(c.getHoursPlayed()),
                        c.getCompletedAt(),
                        c.isPlatinum(),
                        c.isCoop()))
                .toList();
    }

    private static AwardsResponse.Pessoa pessoa(User user) {
        return new AwardsResponse.Pessoa(user.getId(), user.getDisplayName(), user.getAvatarStorageKey() != null, user.getAvatarUploadedAt());
    }
}
