package com.gameranking.notification;

import com.gameranking.service.RotativeSteamListService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.task.TaskExecutor;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * Lista Rotativa trimestral (decidido em 13/12/2026): em janeiro, abril, julho e outubro o portal
 * sorteia uma lista nova da Steam sozinho (e avisa no Discord, como no sorteio da equipe).
 * <ul>
 *   <li>Confere todo dia de madrugada E sempre que o servidor liga: no Render gratis o servidor dorme,
 *       entao o sorteio sai assim que ele acordar, mesmo que tenha perdido a madrugada do dia 1o.</li>
 *   <li>Se a equipe ja sorteou uma lista neste trimestre, nada acontece.</li>
 *   <li>O sorteio consulta a Steam (alguns segundos): roda em segundo plano, sem atrasar o servidor.</li>
 * </ul>
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class RotativeQuarterJob {

    static final ZoneId BRASILIA = ZoneId.of("America/Sao_Paulo");

    private final RotativeSteamListService rotativeSteamListService;
    private final TaskExecutor taskExecutor;
    private final AtomicBoolean rodando = new AtomicBoolean(false);

    @EventListener(ApplicationReadyEvent.class)
    public void aoLigar() {
        taskExecutor.execute(this::conferir);
    }

    @Scheduled(cron = "${app.rotative.quarter-cron:0 10 0 * * *}", zone = "America/Sao_Paulo")
    public void conferir() {
        if (!rodando.compareAndSet(false, true)) {
            return;
        }
        try {
            if (rotativeSteamListService.sortearListaDoTrimestreSeFaltar(LocalDate.now(BRASILIA))) {
                log.info("Lista rotativa do trimestre sorteada automaticamente.");
            }
        } catch (RuntimeException ex) {
            // Steam fora do ar, banco dormindo...: tenta de novo na proxima conferencia.
            log.warn("Sorteio automatico da lista rotativa nao aconteceu agora: {}", ex.getMessage());
        } finally {
            rodando.set(false);
        }
    }
}
