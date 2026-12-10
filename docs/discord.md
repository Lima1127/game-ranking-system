# Notificações no Discord

O portal avisa no Discord o que acontece no Reviradão. Ele usa **webhooks**: um endereço secreto de
um canal, para onde o servidor manda mensagens. Não precisa de bot hospedado nem de programa extra.

Cada canal é independente: sem o webhook configurado, aquele canal fica desligado.

## O que é enviado

### Canal da administração (`DISCORD_ADMIN_WEBHOOK_URL`)

| Aviso | Quando | Marca a equipe? |
|---|---|---|
| 📥 Novo pedido para aprovar | jogador envia um registro (inclui coop e Hype) | sim |
| 🔁 Pedido de atualização para aprovar | jogador pede para alterar um registro aprovado | sim |
| 🎯 Obrigação para revisar | jogador envia obrigação para revisão | sim |
| 🔑 Pedido de código de senha | alguém usa "Esqueci minha senha" | sim |
| ⏰ Tem gente esperando a equipe | todo dia às **12h** (Brasília), se houver pedido parado há mais de 24h | sim |
| 🗑️ Registro / histórico excluído | admin exclui um registro | não |
| 🛡️ Cargo alterado | mudança de cargo de alguém | não |
| 🧮 Pontos recalculados | recálculo da edição | não |
| 🗓️ Virada de edição | Fundador faz a virada | não |

### Canal público (`DISCORD_PUBLIC_WEBHOOK_URL`)

| Aviso | Quando |
|---|---|
| 🏁 Fulano zerou X! / 🏆 platinou / 🔥 participou do Hype | pedido aprovado: pontos, regras (🚀🐶🔄...), horas, capa da Steam e obrigação cumprida |
| 👑 Assumiu a liderança / 📈 Mudança no pódio | novo líder, ou alguém entrou no top 3 |
| 🎯 Nova obrigação | alguém obriga outro jogador a zerar um jogo |
| ❌ Recusou / 🏳️ Desistiu / 🌓 Entregou pela metade | obrigação recusada (−3), abandonada (−3) ou parcial (−1) |
| 🎲 Lista rotativa sorteada | nova rodada da lista, com os jogos |
| 🗓️ Edição encerrada | virada de edição, com campeão, pódio e a nova edição |

## Como ligar (passo a passo)

### 1. Criar os canais e os webhooks no Discord

Precisa ter permissão de **Gerenciar webhooks** no servidor.

1. Crie (ou escolha) dois canais. Sugestão: `#equipe-reviradao` (privado, só a equipe) e `#reviradao` (todos).
2. No canal da equipe: **engrenagem do canal (Editar canal) → Integrações → Webhooks → Novo webhook**.
3. Dê um nome (ex.: "Reviradão") e, se quiser, uma foto. Clique em **Copiar URL do webhook**.
4. Repita no canal público.

> ⚠️ **A URL do webhook é um segredo.** Quem tiver ela consegue postar no canal. Não coloque no Git
> nem mande em grupo. Se vazar: apague o webhook no Discord e crie outro.

### 2. (Opcional) Marcar a equipe nos pedidos

1. No Discord: **Configurações de usuário → Avançado → Modo desenvolvedor** (ligar).
2. **Configurações do servidor → Cargos →** clique com o botão direito no cargo da equipe **→ Copiar ID do cargo**.
3. Esse número vai em `DISCORD_STAFF_ROLE_ID`.

O bot só consegue marcar esse cargo. Ele nunca marca `@everyone` nem outras pessoas.

### 3. Colocar no Render

No Render: **serviço → Environment → Add Environment Variable**:

| Nome | Valor |
|---|---|
| `DISCORD_ADMIN_WEBHOOK_URL` | URL do webhook do canal da equipe |
| `DISCORD_PUBLIC_WEBHOOK_URL` | URL do webhook do canal público |
| `DISCORD_STAFF_ROLE_ID` | (opcional) ID do cargo da equipe |

Salve. O serviço reinicia sozinho. Confira se `APP_PUBLIC_URL` também está preenchido: é ele que faz
os títulos das mensagens virarem links para o site.

### 4. Testar

Envie um pedido de registro qualquer: em poucos segundos aparece "📥 Novo pedido para aprovar" no
canal da equipe. Se não aparecer, procure por `Discord` nos **Logs** do Render.

## Bom saber

- **O site nunca trava por causa do Discord.** As mensagens saem em segundo plano, depois que a ação
  foi salva. Se o Discord estiver fora, o aviso se perde (fica só uma linha no log) e o portal segue normal.
- **Lembrete das 12h e o Render gratuito:** o servidor dorme após 15 min sem visitas. Dormindo, o
  lembrete não sai. Para ele funcionar todo dia, use o "ping" de [deploy.md](deploy.md#evitar-a-espera-de-1-minuto-opcional).
- **Pódio depois de reiniciar:** ao ligar, o servidor lê o pódio atual do banco sem avisar nada. Só
  mudanças a partir daí geram aviso.
- **Coop:** cada jogador do grupo é aprovado separadamente, então cada um ganha sua mensagem de "zerou".

## Para programadores

- Código em `backend/src/main/java/com/gameranking/notification/`.
  - `PortalNotifications`: decide o que vira mensagem e o texto (o "cérebro" do bot).
  - `DiscordNotifier`: envia depois do commit, em uma fila única (mantém a ordem).
  - `PodiumWatcher`: guarda a foto do pódio e compara.
  - `PendingReminderJob`: lembrete diário (`app.discord.reminder-cron`).
- Quase todos os avisos da administração saem do `AdminAuditLogService`: uma ação nova registrada
  no log pode ganhar aviso só adicionando o código em `PortalNotifications.mensagemParaAdministracao`.
- Os nomes e emojis das regras ficam em `PortalNotifications.REGRAS` e precisam acompanhar
  `reviradao/src/data/scoringRules.js`.
