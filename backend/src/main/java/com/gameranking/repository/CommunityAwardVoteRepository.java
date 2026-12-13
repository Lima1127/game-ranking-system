package com.gameranking.repository;

import com.gameranking.domain.model.CommunityAwardVote;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface CommunityAwardVoteRepository extends JpaRepository<CommunityAwardVote, UUID> {

    List<CommunityAwardVote> findAllByCategoryEditionId(UUID editionId);

    Optional<CommunityAwardVote> findByCategoryIdAndUserId(UUID categoryId, UUID userId);

    List<CommunityAwardVote> findAllByCategoryIdAndOpcaoNotIn(UUID categoryId, List<String> opcoes);

    /** Quantas pessoas diferentes ja votaram em pelo menos uma categoria da edicao. */
    @Query("select count(distinct v.user.id) from CommunityAwardVote v where v.category.edition.id = :editionId")
    long countVotantes(UUID editionId);
}
