import { useMemo, useState } from 'react';
import { useQuery } from '@tanstack/react-query';
import { useSearchParams } from 'react-router-dom';
import { Search } from 'lucide-react';
import api from '../services/api';
import { useAuth } from '../contexts/AuthContext';
import { formatarData } from '../utils/formatarData';

// ---------------------------------------------------------------------------------------------
// Retrospectiva pública: a "foto" congelada de uma edição encerrada, publicada pela equipe
// depois da cerimônia do Awards. Números, pódio, "Meu ano", vencedores e todos os jogos zerados.
// ---------------------------------------------------------------------------------------------

const BLOCOS = {
  RESENHA: { titulo: 'Categorias da Resenha', emoji: '👀' },
  COMUNIDADE: { titulo: 'Categorias da Comunidade', emoji: '🗳️' },
  PRINCIPAL: { titulo: 'Categorias Principais', emoji: '🏆' },
};

const MEDALHAS = { '1º lugar': '🥇', '2º lugar': '🥈', '3º lugar': '🥉' };

function avatarUrl(pessoa) {
  if (!pessoa?.id || !pessoa?.temAvatar) return null;
  const versao = pessoa.avatarAtualizadoEm ? `?v=${encodeURIComponent(pessoa.avatarAtualizadoEm)}` : '';
  return `${api.defaults.baseURL}/users/${pessoa.id}/avatar${versao}`;
}

function Avatar({ pessoa, tamanho = 'h-10 w-10', texto = 'text-sm' }) {
  const url = avatarUrl(pessoa);
  if (url) {
    return <img src={url} alt="" className={`${tamanho} shrink-0 rounded-full border-2 border-white object-cover shadow dark:border-slate-800`} />;
  }
  return (
    <span className={`${tamanho} ${texto} flex shrink-0 items-center justify-center rounded-full border-2 border-white bg-indigo-100 font-black text-indigo-700 shadow dark:border-slate-800 dark:bg-slate-700 dark:text-slate-200`}>
      {(pessoa?.nome || '?').slice(0, 1).toUpperCase()}
    </span>
  );
}

const nomesDe = (indicado) => {
  const nomes = indicado.pessoas.map((p) => p.nome);
  return nomes.length <= 1 ? nomes[0] || '' : `${nomes.slice(0, -1).join(', ')} & ${nomes[nomes.length - 1]}`;
};

function Secao({ titulo, emoji, children, acao }) {
  return (
    <section className="rounded-2xl border border-slate-100 bg-white p-5 shadow sm:p-6 dark:border-slate-800 dark:bg-slate-900">
      <div className="mb-4 flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-sm font-bold uppercase tracking-[0.2em] text-slate-500 dark:text-slate-400">
          {emoji && <span aria-hidden="true">{emoji} </span>}
          {titulo}
        </h2>
        {acao}
      </div>
      {children}
    </section>
  );
}

function Numeros({ numeros }) {
  const tiles = [
    { valor: numeros.jogadores, rotulo: 'jogadores' },
    { valor: numeros.jogosZerados, rotulo: 'jogos zerados' },
    { valor: `${numeros.horas}h`, rotulo: 'horas jogadas' },
    { valor: numeros.platinas, rotulo: 'platinas' },
    { valor: numeros.obrigacoes, rotulo: 'obrigações' },
  ];
  return (
    <Secao titulo="O ano em números" emoji="📊">
      <div className="grid grid-cols-2 gap-3 sm:grid-cols-5">
        {tiles.map((t) => (
          <div key={t.rotulo} className="rounded-xl border border-slate-200 bg-slate-50 px-2 py-4 text-center dark:border-slate-700 dark:bg-slate-800">
            <div className="text-3xl font-black text-slate-900 dark:text-white">{t.valor}</div>
            <div className="text-xs font-semibold uppercase tracking-wide text-slate-500 dark:text-slate-400">{t.rotulo}</div>
          </div>
        ))}
      </div>
      <div className="mt-3 grid gap-3 sm:grid-cols-2">
        {numeros.jogoMaisZerado && (
          <div className="rounded-xl bg-slate-50 px-4 py-3 dark:bg-slate-800/60">
            <div className="text-xs text-slate-500 dark:text-slate-400">🎯 Jogo mais zerado</div>
            <div className="font-black text-slate-900 dark:text-white">{numeros.jogoMaisZerado}</div>
            <div className="text-sm text-primary">
              {numeros.pessoasNoJogoMaisZerado} {numeros.pessoasNoJogoMaisZerado === 1 ? 'pessoa' : 'pessoas'}
            </div>
          </div>
        )}
        {numeros.mesMaisProdutivo && (
          <div className="rounded-xl bg-slate-50 px-4 py-3 dark:bg-slate-800/60">
            <div className="text-xs text-slate-500 dark:text-slate-400">📆 Mês mais produtivo</div>
            <div className="font-black capitalize text-slate-900 dark:text-white">{numeros.mesMaisProdutivo}</div>
            <div className="text-sm text-primary">{numeros.jogosNoMesMaisProdutivo} jogos zerados</div>
          </div>
        )}
      </div>
    </Secao>
  );
}

function Podio({ podio }) {
  if (podio.length === 0) return null;
  return (
    <Secao titulo="Pódio final" emoji="🏁">
      <ol className="grid gap-3 sm:grid-cols-3">
        {podio.map((p) => (
          <li
            key={p.pessoas[0].id}
            className={`flex items-center gap-3 rounded-xl px-4 py-3 ${p.vencedor ? 'bg-amber-50 ring-2 ring-amber-300 dark:bg-amber-400/10 dark:ring-amber-500/50' : 'bg-slate-50 dark:bg-slate-800/60'}`}
          >
            <span className="text-3xl" aria-hidden="true">{MEDALHAS[p.detalhe] || '🏅'}</span>
            <Avatar pessoa={p.pessoas[0]} tamanho="h-12 w-12" />
            <span className="min-w-0">
              <span className="block truncate font-black text-slate-900 dark:text-white">{p.pessoas[0].nome}</span>
              <span className="text-sm text-slate-500 dark:text-slate-400">
                {p.detalhe} · {p.valor}
              </span>
            </span>
          </li>
        ))}
      </ol>
    </Secao>
  );
}

function CartaoMeuAno({ ano, destaque }) {
  const itens = [
    { rotulo: 'Posição', valor: `${ano.posicao}º` },
    { rotulo: 'Pontos', valor: ano.pontos },
    { rotulo: 'Jogos', valor: ano.jogos },
    { rotulo: 'Horas', valor: `${ano.horas}h` },
    { rotulo: 'Platinas', valor: ano.platinas },
  ];
  return (
    <div className={`rounded-2xl p-5 ${destaque ? 'bg-gradient-to-br from-indigo-700 to-purple-800 text-white' : 'bg-slate-50 dark:bg-slate-800/60'}`}>
      <div className="flex items-center gap-3">
        <Avatar pessoa={ano.jogador} tamanho="h-14 w-14" texto="text-xl" />
        <div className="min-w-0">
          <div className={`truncate text-2xl font-black ${destaque ? '' : 'text-slate-900 dark:text-white'}`}>{ano.jogador.nome}</div>
          {destaque && <div className="text-sm text-indigo-100">Seu ano no Reviradão</div>}
        </div>
      </div>
      <div className="mt-4 grid grid-cols-5 gap-2 text-center">
        {itens.map((i) => (
          <div key={i.rotulo} className={`rounded-xl px-1 py-2 ${destaque ? 'bg-white/10' : 'bg-white dark:bg-slate-900'}`}>
            <div className={`text-xl font-black ${destaque ? '' : 'text-slate-900 dark:text-white'}`}>{i.valor}</div>
            <div className={`truncate text-[10px] font-semibold uppercase ${destaque ? 'text-indigo-100' : 'text-slate-500 dark:text-slate-400'}`}>{i.rotulo}</div>
          </div>
        ))}
      </div>
      <ul className={`mt-4 space-y-1 text-sm ${destaque ? 'text-indigo-50' : 'text-slate-600 dark:text-slate-300'}`}>
        {ano.primeiroJogo && (
          <li>
            🚀 Primeiro jogo do ano: <strong>{ano.primeiroJogo}</strong> ({formatarData(ano.dataDoPrimeiroJogo)})
          </li>
        )}
        {ano.jogoMaisLongo && (
          <li>
            🐢 Jogo mais longo: <strong>{ano.jogoMaisLongo}</strong> ({ano.horasNoJogoMaisLongo})
          </li>
        )}
        {ano.premios.length > 0 && (
          <li>
            🏆 Prêmios no Awards: <strong>{ano.premios.join(', ')}</strong>
          </li>
        )}
      </ul>
    </div>
  );
}

function MeuAno({ jogadores, usuarioId }) {
  const meu = jogadores.find((j) => j.jogador.id === usuarioId);
  const [outroId, setOutroId] = useState('');
  const outro = jogadores.find((j) => j.jogador.id === outroId);
  if (jogadores.length === 0) return null;
  return (
    <Secao
      titulo="Meu ano"
      emoji="🎮"
      acao={
        <select
          value={outroId}
          onChange={(e) => setOutroId(e.target.value)}
          aria-label="Ver o ano de outro jogador"
          className="rounded-full border border-slate-300 bg-white px-3 py-1.5 text-sm font-bold text-slate-700 dark:border-slate-600 dark:bg-slate-800 dark:text-slate-100"
        >
          <option value="">Ver o ano de outro jogador...</option>
          {jogadores
            .filter((j) => j.jogador.id !== usuarioId)
            .map((j) => (
              <option key={j.jogador.id} value={j.jogador.id}>
                {j.posicao}º · {j.jogador.nome}
              </option>
            ))}
        </select>
      }
    >
      <div className="grid gap-4 lg:grid-cols-2">
        {meu ? (
          <CartaoMeuAno ano={meu} destaque />
        ) : (
          <p className="rounded-2xl bg-slate-50 p-5 text-sm text-slate-500 dark:bg-slate-800/60 dark:text-slate-400">
            Você não pontuou nesta edição. Bora pra próxima! 💪
          </p>
        )}
        {outro && <CartaoMeuAno ano={outro} />}
      </div>
    </Secao>
  );
}

function Vencedores({ categorias }) {
  if (categorias.length === 0) return null;
  return (
    <>
      {['RESENHA', 'COMUNIDADE', 'PRINCIPAL'].map((bloco) => {
        const doBloco = categorias.filter((c) => c.bloco === bloco);
        if (doBloco.length === 0) return null;
        return (
          <Secao key={bloco} titulo={BLOCOS[bloco].titulo} emoji={BLOCOS[bloco].emoji}>
            <div className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
              {doBloco.map((c) => {
                const vencedores = c.indicados.filter((i) => i.vencedor);
                const outros = c.indicados.filter((i) => !i.vencedor);
                return (
                  <div key={c.codigo} className="rounded-xl border border-slate-200 p-4 dark:border-slate-700">
                    <div className="flex items-center gap-2">
                      <span className="text-2xl" aria-hidden="true">{c.emoji}</span>
                      <span className="font-black text-slate-900 dark:text-white">{c.titulo}</span>
                    </div>
                    <div className="mt-1 text-xs text-slate-500 dark:text-slate-400">{c.criterio}</div>
                    {vencedores.map((v, i) => (
                      <div key={i} className="mt-3 flex items-center gap-2 rounded-lg bg-amber-50 px-3 py-2 dark:bg-amber-400/10">
                        <div className="flex -space-x-2">
                          {v.pessoas.slice(0, 4).map((p, j) => (
                            <Avatar key={p.id || `${p.nome}-${j}`} pessoa={p} tamanho="h-8 w-8" texto="text-xs" />
                          ))}
                        </div>
                        <div className="min-w-0">
                          <div className="break-words text-sm font-black text-amber-900 dark:text-amber-200">🏆 {nomesDe(v)}</div>
                          <div className="text-xs text-amber-700 dark:text-amber-300">
                            {v.valor}
                            {v.detalhe ? ` · ${v.detalhe}` : ''}
                          </div>
                        </div>
                      </div>
                    ))}
                    {outros.length > 0 && (
                      <ul className="mt-2 space-y-0.5 text-xs text-slate-500 dark:text-slate-400">
                        {outros.map((o, i) => (
                          <li key={i}>
                            {nomesDe(o)} — {o.valor}
                            {o.detalhe ? ` (${o.detalhe})` : ''}
                          </li>
                        ))}
                      </ul>
                    )}
                  </div>
                );
              })}
            </div>
          </Secao>
        );
      })}
    </>
  );
}

function Galeria({ jogos }) {
  const [busca, setBusca] = useState('');
  const [jogadorId, setJogadorId] = useState('');
  const jogadores = useMemo(() => {
    const mapa = new Map();
    jogos.forEach((j) => mapa.set(j.jogador.id, j.jogador.nome));
    return [...mapa.entries()].sort((a, b) => a[1].localeCompare(b[1], 'pt-BR'));
  }, [jogos]);
  const termo = busca.trim().toLowerCase();
  const filtrados = jogos.filter((j) => (!jogadorId || j.jogador.id === jogadorId) && (!termo || j.jogo.toLowerCase().includes(termo)));

  if (jogos.length === 0) return null;
  return (
    <Secao titulo={`Todos os jogos zerados (${jogos.length})`} emoji="🕹️">
      <div className="mb-4 flex flex-col gap-2 sm:flex-row">
        <label className="relative flex-1">
          <Search className="pointer-events-none absolute left-3 top-2.5 h-4 w-4 text-slate-400" aria-hidden="true" />
          <input
            value={busca}
            onChange={(e) => setBusca(e.target.value)}
            placeholder="Buscar jogo"
            aria-label="Buscar jogo"
            className="w-full rounded-xl border border-slate-300 bg-white py-2 pl-9 pr-3 text-sm dark:border-slate-600 dark:bg-slate-800 dark:text-slate-100"
          />
        </label>
        <select
          value={jogadorId}
          onChange={(e) => setJogadorId(e.target.value)}
          aria-label="Filtrar por jogador"
          className="rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm dark:border-slate-600 dark:bg-slate-800 dark:text-slate-100"
        >
          <option value="">Todos os jogadores</option>
          {jogadores.map(([id, nome]) => (
            <option key={id} value={id}>
              {nome}
            </option>
          ))}
        </select>
      </div>
      {filtrados.length === 0 ? (
        <p className="text-sm text-slate-500 dark:text-slate-400">Nenhum jogo encontrado.</p>
      ) : (
        <ul className="grid gap-3 sm:grid-cols-2 lg:grid-cols-3">
          {filtrados.map((j, i) => (
            <li key={`${j.jogo}-${j.jogador.id}-${i}`} className="overflow-hidden rounded-xl border border-slate-200 bg-slate-50 dark:border-slate-700 dark:bg-slate-800/60">
              {j.steamAppId ? (
                <img
                  src={`https://cdn.akamai.steamstatic.com/steam/apps/${j.steamAppId}/header.jpg`}
                  alt=""
                  loading="lazy"
                  className="aspect-[460/215] w-full object-cover"
                />
              ) : (
                <div className="flex aspect-[460/215] w-full items-center justify-center bg-gradient-to-br from-indigo-100 to-purple-100 text-4xl dark:from-slate-800 dark:to-indigo-950" aria-hidden="true">
                  🎮
                </div>
              )}
              <div className="p-3">
                <div className="truncate font-black text-slate-900 dark:text-white" title={j.jogo}>
                  {j.jogo}
                </div>
                <div className="mt-1 flex items-center gap-2 text-xs text-slate-500 dark:text-slate-400">
                  <Avatar pessoa={j.jogador} tamanho="h-6 w-6" texto="text-[10px]" />
                  <span className="truncate">
                    {j.jogador.nome} · {formatarData(j.data)}
                    {j.horas ? ` · ${j.horas}` : ''}
                  </span>
                </div>
                <div className="mt-1 flex flex-wrap gap-1 text-[11px] font-bold">
                  {j.platina && <span className="rounded-full bg-amber-100 px-2 py-0.5 text-amber-700 dark:bg-amber-400/20 dark:text-amber-200">🏆 Platina</span>}
                  {j.coop && <span className="rounded-full bg-indigo-100 px-2 py-0.5 text-indigo-700 dark:bg-indigo-400/20 dark:text-indigo-200">🤝 Coop</span>}
                  {j.anoDeLancamento && <span className="rounded-full bg-slate-200 px-2 py-0.5 text-slate-600 dark:bg-slate-700 dark:text-slate-300">{j.anoDeLancamento}</span>}
                </div>
              </div>
            </li>
          ))}
        </ul>
      )}
    </Secao>
  );
}

export default function RetrospectivaPage() {
  const { user } = useAuth();
  const [searchParams, setSearchParams] = useSearchParams();

  const { data: publicadas = [], isLoading: carregandoLista } = useQuery({
    queryKey: ['retrospectivas'],
    queryFn: async () => (await api.get('/retrospectivas')).data,
  });
  const edicaoId = searchParams.get('edicao') || publicadas[0]?.editionId;

  const { data: retro, isLoading, error } = useQuery({
    queryKey: ['retrospectiva', edicaoId],
    queryFn: async () => (await api.get(`/retrospectivas/${edicaoId}`)).data,
    enabled: Boolean(edicaoId),
  });

  if (carregandoLista || (edicaoId && isLoading)) {
    return (
      <div className="flex min-h-[50vh] items-center justify-center">
        <div className="h-12 w-12 animate-spin rounded-full border-b-2 border-primary" />
      </div>
    );
  }

  if (publicadas.length === 0) {
    return (
      <div className="mx-auto max-w-3xl">
        <h1 className="mb-6 text-4xl font-bold">Retrospectiva</h1>
        <section className="rounded-2xl border border-slate-100 bg-white p-6 text-center shadow dark:border-slate-800 dark:bg-slate-900">
          <div className="text-5xl" aria-hidden="true">📜</div>
          <p className="mt-3 text-slate-600 dark:text-slate-300">
            A retrospectiva aparece aqui depois que a edição termina e a cerimônia do Awards acontece. Aguarde! 🏆
          </p>
        </section>
      </div>
    );
  }

  if (error) {
    return <p className="mx-auto max-w-3xl text-red-600">{error.message}</p>;
  }
  if (!retro) return null;

  return (
    <div className="mx-auto max-w-6xl space-y-6">
      <div className="relative overflow-hidden rounded-2xl bg-[radial-gradient(ellipse_at_top,#4c2f8f_0%,#1e1240_60%,#0b0618_100%)] px-6 py-10 text-center text-white shadow-lg">
        <div className="text-sm font-bold uppercase tracking-[0.4em] text-amber-200/80">Retrospectiva</div>
        <h1 className="mt-2 bg-gradient-to-b from-amber-100 to-amber-400 bg-clip-text text-4xl font-black text-transparent sm:text-6xl">
          {retro.edicao.name}
        </h1>
        <p className="mt-3 text-white/70">
          {formatarData(retro.edicao.startsAt)} a {formatarData(retro.edicao.endsAt)}
        </p>
        {publicadas.length > 1 && (
          <select
            value={edicaoId}
            onChange={(e) => setSearchParams({ edicao: e.target.value })}
            aria-label="Escolher edição"
            className="mt-5 rounded-full border border-white/30 bg-white/10 px-4 py-1.5 text-sm font-bold text-white"
          >
            {publicadas.map((p) => (
              <option key={p.editionId} value={p.editionId} className="text-slate-900">
                {p.nome}
              </option>
            ))}
          </select>
        )}
      </div>

      <Numeros numeros={retro.numeros} />
      <Podio podio={retro.podio} />
      <MeuAno jogadores={retro.jogadores} usuarioId={user?.id} />
      <Vencedores categorias={retro.categorias} />
      <Galeria jogos={retro.jogos} />
    </div>
  );
}
