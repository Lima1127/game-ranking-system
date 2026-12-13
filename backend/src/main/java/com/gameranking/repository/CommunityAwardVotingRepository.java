package com.gameranking.repository;

import com.gameranking.domain.model.CommunityAwardVoting;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CommunityAwardVotingRepository extends JpaRepository<CommunityAwardVoting, UUID> {

    List<CommunityAwardVoting> findAllByAbertaTrue();
}
