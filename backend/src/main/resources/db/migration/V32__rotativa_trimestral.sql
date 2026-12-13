-- Lista Rotativa por trimestre (decidido em 13/12/2026): uma lista nova em janeiro, abril, julho e
-- outubro, sorteada automaticamente da Steam. Cada sorteio (automatico ou feito pela equipe) fica
-- registrado aqui com o trimestre; assim o portal sabe se a lista do trimestre ja foi sorteada.
CREATE TABLE rotative_periods (
  id UUID PRIMARY KEY,
  edition_id UUID NOT NULL REFERENCES editions(id) ON DELETE CASCADE,
  -- Ex.: "2027-T1" (jan-mar), "2027-T2" (abr-jun), "2027-T3" (jul-set), "2027-T4" (out-dez).
  periodo VARCHAR(7) NOT NULL,
  automatico BOOLEAN NOT NULL,
  sorteado_em TIMESTAMPTZ NOT NULL,
  UNIQUE (edition_id, periodo)
);

-- O trimestre atual da edicao ativa conta como ja sorteado: o sorteio automatico so comeca no
-- proximo trimestre (sem trocar a lista de surpresa no dia em que esta versao entrar no ar).
INSERT INTO rotative_periods (id, edition_id, periodo, automatico, sorteado_em)
SELECT gen_random_uuid(), id,
       to_char(CURRENT_DATE, 'YYYY') || '-T' || (((EXTRACT(MONTH FROM CURRENT_DATE)::int - 1) / 3) + 1),
       FALSE, NOW()
FROM editions
WHERE active = TRUE;
