-- Retrospectiva publica da edicao (decidido em 13/12/2026). A equipe publica depois da cerimonia
-- do Awards: o portal guarda uma "foto" congelada da edicao (numeros, podio, vencedores, galeria de
-- jogos e o "Meu ano" de cada jogador), em JSON. Mudancas posteriores nos registros nao alteram a foto
-- (a equipe pode publicar de novo para atualizar).
CREATE TABLE edition_retrospectives (
  edition_id UUID PRIMARY KEY REFERENCES editions(id) ON DELETE CASCADE,
  dados TEXT NOT NULL,
  publicada_em TIMESTAMPTZ NOT NULL,
  publicada_por VARCHAR(120) NOT NULL
);
