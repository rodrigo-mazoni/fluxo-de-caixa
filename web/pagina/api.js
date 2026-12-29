import { SessaoEncerrada, token } from './sessao.js';

export class ErroDaApi extends Error {
  constructor(status, problema) {
    super(problema?.erros?.map((e) => `${e.campo}: ${e.mensagem}`).join(' ') || problema?.detail
      || 'Não foi possível concluir. Tente novamente.');
    this.status = status;
  }

  /** A operação pode ou não ter sido feita: repetir com a mesma chave é o caminho seguro. */
  get incerto() {
    return this.status === 0 || this.status >= 500;
  }
}

async function chamar(caminho, opcoes = {}) {
  const autorizacao = { Authorization: `Bearer ${await token()}` };
  let resposta;
  try {
    resposta = await fetch(caminho, {
      ...opcoes, headers: { ...opcoes.headers, ...autorizacao }, signal: AbortSignal.timeout(20_000),
    });
  } catch {
    throw new ErroDaApi(0, { detail: 'Sem resposta do sistema. Confira se ele está ligado e tente novamente.' });
  }
  if (resposta.status === 401) {
    throw new SessaoEncerrada();
  }
  const corpo = await resposta.json().catch(() => null);
  if (!resposta.ok) {
    throw new ErroDaApi(resposta.status, corpo);
  }
  return { corpo, novo: resposta.status === 201 };
}

/** O valor vai como texto já validado, sem passar por ponto flutuante. */
export const registrar = (chave, { tipo, valor, data, descricao }) => chamar('/api/v1/lancamentos', {
  method: 'POST',
  headers: { 'Content-Type': 'application/json', 'Idempotency-Key': chave },
  body: `{"tipo":${JSON.stringify(tipo)},"valor":${valor},"data":${JSON.stringify(data)},`
    + `"descricao":${JSON.stringify(descricao || null)}}`,
});

export const estornar = (id) => chamar(`/api/v1/lancamentos/${id}/estorno`, { method: 'POST' });

export const extrato = async (data, cursor = 0) =>
  (await chamar(`/api/v1/lancamentos?${new URLSearchParams({ data, cursor })}`)).corpo;

export const saldo = async (inicio, fim) =>
  (await chamar(`/api/v1/consolidados?${new URLSearchParams({ inicio, fim })}`)).corpo;
