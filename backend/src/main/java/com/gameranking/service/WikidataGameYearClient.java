package com.gameranking.service;

import com.fasterxml.jackson.databind.JsonNode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.util.UriComponentsBuilder;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;

/**
 * Ano de lancamento de jogos que nao estao na Steam (ex.: Super Mario 64), pela Wikidata: a base de
 * dados aberta da Wikipedia. Gratuita e sem chave. Devolve SUGESTOES: a equipe confirma, porque nomes
 * parecidos podem trazer o jogo errado.
 *
 * 1. Procura itens pelo nome (wbsearchentities).
 * 2. Le os itens encontrados (wbgetentities) e fica so com o que e jogo eletronico (P31) e tem
 *    data de publicacao (P577). O ano e a data mais antiga (lancamento original).
 */
@Slf4j
@Component
public class WikidataGameYearClient {

    static final String API = "https://www.wikidata.org/w/api.php";
    /** Classes da Wikidata que contam como jogo: jogo eletronico, remake e remaster. */
    static final Set<String> CLASSES_DE_JOGO = Set.of("Q7889", "Q65963104", "Q107636751");
    static final int MAX_SUGESTOES = 5;

    /** Uma sugestao: item da Wikidata, nome, descricao e ano de lancamento. */
    public record Sugestao(String wikidataId, String nome, String descricao, int ano, String link) {
    }

    private final RestClient restClient;

    public WikidataGameYearClient() {
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(5));
        requestFactory.setReadTimeout(Duration.ofSeconds(10));
        this.restClient = RestClient.builder()
                .requestFactory(requestFactory)
                // A Wikimedia pede um User-Agent que identifique o programa.
                .defaultHeader("User-Agent", "ReviradaoBot/1.0 (https://github.com/Lima1127/game-ranking-system)")
                .build();
    }

    /** Sugestoes de ano para o nome do jogo (lista vazia se nada for encontrado ou a Wikidata falhar). */
    public List<Sugestao> sugerirAno(String nomeDoJogo) {
        if (nomeDoJogo == null || nomeDoJogo.isBlank()) {
            return List.of();
        }
        try {
            JsonNode busca = get(UriComponentsBuilder.fromHttpUrl(API)
                    .queryParam("action", "wbsearchentities")
                    .queryParam("search", nomeDoJogo.trim())
                    .queryParam("language", "en")
                    .queryParam("uselang", "pt-br")
                    .queryParam("type", "item")
                    .queryParam("limit", 10)
                    .queryParam("format", "json")
                    .encode(StandardCharsets.UTF_8)
                    .toUriString());
            List<String> ids = new ArrayList<>();
            // Nome e descricao que a busca mostra: reserva para itens sem nome em portugues/ingles.
            java.util.Map<String, String[]> daBusca = new java.util.HashMap<>();
            busca.path("search").forEach(item -> {
                ids.add(item.path("id").asText());
                daBusca.put(item.path("id").asText(), new String[]{item.path("label").asText(""), item.path("description").asText("")});
            });
            if (ids.isEmpty()) {
                return List.of();
            }
            JsonNode itens = get(UriComponentsBuilder.fromHttpUrl(API)
                    .queryParam("action", "wbgetentities")
                    .queryParam("ids", String.join("|", ids))
                    .queryParam("props", "claims|labels|descriptions")
                    .queryParam("languages", "pt-br|pt|en")
                    .queryParam("format", "json")
                    .encode(StandardCharsets.UTF_8)
                    .toUriString());
            return sugestoes(ids, itens).stream()
                    .map(s -> s.nome().isBlank() && daBusca.containsKey(s.wikidataId())
                            ? new Sugestao(s.wikidataId(), daBusca.get(s.wikidataId())[0],
                                    s.descricao().isBlank() ? daBusca.get(s.wikidataId())[1] : s.descricao(), s.ano(), s.link())
                            : s)
                    .toList();
        } catch (RestClientException ex) {
            log.warn("Wikidata nao respondeu para '{}': {}", nomeDoJogo, ex.getMessage());
            return List.of();
        }
    }

    private JsonNode get(String url) {
        JsonNode resposta = restClient.get().uri(java.net.URI.create(url)).retrieve().body(JsonNode.class);
        return resposta == null ? com.fasterxml.jackson.databind.node.MissingNode.getInstance() : resposta;
    }

    /** Monta as sugestoes na ordem da busca (a Wikidata ja poe o mais relevante primeiro). */
    static List<Sugestao> sugestoes(List<String> idsNaOrdem, JsonNode itens) {
        List<Sugestao> resultado = new ArrayList<>();
        for (String id : idsNaOrdem) {
            JsonNode item = itens.path("entities").path(id);
            if (item.isMissingNode() || !ehJogo(item)) {
                continue;
            }
            anoDeLancamento(item).ifPresent(ano -> resultado.add(new Sugestao(
                    id,
                    texto(item.path("labels")),
                    texto(item.path("descriptions")),
                    ano,
                    "https://www.wikidata.org/wiki/" + id)));
            if (resultado.size() >= MAX_SUGESTOES) {
                break;
            }
        }
        return resultado;
    }

    private static boolean ehJogo(JsonNode item) {
        for (JsonNode tipo : item.path("claims").path("P31")) {
            if (CLASSES_DE_JOGO.contains(tipo.path("mainsnak").path("datavalue").path("value").path("id").asText())) {
                return true;
            }
        }
        return false;
    }

    /** Ano da data de publicacao mais antiga ("+1996-06-23T00:00:00Z" -> 1996). */
    static Optional<Integer> anoDeLancamento(JsonNode item) {
        List<Integer> anos = new ArrayList<>();
        for (JsonNode data : item.path("claims").path("P577")) {
            String tempo = data.path("mainsnak").path("datavalue").path("value").path("time").asText("");
            if (tempo.length() >= 5 && tempo.charAt(0) == '+') {
                try {
                    anos.add(Integer.parseInt(tempo.substring(1, tempo.indexOf('-', 1))));
                } catch (RuntimeException ignored) {
                    // data em formato inesperado: ignora
                }
            }
        }
        // Mesma faixa que o servidor aceita ao salvar (UpdateGameReleaseYearRequest: 1970 a 2100).
        return anos.stream().filter(ano -> ano >= 1970 && ano <= 2100).min(Comparator.naturalOrder());
    }

    /** Texto em portugues, se houver; senao em ingles. */
    private static String texto(JsonNode porIdioma) {
        for (String idioma : List.of("pt-br", "pt", "en")) {
            String valor = porIdioma.path(idioma).path("value").asText("");
            if (!valor.isBlank()) {
                return valor;
            }
        }
        return "";
    }
}
