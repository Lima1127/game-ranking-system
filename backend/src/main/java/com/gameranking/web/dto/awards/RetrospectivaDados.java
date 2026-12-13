package com.gameranking.web.dto.awards;

import com.gameranking.web.dto.edition.EditionResponse;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;

/** O que fica congelado na Retrospectiva publica de uma edicao. */
public record RetrospectivaDados(
        EditionResponse edicao,
        OffsetDateTime publicadaEm,
        AwardsResponse.Numeros numeros,
        List<AwardsResponse.Indicado> podio,
        List<AwardsResponse.Categoria> categorias,
        List<MeuAno> jogadores,
        List<JogoZerado> jogos
) {

    /** Cartao "Meu ano" de um jogador. */
    public record MeuAno(
            AwardsResponse.Pessoa jogador,
            int posicao,
            long pontos,
            int jogos,
            long horas,
            int platinas,
            String jogoMaisLongo,
            String horasNoJogoMaisLongo,
            String primeiroJogo,
            LocalDate dataDoPrimeiroJogo,
            List<String> premios
    ) {
    }

    /** Um jogo zerado na edicao (galeria). */
    public record JogoZerado(
            String jogo,
            Integer steamAppId,
            Integer anoDeLancamento,
            AwardsResponse.Pessoa jogador,
            String horas,
            LocalDate data,
            boolean platina,
            boolean coop
    ) {
    }

    /** Item da lista de retrospectivas publicadas. */
    public record Resumo(java.util.UUID editionId, String nome, Integer ano, OffsetDateTime publicadaEm) {
    }
}
