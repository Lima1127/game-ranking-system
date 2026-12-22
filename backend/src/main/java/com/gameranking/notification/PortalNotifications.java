package com.gameranking.notification;

import com.gameranking.domain.model.Completion;
import com.gameranking.domain.model.Obligation;
import com.gameranking.domain.model.ScoreEvent;
import com.gameranking.notification.DiscordMessage.Cores;
import com.gameranking.notification.DiscordMessage.Pessoa;
import com.gameranking.notification.DiscordNotifier.Canal;
import com.gameranking.repository.CompletionRepository;
import com.gameranking.repository.ObligationRepository;
import com.gameranking.repository.ScoreEventRepository;
import com.gameranking.web.dto.ranking.RankingRowResponse;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * O "bot" do Reviradao: decide o que vira mensagem no Discord e com qual texto.
 * <ul>
 *   <li><b>Canal da administracao:</b> pedidos esperando a equipe, pedido de senha, acoes sensiveis
 *       e o lembrete diario de pendencias.</li>
 *   <li><b>Canal publico:</b> jogo zerado, mudanca no podio, obrigacoes, lista rotativa e virada de edicao.</li>
 * </ul>
 * Cada canal so funciona se o webhook dele estiver configurado (ver docs/discord.md).
 */
@Service
public class PortalNotifications {

    /** Mesmos nomes e emojis do site (reviradao/src/data/scoringRules.js). Atualizar junto. */
    static final Map<String, String> REGRAS = Map.ofEntries(
            Map.entry("GAME_COMPLETED", "🎮 Jogo fechado"),
            Map.entry("FIRST_EXPERIENCE", "✨ Primeira experiência"),
            Map.entry("FIRST_IN_EDITION", "🚀 Primeiro no Reviradão"),
            Map.entry("IN_RELEASE_YEAR", "📅 Em dia"),
            Map.entry("TIME_VALUABLE_BLOCK", "⏱️ Tempo valioso"),
            Map.entry("PLATINUM", "🏆 Platina"),
            Map.entry("COOP_RIGHT_HAND", "🤝 Braço direito"),
            Map.entry("HYPE_PARTICIPATION", "🔥 Participação no Hype"),
            Map.entry("HYPE_COMPLETION_BONUS", "⚡ Hype concluído"),
            Map.entry("ROTATIVE_LIST_BONUS", "🔄 Lista rotativa"),
            Map.entry("UNDERDOG_BONUS", "🐶 Café com leite"),
            Map.entry("OBLIGATION_COMPLETED", "📋 Obrigação cumprida")
    );

    /** Acoes do log que mexem em pontos: depois delas o podio e conferido. */
    static final Set<String> MEXEM_EM_PONTOS = Set.of(
            "REQUEST_APPROVED",
            "UPDATE_REQUEST_APPROVED",
            "COMPLETION_DELETED",
            "EDITION_RECALCULATED",
            "OBLIGATION_REFUSED",
            "OBLIGATION_CANCELLED",
            "OBLIGATION_CANCELLED_BY_SENDER",
            "OBLIGATION_REVIEW_APPROVED"
    );

    private static final DateTimeFormatter DATA = DateTimeFormatter.ofPattern("dd/MM/yyyy");

    private final DiscordNotifier notifier;
    private final PodiumWatcher podiumWatcher;
    private final CompletionRepository completionRepository;
    private final ScoreEventRepository scoreEventRepository;
    private final ObligationRepository obligationRepository;
    private final String publicUrl;

    public PortalNotifications(
            DiscordNotifier notifier,
            PodiumWatcher podiumWatcher,
            CompletionRepository completionRepository,
            ScoreEventRepository scoreEventRepository,
            ObligationRepository obligationRepository,
            @Value("${app.public-url:}") String publicUrl
    ) {
        this.notifier = notifier;
        this.podiumWatcher = podiumWatcher;
        this.completionRepository = completionRepository;
        this.scoreEventRepository = scoreEventRepository;
        this.obligationRepository = obligationRepository;
        this.publicUrl = publicUrl == null ? "" : publicUrl.trim().replaceAll("/+$", "");
    }

    // ------------------------------------------------------------------ administracao

    /** Jogador enviou um pedido de registro (com os pedidos extras do coop/Hype, se houver). */
    public void pedidoDeRegistroCriado(String jogador, String jogo, List<String> parceirosCoop, List<String> participantesHype,
                                       boolean soParticipacaoNoHype) {
        List<String> linhas = new ArrayList<>();
        linhas.add("**" + jogador + "** enviou " + (soParticipacaoNoHype ? "uma participação no Hype de " : "") + "**" + jogo + "**.");
        if (!parceirosCoop.isEmpty()) {
            linhas.add("🤝 Coop com " + PodiumWatcher.juntar(parceirosCoop) + " (um pedido para cada).");
        }
        if (!participantesHype.isEmpty()) {
            linhas.add("🔥 Participação no Hype também para " + PodiumWatcher.juntar(participantesHype) + ".");
        }
        notifier.enviar(Canal.ADMIN, DiscordMessage.builder()
                .titulo("📥 Novo pedido para aprovar")
                .descricao(String.join("\n", linhas))
                .cor(Cores.AZUL)
                .link(link("/requests"))
                .chamarFundadores(true)
                .build());
    }

    /**
     * Toda acao gravada no log passa por aqui: algumas viram aviso para a administracao e as que
     * mexem em pontos disparam a conferencia do podio.
     */
    public void acaoRegistradaNoLog(String codigo, String autor, String envolvido, String jogo, String detalhes) {
        mensagemParaAdministracao(codigo, autor, envolvido, jogo, detalhes)
                .ifPresent(mensagem -> notifier.enviar(Canal.ADMIN, mensagem));
        if (MEXEM_EM_PONTOS.contains(codigo)) {
            podiumWatcher.verificarDepois();
        }
    }

    Optional<DiscordMessage> mensagemParaAdministracao(String codigo, String autor, String envolvido, String jogo, String detalhes) {
        String sobreJogo = jogo != null ? " em **" + jogo + "**" : "";
        DiscordMessage.DiscordMessageBuilder mensagem = switch (codigo) {
            case "UPDATE_REQUEST_CREATED" -> DiscordMessage.builder()
                    .titulo("🔁 Pedido de atualização para aprovar")
                    .descricao("**" + autor + "** pediu para atualizar o registro" + sobreJogo + ".")
                    .cor(Cores.AZUL).link(link("/requests")).chamarFundadores(true);
            case "OBLIGATION_REVIEW_SUBMITTED" -> DiscordMessage.builder()
                    .titulo("🎯 Obrigação para revisar")
                    .descricao("**" + autor + "** enviou uma obrigação para revisão.\n" + detalhes)
                    .cor(Cores.AZUL).link(link("/obligations")).chamarFundadores(true);
            case "PASSWORD_RESET_REQUESTED" -> DiscordMessage.builder()
                    .titulo("🔑 Pedido de código de senha")
                    .descricao("**" + autor + "** pediu um código para redefinir a senha.")
                    .cor(Cores.AMBAR).link(link("/admin/users")).chamarFundadores(true);
            case "COMPLETION_DELETED" -> sensivel("🗑️ Registro aprovado excluído",
                    "**" + autor + "** excluiu o registro de **" + envolvido + "**" + sobreJogo + ".", detalhes);
            case "REQUEST_HISTORY_DELETED" -> sensivel("🗑️ Histórico de pedido excluído",
                    "**" + autor + "** excluiu um pedido de **" + envolvido + "**" + sobreJogo + ".", detalhes);
            case "USER_ROLE_CHANGED" -> sensivel("🛡️ Cargo alterado",
                    "**" + autor + "** alterou o cargo de **" + envolvido + "**.", detalhes);
            case "EDITION_RECALCULATED" -> sensivel("🧮 Pontos da edição recalculados",
                    "Recálculo feito por **" + autor + "**.", detalhes);
            case "EDITION_ROLLOVER" -> sensivel("🗓️ Virada de edição",
                    "Virada feita por **" + autor + "**.", detalhes);
            default -> null;
        };
        return Optional.ofNullable(mensagem).map(DiscordMessage.DiscordMessageBuilder::build);
    }

    private DiscordMessage.DiscordMessageBuilder sensivel(String titulo, String texto, String detalhes) {
        return DiscordMessage.builder()
                .titulo(titulo)
                .descricao(texto + (detalhes == null || detalhes.isBlank() ? "" : "\n> " + detalhes))
                .cor(Cores.VERMELHO)
                .link(link("/admin/logs"))
                .chamarFundadores(true);
    }

    /** Lembrete diario: pedidos parados ha mais de 24h. */
    public void lembreteDePendencias(long pedidos, long atualizacoes, long obrigacoesEmRevisao) {
        List<String> linhas = new ArrayList<>();
        if (pedidos > 0) {
            linhas.add("📥 **" + pedidos + "** pedido(s) de registro esperando há mais de 24h");
        }
        if (atualizacoes > 0) {
            linhas.add("🔁 **" + atualizacoes + "** pedido(s) de atualização esperando há mais de 24h");
        }
        if (obrigacoesEmRevisao > 0) {
            linhas.add("🎯 **" + obrigacoesEmRevisao + "** obrigação(ões) aguardando revisão");
        }
        if (linhas.isEmpty()) {
            return;
        }
        notifier.enviar(Canal.ADMIN, DiscordMessage.builder()
                .titulo("⏰ Tem gente esperando a equipe")
                .descricao(String.join("\n", linhas))
                .cor(Cores.AMBAR)
                .link(link("/requests"))
                .chamarFundadores(true)
                .build());
    }

    // ------------------------------------------------------------------ publico

    /** Pedido aprovado: "Fulano zerou X!". Os pontos sao lidos depois do recalculo da edicao. */
    public void registroAprovado(UUID completionId) {
        notifier.enviarDepois(Canal.PUBLICO, () -> completionRepository.findById(completionId).map(this::mensagemDeRegistroAprovado));
    }

    private DiscordMessage mensagemDeRegistroAprovado(Completion completion) {
        List<ScoreEvent> eventos = scoreEventRepository.findAllByCompletionId(completion.getId());
        List<String> codigos = eventos.stream().map(ScoreEvent::getRuleCode).distinct().toList();
        int pontos = eventos.stream().mapToInt(ScoreEvent::getPoints).sum();
        Optional<Obligation> obrigacao = obligationRepository.findByLinkedCompletion(completion).stream().findFirst();
        return textoDeRegistroAprovado(
                Pessoa.de(completion.getUser()),
                completion.getGame().getName(),
                completion.getGame().getSteamAppId(),
                codigos,
                pontos,
                completion.getHoursPlayed(),
                obrigacao.map(o -> o.getAssignedBy().getDisplayName()).orElse(null)
        );
    }

    /** Monta o texto do jogo aprovado. Separado para poder testar sem banco. */
    DiscordMessage textoDeRegistroAprovado(Pessoa pessoa, String jogo, Integer steamAppId, List<String> codigos, int pontos,
                                           BigDecimal horas, String obrigacaoDadaPor) {
        String jogador = pessoa.nome();
        boolean soHype = !codigos.contains("GAME_COMPLETED");
        boolean platina = codigos.contains("PLATINUM");
        String titulo = soHype
                ? "🔥 " + jogador + " participou do Hype de " + jogo + "!"
                : platina
                        ? "🏆 " + jogador + " platinou " + jogo + "!"
                        : "🏁 " + jogador + " zerou " + jogo + "!";

        List<String> linhas = new ArrayList<>();
        linhas.add("**+" + pontos + " pts**");
        String regras = codigos.stream().map(REGRAS::get).filter(java.util.Objects::nonNull).collect(Collectors.joining(" · "));
        if (!regras.isEmpty()) {
            linhas.add(regras);
        }
        if (!soHype && horas != null && horas.signum() > 0) {
            linhas.add("⏱️ " + horas.stripTrailingZeros().toPlainString().replace('.', ',') + "h jogadas");
        }
        if (obrigacaoDadaPor != null) {
            linhas.add("📋 Cumpriu a obrigação dada por **" + obrigacaoDadaPor + "**!");
        }
        return DiscordMessage.builder()
                .titulo(titulo)
                .descricao(String.join("\n", linhas))
                .cor(platina ? Cores.DOURADO : Cores.VERDE)
                .miniatura(steamAppId == null ? null : "https://cdn.akamai.steamstatic.com/steam/apps/" + steamAppId + "/header.jpg")
                .link(link("/ranking"))
                .marcados(pessoa.discordId() == null ? List.of() : List.of(pessoa.discordId()))
                .build();
    }

    /** Marca quem recebeu: e com ela que a obrigacao fala. */
    public void obrigacaoCriada(Pessoa quemDeu, Pessoa quemRecebeu, String jogo) {
        publico("🎯 Nova obrigação!", "**" + quemDeu.nome() + "** obrigou **" + quemRecebeu.nome() + "** a zerar **" + jogo + "**.",
                Cores.AZUL, "/obligations", quemRecebeu);
    }

    /** Quem deu desistiu da obrigacao antes de ela acabar: avisa (e marca) quem tinha recebido. */
    public void obrigacaoCanceladaPorQuemDeu(Pessoa quemDeu, Pessoa quemRecebeu, String jogo) {
        publico("🚫 Obrigação cancelada", "**" + quemDeu.nome() + "** cancelou a obrigação de **" + quemRecebeu.nome()
                + "** zerar **" + jogo + "**. Ninguém perde pontos.", Cores.AZUL, "/obligations", quemRecebeu);
    }

    /**
     * Pedido de registro ou de atualizacao cancelado ainda pendente.
     * <ul>
     *   <li>Pelo proprio jogador: aviso na administracao (a equipe nao precisa mais aprovar).</li>
     *   <li>Pela equipe: aviso no canal publico marcando o jogador (e o unico canal que ele enxerga).</li>
     * </ul>
     */
    public void pedidoCancelado(Pessoa jogador, String jogo, String quemCancelou, boolean pelaEquipe, boolean atualizacao) {
        String tipo = atualizacao ? "pedido de atualização" : "pedido";
        if (!pelaEquipe) {
            notifier.enviar(Canal.ADMIN, DiscordMessage.builder()
                    .titulo(atualizacao ? "↩️ Pedido de atualização retirado" : "↩️ Pedido retirado")
                    .descricao("**" + jogador.nome() + "** cancelou o " + tipo + " de **" + jogo + "**. Não precisa mais aprovar.")
                    .cor(Cores.AMBAR)
                    .link(link("/requests"))
                    .build());
            return;
        }
        publico(atualizacao ? "❌ Pedido de atualização cancelado" : "❌ Pedido cancelado",
                "O " + tipo + " de **" + jogador.nome() + "** para **" + jogo + "** foi cancelado por **" + quemCancelou
                        + "**. Confira em Solicitações e, se for o caso, envie de novo.",
                Cores.VERMELHO, "/requests", jogador);
    }

    /** Aceite, recusa, desistencia e parcial marcam quem deu a obrigacao (a resposta e para ela). */
    public void obrigacaoAceita(Pessoa quemAceitou, String jogo, Pessoa quemDeu) {
        publico("✅ Obrigação aceita", "**" + quemAceitou.nome() + "** topou zerar **" + jogo + "** (obrigação de " + quemDeu.nome()
                + "). Valendo **+3 pts**!", Cores.AZUL, "/obligations", quemDeu);
    }

    public void obrigacaoRecusada(Pessoa quemRecusou, String jogo, Pessoa quemDeu) {
        publico("❌ Obrigação recusada", "**" + quemRecusou.nome() + "** recusou zerar **" + jogo + "** (obrigação de " + quemDeu.nome()
                + ").\n**−3 pts**", Cores.VERMELHO, "/obligations", quemDeu);
    }

    public void obrigacaoAbandonada(Pessoa quem, String jogo, Pessoa quemDeu) {
        publico("🏳️ Desistiu da obrigação", "**" + quem.nome() + "** desistiu de zerar **" + jogo + "** (obrigação de " + quemDeu.nome()
                + ").\n**−3 pts**", Cores.VERMELHO, "/obligations", quemDeu);
    }

    public void obrigacaoParcial(Pessoa quem, String jogo, Pessoa quemDeu) {
        publico("🌓 Obrigação entregue pela metade", "**" + quem.nome() + "** jogou só uma parte de **" + jogo + "** (obrigação de "
                + quemDeu.nome() + ").\n**−1 pt**", Cores.AMBAR, "/obligations", quemDeu);
    }

    public void listaRotativaSorteada(int rodada, List<String> jogos) {
        String lista = jogos.stream().map(jogo -> "• " + jogo).collect(Collectors.joining("\n"));
        publico("🎲 Lista rotativa #" + rodada + " sorteada!",
                jogos.size() + " jogos valendo **+3 pts** para quem zerar primeiro:\n" + lista, Cores.ROXO, "/rotative-list");
    }

    public void jogoDaListaRotativaTrocado(int rodada, String saiu, String entrou) {
        publico("🔄 Troca na lista rotativa #" + rodada, "~~" + saiu + "~~ saiu e **" + entrou + "** entrou no lugar. Vale **+3 pts** para quem zerar primeiro!",
                Cores.ROXO, "/rotative-list");
    }

    /** A equipe abriu a votacao das Categorias da Comunidade do Awards. */
    public void votacaoDoAwardsAberta(String edicao, int categorias) {
        publico("🗳️ Votação do Awards aberta!", "Chegou a hora de votar nas **Categorias da Comunidade** do **" + edicao + "** ("
                + categorias + (categorias == 1 ? " categoria" : " categorias") + "). Os resultados só aparecem na cerimônia! 🏆",
                Cores.DOURADO, "/awards/votar");
    }

    /** A equipe publicou a Retrospectiva de uma edicao encerrada. */
    public void retrospectivaPublicada(String edicao, java.util.UUID editionId) {
        publico("📜 Retrospectiva do " + edicao + " no ar!", "Os números, o pódio, os vencedores do Awards, todos os jogos zerados e o "
                + "**seu ano** em um cartão só. Bora relembrar! 🎮", Cores.ROXO, "/retrospectiva?edicao=" + editionId);
    }

    /** Virada de edicao: campeao e podio da edicao que acabou (lidos depois de salvar). */
    public void edicaoVirada(UUID edicaoAntigaId, String edicaoAntiga, String edicaoNova, LocalDate inicio, LocalDate fim) {
        notifier.enviarDepois(Canal.PUBLICO, () -> Optional.of(
                textoDeEdicaoVirada(edicaoAntiga, scoreEventRepository.getRanking(edicaoAntigaId), edicaoNova, inicio, fim)));
    }

    DiscordMessage textoDeEdicaoVirada(String edicaoAntiga, List<RankingRowResponse> ranking, String edicaoNova, LocalDate inicio, LocalDate fim) {
        PodiumWatcher.Foto foto = PodiumWatcher.Foto.de(UUID.randomUUID(), ranking);
        List<String> linhas = new ArrayList<>();
        if (!foto.lideres().isEmpty()) {
            List<String> campeoes = foto.lideres().stream().map(foto::nome).toList();
            linhas.add((campeoes.size() == 1 ? "🏆 Campeão: **" : "🏆 Campeões: **") + PodiumWatcher.juntar(campeoes) + "**!");
            linhas.add("");
            linhas.add(foto.podioEmTexto());
            linhas.add("");
        }
        linhas.add("🎉 **" + edicaoNova + "** começou! (" + inicio.format(DATA) + " a " + fim.format(DATA) + ")");
        linhas.add("O ranking voltou a zero. Bora jogar!");
        return DiscordMessage.builder()
                .titulo("🗓️ " + edicaoAntiga + " encerrado!")
                .descricao(String.join("\n", linhas))
                .cor(Cores.DOURADO)
                .link(link("/ranking"))
                .build();
    }

    private void publico(String titulo, String descricao, int cor, String caminho, Pessoa... marcar) {
        DiscordMessage.DiscordMessageBuilder mensagem = DiscordMessage.builder()
                .titulo(titulo)
                .descricao(descricao)
                .cor(cor)
                .link(link(caminho));
        for (Pessoa pessoa : marcar) {
            if (pessoa != null && pessoa.discordId() != null) {
                mensagem.marcar(pessoa.discordId());
            }
        }
        notifier.enviar(Canal.PUBLICO, mensagem.build());
    }

    private String link(String caminho) {
        return publicUrl.isEmpty() ? null : publicUrl + caminho;
    }
}
