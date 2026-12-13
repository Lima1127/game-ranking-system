import { useState } from 'react';
import { useMutation, useQuery, useQueryClient } from '@tanstack/react-query';
import { ExternalLink } from 'lucide-react';
import api from '../services/api';
import JanelaFoco from './JanelaFoco';

/**
 * Definir o ano de lançamento de um jogo (só a equipe). Para jogos fora da Steam, sugere o ano
 * pela Wikidata (base aberta da Wikipédia); a equipe confere e confirma. Também dá para digitar.
 */
export default function JanelaAnoLancamento({ jogo, onFechar }) {
  const queryClient = useQueryClient();
  const [anoDigitado, setAnoDigitado] = useState('');
  const [erro, setErro] = useState(null);

  const { data: sugestoes = [], isLoading, isError } = useQuery({
    queryKey: ['sugestoes-ano', jogo.id],
    queryFn: async () => (await api.get(`/games/${jogo.id}/release-year-suggestions`)).data,
  });

  const salvar = useMutation({
    mutationFn: async (ano) => (await api.patch(`/games/${jogo.id}/release-year`, { releaseYear: ano })).data,
    onSuccess: () => {
      queryClient.invalidateQueries({ queryKey: ['games'] });
      onFechar();
    },
    onError: (error) => setErro(error.message),
  });

  const anoValido = /^\d{4}$/.test(anoDigitado) && Number(anoDigitado) >= 1970 && Number(anoDigitado) <= 2100;

  return (
    <JanelaFoco titulo="Ano de lançamento" subtitulo={jogo.name} largura="max-w-lg" onFechar={onFechar}>
      <p className="mb-3 text-sm text-slate-600 dark:text-slate-300">
        Sugestões da <strong>Wikidata</strong> (base aberta da Wikipédia). Confira se é o jogo certo antes de usar.
      </p>
      {isLoading && <p className="text-sm text-slate-500">Buscando...</p>}
      {!isLoading && (isError || sugestoes.length === 0) && (
        <p className="rounded-xl bg-slate-50 px-4 py-3 text-sm text-slate-600 dark:bg-slate-800 dark:text-slate-300">
          Nenhuma sugestão encontrada. Digite o ano abaixo.
        </p>
      )}
      <ul className="space-y-2">
        {sugestoes.map((s) => (
          <li key={s.wikidataId} className="flex items-center gap-3 rounded-xl border border-slate-200 px-3 py-2 dark:border-slate-700">
            <span className="text-2xl font-black text-primary">{s.ano}</span>
            <span className="min-w-0 flex-1">
              <span className="block truncate font-bold text-slate-800 dark:text-slate-100">{s.nome}</span>
              <a href={s.link} target="_blank" rel="noreferrer" className="inline-flex items-center gap-1 text-xs text-slate-500 hover:text-primary hover:underline">
                {s.descricao || 'ver na Wikidata'} <ExternalLink className="h-3 w-3" aria-hidden="true" />
              </a>
            </span>
            <button
              type="button"
              onClick={() => salvar.mutate(s.ano)}
              disabled={salvar.isPending}
              className="shrink-0 rounded-lg bg-primary px-3 py-1.5 text-sm font-bold text-white hover:bg-secondary disabled:opacity-50"
            >
              Usar {s.ano}
            </button>
          </li>
        ))}
      </ul>
      <div className="mt-4 flex items-center gap-2 border-t border-slate-200 pt-4 dark:border-slate-700">
        <input
          value={anoDigitado}
          onChange={(e) => setAnoDigitado(e.target.value.replace(/\D/g, '').slice(0, 4))}
          inputMode="numeric"
          placeholder="Ex.: 1996"
          aria-label="Ano de lançamento"
          className="w-28 rounded-xl border border-slate-300 bg-white px-3 py-2 text-sm dark:border-slate-600 dark:bg-slate-800 dark:text-slate-100"
        />
        <button
          type="button"
          onClick={() => salvar.mutate(Number(anoDigitado))}
          disabled={!anoValido || salvar.isPending}
          className="rounded-xl border border-slate-300 px-3 py-2 text-sm font-bold text-slate-700 hover:bg-slate-100 disabled:opacity-40 dark:border-slate-600 dark:text-slate-200 dark:hover:bg-slate-800"
        >
          Usar este ano
        </button>
      </div>
      {erro && <p className="mt-3 text-sm font-semibold text-red-600">{erro}</p>}
    </JanelaFoco>
  );
}
