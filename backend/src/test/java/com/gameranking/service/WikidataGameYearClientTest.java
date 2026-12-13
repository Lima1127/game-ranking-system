package com.gameranking.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

class WikidataGameYearClientTest {

    private final ObjectMapper json = new ObjectMapper();

    // Recorte real da resposta da Wikidata para Super Mario 64 (Q216995) + um item que nao e jogo.
    private static final String ITENS = """
            {"entities": {
              "Q216995": {
                "labels": {"en": {"value": "Super Mario 64"}},
                "descriptions": {"pt-br": {"value": "jogo eletrônico de 1996"}, "en": {"value": "1996 video game"}},
                "claims": {
                  "P31": [{"mainsnak": {"datavalue": {"value": {"id": "Q7889"}}}}],
                  "P577": [
                    {"mainsnak": {"datavalue": {"value": {"time": "+1996-09-29T00:00:00Z"}}}},
                    {"mainsnak": {"datavalue": {"value": {"time": "+1996-06-23T00:00:00Z"}}}},
                    {"mainsnak": {"datavalue": {"value": {"time": "+1997-03-01T00:00:00Z"}}}}
                  ]
                }
              },
              "Q999": {
                "labels": {"en": {"value": "Super Mario 64 (soundtrack)"}},
                "claims": {
                  "P31": [{"mainsnak": {"datavalue": {"value": {"id": "Q482994"}}}}],
                  "P577": [{"mainsnak": {"datavalue": {"value": {"time": "+1996-01-01T00:00:00Z"}}}}]
                }
              },
              "Q555": {
                "labels": {"en": {"value": "Super Mario 64 DS"}},
                "claims": {"P31": [{"mainsnak": {"datavalue": {"value": {"id": "Q7889"}}}}]}
              }
            }}
            """;

    @Test
    void ficaSoComJogosComDataEUsaOLancamentoMaisAntigo() throws Exception {
        JsonNode itens = json.readTree(ITENS);

        List<WikidataGameYearClient.Sugestao> sugestoes = WikidataGameYearClient.sugestoes(List.of("Q999", "Q216995", "Q555"), itens);

        assertThat(sugestoes).hasSize(1);
        WikidataGameYearClient.Sugestao mario = sugestoes.get(0);
        assertThat(mario.nome()).isEqualTo("Super Mario 64");
        assertThat(mario.descricao()).isEqualTo("jogo eletrônico de 1996");
        assertThat(mario.ano()).isEqualTo(1996);
        assertThat(mario.link()).isEqualTo("https://www.wikidata.org/wiki/Q216995");
    }

    @Test
    void semResultadoNaoQuebra() throws Exception {
        assertThat(WikidataGameYearClient.sugestoes(List.of("Q1"), json.readTree("{\"entities\":{}}"))).isEmpty();
        assertThat(new WikidataGameYearClient().sugerirAno("  ")).isEmpty();
    }
}
