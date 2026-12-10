import { useEffect, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { useSearchParams } from 'react-router-dom';
import { AtSign, Bell, BellOff } from 'lucide-react';
import api from '../services/api';
import JanelaFoco from './JanelaFoco';

const DISCORD_AUTORIZAR = 'https://discord.com/oauth2/authorize';

// Resultado que o backend manda no endereco (?discord=...) ao voltar do Discord.
const MENSAGENS_RETORNO = {
  vinculado: { tipo: 'ok', texto: 'Discord conectado! Agora você é marcado nos avisos do Reviradão.' },
  expirado: { tipo: 'erro', texto: 'O pedido para conectar expirou (vale 10 minutos). Tente de novo.' },
  invalido: { tipo: 'erro', texto: 'A resposta do Discord não pôde ser aceita. Tente de novo pelo botão "Conectar Discord".' },
  cancelado: { tipo: 'erro', texto: 'Conexão com o Discord cancelada.' },
  'nao-confirmado': { tipo: 'erro', texto: 'Não foi possível confirmar com o Discord. Tente de novo em alguns minutos.' },
  'em-uso': { tipo: 'erro', texto: 'Esta conta do Discord já está conectada à conta de outro jogador.' },
};

/** Explica o que acontece antes de mandar a pessoa para o "Autorizar" do Discord. */
function JanelaConectarDiscord({ onFechar }) {
  const iniciar = useMutation({
    mutationFn: async () => {
      const { redirectUrl } = (await api.post('/discord/link/start')).data;
      // Defesa extra: so sai do site se o destino for mesmo a tela oficial do Discord.
      if (!String(redirectUrl || '').startsWith(`${DISCORD_AUTORIZAR}?`)) {
        throw new Error('Endereço do Discord inesperado. Avise um admin.');
      }
      return redirectUrl;
    },
    onSuccess: (redirectUrl) => window.location.assign(redirectUrl),
  });

  return (
    <JanelaFoco titulo="Conectar Discord" largura="max-w-md" onFechar={onFechar}>
      <ul className="space-y-2.5 text-sm text-slate-700 dark:text-slate-200">
        <li>Você vai para o <strong>site oficial do Discord</strong>, nesta mesma aba, e clica em <strong>Autorizar</strong>.</li>
        <li>
          O Reviradão só fica sabendo <strong>quem você é no Discord</strong>. Não lê suas mensagens, não entra em
          servidores e nunca vê sua senha.
        </li>
        <li>
          Depois disso, o bot do Reviradão <strong>marca você (@)</strong> quando: alguém te der uma obrigação (ou
          responder uma que você deu), seu pedido for aprovado e alguém te ultrapassar no ranking.
        </li>
        <li>Você pode desligar as marcações ou desconectar quando quiser.</li>
      </ul>
      {iniciar.error && (
        <p className="mt-4 rounded-lg bg-red-50 px-3 py-2 text-sm text-red-700 dark:bg-red-950/40 dark:text-red-300">{iniciar.error.message}</p>
      )}
      <div className="mt-5 flex justify-end gap-3">
        <button type="button" onClick={onFechar} className="rounded-lg px-4 py-2 text-sm font-bold text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-slate-800">
          Cancelar
        </button>
        <button
          type="button"
          onClick={() => iniciar.mutate()}
          disabled={iniciar.isPending || iniciar.isSuccess}
          className="rounded-lg bg-[#5865F2] px-4 py-2 text-sm font-bold text-white hover:bg-[#4752C4] disabled:opacity-50"
        >
          {iniciar.isPending || iniciar.isSuccess ? 'Abrindo o Discord...' : 'Continuar para o Discord'}
        </button>
      </div>
    </JanelaFoco>
  );
}

/** Situacao do vinculo com o Discord no perfil (tela Menu). Some se o servidor nao tiver o Discord configurado. */
export default function ContaDiscord() {
  const queryClient = useQueryClient();
  const [searchParams, setSearchParams] = useSearchParams();
  const [aviso, setAviso] = useState(null);
  const [conectando, setConectando] = useState(false);

  const { data: status } = useQuery({
    queryKey: ['discord-me'],
    queryFn: async () => (await api.get('/discord/me')).data,
  });

  const atualizar = () => queryClient.invalidateQueries({ queryKey: ['discord-me'] });

  // Volta do Discord: mostra o resultado e tira o ?discord=... do endereco.
  useEffect(() => {
    const retorno = searchParams.get('discord');
    if (!retorno) return;
    setAviso(MENSAGENS_RETORNO[retorno] || MENSAGENS_RETORNO.invalido);
    atualizar();
    const semRetorno = new URLSearchParams(searchParams);
    semRetorno.delete('discord');
    setSearchParams(semRetorno, { replace: true });
    // eslint-disable-next-line react-hooks/exhaustive-deps
  }, [searchParams, setSearchParams]);

  const desconectar = useMutation({
    mutationFn: async () => api.delete('/discord/link'),
    onSuccess: () => {
      setAviso({ tipo: 'ok', texto: 'Discord desconectado.' });
      atualizar();
    },
    onError: (error) => setAviso({ tipo: 'erro', texto: error.message }),
  });

  const marcacoes = useMutation({
    mutationFn: async (enabled) => (await api.put('/discord/mentions', { enabled })).data,
    onSuccess: (novo) => {
      queryClient.setQueryData(['discord-me'], novo);
      setAviso({ tipo: 'ok', texto: novo.marcacoes ? 'Marcações ligadas.' : 'Marcações desligadas: seu nome aparece, mas sem te notificar.' });
    },
    onError: (error) => setAviso({ tipo: 'erro', texto: error.message }),
  });

  // Servidor sem o "Conectar Discord" configurado: nada aparece (e quem ja vinculou continua vendo).
  if (!status || (!status.disponivel && !status.discordUsername)) {
    return null;
  }

  const confirmarDesconexao = () => {
    if (window.confirm('Desconectar seu Discord do Reviradão? Você deixa de ser marcado nos avisos.')) {
      setAviso(null);
      desconectar.mutate();
    }
  };

  return (
    <div className="mt-1.5 text-xs">
      {status.discordUsername ? (
        <span className="inline-flex flex-wrap items-center justify-center gap-x-3 gap-y-1 sm:justify-start">
          <span className="inline-flex items-center gap-1.5 font-bold text-[#5865F2] dark:text-[#8C95FF]">
            <AtSign className="h-3.5 w-3.5" aria-hidden="true" />
            Discord: {status.discordUsername}
          </span>
          <button
            type="button"
            onClick={() => marcacoes.mutate(!status.marcacoes)}
            disabled={marcacoes.isPending}
            title={status.marcacoes ? 'Você é notificado quando o bot te marca. Clique para desligar.' : 'Clique para voltar a ser notificado.'}
            className="inline-flex items-center gap-1 font-bold text-slate-500 hover:text-primary hover:underline disabled:opacity-50 dark:text-slate-400"
          >
            {status.marcacoes ? <Bell className="h-3.5 w-3.5" aria-hidden="true" /> : <BellOff className="h-3.5 w-3.5" aria-hidden="true" />}
            {status.marcacoes ? 'Marcações ligadas' : 'Marcações desligadas'}
          </button>
          <button
            type="button"
            onClick={confirmarDesconexao}
            disabled={desconectar.isPending}
            className="font-bold text-slate-500 hover:text-red-600 hover:underline disabled:opacity-50 dark:text-slate-400 dark:hover:text-red-400"
          >
            Desconectar
          </button>
        </span>
      ) : (
        <button
          type="button"
          onClick={() => {
            setAviso(null);
            setConectando(true);
          }}
          className="inline-flex items-center gap-1.5 font-bold text-[#5865F2] hover:underline dark:text-[#8C95FF]"
        >
          <AtSign className="h-3.5 w-3.5" aria-hidden="true" />
          Conectar Discord
        </button>
      )}
      {aviso && (
        <p className={`mt-1.5 text-sm font-semibold ${aviso.tipo === 'ok' ? 'text-green-600' : 'text-red-600'}`}>{aviso.texto}</p>
      )}
      {conectando && <JanelaConectarDiscord onFechar={() => setConectando(false)} />}
    </div>
  );
}
