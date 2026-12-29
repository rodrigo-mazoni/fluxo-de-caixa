// Lançamentos do dia escolhido, página a página.
import * as api from './api.js';
import { tentar } from './avisos.js';
import { $, celula, linha } from './elementos.js';
import { horaDoRegistro, moeda } from './formatos.js';

const corpo = $('extrato').tBodies[0];

let estornados = new Set();
let descricoes = new Map();
let aoPedirEstorno;

/** @param pedirEstorno recebe o lançamento e o botão que a pessoa apertou */
export function iniciarExtrato(pedirEstorno) {
  aoPedirEstorno = pedirEstorno;
}

/** @param vigente diz se a resposta ainda interessa: a pessoa pode ter mudado de dia */
export async function carregarExtrato(data, vigente) {
  await tentar(async () => {
    const pagina = await api.extrato(data);
    if (vigente()) {
      estornados = new Set();
      descricoes = new Map();
      corpo.replaceChildren();
      acrescentar(pagina, data, vigente);
    }
  });
}

function acrescentar(pagina, data, vigente) {
  pagina.itens.forEach((item) => descricoes.set(item.id, item.descricao));
  pagina.itens.filter((item) => item.estornoDe).forEach((item) => estornados.add(item.estornoDe));
  corpo.append(...pagina.itens.map(linhaDoLancamento));
  marcarEstornados();
  $('extrato').hidden = corpo.rows.length === 0;
  $('sem-lancamentos').hidden = corpo.rows.length > 0;
  $('mais').hidden = pagina.proximoCursor === null;
  $('mais').onclick = () => carregarMais(pagina.proximoCursor, data, vigente);
}

async function carregarMais(cursor, data, vigente) {
  $('mais').disabled = true;
  await tentar(async () => {
    const pagina = await api.extrato(data, cursor);
    if (vigente()) {
      acrescentar(pagina, data, vigente);
    }
  });
  $('mais').disabled = false;
}

/** O estorno pode vir em uma página posterior à do lançamento original. */
function marcarEstornados() {
  corpo.querySelectorAll('button').forEach((botao) => {
    if (estornados.has(botao.dataset.id)) {
      botao.replaceWith('Estornado');
    }
  });
}

function linhaDoLancamento(item) {
  const credito = item.tipo === 'CREDITO';
  const acao = celula('', 'acao');
  if (!item.estornoDe) {
    acao.append(botaoDeEstorno(item));
  }
  return linha(celula(horaDoRegistro(item.criadoEm, item.data), 'hora'), celula(descrever(item), 'descricao'),
    celula(`${credito ? '+' : '−'} ${moeda(item.valor)}`, `numero ${credito ? 'credito' : 'debito'}`), acao);
}

function botaoDeEstorno(item) {
  const botao = document.createElement('button');
  botao.type = 'button';
  botao.className = 'discreto';
  botao.textContent = 'Estornar';
  botao.dataset.id = item.id;
  botao.addEventListener('click', () => aoPedirEstorno(item, botao));
  return botao;
}

function descrever(item) {
  if (!item.estornoDe) {
    return item.descricao ?? 'Sem descrição';
  }
  const original = descricoes.get(item.estornoDe);
  return original ? `Estorno de “${original}”` : 'Estorno';
}
