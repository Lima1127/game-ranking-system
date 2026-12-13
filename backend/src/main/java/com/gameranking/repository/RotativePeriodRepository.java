package com.gameranking.repository;

import com.gameranking.domain.model.RotativePeriod;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface RotativePeriodRepository extends JpaRepository<RotativePeriod, UUID> {

    boolean existsByEditionIdAndPeriodo(UUID editionId, String periodo);
}
