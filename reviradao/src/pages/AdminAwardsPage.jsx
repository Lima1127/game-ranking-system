import { useCallback, useEffect, useMemo, useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { Play, Plus, Save, Trash2, Trophy } from 'lucide-react';
import api from '../services/api';

// ---------------------------------------------------------------------------------------------
// Awards do Reviradão: preparação (escolher categorias, votação da comunidade) e apresentação em
// tela cheia, com indicados e "e o vencedor é..." revelado por clique.
// ---------------------------------------------------------------------------------------------

// Ordem da noite: a resenha aquece, depois a comunidade, as principais, e o pódio fecha.
const ORDEM_BLOCOS = ['RESENHA', 'COMUNIDADE', 'PRINCIPAL'];

const BLOCOS = {
  RESENHA: { titulo: 'Categorias da Resenha', emoji: '👀', subtitulo: 'Pra aquecer a plateia' },
  COMUNIDADE: { titulo: 'Categorias da Comunidade', emoji: '🗳️', subtitulo: 'Vocês votaram, agora é a hora da verdade' },
  PRINCIPAL: { titulo: 'Categorias Principais', emoji: '🏆', subtitulo: 'Agora é pra valer' },
};

function avatarUrl(pessoa) {
  if (!pessoa?.id || !pessoa?.temAvatar) return null;
  const versao = pessoa.avatarAtualizadoEm ? `?v=${encodeURIComponent(pessoa.avatarAtualizadoEm)}` : '';
  return `${api.defaults.baseURL}/users/${pessoa.id}/avatar${versao}`;
}

/** ["Ana"] -> "Ana"; ["Ana","Bia","Caio"] -> "Ana, Bia & Caio" (como no PDF do Reviradão). */
const nomesDe = (indicado) => {
  const nomes = indicado.pessoas.map((p) => p.nome);
  return nomes.length <= 1 ? nomes[0] || '' : `${nomes.slice(0, -1).join(', ')} & ${nomes[nomes.length - 1]}`;
};

function lerEscolhas(edicaoId) {
  try {
    return JSON.parse(localStorage.getItem(`awards-ocultas-${edicaoId}`) || '[]');
  } catch {
    return [];
  }
}

function salvarEscolhas(edicaoId, ocultas) {
  try {
    localStorage.setItem(`awards-ocultas-${edicaoId}`, JSON.stringify(ocultas));
  } catch {
    // sem armazenamento: so nao lembra a escolha
  }
}

// ---------------------------------------------------------------------------------------------
// Peças visuais da apresentação
// ---------------------------------------------------------------------------------------------

function Avatar({ pessoa, tamanho = 'h-20 w-20', texto = 'text-3xl' }) {
  const url = avatarUrl(pessoa);
  if (url) {
    return <img src={url} alt="" className={`${tamanho} shrink-0 rounded-full border-4 border-white/20 object-cover`} />;
  }
  return (
    <span className={`${tamanho} ${texto} flex shrink-0 items-center justify-center rounded-full border-4 border-white/20 bg-white/10 font-black text-white`}>
      {(pessoa?.nome || '?').slice(0, 1).toUpperCase()}
    </span>
  );
}

function Rostos({ pessoas, tamanho, texto }) {
  // Muita gente empatada: rostos menores para caber no cartão.
  const muitos = pessoas.length > 2;
  return (
    <div className="flex flex-wrap justify-center -space-x-3">
      {pessoas.map((p, i) => (
        <Avatar key={p.id || `${p.nome}-${i}`} pessoa={p} tamanho={muitos ? 'h-12 w-12' : tamanho} texto={muitos ? 'text-lg' : texto} />
      ))}
    </div>
  );
}

const CORES_CONFETE = ['#F6E05E', '#F6AD55', '#667EEA', '#764BA2', '#68D391', '#FC8181', '#FFFFFF'];

/** Confete só com CSS: cai uma vez quando o vencedor aparece. */
function Confete() {
  const pedacos = useMemo(
    () =>
      Array.from({ length: 90 }, (_, i) => ({
        id: i,
        esquerda: Math.random() * 100,
        atraso: Math.random() * 0.8,
        duracao: 2.4 + Math.random() * 1.8,
        cor: CORES_CONFETE[i % CORES_CONFETE.length],
        largura: 6 + Math.random() * 8,
        giro: Math.random() * 720 - 360,
      })),
    []
  );
  return (
    <div className="pointer-events-none fixed inset-0 overflow-hidden" aria-hidden="true">
      {pedacos.map((p) => (
        <span
          key={p.id}
          className="awards-confete absolute top-[-20px] block rounded-sm"
          style={{
            left: `${p.esquerda}%`,
            width: p.largura,
            height: p.largura * 0.45,
            background: p.cor,
            animationDelay: `${p.atraso}s`,
            animationDuration: `${p.duracao}s`,
            '--giro': `${p.giro}deg`,
          }}
        />
      ))}
    </div>
  );
}

function Palco({ children, rodape }) {
  return (
    <div className="flex h-full w-full flex-col items-center justify-center px-6 text-center sm:px-12">
      <div className="awards-entrada flex w-full max-w-6xl flex-col items-center">{children}</div>
      {rodape}
    </div>
  );
}

function CartaoIndicado({ indicado, estado }) {
  // estado: 'neutro' (antes de revelar), 'vencedor' ou 'apagado'
  const estilo =
    estado === 'vencedor'
      ? 'scale-110 border-amber-300 bg-gradient-to-b from-amber-300/30 to-amber-500/10 shadow-[0_0_60px_rgba(246,224,94,0.45)]'
      : estado === 'apagado'
        ? 'scale-95 border-white/10 bg-white/5 opacity-35'
        : 'border-white/15 bg-white/10';
  return (
    <div className={`flex w-full min-w-0 flex-col items-center gap-3 rounded-3xl border-2 px-4 py-6 transition-all duration-700 sm:w-64 ${estilo}`}>
      <Rostos pessoas={indicado.pessoas} />
      <div className={`w-full break-words font-black leading-tight text-white ${indicado.pessoas.length > 2 ? 'text-lg' : 'text-xl sm:text-2xl'}`}>
        {nomesDe(indicado)}
      </div>
      {/* Antes da revelação o número fica escondido: ele entregaria quem ganhou. */}
      {estado !== 'neutro' && <div className="awards-entrada text-lg font-bold text-amber-200">{indicado.valor}</div>}
      {indicado.detalhe && <div className="w-full truncate text-sm text-white/70" title={indicado.detalhe}>{indicado.detalhe}</div>}
      {estado === 'vencedor' && <div className="text-3xl" aria-hidden="true">🏆</div>}
    </div>
  );
}

// ---------------------------------------------------------------------------------------------
// Slides
// ---------------------------------------------------------------------------------------------

/** Monta a lista de slides; cada slide tem quantos "cliques" (passos) precisa. */
function montarSlides(dados, ocultas) {
  const slides = [{ tipo: 'capa', passos: 1 }];
  slides.push({ tipo: 'numeros', passos: 1 });

  for (const bloco of ORDEM_BLOCOS) {
    const categorias = dados.categorias.filter((c) => c.bloco === bloco && c.indicados.length > 0 && !ocultas.includes(c.codigo));
    if (categorias.length === 0) continue;
    slides.push({ tipo: 'bloco', bloco, passos: 1 });
    categorias.forEach((categoria) => slides.push({ tipo: 'categoria', categoria, passos: 3 }));
  }

  if (dados.podio.length > 0) {
    // Revela do 3º para o 1º: um passo de abertura + um por lugar.
    const lugares = [...new Set(dados.podio.map((p) => p.detalhe))].sort().reverse();
    slides.push({ tipo: 'podio', lugares, passos: 1 + lugares.length });
  }
  slides.push({ tipo: 'fim', passos: 1 });
  return slides;
}

function SlideCapa({ dados }) {
  return (
    <Palco>
      <div className="mb-6 text-7xl sm:text-8xl" aria-hidden="true">🏆</div>
      <div className="text-sm font-bold uppercase tracking-[0.5em] text-amber-200/80">Reviradão</div>
      <h1 className="mt-3 bg-gradient-to-b from-amber-100 to-amber-400 bg-clip-text text-5xl font-black text-transparent sm:text-7xl">
        AWARDS {dados.edicao.year}
      </h1>
      <p className="mt-6 text-xl text-white/70">{dados.edicao.name}: os melhores (e piores) momentos do ano</p>
    </Palco>
  );
}

function SlideNumeros({ dados }) {
  const n = dados.numeros;
  const tiles = [
    { valor: n.jogadores, rotulo: 'jogadores' },
    { valor: n.jogosZerados, rotulo: 'jogos zerados' },
    { valor: `${n.horas}h`, rotulo: 'horas jogadas' },
    { valor: n.platinas, rotulo: 'platinas' },
    { valor: n.obrigacoes, rotulo: 'obrigações dadas' },
  ];
  return (
    <Palco>
      <div className="text-sm font-bold uppercase tracking-[0.4em] text-amber-200/80">O ano em números</div>
      <h2 className="mt-3 text-4xl font-black text-white sm:text-5xl">{dados.edicao.name}</h2>
      <div className="mt-10 grid w-full grid-cols-2 gap-4 sm:grid-cols-5">
        {tiles.map((t, i) => (
          <div key={t.rotulo} className="awards-entrada rounded-3xl border border-white/15 bg-white/10 px-3 py-6" style={{ animationDelay: `${i * 0.15}s` }}>
            <div className="text-4xl font-black text-amber-200 sm:text-5xl">{t.valor}</div>
            <div className="mt-2 text-sm font-semibold uppercase tracking-wide text-white/70">{t.rotulo}</div>
          </div>
        ))}
      </div>
      <div className="mt-8 grid w-full gap-4 sm:grid-cols-2">
        {n.jogoMaisZerado && (
          <div className="rounded-3xl bg-white/5 px-6 py-5 text-left">
            <div className="text-sm text-white/60">🎯 Jogo mais zerado</div>
            <div className="text-2xl font-black text-white">{n.jogoMaisZerado}</div>
            <div className="text-amber-200">{n.pessoasNoJogoMaisZerado} {n.pessoasNoJogoMaisZerado === 1 ? 'pessoa' : 'pessoas'}</div>
          </div>
        )}
        {n.mesMaisProdutivo && (
          <div className="rounded-3xl bg-white/5 px-6 py-5 text-left">
            <div className="text-sm text-white/60">📆 Mês mais produtivo</div>
            <div className="text-2xl font-black capitalize text-white">{n.mesMaisProdutivo}</div>
            <div className="text-amber-200">{n.jogosNoMesMaisProdutivo} jogos zerados</div>
          </div>
        )}
      </div>
    </Palco>
  );
}

function SlideBloco({ bloco }) {
  const info = BLOCOS[bloco];
  return (
    <Palco>
      <div className="text-8xl" aria-hidden="true">{info.emoji}</div>
      <h2 className="mt-6 text-5xl font-black text-white sm:text-6xl">{info.titulo}</h2>
      <p className="mt-4 text-xl text-amber-200/80">{info.subtitulo}</p>
    </Palco>
  );
}

/** Embaralha os indicados uma vez por slide: a ordem não pode entregar quem está na frente. */
function embaralhar(lista) {
  const copia = [...lista];
  for (let i = copia.length - 1; i > 0; i -= 1) {
    const j = Math.floor(Math.random() * (i + 1));
    [copia[i], copia[j]] = [copia[j], copia[i]];
  }
  return copia;
}

function SlideCategoria({ categoria, passo }) {
  const revelado = passo >= 2;
  const indicados = useMemo(() => embaralhar(categoria.indicados), [categoria]);
  return (
    <Palco>
      <div className="text-6xl sm:text-7xl" aria-hidden="true">{categoria.emoji}</div>
      <h2 className="mt-4 text-4xl font-black text-white sm:text-6xl">{categoria.titulo}</h2>
      <p className="mt-3 text-lg text-white/70 sm:text-xl">{categoria.bloco === 'COMUNIDADE' ? '🗳️ Votado pela comunidade' : categoria.criterio}</p>
      {passo >= 1 && (
        <>
          <div className="mt-8 text-sm font-bold uppercase tracking-[0.4em] text-amber-200/80">
            {revelado ? (categoria.indicados.filter((i) => i.vencedor).length > 1 ? 'Empate! Os vencedores são' : 'E o vencedor é...') : 'Os indicados são'}
          </div>
          <div className="mt-6 flex w-full flex-col items-center justify-center gap-5 sm:flex-row sm:flex-wrap">
            {indicados.map((indicado, i) => (
              <div key={i} className="awards-entrada w-full sm:w-auto" style={{ animationDelay: `${i * 0.25}s` }}>
                <CartaoIndicado indicado={indicado} estado={!revelado ? 'neutro' : indicado.vencedor ? 'vencedor' : 'apagado'} />
              </div>
            ))}
          </div>
        </>
      )}
      {revelado && <Confete />}
    </Palco>
  );
}

const ALTURA_PILAR = { '1º lugar': 'h-48 sm:h-56', '2º lugar': 'h-36 sm:h-40', '3º lugar': 'h-24 sm:h-28' };
const COR_PILAR = { '1º lugar': 'from-amber-300 to-amber-500', '2º lugar': 'from-slate-200 to-slate-400', '3º lugar': 'from-orange-300 to-orange-500' };

function SlidePodio({ dados, lugares, passo }) {
  // passo 0: titulo; depois revela um lugar por clique (3º, 2º, 1º).
  const revelados = lugares.slice(0, passo);
  const campeaoRevelado = revelados.includes('1º lugar');
  const ordemVisual = ['2º lugar', '1º lugar', '3º lugar'].filter((l) => lugares.includes(l));
  return (
    <Palco>
      <div className="text-sm font-bold uppercase tracking-[0.4em] text-amber-200/80">O grande final</div>
      <h2 className="mt-3 text-4xl font-black text-white sm:text-6xl">{campeaoRevelado ? `Campeão do ${dados.edicao.name}!` : 'O Pódio'}</h2>
      <div className="mt-10 flex w-full max-w-4xl items-end justify-center gap-3 sm:gap-6">
        {ordemVisual.map((lugar) => {
          const pessoas = dados.podio.filter((p) => p.detalhe === lugar);
          const visivel = revelados.includes(lugar);
          return (
            <div key={lugar} className="flex min-w-0 flex-1 flex-col items-center">
              <div className={`mb-3 flex min-h-[9rem] flex-col items-center justify-end gap-2 transition-all duration-700 ${visivel ? 'opacity-100' : 'translate-y-4 opacity-0'}`}>
                {visivel &&
                  pessoas.map((p) => (
                    <div key={p.pessoas[0].id} className="awards-entrada flex flex-col items-center gap-1">
                      <Avatar pessoa={p.pessoas[0]} tamanho={lugar === '1º lugar' ? 'h-24 w-24' : 'h-16 w-16'} texto="text-2xl" />
                      <div className="max-w-full truncate text-lg font-black text-white sm:text-xl">{p.pessoas[0].nome}</div>
                      <div className="font-bold text-amber-200">{p.valor}</div>
                    </div>
                  ))}
              </div>
              <div className={`flex w-full items-start justify-center rounded-t-2xl bg-gradient-to-b pt-3 text-3xl font-black text-black/60 ${ALTURA_PILAR[lugar]} ${COR_PILAR[lugar]}`}>
                {lugar.replace(' lugar', '')}
              </div>
            </div>
          );
        })}
      </div>
      {campeaoRevelado && <Confete />}
    </Palco>
  );
}

function SlideFim({ dados }) {
  return (
    <Palco>
      <div className="text-7xl" aria-hidden="true">🎉</div>
      <h2 className="mt-6 text-5xl font-black text-white sm:text-6xl">Obrigado, galera!</h2>
      <p className="mt-6 text-2xl text-amber-200">
        {dados.proximaEdicao ? `${dados.proximaEdicao} já começou. Bora jogar!` : 'Até a próxima edição!'}
      </p>
    </Palco>
  );
}

function Apresentacao({ dados, ocultas, onSair }) {
  const slides = useMemo(() => montarSlides(dados, ocultas), [dados, ocultas]);
  const [indice, setIndice] = useState(0);
  const [passo, setPasso] = useState(0);
  const slide = slides[indice];

  const avancar = useCallback(() => {
    if (passo + 1 < slide.passos) {
      setPasso(passo + 1);
    } else if (indice + 1 < slides.length) {
      setIndice(indice + 1);
      setPasso(0);
    }
  }, [indice, passo, slide, slides.length]);

  const voltar = useCallback(() => {
    if (passo > 0) {
      setPasso(passo - 1);
    } else if (indice > 0) {
      const anterior = slides[indice - 1];
      setIndice(indice - 1);
      setPasso(anterior.passos - 1);
    }
  }, [indice, passo, slides]);

  useEffect(() => {
    const tecla = (event) => {
      if (['ArrowRight', ' ', 'Enter', 'PageDown'].includes(event.key)) {
        event.preventDefault();
        avancar();
      } else if (['ArrowLeft', 'Backspace', 'PageUp'].includes(event.key)) {
        event.preventDefault();
        voltar();
      } else if (event.key === 'Escape') {
        onSair();
      }
    };
    window.addEventListener('keydown', tecla);
    return () => window.removeEventListener('keydown', tecla);
  }, [avancar, voltar, onSair]);

  // Tela cheia ao abrir; sair da tela cheia (Esc do navegador) fecha a apresentação.
  useEffect(() => {
    const el = document.documentElement;
    el.requestFullscreen?.().catch(() => {});
    const aoMudar = () => {
      if (!document.fullscreenElement) onSair();
    };
    document.addEventListener('fullscreenchange', aoMudar);
    return () => {
      document.removeEventListener('fullscreenchange', aoMudar);
      if (document.fullscreenElement) document.exitFullscreen?.().catch(() => {});
    };
  }, [onSair]);

  const progresso = ((indice + (passo + 1) / slide.passos) / slides.length) * 100;

  return (
    <div
      className="fixed inset-0 z-[100] cursor-pointer select-none overflow-y-auto bg-[radial-gradient(ellipse_at_top,#2d1b5a_0%,#120a24_55%,#05030b_100%)] text-white"
      onClick={avancar}
      role="presentation"
    >
      <style>{`
        @keyframes awards-entrada { from { opacity: 0; transform: translateY(24px) scale(0.97); } to { opacity: 1; transform: none; } }
        .awards-entrada { animation: awards-entrada 0.7s cubic-bezier(.2,.8,.2,1) both; }
        @keyframes awards-confete { to { transform: translateY(110vh) rotate(var(--giro)); opacity: 0.9; } }
        .awards-confete { animation-name: awards-confete; animation-timing-function: linear; animation-fill-mode: forwards; }
        @media (prefers-reduced-motion: reduce) { .awards-entrada, .awards-confete { animation: none; } .awards-confete { display: none; } }
      `}</style>
      <div key={`${indice}`} className="min-h-full py-10">
        <div className="flex min-h-[calc(100vh-5rem)] items-center">
          {slide.tipo === 'capa' && <SlideCapa dados={dados} />}
          {slide.tipo === 'numeros' && <SlideNumeros dados={dados} />}
          {slide.tipo === 'bloco' && <SlideBloco bloco={slide.bloco} />}
          {slide.tipo === 'categoria' && <SlideCategoria categoria={slide.categoria} passo={passo} />}
          {slide.tipo === 'podio' && <SlidePodio dados={dados} lugares={slide.lugares} passo={passo} />}
          {slide.tipo === 'fim' && <SlideFim dados={dados} />}
        </div>
      </div>
      <div className="fixed inset-x-0 bottom-0 h-1 bg-white/10">
        <div className="h-full bg-amber-300 transition-all duration-500" style={{ width: `${progresso}%` }} />
      </div>
      <button
        type="button"
        onClick={(event) => {
          event.stopPropagation();
          onSair();
        }}
        className="fixed right-4 top-4 rounded-full bg-white/10 px-3 py-1.5 text-xs font-bold text-white/70 hover:bg-white/20"
      >
        Sair (Esc)
      </button>
      <div className="fixed bottom-3 left-4 text-xs text-white/40">clique ou → avança · ← volta</div>
    </div>
  );
}

// ---------------------------------------------------------------------------------------------
// Preparação
// ---------------------------------------------------------------------------------------------

const classeCampo =
  'w-full rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm text-slate-800 dark:border-slate-600 dark:bg-slate-800 dark:text-slate-100';

function Card({ titulo, acao, children }) {
  return (
    <section className="rounded-2xl border border-slate-100 bg-white p-5 shadow sm:p-6 dark:border-slate-800 dark:bg-slate-900">
      <div className="mb-4 flex flex-wrap items-center justify-between gap-2">
        <h2 className="text-sm font-bold uppercase tracking-[0.2em] text-slate-500 dark:text-slate-400">{titulo}</h2>
        {acao}
      </div>
      {children}
    </section>
  );
}

/** Opções digitadas (uma por linha), sem linhas vazias nem repetidas. */
const opcoesDe = (texto) => [...new Set(texto.split('\n').map((o) => o.trim()).filter(Boolean))];

/** O que falta em cada categoria para poder salvar (mesmas regras do servidor). */
function problemasDe(categoria) {
  const problemas = [];
  if (!categoria.titulo.trim()) problemas.push('dê um nome');
  if (opcoesDe(categoria.opcoesTexto).length < 2) problemas.push('coloque pelo menos 2 opções de voto');
  return problemas;
}

function EditorComunidade({ edicaoId, comunidade }) {
  const queryClient = useQueryClient();
  const paraEdicao = (categorias) =>
    categorias.map((c) => ({ id: c.id, emoji: c.emoji, titulo: c.titulo, opcoesTexto: c.opcoes.map((o) => o.opcao).join('\n') }));
  const salvas = paraEdicao(comunidade.categorias);
  const [lista, setLista] = useState(() => salvas);
  const [aviso, setAviso] = useState(null);
  // Confirmação dentro da página (alguns navegadores bloqueiam a janelinha de confirmação).
  const [confirmando, setConfirmando] = useState(false);

  const { data: jogadores = [] } = useQuery({ queryKey: ['users'], queryFn: async () => (await api.get('/users')).data });

  const atualizar = () => queryClient.invalidateQueries({ queryKey: ['awards'] });

  const paraEnviar = () => lista.map((c) => ({ id: c.id || null, emoji: c.emoji, titulo: c.titulo, opcoes: opcoesDe(c.opcoesTexto) }));
  const alterado = JSON.stringify(paraEnviar()) !== JSON.stringify(salvas.map((c) => ({ id: c.id, emoji: c.emoji, titulo: c.titulo, opcoes: opcoesDe(c.opcoesTexto) })));
  const comProblema = lista.map(problemasDe);
  const tudoCerto = lista.length > 0 && comProblema.every((p) => p.length === 0);

  const salvar = useMutation({
    mutationFn: async () => (await api.put(`/admin/awards/${edicaoId}/comunidade`, paraEnviar())).data,
    onSuccess: (novo) => {
      setLista(paraEdicao(novo.categorias));
      setAviso({ tipo: 'ok', texto: 'Categorias da comunidade salvas.' });
      atualizar();
    },
    onError: (error) => setAviso({ tipo: 'erro', texto: error.message }),
  });

  // Abrir: salva antes o que estiver na tela (se mudou) e depois abre.
  const votacao = useMutation({
    mutationFn: async (aberta) => {
      if (aberta && alterado) {
        const novo = (await api.put(`/admin/awards/${edicaoId}/comunidade`, paraEnviar())).data;
        setLista(paraEdicao(novo.categorias));
      }
      return (await api.put(`/admin/awards/${edicaoId}/votacao`, { aberta })).data;
    },
    onSuccess: (novo) => {
      setConfirmando(false);
      setAviso({ tipo: 'ok', texto: novo.votacaoAberta ? 'Votação aberta! A galera foi avisada no Discord.' : 'Votação fechada.' });
      atualizar();
    },
    onError: (error) => {
      setConfirmando(false);
      setAviso({ tipo: 'erro', texto: error.message });
    },
  });

  const alterar = (i, campo, valor) => {
    setAviso(null);
    setLista((atual) => atual.map((c, j) => (j === i ? { ...c, [campo]: valor } : c)));
  };

  const adicionarJogadores = (i) => {
    const atuais = opcoesDe(lista[i].opcoesTexto);
    const novos = jogadores.map((j) => j.displayName).filter((nome) => !atuais.includes(nome));
    alterar(i, 'opcoesTexto', [...atuais, ...novos].join('\n'));
  };

  const pedirAbrirOuFechar = () => {
    setAviso(null);
    if (!comunidade.votacaoAberta && !tudoCerto) {
      setAviso({ tipo: 'erro', texto: 'Antes de abrir, complete as categorias marcadas em vermelho (ou remova as que não vai usar).' });
      return;
    }
    setConfirmando(true);
  };

  return (
    <Card
      titulo="Categorias da Comunidade (votadas pelos jogadores)"
      acao={
        <span className={`rounded-full px-3 py-1 text-xs font-black ${comunidade.votacaoAberta ? 'bg-green-100 text-green-700 dark:bg-green-900/40 dark:text-green-300' : 'bg-slate-100 text-slate-600 dark:bg-slate-800 dark:text-slate-300'}`}>
          {comunidade.votacaoAberta ? '🟢 Votação aberta' : '⚪ Votação fechada'} · {comunidade.votantes} {comunidade.votantes === 1 ? 'pessoa votou' : 'pessoas votaram'}
        </span>
      }
    >
      <ol className="mb-4 list-decimal space-y-1 pl-5 text-sm text-slate-600 dark:text-slate-300">
        <li>Monte as categorias com as opções de voto (uma por linha). O botão <strong>+ Adicionar todos os jogadores</strong> ajuda.</li>
        <li>Clique em <strong>Abrir votação</strong> (ele já salva). Os jogadores votam em <strong>Menu → Votação do Awards</strong>.</li>
        <li>Antes da cerimônia, <strong>feche a votação</strong>. Os 3 mais votados viram os indicados.</li>
      </ol>
      <div className="space-y-4">
        {lista.map((categoria, i) => {
          const problemas = comProblema[i];
          return (
            <div
              key={categoria.id || `nova-${i}`}
              className={`rounded-xl border p-4 ${problemas.length ? 'border-red-300 dark:border-red-800' : 'border-slate-200 dark:border-slate-700'}`}
            >
              <div className="flex gap-2">
                <input value={categoria.emoji} onChange={(e) => alterar(i, 'emoji', e.target.value)} maxLength={16} aria-label="Emoji" className={`${classeCampo} w-16 text-center`} />
                <input value={categoria.titulo} onChange={(e) => alterar(i, 'titulo', e.target.value)} maxLength={80} placeholder="Nome da categoria" aria-label="Nome da categoria" className={classeCampo} />
                <button
                  type="button"
                  onClick={() => setLista((atual) => atual.filter((_, j) => j !== i))}
                  className="rounded-xl px-3 text-slate-400 hover:bg-red-50 hover:text-red-600 dark:hover:bg-red-950/40"
                  aria-label="Remover categoria"
                >
                  <Trash2 className="h-4 w-4" />
                </button>
              </div>
              <textarea
                value={categoria.opcoesTexto}
                onChange={(e) => alterar(i, 'opcoesTexto', e.target.value)}
                rows={4}
                placeholder={'Opções de voto, uma por linha (jogadores, jogos, momentos...)'}
                aria-label="Opções de voto"
                className={`${classeCampo} mt-3`}
              />
              <div className="mt-2 flex flex-wrap items-center justify-between gap-2">
                <button type="button" onClick={() => adicionarJogadores(i)} className="text-xs font-bold text-primary hover:underline">
                  + Adicionar todos os jogadores
                </button>
                {problemas.length > 0 ? (
                  <span className="text-xs font-semibold text-red-600 dark:text-red-400">Falta: {problemas.join(' e ')}</span>
                ) : (
                  <span className="text-xs text-slate-400">{opcoesDe(categoria.opcoesTexto).length} opções</span>
                )}
              </div>
            </div>
          );
        })}
      </div>

      <button
        type="button"
        onClick={() => setLista((atual) => [...atual, { emoji: '🗳️', titulo: '', opcoesTexto: '' }])}
        className="mt-4 inline-flex items-center gap-1.5 text-sm font-bold text-primary hover:underline"
      >
        <Plus className="h-4 w-4" aria-hidden="true" /> Adicionar categoria
      </button>

      {aviso && (
        <p
          role={aviso.tipo === 'erro' ? 'alert' : 'status'}
          className={`mt-4 rounded-xl px-4 py-3 text-sm font-semibold ${aviso.tipo === 'ok' ? 'bg-green-50 text-green-700 dark:bg-green-950/40 dark:text-green-300' : 'bg-red-50 text-red-700 dark:bg-red-950/40 dark:text-red-300'}`}
        >
          {aviso.texto}
        </p>
      )}

      {confirmando ? (
        <div className="mt-4 rounded-xl border-2 border-amber-300 bg-amber-50 p-4 dark:border-amber-700 dark:bg-amber-950/30">
          <p className="text-sm font-semibold text-amber-900 dark:text-amber-100">
            {comunidade.votacaoAberta
              ? 'Fechar a votação? Ninguém mais poderá votar ou trocar o voto.'
              : `Abrir a votação com ${lista.length} ${lista.length === 1 ? 'categoria' : 'categorias'}? Os jogadores poderão votar e a galera será avisada no Discord.`}
          </p>
          <div className="mt-3 flex gap-2">
            <button
              type="button"
              onClick={() => votacao.mutate(!comunidade.votacaoAberta)}
              disabled={votacao.isPending}
              className={`rounded-xl px-4 py-2 text-sm font-bold text-white disabled:opacity-50 ${comunidade.votacaoAberta ? 'bg-slate-700 hover:bg-slate-900' : 'bg-green-600 hover:bg-green-700'}`}
            >
              {votacao.isPending ? 'Aguarde...' : comunidade.votacaoAberta ? 'Sim, fechar' : 'Sim, abrir votação'}
            </button>
            <button type="button" onClick={() => setConfirmando(false)} className="rounded-xl px-4 py-2 text-sm font-bold text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-slate-800">
              Cancelar
            </button>
          </div>
        </div>
      ) : (
        <div className="mt-4 flex flex-wrap items-center justify-end gap-3">
          {alterado && <span className="mr-auto text-xs font-semibold text-amber-600 dark:text-amber-300">Alterações não salvas</span>}
          <button
            type="button"
            onClick={() => salvar.mutate()}
            disabled={salvar.isPending || !alterado}
            className="inline-flex items-center gap-1.5 rounded-xl border border-slate-300 px-4 py-2 text-sm font-bold text-slate-700 hover:bg-slate-100 disabled:opacity-40 dark:border-slate-600 dark:text-slate-200 dark:hover:bg-slate-800"
          >
            <Save className="h-4 w-4" aria-hidden="true" /> {salvar.isPending ? 'Salvando...' : 'Salvar'}
          </button>
          <button
            type="button"
            onClick={pedirAbrirOuFechar}
            className={`rounded-xl px-4 py-2 text-sm font-bold text-white ${comunidade.votacaoAberta ? 'bg-slate-700 hover:bg-slate-900' : 'bg-green-600 hover:bg-green-700'}`}
          >
            {comunidade.votacaoAberta ? 'Fechar votação' : 'Abrir votação'}
          </button>
        </div>
      )}

      {comunidade.votacaoAberta && (
        <p className="mt-3 text-xs text-slate-500 dark:text-slate-400">
          Dá para editar com a votação aberta (clique em Salvar), mas tirar uma opção apaga os votos que ela tinha.
        </p>
      )}
    </Card>
  );
}

/** Publicar a Retrospectiva pública depois da cerimônia (antes disso seria spoiler). */
function CardRetrospectiva({ edicao, publicadaEm }) {
  const queryClient = useQueryClient();
  const [aviso, setAviso] = useState(null);
  const [confirmandoRemocao, setConfirmandoRemocao] = useState(false);
  const atualizar = () => {
    queryClient.invalidateQueries({ queryKey: ['awards'] });
    queryClient.invalidateQueries({ queryKey: ['retrospectivas'] });
    queryClient.invalidateQueries({ queryKey: ['retrospectiva'] });
  };

  const publicar = useMutation({
    mutationFn: async () => (await api.post(`/admin/awards/${edicao.id}/retrospectiva`)).data,
    onSuccess: () => {
      setAviso({ tipo: 'ok', texto: publicadaEm ? 'Retrospectiva atualizada.' : 'Retrospectiva publicada! A galera foi avisada no Discord.' });
      atualizar();
    },
    onError: (error) => setAviso({ tipo: 'erro', texto: error.message }),
  });
  const despublicar = useMutation({
    mutationFn: async () => api.delete(`/admin/awards/${edicao.id}/retrospectiva`),
    onSuccess: () => {
      setConfirmandoRemocao(false);
      setAviso({ tipo: 'ok', texto: 'Retrospectiva retirada do ar.' });
      atualizar();
    },
    onError: (error) => setAviso({ tipo: 'erro', texto: error.message }),
  });

  return (
    <Card
      titulo="Retrospectiva pública"
      acao={
        <span className={`rounded-full px-3 py-1 text-xs font-black ${publicadaEm ? 'bg-green-100 text-green-700 dark:bg-green-900/40 dark:text-green-300' : 'bg-slate-100 text-slate-600 dark:bg-slate-800 dark:text-slate-300'}`}>
          {publicadaEm ? `🟢 Publicada em ${new Date(publicadaEm).toLocaleDateString('pt-BR')}` : '⚪ Não publicada'}
        </span>
      }
    >
      <p className="text-sm text-slate-600 dark:text-slate-300">
        Depois da cerimônia, publique a retrospectiva: ela fica na aba <strong>Retrospectiva</strong> para todos, com os números, o pódio,
        os vencedores, todos os jogos zerados e o <strong>"Meu ano"</strong> de cada jogador. O portal guarda uma foto congelada da edição.
      </p>
      {edicao.active ? (
        <p className="mt-3 text-sm font-semibold text-amber-700 dark:text-amber-300">
          A {edicao.name} ainda está em andamento: faça a virada de edição antes de publicar.
        </p>
      ) : (
        <div className="mt-4 flex flex-wrap items-center gap-3">
          <button
            type="button"
            onClick={() => publicar.mutate()}
            disabled={publicar.isPending}
            className="rounded-xl bg-primary px-4 py-2 text-sm font-bold text-white hover:bg-secondary disabled:opacity-50"
          >
            {publicar.isPending ? 'Publicando...' : publicadaEm ? 'Atualizar retrospectiva' : 'Publicar retrospectiva'}
          </button>
          {publicadaEm && !confirmandoRemocao && (
            <button type="button" onClick={() => setConfirmandoRemocao(true)} className="text-sm font-bold text-slate-500 hover:text-red-600 hover:underline">
              Tirar do ar
            </button>
          )}
          {confirmandoRemocao && (
            <span className="inline-flex items-center gap-2 text-sm">
              <span className="font-semibold text-red-700 dark:text-red-300">Tirar a retrospectiva do ar?</span>
              <button type="button" onClick={() => despublicar.mutate()} className="rounded-lg bg-red-600 px-3 py-1 font-bold text-white hover:bg-red-700">
                Sim
              </button>
              <button type="button" onClick={() => setConfirmandoRemocao(false)} className="rounded-lg px-3 py-1 font-bold text-slate-600 hover:bg-slate-100 dark:text-slate-300 dark:hover:bg-slate-800">
                Cancelar
              </button>
            </span>
          )}
        </div>
      )}
      {aviso && (
        <p className={`mt-3 rounded-xl px-4 py-3 text-sm font-semibold ${aviso.tipo === 'ok' ? 'bg-green-50 text-green-700 dark:bg-green-950/40 dark:text-green-300' : 'bg-red-50 text-red-700 dark:bg-red-950/40 dark:text-red-300'}`}>
          {aviso.texto}
        </p>
      )}
    </Card>
  );
}

export default function AdminAwardsPage() {
  const [edicaoId, setEdicaoId] = useState(null);
  const [apresentando, setApresentando] = useState(false);
  const [ocultas, setOcultas] = useState([]);

  const { data: edicoes = [] } = useQuery({ queryKey: ['editions'], queryFn: async () => (await api.get('/editions')).data });
  const { data: dados, isLoading, error } = useQuery({
    queryKey: ['awards', edicaoId],
    queryFn: async () => (await api.get('/admin/awards', { params: edicaoId ? { editionId: edicaoId } : undefined })).data,
  });

  const idDaEdicao = dados?.edicao?.id;
  useEffect(() => {
    if (idDaEdicao) setOcultas(lerEscolhas(idDaEdicao));
  }, [idDaEdicao]);

  const alternarCategoria = (codigo) => {
    const novas = ocultas.includes(codigo) ? ocultas.filter((c) => c !== codigo) : [...ocultas, codigo];
    setOcultas(novas);
    salvarEscolhas(idDaEdicao, novas);
  };

  const sair = useCallback(() => setApresentando(false), []);

  if (isLoading) {
    return (
      <div className="flex min-h-[50vh] items-center justify-center">
        <div className="h-12 w-12 animate-spin rounded-full border-b-2 border-primary" />
      </div>
    );
  }
  if (error) {
    return <p className="mx-auto max-w-3xl text-red-600">{error.message}</p>;
  }
  // Site mais novo que o servidor (ex.: backend não foi reiniciado depois de atualizar o código).
  if (!dados?.comunidade || !Array.isArray(dados?.categorias)) {
    return (
      <p className="mx-auto max-w-3xl rounded-xl bg-amber-50 px-4 py-3 text-amber-800 dark:bg-amber-950/40 dark:text-amber-200">
        O servidor está numa versão diferente do site. Reinicie o backend e recarregue a página.
      </p>
    );
  }

  const comDados = dados.categorias.filter((c) => c.indicados.length > 0);
  const semDados = dados.categorias.filter((c) => c.indicados.length === 0);

  return (
    <div className="mx-auto max-w-4xl space-y-6">
      {apresentando && <Apresentacao dados={dados} ocultas={ocultas} onSair={sair} />}

      <div className="flex flex-wrap items-end justify-between gap-4">
        <div>
          <h1 className="flex items-center gap-2 text-4xl font-bold">
            <Trophy className="h-8 w-8 text-amber-500" aria-hidden="true" /> Awards
          </h1>
          <p className="mt-2 text-sm text-slate-500 dark:text-slate-400">
            A cerimônia de fim de edição. Prepare aqui e clique em <strong>Começar apresentação</strong> para abrir em tela cheia.
          </p>
        </div>
        <select
          value={edicaoId || dados.edicao.id}
          onChange={(e) => setEdicaoId(e.target.value)}
          aria-label="Edição"
          className="rounded-full border border-slate-300 bg-white px-3 py-1.5 text-sm font-bold text-slate-700 dark:border-slate-600 dark:bg-slate-800 dark:text-slate-100"
        >
          {edicoes.map((e) => (
            <option key={e.id} value={e.id}>
              {e.name}
              {e.active ? ' (atual)' : ''}
            </option>
          ))}
        </select>
      </div>

      <button
        type="button"
        onClick={() => setApresentando(true)}
        className="flex w-full items-center justify-center gap-2 rounded-2xl bg-gradient-to-r from-amber-400 to-amber-600 px-6 py-4 text-lg font-black text-amber-950 shadow-lg transition hover:brightness-105"
      >
        <Play className="h-6 w-6" aria-hidden="true" /> Começar apresentação
      </button>

      <Card
        titulo={`Categorias (${comDados.length - ocultas.filter((c) => comDados.some((d) => d.codigo === c)).length} na apresentação)`}
      >
        {ORDEM_BLOCOS.filter((bloco) => comDados.some((c) => c.bloco === bloco)).map((bloco) => (
          <div key={bloco} className="mb-5 last:mb-0">
            <h3 className="mb-2 text-sm font-black text-slate-700 dark:text-slate-200">
              {BLOCOS[bloco].emoji} {BLOCOS[bloco].titulo}
            </h3>
            <ul className="space-y-1.5">
              {comDados
                .filter((c) => c.bloco === bloco)
                .map((c) => {
                  return (
                    <li key={c.codigo}>
                      <label className="flex cursor-pointer items-start gap-3 rounded-xl px-2 py-2 hover:bg-slate-50 dark:hover:bg-slate-800/60">
                        <input type="checkbox" checked={!ocultas.includes(c.codigo)} onChange={() => alternarCategoria(c.codigo)} className="mt-1 h-4 w-4 accent-amber-500" />
                        <span className="min-w-0 flex-1">
                          <span className="font-bold text-slate-800 dark:text-slate-100">
                            {c.emoji} {c.titulo}
                          </span>
                          <span className="block text-xs text-slate-500 dark:text-slate-400">{c.criterio}</span>
                        </span>
                      </label>
                    </li>
                  );
                })}
            </ul>
          </div>
        ))}
        {semDados.length > 0 && (
          <p className="mt-4 text-xs text-slate-400">
            Sem dados nesta edição, ficam de fora: {semDados.map((c) => `${c.emoji} ${c.titulo}`).join(' · ')}
          </p>
        )}
      </Card>

      <EditorComunidade key={dados.edicao.id} edicaoId={dados.edicao.id} comunidade={dados.comunidade} />

      <CardRetrospectiva edicao={dados.edicao} publicadaEm={dados.retrospectivaPublicadaEm} />
    </div>
  );
}
