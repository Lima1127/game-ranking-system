# Notificações no Discord

O portal avisa no Discord o que acontece no Reviradão. Ele usa **webhooks**: um endereço secreto de
um canal, para onde o servidor manda mensagens. Não precisa de bot hospedado nem de programa extra.

Cada canal é independente: sem o webhook configurado, aquele canal fica desligado.

## O que é enviado

### Canal da administração (`DISCORD_ADMIN_WEBHOOK_URL`)

| Aviso | Quando | Marca os Fundadores? |
|---|---|---|
| 📥 Novo pedido para aprovar | jogador envia um registro (inclui coop e Hype) | sim |
| 🔁 Pedido de atualização para aprovar | jogador pede para alterar um registro aprovado | sim |
| 🎯 Obrigação para revisar | jogador envia obrigação para revisão | sim |
| 🔑 Pedido de código de senha | alguém usa "Esqueci minha senha" | sim |
| ↩️ Pedido retirado | o jogador cancela o próprio pedido (registro ou atualização) ainda pendente | não |
| ⏰ Tem gente esperando a equipe | todo dia às **12h** (Brasília), se houver pedido parado há mais de 24h | sim |
| 🗑️ Registro / histórico excluído | admin exclui um registro | sim |
| 🛡️ Cargo alterado | mudança de cargo de alguém | sim |
| 🧮 Pontos recalculados | recálculo da edição | sim |
| 🗓️ Virada de edição | Fundador faz a virada | sim |

No canal da administração, **só os Fundadores** (cargo Fundador no site) são marcados. Para isso, cada
Fundador precisa ter clicado em **Conectar Discord** no Menu e deixado as **marcações ligadas**. Admins e
Co-fundadores continuam vendo os avisos no canal, mas não são marcados.

### Canal público (`DISCORD_PUBLIC_WEBHOOK_URL`)

| Aviso | Quando | Marca (@) quem? |
|---|---|---|
| 🏁 Fulano zerou X! / 🏆 platinou / 🔥 participou do Hype | pedido aprovado: pontos, regras (🚀🐶🔄...), horas, capa da Steam e obrigação cumprida | quem teve o pedido aprovado |
| 👑 Assumiu a liderança / 📈 Mudança no pódio | novo líder, ou alguém entrou no top 3 | ninguém |
| ⚔️ Ultrapassagem no ranking | alguém ganhou pontos e passou outros jogadores (qualquer posição; empatar não conta) | quem foi ultrapassado |
| 🎯 Nova obrigação | alguém obriga outro jogador a zerar um jogo | quem recebeu a obrigação |
| 🚫 Obrigação cancelada | quem deu a obrigação cancela antes de ela acabar (ninguém perde pontos) | quem tinha recebido |
| ❌ Pedido cancelado | a **equipe** cancela um pedido (registro ou atualização) de alguém | o dono do pedido |
| ✅ Obrigação aceita | o jogador aceita a obrigação | quem deu a obrigação |
| ❌ Recusou / 🏳️ Desistiu / 🌓 Entregou pela metade | obrigação recusada (−3), abandonada (−3) ou parcial (−1) | quem deu a obrigação |
| 🎲 Lista rotativa sorteada | nova rodada da lista (sorteio da Steam, automático a cada trimestre, ou pelo arquivo-base), com os jogos | ninguém |
| 🔄 Troca na lista rotativa | a equipe troca um jogo da lista por outro | ninguém |
| 🗓️ Edição encerrada | virada de edição, com campeão, pódio e a nova edição | ninguém |
| 🗳️ Votação do Awards aberta | a equipe abre a votação das Categorias da Comunidade | ninguém |
| 📜 Retrospectiva no ar | a equipe publica a retrospectiva da edição | ninguém |

**Marcações (@):** só são marcados os jogadores que clicaram em **Conectar Discord** no Menu e deixaram
as **marcações ligadas**. Quem não conectou aparece só pelo nome. Para a marcação notificar, a pessoa
precisa estar no servidor do Discord e enxergar o canal.

## Como ligar (passo a passo)

### 1. Criar os canais e os webhooks no Discord

Precisa ter permissão de **Gerenciar webhooks** no servidor.

1. Crie (ou escolha) dois canais. Sugestão: `#equipe-reviradao` (privado, só a equipe) e `#reviradao` (todos).
2. No canal da equipe: **engrenagem do canal (Editar canal) → Integrações → Webhooks → Novo webhook**.
3. Dê um nome (ex.: "Reviradão") e, se quiser, uma foto. Clique em **Copiar URL do webhook**.
4. Repita no canal público.

> ⚠️ **A URL do webhook é um segredo.** Quem tiver ela consegue postar no canal. Não coloque no Git
> nem mande em grupo. Se vazar: apague o webhook no Discord e crie outro.

### 2. Marcar os Fundadores nos avisos da administração

Não precisa configurar nada no Render: o site marca quem tem o cargo **Fundador**. Cada Fundador só
precisa conectar o Discord (passo 3) e deixar as marcações ligadas.

O bot nunca marca `@everyone`, cargos do Discord nem pessoas fora dessa lista.

> A variável `DISCORD_STAFF_ROLE_ID` (cargo da equipe) não é mais usada e pode ser apagada do Render.

### 3. (Opcional) Botão "Conectar Discord" para marcar os jogadores

É um "aplicativo" no portal de desenvolvedores do Discord. Ele só serve para o jogador provar quem
ele é no Discord (permissão `identify`). Não é um bot e não precisa entrar no servidor.

1. Acesse https://discord.com/developers/applications e clique em **New Application**. Dê o nome "Reviradão".
2. No menu da esquerda, **OAuth2**:
   - Copie o **Client ID**.
   - Em **Client Secret**, clique em **Reset Secret** e copie. Ele só aparece uma vez.
   - Em **Redirects**, clique em **Add Redirect** e cole **exatamente**
     `https://<endereço-do-site>/api/v1/discord/callback`. Use o mesmo começo do `APP_PUBLIC_URL`,
     por exemplo `https://reviradao.onrender.com/api/v1/discord/callback`. Salve.
3. O Client ID vai em `DISCORD_CLIENT_ID` e o Client Secret em `DISCORD_CLIENT_SECRET` (passo 4).

> ⚠️ **O Client Secret é um segredo**, como uma senha. Se vazar: **Reset Secret** no portal e troque no Render.

Sem essas duas variáveis, o botão "Conectar Discord" simplesmente não aparece no Menu.

### 4. Colocar no Render

No Render: **serviço → Environment → Add Environment Variable**:

| Nome | Valor |
|---|---|
| `DISCORD_ADMIN_WEBHOOK_URL` | URL do webhook do canal da equipe |
| `DISCORD_PUBLIC_WEBHOOK_URL` | URL do webhook do canal público |
| `DISCORD_CLIENT_ID` | (opcional) Client ID do aplicativo, para o botão "Conectar Discord" |
| `DISCORD_CLIENT_SECRET` | (opcional) Client Secret do aplicativo |

Salve. O serviço reinicia sozinho. Confira se `APP_PUBLIC_URL` também está preenchido: é ele que faz
os títulos das mensagens virarem links para o site.

### 5. Testar

Envie um pedido de registro qualquer: em poucos segundos aparece "📥 Novo pedido para aprovar" no
canal da equipe. Se não aparecer, procure por `Discord` nos **Logs** do Render.

Para o vínculo: no **Menu**, clique em **Conectar Discord → Continuar para o Discord → Autorizar**.
Você volta para o Menu com "Discord conectado!". Se aparecer erro, confira se o Redirect do passo 3
está idêntico ao endereço do site.

## Bom saber

- **O site nunca trava por causa do Discord.** As mensagens saem em segundo plano, depois que a ação
  foi salva. Se o Discord estiver fora, o aviso se perde (fica só uma linha no log) e o portal segue normal.
- **Lembrete das 12h e o Render gratuito:** o servidor dorme após 15 min sem visitas. Dormindo, o
  lembrete não sai. Para ele funcionar todo dia, use o "ping" de [deploy.md](deploy.md#evitar-a-espera-de-1-minuto-opcional).
- **Pódio e ultrapassagens depois de reiniciar:** ao ligar, o servidor lê o ranking atual do banco sem
  avisar nada. Só mudanças a partir daí geram aviso.
- **O que o portal guarda do Discord:** só o ID e o @usuário. Nenhum token ou senha é salvo. Desconectar
  apaga os dois.
- **Coop:** cada jogador do grupo é aprovado separadamente, então cada um ganha sua mensagem de "zerou".

## Para programadores

- Código em `backend/src/main/java/com/gameranking/notification/`.
  - `PortalNotifications`: decide o que vira mensagem e o texto (o "cérebro" do bot).
  - `DiscordNotifier`: envia depois do commit, em uma fila única (mantém a ordem).
  - `PodiumWatcher`: guarda a foto do ranking e compara (pódio e ultrapassagens).
  - `DiscordOAuthClient` + `service/DiscordAccountService`: botão "Conectar Discord" (mesmo esquema do
    vínculo com a Steam: código de uso único de 10 minutos, guardado só como hash).
  - Para marcar alguém num aviso novo, passe `DiscordMessage.Pessoa.de(user)`: ela já respeita quem
    desligou as marcações.
  - `PendingReminderJob`: lembrete diário (`app.discord.reminder-cron`).
- Quase todos os avisos da administração saem do `AdminAuditLogService`: uma ação nova registrada
  no log pode ganhar aviso só adicionando o código em `PortalNotifications.mensagemParaAdministracao`.
- Os nomes e emojis das regras ficam em `PortalNotifications.REGRAS` e precisam acompanhar
  `reviradao/src/data/scoringRules.js`.
