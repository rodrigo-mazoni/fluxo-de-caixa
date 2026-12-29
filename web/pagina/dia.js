// O dia escolhido e o que depende dele: extrato e saldo.
import { $ } from './elementos.js';
import { carregarExtrato } from './extrato.js';
import { hoje } from './formatos.js';
import { acompanharSaldo, carregarSaldo } from './saldo.js';

const campo = $('dia');

let consulta = 0; // descarta a resposta de um dia que já não é o escolhido
let aoTrocarDia;

export function iniciarDia(trocouDeDia) {
  aoTrocarDia = trocouDeDia;
  $('anterior').addEventListener('click', () => andar(-1));
  $('seguinte').addEventListener('click', () => andar(1));
  campo.addEventListener('change', () => abrirDia(campo.value || hoje()));
}

export function abrirDia(data) {
  const limite = hoje();
  campo.max = limite;
  campo.value = data > limite ? limite : data;
  $('seguinte').disabled = campo.value >= limite;
  aoTrocarDia(campo.value);
  return carregar();
}

/** Recarrega o dia; a função devolvida espera o lançamento entrar no saldo. */
export async function recarregarDia() {
  const vigente = await carregar();
  return (lancamento) => acompanharSaldo(campo.value, vigente, lancamento.criadoEm);
}

/** Extrato e saldo vêm de serviços diferentes: a falha de um não esconde o outro. */
async function carregar() {
  const esta = ++consulta;
  const vigente = () => esta === consulta;
  await Promise.all([carregarExtrato(campo.value, vigente), carregarSaldo(campo.value, vigente)]);
  return vigente;
}

function andar(dias) {
  const data = new Date(`${campo.value}T12:00:00Z`);
  data.setUTCDate(data.getUTCDate() + dias);
  abrirDia(data.toISOString().slice(0, 10));
}
