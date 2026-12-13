package com.gameranking.service;

import com.gameranking.common.exception.BusinessException;
import com.gameranking.domain.model.Game;
import com.gameranking.repository.UserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.UUID;

/**
 * Sugestoes de ano de lancamento para jogos fora da Steam (Wikidata). So a equipe pede e confirma:
 * o ano escolhido e gravado pelo mesmo caminho de sempre (GameService.updateReleaseYear, com log).
 */
@Service
@RequiredArgsConstructor
public class GameYearSuggestionService {

    private final GameService gameService;
    private final UserRepository userRepository;
    private final WikidataGameYearClient wikidata;

    public List<WikidataGameYearClient.Sugestao> sugerir(UUID requesterId, UUID gameId) {
        boolean equipe = userRepository.findById(requesterId).map(u -> u.getRole().isStaff()).orElse(false);
        if (!equipe) {
            throw new BusinessException("Apenas a equipe pode buscar o ano de lancamento");
        }
        Game game = gameService.getById(gameId);
        return wikidata.sugerirAno(game.getName());
    }
}
