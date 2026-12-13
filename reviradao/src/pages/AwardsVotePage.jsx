import { useQuery, useMutation, useQueryClient } from '@tanstack/react-query';
import { Check, Vote } from 'lucide-react';
import { useState } from 'react';
import api from '../services/api';
import { useAuth } from '../contexts/AuthContext';

/** Compara nomes sem acento e sem maiúsculas (mesma regra do servidor para "não vale votar em si mesmo"). */
const normalizar = (texto) =>
  String(texto || '')
    .normalize('NFD')
    .replace(/\p{M}/gu, '')
    .trim()
    .replace(/\s+/g, ' ')
    .toLowerCase();

function CategoriaParaVotar({ categoria, souEu }) {
  const queryClient = useQueryClient();
  const [erro, setErro] = useState(null);

  const votar = useMutation({
    mutationFn: async (opcao) => (await api.put(`/awards/votacao/${categoria.id}`, { opcao })).data,
    onMutate: () => setErro(null),
    onSuccess: (atualizada) => {
      queryClient.setQueryData(['awards-votacao'], (atual) =>
        atual ? { ...atual, categorias: atual.categorias.map((c) => (c.id === atualizada.id ? atualizada : c)) } : atual
      );
      queryClient.invalidateQueries({ queryKey: ['awards-votacao-menu'] });
    },
    onError: (error) => setErro(error.message),
  });

  const escolhida = votar.isPending ? votar.variables : categoria.meuVoto;

  return (
    <section className="rounded-2xl border border-slate-100 bg-white p-5 shadow sm:p-6 dark:border-slate-800 dark:bg-slate-900">
      <div className="mb-4 flex items-center gap-3">
        <span className="text-3xl" aria-hidden="true">{categoria.emoji}</span>
        <h2 className="min-w-0 flex-1 text-xl font-black text-slate-900 dark:text-slate-100">{categoria.titulo}</h2>
        {categoria.meuVoto && (
          <span className="inline-flex items-center gap-1 rounded-full bg-green-100 px-2.5 py-1 text-xs font-bold text-green-700 dark:bg-green-900/40 dark:text-green-300">
            <Check className="h-3.5 w-3.5" aria-hidden="true" /> Votou
          </span>
        )}
      </div>
      <div className="grid gap-2 sm:grid-cols-2" role="radiogroup" aria-label={categoria.titulo}>
        {categoria.opcoes.map((opcao) => {
          const marcada = escolhida === opcao;
          const proprio = souEu(opcao);
          return (
            <button
              key={opcao}
              type="button"
              role="radio"
              aria-checked={marcada}
              disabled={proprio || votar.isPending}
              title={proprio ? 'Não vale votar em si mesmo 😄' : undefined}
              onClick={() => votar.mutate(opcao)}
              className={`flex items-center justify-between gap-2 rounded-xl border-2 px-4 py-3 text-left text-sm font-bold transition ${
                marcada
                  ? 'border-amber-400 bg-amber-50 text-amber-900 dark:bg-amber-400/10 dark:text-amber-200'
                  : 'border-slate-200 text-slate-700 hover:border-primary hover:bg-primary/5 dark:border-slate-700 dark:text-slate-200'
              } disabled:cursor-not-allowed disabled:opacity-40`}
            >
              <span className="min-w-0 break-words">{opcao}</span>
              {marcada && <Check className="h-4 w-4 shrink-0" aria-hidden="true" />}
            </button>
          );
        })}
      </div>
      {erro && <p className="mt-3 text-sm font-semibold text-red-600">{erro}</p>}
    </section>
  );
}

export default function AwardsVotePage() {
  const { user } = useAuth();
  const { data: votacao, isLoading, error } = useQuery({
    queryKey: ['awards-votacao'],
    // 204 (sem votação aberta) chega como texto vazio.
    queryFn: async () => (await api.get('/awards/votacao')).data || null,
  });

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

  if (!votacao) {
    return (
      <div className="mx-auto max-w-3xl">
        <h1 className="mb-6 text-4xl font-bold">Votação do Awards</h1>
        <section className="rounded-2xl border border-slate-100 bg-white p-6 text-center shadow dark:border-slate-800 dark:bg-slate-900">
          <div className="text-5xl" aria-hidden="true">🗳️</div>
          <p className="mt-3 text-slate-600 dark:text-slate-300">Nenhuma votação aberta agora. Quando a equipe abrir, avisamos no Discord!</p>
        </section>
      </div>
    );
  }

  const votadas = votacao.categorias.filter((c) => c.meuVoto).length;
  const total = votacao.categorias.length;
  const souEu = (opcao) => normalizar(opcao) === normalizar(user?.displayName);

  return (
    <div className="mx-auto max-w-3xl space-y-6">
      <div>
        <h1 className="flex items-center gap-2 text-4xl font-bold">
          <Vote className="h-8 w-8 text-amber-500" aria-hidden="true" /> Votação do Awards
        </h1>
        <p className="mt-2 text-sm text-slate-500 dark:text-slate-400">
          Categorias da Comunidade do <strong>{votacao.edicao.name}</strong>. Seu voto é secreto e você pode trocar até a votação fechar.
          O resultado só aparece na cerimônia! 🏆
        </p>
      </div>

      <div className="rounded-2xl bg-gradient-to-r from-indigo-700 to-purple-800 px-5 py-4 text-white shadow">
        <div className="flex items-center justify-between text-sm font-bold">
          <span>Você votou em {votadas} de {total} {total === 1 ? 'categoria' : 'categorias'}</span>
          {votadas === total && <span>Tudo votado! 🎉</span>}
        </div>
        <div className="mt-2 h-2 overflow-hidden rounded-full bg-white/20">
          <div className="h-full rounded-full bg-amber-300 transition-all" style={{ width: `${total ? (votadas / total) * 100 : 0}%` }} />
        </div>
      </div>

      {votacao.categorias.map((categoria) => (
        <CategoriaParaVotar key={categoria.id} categoria={categoria} souEu={souEu} />
      ))}
    </div>
  );
}
