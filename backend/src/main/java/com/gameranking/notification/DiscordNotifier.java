package com.gameranking.notification;

import com.gameranking.domain.enums.UserRole;
import com.gameranking.domain.model.User;
import com.gameranking.repository.UserRepository;
import jakarta.annotation.PreDestroy;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.TransactionDefinition;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.function.Supplier;

/**
 * Despachante das notificacoes do Discord.
 * <ul>
 *   <li>So envia DEPOIS que a acao foi salva no banco (se algo der errado e a acao for desfeita,
 *       nenhuma mensagem sai).</li>
 *   <li>Envia em segundo plano, uma por vez e na ordem: quem clicou no botao nao espera o Discord.</li>
 *   <li>Canal sem webhook configurado = desligado (nada e feito).</li>
 *   <li>No canal da administracao, os avisos com {@code chamarFundadores} marcam so os Fundadores do
 *       Reviradao que vincularam o Discord e deixaram as marcacoes ligadas.</li>
 * </ul>
 */
@Slf4j
@Component
public class DiscordNotifier {

    public enum Canal { ADMIN, PUBLICO }

    private final DiscordWebhookClient client;
    private final TransactionTemplate leitura;
    private final String webhookAdmin;
    private final String webhookPublico;
    private final UserRepository userRepository;
    // Uma fila so: as mensagens chegam na ordem em que as acoes aconteceram.
    private final ExecutorService fila = Executors.newSingleThreadExecutor(runnable -> {
        Thread thread = new Thread(runnable, "discord-notificacoes");
        thread.setDaemon(true);
        return thread;
    });

    public DiscordNotifier(
            DiscordWebhookClient client,
            PlatformTransactionManager transactionManager,
            @Value("${app.discord.admin-webhook-url:}") String webhookAdmin,
            @Value("${app.discord.public-webhook-url:}") String webhookPublico,
            UserRepository userRepository
    ) {
        this.client = client;
        this.leitura = new TransactionTemplate(transactionManager);
        this.leitura.setPropagationBehavior(TransactionDefinition.PROPAGATION_REQUIRES_NEW);
        this.leitura.setReadOnly(true);
        this.webhookAdmin = webhookAdmin;
        this.webhookPublico = webhookPublico;
        this.userRepository = userRepository;
    }

    public boolean ativo(Canal canal) {
        String url = url(canal);
        return url != null && !url.isBlank();
    }

    /** Mensagem ja pronta. */
    public void enviar(Canal canal, DiscordMessage mensagem) {
        enviarDepois(canal, () -> Optional.of(mensagem));
    }

    /**
     * A mensagem e montada so depois de salvar, ja em segundo plano e com uma leitura nova do banco
     * (ex.: pontos de um registro depois do recalculo). Optional vazio = nada a enviar.
     */
    public void enviarDepois(Canal canal, Supplier<Optional<DiscordMessage>> montar) {
        enviarVariasDepois(canal, () -> montar.get().map(List::of).orElse(List.of()));
    }

    /** Igual ao enviarDepois, mas a montagem pode gerar varias mensagens (enviadas na ordem). */
    public void enviarVariasDepois(Canal canal, Supplier<List<DiscordMessage>> montar) {
        if (!ativo(canal)) {
            return;
        }
        Runnable tarefa = () -> fila.execute(() -> {
            try {
                List<DiscordMessage> mensagens = leitura.execute(status -> {
                    List<DiscordMessage> montadas = montar.get();
                    return canal == Canal.ADMIN ? marcarFundadores(montadas, this::idsDosFundadores) : montadas;
                });
                if (mensagens != null) {
                    mensagens.forEach(m -> client.enviar(url(canal), m));
                }
            } catch (RuntimeException ex) {
                log.warn("Notificacao do Discord ({}) nao enviada: {}", canal, ex.getMessage());
            }
        });

        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
                @Override
                public void afterCommit() {
                    tarefa.run();
                }
            });
        } else {
            tarefa.run();
        }
    }

    /**
     * Acrescenta os Fundadores aos marcados das mensagens que pedem ({@code chamarFundadores}). Os IDs
     * so sao buscados se alguma mensagem precisar.
     */
    static List<DiscordMessage> marcarFundadores(List<DiscordMessage> mensagens, Supplier<List<String>> fundadores) {
        if (mensagens == null || mensagens.stream().noneMatch(DiscordMessage::chamarFundadores)) {
            return mensagens;
        }
        List<String> ids = fundadores.get();
        return mensagens.stream()
                .map(m -> m.chamarFundadores() ? m.toBuilder().marcados(ids).build() : m)
                .toList();
    }

    /** IDs do Discord dos Fundadores ativos que vincularam a conta e deixaram as marcacoes ligadas. */
    private List<String> idsDosFundadores() {
        return userRepository.findAllByRoleAndActiveTrue(UserRole.FUNDADOR).stream()
                .map(User::discordMentionId)
                .filter(Objects::nonNull)
                .toList();
    }

    private String url(Canal canal) {
        return canal == Canal.ADMIN ? webhookAdmin : webhookPublico;
    }

    @PreDestroy
    void encerrar() {
        fila.shutdown();
    }
}
