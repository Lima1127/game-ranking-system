package com.gameranking.domain.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.OffsetDateTime;
import java.util.UUID;

/** Retrospectiva publicada de uma edicao: "foto" congelada em JSON (ver RetrospectivaService). */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "edition_retrospectives")
public class EditionRetrospective {

    @Id
    @Column(name = "edition_id")
    private UUID editionId;

    @Column(nullable = false, columnDefinition = "TEXT")
    private String dados;

    @Column(name = "publicada_em", nullable = false)
    private OffsetDateTime publicadaEm;

    @Column(name = "publicada_por", nullable = false, length = 120)
    private String publicadaPor;
}
