// Saldo do dia escolhido. Vem do consolidado, que recebe os lançamentos por evento.
import * as api from './api.js';
import { tentar } from './avisos.js';
import { $ } from './elementos.js';
import { moeda, momento } from './formatos.js';

const TENTATIVAS = 10;
const INTERVALO_MS = 500;
const esperar = (ms) => new Promise((pronto) => { setTimeout(pronto, ms); });

let atualizadoEm = null;
let disponivel = false;

/** @param vigente diz se a resposta ainda interessa: a pessoa pode ter mudado de dia */
export async function carregarSaldo(data, vigente) {
  await tentar(async () => {
    const resposta = await api.saldo(data, data);
    if (vigente()) {
      mostrar(resposta);
    }
  }, () => {
    if (vigente()) {
      mostrarIndisponivel();
    }
  });
}

/**
 * Relê o saldo até ele incluir o lançamento, normalmente em menos de 1 segundo.
 * @returns {Promise<boolean>} se o lançamento já entrou
 */
export async function acompanharSaldo(data, vigente, registradoEm) {
  const incluido = () => atualizadoEm !== null && Date.parse(atualizadoEm) >= Date.parse(registradoEm);
  for (let i = 0; i < TENTATIVAS && vigente() && !incluido(); i++) {
    await esperar(INTERVALO_MS);
    await carregarSaldo(data, vigente);
  }
  if (vigente() && disponivel && !incluido()) {
    $('atualidade').textContent = 'O saldo ainda não inclui o último lançamento. Ele será somado em instantes.';
  }
  return incluido();
}

function mostrar(resposta) {
  const [dia] = resposta.dias;
  $('inicial').textContent = moeda(dia.saldoInicial);
  $('entradas').textContent = moeda(dia.totalCreditos);
  $('saidas').textContent = moeda(dia.totalDebitos);
  $('final').textContent = moeda(dia.saldoFinal);
  atualizadoEm = resposta.atualizadoEm;
  disponivel = true;
  $('atualidade').textContent = atualizadoEm ? `Saldo atualizado em ${momento(atualizadoEm)}.` : '';
}

function mostrarIndisponivel() {
  ['inicial', 'entradas', 'saidas', 'final'].forEach((id) => { $(id).textContent = '–'; });
  disponivel = false;
  $('atualidade').textContent = 'Saldo indisponível no momento. Você pode continuar lançando.';
}
