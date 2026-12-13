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

import java.time.OffsetDateTime;
import java.util.UUID;

/** Voto de um jogador numa Categoria da Comunidade (um por categoria). */
@Getter
@Setter
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Entity
@Table(name = "community_award_votes")
public class CommunityAwardVote {

    @Id
    private UUID id;

    @ManyToOne(optional = false)
    @JoinColumn(name = "category_id")
    private CommunityAwardCategory category;

    @ManyToOne(optional = false)
    @JoinColumn(name = "user_id")
    private User user;

    @Column(nullable = false, length = 120)
    private String opcao;

    @Column(name = "voted_at", nullable = false)
    private OffsetDateTime votedAt;
}
