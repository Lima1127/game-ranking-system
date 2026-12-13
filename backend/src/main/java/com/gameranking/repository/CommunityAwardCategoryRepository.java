package com.gameranking.repository;

import com.gameranking.domain.model.CommunityAwardCategory;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.UUID;

public interface CommunityAwardCategoryRepository extends JpaRepository<CommunityAwardCategory, UUID> {

    List<CommunityAwardCategory> findAllByEditionIdOrderByOrdemAsc(UUID editionId);
}
