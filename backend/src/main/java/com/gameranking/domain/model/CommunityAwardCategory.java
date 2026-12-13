package com.gameranking.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.Arrays;
import java.util.List;
import java.util.UUID;

/** Categoria da Comunidade do Awards: os jogadores votam numa das opcoes (ver AwardsVotingService). */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "community_award_categories")
public class CommunityAwardCategory {

    @Id
    private UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "edition_id")
    private Edition edition;

    @Column(nullable = false)
    private Integer ordem;

    @Column(nullable = false, length = 16)
    private String emoji;

    @Column(nullable = false, length = 80)
    private String titulo;

    /** Opcoes separadas por quebra de linha. */
    @Column(nullable = false, columnDefinition = "TEXT")
    private String opcoes;

    public List<String> listaDeOpcoes() {
        return opcoes == null || opcoes.isBlank() ? List.of() : Arrays.asList(opcoes.split("\n"));
    }
}
