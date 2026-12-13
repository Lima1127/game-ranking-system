-- Awards do Reviradao: "Categorias da Comunidade", votadas pelos proprios jogadores no site.
-- As outras categorias do Awards sao calculadas na hora a partir dos registros (AwardsCalculator).

-- Categorias que a equipe cria para a votacao (ex.: Jogo do Ano, Melhor Momento).
CREATE TABLE community_award_categories (
  id UUID PRIMARY KEY,
  edition_id UUID NOT NULL REFERENCES editions(id) ON DELETE CASCADE,
  ordem INT NOT NULL,
  emoji VARCHAR(16) NOT NULL,
  titulo VARCHAR(80) NOT NULL,
  -- Opcoes de voto separadas por quebra de linha (jogadores, jogos, momentos...).
  opcoes TEXT NOT NULL
);

CREATE INDEX idx_community_award_categories_edition ON community_award_categories(edition_id, ordem);

-- Um voto por jogador em cada categoria (pode trocar enquanto a votacao estiver aberta).
-- Ninguem ve em quem cada um votou: a tela so mostra a contagem.
CREATE TABLE community_award_votes (
  id UUID PRIMARY KEY,
  category_id UUID NOT NULL REFERENCES community_award_categories(id) ON DELETE CASCADE,
  user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  opcao VARCHAR(120) NOT NULL,
  voted_at TIMESTAMPTZ NOT NULL,
  UNIQUE (category_id, user_id)
);

-- Votacao aberta ou fechada, por edicao.
CREATE TABLE community_award_voting (
  edition_id UUID PRIMARY KEY REFERENCES editions(id) ON DELETE CASCADE,
  aberta BOOLEAN NOT NULL,
  atualizado_em TIMESTAMPTZ NOT NULL
);
