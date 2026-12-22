package com.gameranking.notification;

import lombok.Builder;
import lombok.Singular;

import java.util.List;

/**
 * Uma mensagem para o Discord (vira um "embed": o cartao colorido com titulo e texto).
 *
 * @param titulo           linha em destaque
 * @param descricao        texto principal (aceita **negrito** e quebras de linha)
 * @param cor              cor da faixa lateral (ver {@link Cores})
 * @param link             ao clicar no titulo, abre este endereco (opcional)
 * @param miniatura        imagem pequena no canto (opcional, ex.: capa do jogo na Steam)
 * @param campos           pares nome/valor exibidos abaixo do texto (opcional)
 * @param chamarFundadores marca os Fundadores do Reviradao (so no canal da administracao). So entram os que
 *                         vincularam o Discord e deixaram as marcacoes ligadas (ver DiscordNotifier).
 * @param marcados         IDs do Discord das pessoas a marcar (@nome). So entram quem vinculou e deixou as marcacoes ligadas.
 */
@Builder(toBuilder = true)
public record DiscordMessage(
        String titulo,
        String descricao,
        Integer cor,
        String link,
        String miniatura,
        @Singular("campo") List<Campo> campos,
        boolean chamarFundadores,
        @Singular("marcar") List<String> marcados
) {

    /**
     * Uma pessoa citada num aviso: o nome sempre aparece; o ID do Discord so vem quando ela vinculou
     * a conta e deixou as marcacoes ligadas (ver User#discordMentionId).
     */
    public record Pessoa(String nome, String discordId) {
        public static Pessoa de(com.gameranking.domain.model.User user) {
            return new Pessoa(user.getDisplayName(), user.discordMentionId());
        }

        public static Pessoa semDiscord(String nome) {
            return new Pessoa(nome, null);
        }
    }

    public record Campo(String nome, String valor, boolean emLinha) {
    }

    /** Cores das faixas laterais. */
    public static final class Cores {
        public static final int AZUL = 0x667EEA;     // pedido esperando a equipe
        public static final int VERMELHO = 0xE53E3E; // acao sensivel / perda de pontos
        public static final int AMBAR = 0xF6AD55;    // aviso
        public static final int VERDE = 0x38A169;    // conquista
        public static final int DOURADO = 0xECC94B;  // podio / campeao
        public static final int ROXO = 0x764BA2;     // lista rotativa / edicao

        private Cores() {
        }
    }
}
