package com.gameranking.web.dto.awards;

import com.gameranking.web.dto.edition.EditionResponse;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Tudo que a preparacao e a apresentacao do Awards precisam de uma edicao. */
public record AwardsResponse(
        EditionResponse edicao,
        String proximaEdicao,
        Numeros numeros,
        List<Categoria> categorias,
        List<Indicado> podio,
        Comunidade comunidade,
        // Quando a Retrospectiva publica desta edicao foi publicada (null = ainda nao).
        OffsetDateTime retrospectivaPublicadaEm
) {

    /** Abertura: "O Reviradao em numeros". */
    public record Numeros(
            int jogadores,
            int jogosZerados,
            long horas,
            int platinas,
            int obrigacoes,
            String jogoMaisZerado,
            int pessoasNoJogoMaisZerado,
            String mesMaisProdutivo,
            int jogosNoMesMaisProdutivo
    ) {
    }

    /**
     * Categoria (calculada ou da comunidade). Sem dados = lista de indicados vazia (a tela pula).
     *
     * @param bloco RESENHA, PRINCIPAL ou COMUNIDADE
     */
    public record Categoria(
            String codigo,
            String bloco,
            String emoji,
            String titulo,
            String criterio,
            List<Indicado> indicados
    ) {
    }

    /**
     * Um indicado: uma ou mais pessoas (empate no mesmo valor ou dupla), o valor ja formatado
     * ("12 jogos") e um detalhe opcional (ex.: nome do jogo). Vencedor = 1o lugar.
     */
    public record Indicado(List<Pessoa> pessoas, String valor, String detalhe, boolean vencedor) {
    }

    /** id nulo = nao e um jogador (ex.: um jogo ou um momento votado pela comunidade). */
    public record Pessoa(UUID id, String nome, boolean temAvatar, OffsetDateTime avatarAtualizadoEm) {
    }

    /** Estado da votacao das Categorias da Comunidade (so a equipe ve as contagens). */
    public record Comunidade(boolean votacaoAberta, long votantes, List<CategoriaComunidade> categorias) {
    }

    public record CategoriaComunidade(UUID id, String emoji, String titulo, List<Contagem> opcoes) {
    }

    public record Contagem(String opcao, long votos) {
    }
}
