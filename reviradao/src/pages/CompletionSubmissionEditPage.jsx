import { useEffect, useMemo, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Link, useNavigate, useParams } from 'react-router-dom';
import { ArrowLeft, CheckCircle2, ImagePlus, Info, Lock, Sparkles, TriangleAlert, X } from 'lucide-react';
import api from '../services/api';
import { compressImage, MAX_ORIGINAL_IMAGE_SIZE } from '../utils/compressImage';
import { useAuth } from '../contexts/AuthContext';
import { emojiByRuleCode, pointsByRuleCode } from '../data/scoringRules';
import { useSugestoesSteam } from '../hooks/useSugestoesSteam';
import SugestoesSteam from '../components/SugestoesSteam';
import OpcaoBonus from '../components/OpcaoBonus';
import { dicaEmDia, emDiaPeloLancamento } from '../utils/emDia';
import { dicaPlatina, usePlatinaSteam } from '../hooks/usePlatinaSteam';

const MAX_IMAGE_SIZE = MAX_ORIGINAL_IMAGE_SIZE; // a foto e reduzida antes do envio

function formatFileSize(size) {
  return `${(size / (1024 * 1024)).toFixed(2)} MB`;
}

const buildProofUrl = (proofId) => `${api.defaults.baseURL}/uploads/proofs/${proofId}`;

// Mesmo visual da tela "Registrar Conclusao".
const campoClasse =
  'w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-slate-900 focus:outline-none focus:ring-2 focus:ring-primary disabled:cursor-not-allowed disabled:opacity-50 dark:border-slate-700 dark:bg-slate-800 dark:text-slate-100 dark:placeholder:text-slate-400';

function Rotulo({ children, obrigatorio }) {
  return (
    <span className="mb-1 block text-xs font-bold uppercase tracking-[0.15em] text-slate-500 dark:text-slate-400">
      {children}
      {obrigatorio && <span className="text-red-500"> *</span>}
    </span>
  );
}

function Secao({ titulo, obrigatorio, children }) {
  return (
    <div>
      <h2 className="mb-2 text-sm font-bold uppercase tracking-[0.2em] text-slate-500 dark:text-slate-400">
        {titulo}
        {obrigatorio && <span className="text-red-500"> *</span>}
      </h2>
      {children}
    </div>
  );
}

/** Caixa de imagem: mostra a atual (ou a nova escolhida) e troca ao clicar. */
function CaixaImagem({ titulo, dica, arquivo, urlAtual, onEscolher, onTirar, opcional }) {
  const previa = useMemo(() => (arquivo ? URL.createObjectURL(arquivo) : null), [arquivo]);
  useEffect(() => () => previa && URL.revokeObjectURL(previa), [previa]);
  const imagem = previa || urlAtual;

  return (
    <div className="relative">
      <label className="flex h-full cursor-pointer items-center gap-3 rounded-2xl border-2 border-dashed border-slate-300 p-3 transition hover:border-primary hover:bg-primary/5 dark:border-slate-700">
        <input type="file" accept="image/*" onChange={onEscolher} className="sr-only" />
        {imagem ? (
          <img src={imagem} alt="" className="h-14 w-14 shrink-0 rounded-xl bg-slate-100 object-cover dark:bg-slate-800" />
        ) : (
          <span
            className={`flex h-14 w-14 shrink-0 items-center justify-center rounded-xl ${
              opcional ? 'bg-slate-100 text-slate-400 dark:bg-slate-800' : 'bg-primary/10 text-primary'
            }`}
          >
            <ImagePlus className="h-6 w-6" aria-hidden="true" />
          </span>
        )}
        <span className={`min-w-0 ${onTirar ? 'pr-6' : ''}`}>
          <span className="block truncate text-sm font-bold text-slate-800 dark:text-slate-100">
            {arquivo ? arquivo.name : titulo}
          </span>
          <span className="block text-xs text-slate-500 dark:text-slate-400">
            {arquivo ? `${formatFileSize(arquivo.size)} · nova imagem, clique para trocar` : dica}
          </span>
        </span>
      </label>
      {onTirar && (
        <button
          type="button"
          onClick={onTirar}
          title="Tirar a imagem"
          className="absolute right-2 top-2 rounded-full p-1 text-slate-400 hover:bg-slate-100 hover:text-red-600 dark:hover:bg-slate-800"
        >
          <X className="h-4 w-4" aria-hidden="true" />
        </button>
      )}
    </div>
  );
}

export default function CompletionSubmissionEditPage() {
  const { kind, submissionId } = useParams();
  const { user } = useAuth();
  const navigate = useNavigate();
  const queryClient = useQueryClient();
  const [form, setForm] = useState(null);
  const [novaImagem, setNovaImagem] = useState(null);
  const [novaSegundaImagem, setNovaSegundaImagem] = useState(null);
  const [tirarSegundaAtual, setTirarSegundaAtual] = useState(false);
  // Mensagens na propria tela (no lugar das janelinhas de alerta do navegador).
  const [aviso, setAviso] = useState(null);
  const avisar = (texto) => setAviso(texto);

  const { data: games = [] } = useQuery({
    queryKey: ['games'],
    queryFn: async () => (await api.get('/games')).data,
  });

  const { data: rotativeEntries = [] } = useQuery({
    queryKey: ['rotative-list'],
    queryFn: async () => (await api.get('/rotative-list')).data,
  });

  const { data: submission, isLoading, error } = useQuery({
    queryKey: ['completion-submission-details', kind, submissionId],
    queryFn: async () =>
      (
        await api.get(`/completions/submissions/${kind}/${submissionId}`, {
          headers: { 'X-User-Id': user.id },
        })
      ).data,
    enabled: Boolean(user?.id && kind && submissionId),
  });

  useEffect(() => {
    if (submission) {
      setForm({
        gameName: submission.gameName,
        completedAt: submission.completedAt,
        hoursPlayed: submission.hoursPlayed ?? '',
        firstTimeEver: submission.firstTimeEver,
        completedInReleaseYear: submission.completedInReleaseYear,
        platinum: submission.platinum,
      });
    }
  }, [submission]);

  const ehRegistroNovo = kind === 'NEW_COMPLETION';
  // O jogo so pode ser trocado em registro novo que nao faz parte de um grupo (coop ou Hype).
  const podeTrocarJogo = ehRegistroNovo && submission && !submission.grouped;
  const ehDono = Boolean(submission && user?.id === submission.userId);
  const soParticipacaoHype = Boolean(submission?.hypeParticipation && !submission?.hypeCompletedBonus);

  const nomeDigitado = (form?.gameName || '').trim().toLowerCase();
  const jogoDigitado = games.find((game) => game.name.trim().toLowerCase() === nomeDigitado);
  const jogoDoPedido = games.find((game) => game.id === submission?.gameId);
  const jogoAtual = podeTrocarJogo ? jogoDigitado : jogoDoPedido;
  const trocouJogo = Boolean(podeTrocarJogo && submission && (!jogoDigitado || jogoDigitado.id !== submission.gameId));

  const rotativeByGameId = useMemo(() => new Map(rotativeEntries.map((entry) => [entry.gameId, entry])), [rotativeEntries]);
  // Trocou o jogo: a Lista Rotativa passa a valer pelo jogo novo. Senao, fica como estava no pedido.
  const naListaRotativa = trocouJogo ? Boolean(jogoDigitado && rotativeByGameId.has(jogoDigitado.id)) : Boolean(submission?.rotativeList);

  const sugestoesLocais = useMemo(() => {
    if (!podeTrocarJogo || !nomeDigitado) {
      return [];
    }
    return games
      .filter((game) => game.name.toLowerCase().includes(nomeDigitado))
      .map((game) => ({ ...game, isRotative: rotativeByGameId.has(game.id) }))
      .sort((a, b) => (a.isRotative !== b.isRotative ? (a.isRotative ? -1 : 1) : a.name.localeCompare(b.name)))
      .slice(0, 6);
  }, [games, nomeDigitado, podeTrocarJogo, rotativeByGameId]);

  const { sugestoesSteam, jogoSteamSelecionado, escolherSugestaoSteam, limparSelecaoSteam, steamAppIdParaCadastro, anoLancamentoSteam } =
    useSugestoesSteam({
      gameName: form?.gameName,
      games,
      ativo: Boolean(podeTrocarJogo && !jogoDigitado),
      idsJaSugeridos: sugestoesLocais.map((game) => game.id),
    });

  // Quem ja tem o jogo escolhido nesta edicao (para nao trocar para um jogo que o dono ja registrou).
  const { data: jaRegistraram = [] } = useQuery({
    queryKey: ['registered-users', jogoDigitado?.id],
    queryFn: async () => (await api.get('/completions/registered-users', { params: { gameId: jogoDigitado.id } })).data,
    enabled: Boolean(trocouJogo && jogoDigitado?.id),
  });
  const donoJaTemOJogo = Boolean(trocouJogo && jogoDigitado && submission && jaRegistraram.includes(submission.userId));

  // "Em dia" pelo ano de lancamento. Na edicao, so e remarcado sozinho se o jogo for trocado.
  const anoLancamento = jogoAtual?.releaseYear ?? (trocouJogo ? anoLancamentoSteam : null);
  const origemAnoLancamento = jogoAtual && !jogoAtual.steamAppId ? 'catálogo' : 'Steam';
  const emDiaSugerido = emDiaPeloLancamento(anoLancamento, form?.completedAt);
  useEffect(() => {
    if (!trocouJogo || emDiaSugerido === null || soParticipacaoHype) {
      return;
    }
    setForm((prev) => (prev.completedInReleaseYear === emDiaSugerido ? prev : { ...prev, completedInReleaseYear: emDiaSugerido }));
  }, [emDiaSugerido, trocouJogo, jogoDigitado?.id, anoLancamentoSteam, soParticipacaoHype]);

  // "Platina" pela Steam: a consulta usa a conta de quem esta logado, entao so vale para o dono do pedido.
  const steamAppIdDoJogo = jogoAtual?.steamAppId ?? (trocouJogo ? steamAppIdParaCadastro : null);
  const platinaSteam = usePlatinaSteam(ehDono ? steamAppIdDoJogo : null);
  const platinaSugerida = platinaSteam?.suggestPlatinum ?? null;
  useEffect(() => {
    if (!trocouJogo || platinaSugerida === null || soParticipacaoHype) {
      return;
    }
    setForm((prev) => (prev.platinum === platinaSugerida ? prev : { ...prev, platinum: platinaSugerida }));
  }, [platinaSugerida, trocouJogo, steamAppIdDoJogo, soParticipacaoHype]);

  const resolverJogo = async () => {
    if (!podeTrocarJogo) {
      return submission.gameId;
    }
    if (jogoDigitado) {
      return jogoDigitado.id;
    }
    const response = await api.post('/games', {
      name: form.gameName.trim(),
      releaseYear: null,
      estimatedHoursMain: null,
      estimatedHoursPlatinum: null,
      genres: ['Nao informado'],
      // O servidor confere o jogo na Steam e usa o nome e o ano de lancamento oficiais.
      steamAppId: steamAppIdParaCadastro,
    });
    queryClient.invalidateQueries({ queryKey: ['games'] });
    return response.data.id;
  };

  const enviarImagem = async (arquivo) => {
    const payload = new FormData();
    payload.append('file', await compressImage(arquivo));
    const response = await api.post('/uploads/platinum', payload, {
      headers: { 'Content-Type': 'multipart/form-data' },
    });
    return response.data.proofId;
  };

  const mutation = useMutation({
    mutationFn: async () => {
      const gameId = await resolverJogo();
      const proofId = novaImagem ? await enviarImagem(novaImagem) : submission.proofId;
      let extraProofId = null;
      if (ehRegistroNovo) {
        if (novaSegundaImagem) {
          extraProofId = await enviarImagem(novaSegundaImagem);
        } else if (!tirarSegundaAtual) {
          extraProofId = submission.extraProofId ?? null;
        }
      }

      return api.put(
        `/completions/submissions/${kind}/${submissionId}`,
        {
          gameId,
          completedAt: form.completedAt,
          hoursPlayed: soParticipacaoHype ? 0 : form.hoursPlayed,
          firstTimeEver: form.firstTimeEver,
          completedInReleaseYear: form.completedInReleaseYear,
          platinum: form.platinum,
          proofId,
          extraProofId,
          // Coop e Hype nao mudam por aqui: reenvia os valores atuais para nao apagar os bonus.
          coop: submission.coop,
          coopPlayers: submission.coop ? submission.coopPlayers : null,
          hypeParticipation: submission.hypeParticipation,
          hypeCompletedBonus: submission.hypeCompletedBonus,
          rotativeList: naListaRotativa,
          notes: submission.notes,
        },
        { headers: { 'X-User-Id': user.id } }
      );
    },
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['completion-submissions'] });
      queryClient.invalidateQueries({ queryKey: ['completion-submission-details', kind, submissionId] });
      queryClient.invalidateQueries({ queryKey: ['completion-requests'] });
      queryClient.invalidateQueries({ queryKey: ['completion-update-requests'] });
      navigate('/requests');
    },
    onError: (erro) => avisar(`Erro ao salvar: ${erro.response?.data?.message || erro.message}`),
  });

  if (error) {
    return <div className="text-red-600">Erro ao carregar a solicitação: {error.response?.data?.message || error.message}</div>;
  }

  if (isLoading || !form) {
    return <div className="text-slate-600 dark:text-slate-300">Carregando solicitação...</div>;
  }

  const handleChange = (e) => {
    const { name, value } = e.target;
    setForm((prev) => ({ ...prev, [name]: value }));
  };

  const marcar = (campo) => (event) => setForm((prev) => ({ ...prev, [campo]: event.target.checked }));

  // `guardar`: setNovaImagem (1a imagem) ou setNovaSegundaImagem (2a, opcional)
  const escolherArquivo = (guardar) => (e) => {
    const file = e.target.files?.[0];
    e.target.value = '';
    if (!file) {
      return;
    }
    if (!file.type.startsWith('image/')) {
      avisar('Envie apenas arquivos de imagem.');
      return;
    }
    if (file.size > MAX_IMAGE_SIZE) {
      avisar(`A imagem passa do limite de ${formatFileSize(MAX_IMAGE_SIZE)}.`);
      return;
    }
    setAviso(null);
    guardar(file);
  };

  const escolherSugestaoLocal = (game) => {
    limparSelecaoSteam();
    setForm((prev) => ({ ...prev, gameName: game.name }));
  };

  const escolherSugestaoDaSteam = (steamGame) => {
    const existente = escolherSugestaoSteam(steamGame);
    setForm((prev) => ({ ...prev, gameName: existente ? existente.name : steamGame.name }));
  };

  const handleSubmit = (e) => {
    e.preventDefault();
    setAviso(null);

    if (podeTrocarJogo && !form.gameName.trim()) {
      avisar('Preencha o nome do jogo.');
      return;
    }
    if (!soParticipacaoHype && form.hoursPlayed === '') {
      avisar('Preencha as horas jogadas.');
      return;
    }
    if (donoJaTemOJogo) {
      avisar(`${submission.userDisplayName} já tem um registro de ${jogoDigitado.name} nesta edição.`);
      return;
    }
    mutation.mutate();
  };

  // Situacao do jogo, em uma linha so (mesma ideia da tela de registro)
  const situacaoJogo = !podeTrocarJogo
    ? null
    : !nomeDigitado
      ? { icone: Info, cor: 'text-slate-500 dark:text-slate-400', texto: 'Digite o nome: o sistema verifica se o jogo já existe.' }
      : !trocouJogo
        ? { icone: CheckCircle2, cor: 'text-slate-500 dark:text-slate-400', texto: 'Jogo atual do pedido.' }
        : donoJaTemOJogo
          ? { icone: TriangleAlert, cor: 'text-red-600 dark:text-red-400', texto: `${submission.userDisplayName} já registrou este jogo nesta edição.` }
          : naListaRotativa
            ? { icone: Sparkles, cor: 'text-indigo-600 dark:text-indigo-300', texto: `Está na Lista Rotativa: +${pointsByRuleCode.ROTATIVE_LIST_BONUS} pontos ao concluir!` }
            : jogoDigitado
              ? { icone: CheckCircle2, cor: 'text-green-600 dark:text-green-400', texto: `Jogo já cadastrado: ${jogoDigitado.name}` }
              : jogoSteamSelecionado
                ? { icone: CheckCircle2, cor: 'text-green-600 dark:text-green-400', texto: 'Jogo da loja Steam: será cadastrado com o nome e o ano de lançamento oficiais.' }
                : { icone: Info, cor: 'text-amber-600 dark:text-amber-300', texto: 'Jogo novo: será cadastrado ao salvar. Se ele estiver na Steam, escolha a sugestão para preencher o ano.' };
  const IconeSituacao = situacaoJogo?.icone;

  // Bonus que vieram do pedido e nao mudam por aqui
  const mantidos = [
    submission.coop && { regra: 'COOP_RIGHT_HAND', texto: `Cooperativo (${submission.coopPlayers} jogadores)` },
    submission.hypeParticipation &&
      (submission.hypeCompletedBonus
        ? { regra: 'HYPE_COMPLETION_BONUS', texto: 'Concluiu o jogo do Hype' }
        : { regra: 'HYPE_PARTICIPATION', texto: 'Participação no Hype' }),
    naListaRotativa && { regra: 'ROTATIVE_LIST_BONUS', texto: 'Lista Rotativa' },
  ].filter(Boolean);

  const temSegundaAtual = Boolean(submission.extraProofId && !tirarSegundaAtual);

  return (
    <div className="mx-auto max-w-4xl space-y-6">
      <div>
        <Link to="/requests" className="inline-flex items-center gap-1 text-sm font-bold text-primary hover:text-secondary">
          <ArrowLeft className="h-4 w-4" aria-hidden="true" /> Voltar para Solicitações
        </Link>
        <h1 className="mt-2 text-4xl font-bold">Editar Solicitação</h1>
        <p className="mt-1 text-slate-600 dark:text-slate-300">
          {ehRegistroNovo ? 'Registro' : 'Pedido de atualização'} de <strong>{submission.userDisplayName}</strong>. Ajuste o que
          precisar enquanto estiver pendente: os pontos só entram depois da aprovação.
        </p>
      </div>

      {!submission.editable ? (
        <div className="rounded-2xl border border-amber-200 bg-amber-50 px-5 py-4 text-sm font-semibold text-amber-800 dark:border-amber-500/40 dark:bg-amber-950/40 dark:text-amber-200">
          Esta solicitação não está mais pendente e não pode ser editada.
        </div>
      ) : (
        <form
          onSubmit={handleSubmit}
          autoComplete="off"
          className="space-y-6 rounded-2xl border border-slate-100 bg-white p-5 shadow sm:p-6 dark:border-slate-800 dark:bg-slate-900"
        >
          {/* Jogo, data e horas na mesma linha */}
          <div className="grid gap-4 md:grid-cols-[1fr_11rem_9rem]">
            {podeTrocarJogo ? (
              <label className="relative block">
                <Rotulo obrigatorio>Jogo</Rotulo>
                <input
                  type="text"
                  name="gameName"
                  value={form.gameName}
                  onChange={handleChange}
                  autoComplete="off"
                  autoCorrect="off"
                  autoCapitalize="off"
                  spellCheck={false}
                  className={campoClasse}
                  required
                />
                {(sugestoesLocais.length > 0 || sugestoesSteam.length > 0) && !jogoDigitado && !jogoSteamSelecionado && (
                  <div className="absolute inset-x-0 top-full z-20 mt-1 overflow-hidden rounded-xl border border-slate-200 bg-white shadow-lg dark:border-slate-700 dark:bg-slate-900">
                    {sugestoesLocais.map((game) => (
                      <button
                        key={game.id}
                        type="button"
                        onClick={() => escolherSugestaoLocal(game)}
                        className="flex w-full items-center justify-between gap-2 px-3 py-2 text-left text-sm text-slate-700 hover:bg-slate-50 dark:text-slate-200 dark:hover:bg-slate-800"
                      >
                        <span className="truncate">{game.name}</span>
                        {game.isRotative && (
                          <span className="shrink-0 rounded-full bg-primary/15 px-2 py-0.5 text-[11px] font-bold text-primary dark:bg-primary/25 dark:text-indigo-200">
                            🔄 Rotativa
                          </span>
                        )}
                      </button>
                    ))}
                    <SugestoesSteam sugestoes={sugestoesSteam} onEscolher={escolherSugestaoDaSteam} />
                  </div>
                )}
              </label>
            ) : (
              <div>
                <Rotulo>Jogo</Rotulo>
                <div
                  title={submission.grouped && ehRegistroNovo ? 'Registro em grupo (coop ou Hype)' : 'Pedido de atualização'}
                  className="flex items-center gap-2 rounded-xl border border-slate-200 bg-slate-50 px-3 py-2 font-semibold text-slate-800 dark:border-slate-700 dark:bg-slate-800/60 dark:text-slate-100"
                >
                  <Lock className="h-4 w-4 shrink-0 text-slate-400" aria-hidden="true" />
                  <span className="truncate">{submission.gameName}</span>
                </div>
              </div>
            )}

            <label className="block">
              <Rotulo obrigatorio>Concluído em</Rotulo>
              <input type="date" name="completedAt" value={form.completedAt} onChange={handleChange} className={campoClasse} required />
            </label>

            <label className="block">
              <Rotulo obrigatorio={!soParticipacaoHype}>Horas</Rotulo>
              <input
                type="number"
                name="hoursPlayed"
                value={soParticipacaoHype ? '' : form.hoursPlayed}
                onChange={handleChange}
                step="0.5"
                min="0"
                inputMode="decimal"
                className={`${campoClasse} [appearance:textfield] [&::-webkit-inner-spin-button]:appearance-none [&::-webkit-outer-spin-button]:appearance-none`}
                placeholder={soParticipacaoHype ? '—' : 'Ex: 35.5'}
                required={!soParticipacaoHype}
                disabled={soParticipacaoHype}
              />
            </label>

            {situacaoJogo ? (
              <p className={`-mt-2 flex items-center gap-1.5 text-sm font-semibold md:col-span-3 ${situacaoJogo.cor}`}>
                <IconeSituacao className="h-4 w-4 shrink-0" aria-hidden="true" />
                <span className="min-w-0">{situacaoJogo.texto}</span>
              </p>
            ) : (
              <p className="-mt-2 flex items-center gap-1.5 text-sm text-slate-500 md:col-span-3 dark:text-slate-400">
                <Info className="h-4 w-4 shrink-0" aria-hidden="true" />
                <span className="min-w-0">
                  {ehRegistroNovo
                    ? 'Registro em grupo (coop ou Hype): para trocar o jogo, cancele e registre de novo.'
                    : 'Pedido de atualização: o jogo do registro não muda.'}
                </span>
              </p>
            )}
          </div>

          {/* Bonus */}
          <Secao titulo="Bônus">
            <div className="grid gap-2 sm:grid-cols-2 lg:grid-cols-3">
              <OpcaoBonus
                regra="FIRST_EXPERIENCE"
                titulo="Primeira experiência"
                dica="Primeira vez na vida fechando este jogo"
                checked={form.firstTimeEver}
                onChange={marcar('firstTimeEver')}
                disabled={soParticipacaoHype}
              />
              <OpcaoBonus
                regra="PLATINUM"
                titulo="Platina (100%)"
                dica={ehDono ? dicaPlatina(platinaSteam, form.platinum) : 'O admin confere pelo anexo'}
                checked={form.platinum}
                onChange={marcar('platinum')}
                disabled={soParticipacaoHype}
              />
              <OpcaoBonus
                regra="IN_RELEASE_YEAR"
                titulo="Em dia"
                dica={dicaEmDia({
                  anoLancamento,
                  origem: origemAnoLancamento,
                  sugestao: emDiaSugerido,
                  marcado: form.completedInReleaseYear,
                })}
                checked={form.completedInReleaseYear}
                onChange={marcar('completedInReleaseYear')}
                disabled={soParticipacaoHype}
              />
            </div>

            {mantidos.length > 0 && (
              <div className="mt-3 flex flex-wrap items-center gap-2">
                <span className="text-xs font-bold uppercase tracking-[0.15em] text-slate-500 dark:text-slate-400">Mantidos do pedido:</span>
                {mantidos.map((item) => (
                  <span
                    key={item.regra}
                    className="inline-flex items-center gap-1.5 rounded-full border border-slate-200 bg-slate-50 px-3 py-1 text-sm font-semibold text-slate-700 dark:border-slate-700 dark:bg-slate-800/60 dark:text-slate-200"
                  >
                    <span aria-hidden="true">{emojiByRuleCode[item.regra]}</span>
                    {item.texto}
                    <span className="text-xs font-bold text-slate-500 dark:text-slate-400">+{pointsByRuleCode[item.regra]}</span>
                  </span>
                ))}
              </div>
            )}
            {(submission.coop || submission.hypeParticipation) && (
              <p className="mt-2 text-xs text-slate-500 dark:text-slate-400">
                Coop e Hype não mudam pela edição. Para alterar, cancele o pedido e registre de novo.
              </p>
            )}
          </Secao>

          {/* Anexo: 1a imagem obrigatoria, 2a opcional (so em registro novo) */}
          <Secao titulo="Comprovante" obrigatorio>
            <div className={`grid gap-3 ${ehRegistroNovo ? 'sm:grid-cols-2' : ''}`}>
              <CaixaImagem
                titulo="Imagem atual"
                dica={`Clique para trocar · até ${formatFileSize(MAX_IMAGE_SIZE)}`}
                arquivo={novaImagem}
                urlAtual={submission.proofId ? buildProofUrl(submission.proofId) : null}
                onEscolher={escolherArquivo(setNovaImagem)}
                onTirar={novaImagem ? () => setNovaImagem(null) : null}
              />
              {ehRegistroNovo && (
                <CaixaImagem
                  opcional
                  titulo={temSegundaAtual ? '2ª imagem atual' : '2ª imagem (opcional)'}
                  dica={temSegundaAtual ? 'Clique para trocar' : 'Ex.: tempo de jogo, troféu ou outra tela'}
                  arquivo={novaSegundaImagem}
                  urlAtual={temSegundaAtual ? buildProofUrl(submission.extraProofId) : null}
                  onEscolher={escolherArquivo((file) => {
                    setNovaSegundaImagem(file);
                    setTirarSegundaAtual(false);
                  })}
                  onTirar={
                    novaSegundaImagem
                      ? () => setNovaSegundaImagem(null)
                      : temSegundaAtual
                        ? () => setTirarSegundaAtual(true)
                        : null
                  }
                />
              )}
            </div>
            {tirarSegundaAtual && !novaSegundaImagem && (
              <p className="mt-2 text-xs text-slate-500 dark:text-slate-400">
                A 2ª imagem será removida ao salvar.{' '}
                <button type="button" onClick={() => setTirarSegundaAtual(false)} className="font-bold text-primary hover:text-secondary">
                  Desfazer
                </button>
              </p>
            )}
          </Secao>

          {aviso && (
            <div
              role="status"
              className="rounded-xl border border-red-200 bg-red-50 px-4 py-3 text-sm font-semibold text-red-700 dark:border-red-500/40 dark:bg-red-950/40 dark:text-red-300"
            >
              {aviso}
            </div>
          )}

          <div className="flex flex-col-reverse gap-3 border-t border-slate-100 pt-5 sm:flex-row sm:justify-end dark:border-slate-800">
            <Link
              to="/requests"
              className="inline-flex items-center justify-center gap-2 rounded-xl border border-slate-300 px-5 py-2.5 font-bold text-slate-600 transition hover:bg-slate-100 dark:border-slate-600 dark:text-slate-300 dark:hover:bg-slate-800"
            >
              Voltar
            </Link>
            <button
              type="submit"
              disabled={mutation.isPending || donoJaTemOJogo}
              className="rounded-xl bg-primary px-8 py-2.5 font-bold text-white transition hover:bg-secondary disabled:opacity-50"
            >
              {mutation.isPending ? 'Salvando...' : 'Salvar alterações'}
            </button>
          </div>
        </form>
      )}
    </div>
  );
}
