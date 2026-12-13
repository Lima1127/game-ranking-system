package com.gameranking.repository;

import com.gameranking.domain.model.EditionRetrospective;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface EditionRetrospectiveRepository extends JpaRepository<EditionRetrospective, UUID> {
}
