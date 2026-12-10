package com.gameranking.repository;

import com.gameranking.domain.model.DiscordLinkRequest;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface DiscordLinkRequestRepository extends JpaRepository<DiscordLinkRequest, UUID> {

    Optional<DiscordLinkRequest> findByStateHash(String stateHash);

    List<DiscordLinkRequest> findAllByUserIdAndUsedAtIsNull(UUID userId);
}
