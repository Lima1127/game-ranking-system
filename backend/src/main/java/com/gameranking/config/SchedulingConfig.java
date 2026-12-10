package com.gameranking.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Liga as tarefas agendadas (ex.: lembrete diario de pendencias no Discord). */
@Configuration
@EnableScheduling
public class SchedulingConfig {
}
