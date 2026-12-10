-- Vinculo da conta do Reviradao com uma conta do Discord (botao "Conectar Discord", OAuth2 do Discord).
-- Guardamos so o ID publico e o nome de usuario do Discord: nenhum token fica salvo.
-- O ID e texto: tem ate 20 digitos e perderia precisao no JavaScript.
ALTER TABLE users
ADD COLUMN discord_user_id VARCHAR(25),
ADD COLUMN discord_username VARCHAR(100),
ADD COLUMN discord_linked_at TIMESTAMPTZ,
-- O jogador pode desligar as marcacoes (@nome) sem desvincular.
ADD COLUMN discord_mentions BOOLEAN NOT NULL DEFAULT TRUE;

-- Uma conta do Discord so pode estar ligada a uma conta do Reviradao.
CREATE UNIQUE INDEX uq_users_discord_user_id ON users (discord_user_id) WHERE discord_user_id IS NOT NULL;

-- Mesmo esquema do vinculo com a Steam: codigo aleatorio de uso unico (guardado so como hash)
-- que vai e volta pelo Discord e prova qual usuario logado iniciou o vinculo.
CREATE TABLE discord_link_requests (
  id UUID PRIMARY KEY,
  user_id UUID NOT NULL REFERENCES users(id) ON DELETE CASCADE,
  state_hash VARCHAR(64) NOT NULL UNIQUE,
  created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
  expires_at TIMESTAMPTZ NOT NULL,
  used_at TIMESTAMPTZ
);

CREATE INDEX idx_discord_link_requests_user ON discord_link_requests(user_id);
