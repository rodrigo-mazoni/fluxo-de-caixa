// Relatório de saldo por período e exportação em CSV.
import * as api from './api.js';
import { tentar } from './avisos.js';
import { $, celula, linha } from './elementos.js';
import { dataCurta, hoje, moeda, relatorioEmCsv } from './formatos.js';

const formulario = $('periodo');

let relatorio = null;

export function iniciarPeriodo() {
  formulario.addEventListener('submit', (evento) => {
    evento.preventDefault();
    consultarPeriodo();
  });
  $('todos').addEventListener('change', () => { if (relatorio) mostrar(); });
  $('csv').addEventListener('click', baixarCsv);
}

export function abrirMesAtual() {
  formulario.inicio.value = `${hoje().slice(0, 7)}-01`;
  formulario.fim.value = hoje();
  return consultarPeriodo();
}

/** Depois de um lançamento, só há o que atualizar se um relatório estiver na tela. */
export async function atualizarPeriodo() {
  if (relatorio) {
    await consultarPeriodo();
  }
}

async function consultarPeriodo() {
  const { inicio, fim } = Object.fromEntries(new FormData(formulario));
  if (!inicio || !fim) {
    mostrarErro('Informe as duas datas.');
    return;
  }
  await tentar(async () => {
    const { dias } = await api.saldo(inicio, fim);
    relatorio = { inicio, fim, dias };
    $('erro-periodo').textContent = '';
    $('csv').disabled = false;
    mostrar();
  }, mostrarErro);
}

function mostrar() {
  const dias = relatorio.dias.filter((dia) => $('todos').checked || dia.quantidadeLancamentos > 0);
  $('relatorio').tBodies[0].replaceChildren(...dias.map(linhaDoDia));
  $('relatorio').hidden = dias.length === 0;
  $('sem-movimento').hidden = dias.length > 0;
}

function mostrarErro(texto) {
  relatorio = null;
  $('csv').disabled = true;
  $('relatorio').hidden = true;
  $('sem-movimento').hidden = true;
  $('erro-periodo').textContent = texto;
}

const linhaDoDia = (dia) => linha(
  celula(dataCurta(dia.data)),
  celula(moeda(dia.saldoInicial), 'numero secundaria'),
  celula(moeda(dia.totalCreditos), 'numero entradas'),
  celula(moeda(dia.totalDebitos), 'numero saidas'),
  celula(moeda(dia.saldoFinal), 'numero final'),
  celula(dia.quantidadeLancamentos, 'numero secundaria'),
);

function baixarCsv() {
  const link = document.createElement('a');
  link.href = URL.createObjectURL(new Blob([relatorioEmCsv(relatorio.dias)], { type: 'text/csv;charset=utf-8' }));
  link.download = `saldo-${relatorio.inicio}-a-${relatorio.fim}.csv`;
  link.click();
  setTimeout(() => URL.revokeObjectURL(link.href), 1000);
}
