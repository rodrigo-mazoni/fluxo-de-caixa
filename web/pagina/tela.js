import * as api from './api.js';
import { dataCurta, horaDoRegistro, hoje, lerValor, moeda, momento, relatorioEmCsv } from './formatos.js';
import { SessaoEncerrada, entrar, iniciar, sair } from './sessao.js';

const $ = (id) => document.getElementById(id);
const esperar = (ms) => new Promise((pronto) => { setTimeout(pronto, ms); });

const dia = $('dia');
const novo = $('novo');
const periodo = $('periodo');

let consulta = 0; // descarta a resposta de um dia que já não é o escolhido
let atualizadoEm = null;
let estornados = new Set();
let descricoes = new Map();
let chave = crypto.randomUUID(); // a mesma até o registro dar certo: repetir não duplica
let relatorio = null;

// ---------- avisos

function avisar(texto, falha = false) {
  $('aviso').textContent = texto;
  $('aviso').classList.toggle('falha', falha);
}

function pedirLogin(texto) {
  $('painel').hidden = true;
  $('conta').hidden = true;
  $('entrada').hidden = false;
  if (texto) {
    $('motivo').textContent = texto;
  }
}

/** Executa uma ação da pessoa e transforma qualquer erro em texto na tela. */
async function tentar(acao, mostrar = (texto) => avisar(texto, true)) {
  try {
    await acao();
  } catch (e) {
    if (e instanceof SessaoEncerrada) {
      pedirLogin('Sua sessão terminou. Entre de novo para continuar.');
    } else if (e instanceof api.ErroDaApi) {
      mostrar(e.message);
    } else {
      console.error(e);
      mostrar('Algo deu errado nesta página. Recarregue e tente novamente.');
    }
  }
}

// ---------- dia

function abrirDia(data) {
  const limite = hoje();
  chave = crypto.randomUUID();
  dia.max = limite;
  dia.value = data > limite ? limite : data;
  $('seguinte').disabled = dia.value >= limite;
  $('registrar').textContent = `Registrar em ${dataCurta(dia.value)}`;
  return carregarDia();
}

/** Extrato e saldo vêm de serviços diferentes: a falha de um não esconde o outro. */
async function carregarDia() {
  const atual = ++consulta;
  await Promise.all([
    tentar(async () => {
      const pagina = await api.extrato(dia.value);
      if (atual === consulta) {
        estornados = new Set();
        descricoes = new Map();
        $('extrato').tBodies[0].replaceChildren();
        mostrarPagina(pagina);
      }
    }),
    carregarSaldo(atual),
  ]);
}

async function carregarSaldo(atual) {
  await tentar(async () => {
    const resposta = await api.saldo(dia.value, dia.value);
    if (atual === consulta) {
      mostrarSaldo(resposta);
    }
  }, () => {
    if (atual === consulta) {
      ['inicial', 'entradas', 'saidas', 'final'].forEach((id) => { $(id).textContent = '–'; });
      $('atualidade').textContent = 'Saldo indisponível no momento. Você pode continuar lançando.';
    }
  });
}

function mostrarSaldo(resposta) {
  const [d] = resposta.dias;
  $('inicial').textContent = moeda(d.saldoInicial);
  $('entradas').textContent = moeda(d.totalCreditos);
  $('saidas').textContent = moeda(d.totalDebitos);
  $('final').textContent = moeda(d.saldoFinal);
  atualizadoEm = resposta.atualizadoEm;
  $('atualidade').textContent = atualizadoEm ? `Saldo atualizado em ${momento(atualizadoEm)}.` : '';
}

/** O saldo chega ao consolidado por evento, normalmente em menos de 1 segundo. */
async function acompanharSaldo() {
  const atual = consulta;
  const antes = atualizadoEm;
  for (let i = 0; i < 10 && atual === consulta; i++) {
    await esperar(500);
    await carregarSaldo(atual);
    if (atualizadoEm !== antes) {
      if (relatorio) {
        await consultarPeriodo();
      }
      return;
    }
  }
  if (atual === consulta && $('final').textContent !== '–') {
    $('atualidade').textContent = 'O saldo ainda não inclui o último lançamento. Ele será somado em instantes.';
  }
}

function mostrarPagina(pagina) {
  const corpo = $('extrato').tBodies[0];
  pagina.itens.forEach((item) => descricoes.set(item.id, item.descricao));
  pagina.itens.filter((item) => item.estornoDe).forEach((item) => estornados.add(item.estornoDe));
  corpo.append(...pagina.itens.map(linhaDoExtrato));
  corpo.querySelectorAll('button').forEach((botao) => {
    if (estornados.has(botao.dataset.id)) {
      botao.replaceWith('Estornado');
    }
  });
  $('extrato').hidden = corpo.rows.length === 0;
  $('sem-lancamentos').hidden = corpo.rows.length > 0;
  $('mais').hidden = pagina.proximoCursor === null;
  $('mais').onclick = () => tentar(async () => {
    const atual = consulta;
    $('mais').disabled = true;
    try {
      const seguinte = await api.extrato(dia.value, pagina.proximoCursor);
      if (atual === consulta) {
        mostrarPagina(seguinte);
      }
    } finally {
      $('mais').disabled = false;
    }
  });
}

/** textContent em tudo: a descrição é texto livre e nunca vira HTML. */
function celula(texto, classe = '') {
  const td = document.createElement('td');
  td.textContent = texto;
  td.className = classe;
  return td;
}

function descrever(item) {
  if (!item.estornoDe) {
    return item.descricao ?? 'Sem descrição';
  }
  const original = descricoes.get(item.estornoDe);
  return original ? `Estorno de “${original}”` : 'Estorno';
}

function linhaDoExtrato(item) {
  const credito = item.tipo === 'CREDITO';
  const linha = document.createElement('tr');
  const acao = celula('', 'acao');
  if (!item.estornoDe) {
    const botao = document.createElement('button');
    botao.type = 'button';
    botao.className = 'discreto';
    botao.textContent = 'Estornar';
    botao.dataset.id = item.id;
    botao.addEventListener('click', () => confirmarEstorno(item, botao));
    acao.append(botao);
  }
  linha.append(celula(horaDoRegistro(item.criadoEm, item.data), 'hora'), celula(descrever(item), 'descricao'),
    celula(`${credito ? '+' : '−'} ${moeda(item.valor)}`, `numero ${credito ? 'credito' : 'debito'}`), acao);
  return linha;
}

// ---------- ações

async function registrar(evento) {
  evento.preventDefault();
  const campos = new FormData(novo);
  const valor = lerValor(campos.get('valor'));
  const invalido = valor === null;
  novo.valor.setAttribute('aria-invalid', invalido);
  $('erro-valor').textContent = invalido ? 'Informe um valor maior que zero, como 150,75.' : '';
  if (invalido) {
    novo.valor.focus();
    return;
  }
  $('registrar').disabled = true;
  avisar('');
  await tentar(async () => {
    try {
      const { corpo } = await api.registrar(chave, {
        tipo: campos.get('tipo'), valor, data: dia.value, descricao: campos.get('descricao').trim(),
      });
      avisar(`${corpo.tipo === 'CREDITO' ? 'Entrada' : 'Saída'} de ${moeda(corpo.valor)} registrada.`);
    } catch (e) {
      if (e instanceof api.ErroDaApi && e.incerto) {
        avisar(`${e.message} Registrar de novo é seguro: não duplica.`, true);
        return;
      }
      throw e;
    }
    chave = crypto.randomUUID();
    novo.valor.value = '';
    novo.descricao.value = '';
    novo.valor.focus();
    await carregarDia();
    acompanharSaldo();
  });
  $('registrar').disabled = false;
}

function confirmarEstorno(item, botao) {
  $('detalhe-estorno').textContent = `${item.tipo === 'CREDITO' ? 'Entrada' : 'Saída'} de ${moeda(item.valor)}`
    + `${item.descricao ? ` – ${item.descricao}` : ''}, de ${dataCurta(item.data)}.`;
  const dialogo = $('confirmacao');
  dialogo.returnValue = 'nao';
  dialogo.onclose = () => {
    if (dialogo.returnValue !== 'sim') {
      return;
    }
    botao.disabled = true;
    tentar(async () => {
      const { corpo, novo: feito } = await api.estornar(item.id);
      avisar(feito ? `Estorno de ${moeda(corpo.valor)} registrado em ${dataCurta(corpo.data)}.`
        : `Este lançamento já tinha sido estornado em ${dataCurta(corpo.data)}.`);
      await carregarDia();
      if (feito) {
        acompanharSaldo();
      }
    }).finally(() => { botao.disabled = false; });
  };
  dialogo.showModal();
}

async function consultarPeriodo(evento) {
  evento?.preventDefault();
  const { inicio, fim } = Object.fromEntries(new FormData(periodo));
  const falhar = (texto) => {
    relatorio = null;
    $('csv').disabled = true;
    $('relatorio').hidden = true;
    $('sem-movimento').hidden = true;
    $('erro-periodo').textContent = texto;
  };
  if (!inicio || !fim) {
    falhar('Informe as duas datas.');
    return;
  }
  await tentar(async () => {
    const { dias } = await api.saldo(inicio, fim);
    relatorio = { inicio, fim, dias };
    $('erro-periodo').textContent = '';
    $('csv').disabled = false;
    mostrarPeriodo();
  }, falhar);
}

function mostrarPeriodo() {
  const dias = relatorio.dias.filter((d) => $('todos').checked || d.quantidadeLancamentos > 0);
  $('relatorio').tBodies[0].replaceChildren(...dias.map((d) => {
    const linha = document.createElement('tr');
    linha.append(celula(dataCurta(d.data)), celula(moeda(d.saldoInicial), 'numero secundaria'),
      celula(moeda(d.totalCreditos), 'numero entradas'), celula(moeda(d.totalDebitos), 'numero saidas'),
      celula(moeda(d.saldoFinal), 'numero final'), celula(d.quantidadeLancamentos, 'numero secundaria'));
    return linha;
  }));
  $('relatorio').hidden = dias.length === 0;
  $('sem-movimento').hidden = dias.length > 0;
}

function baixarCsv() {
  const link = document.createElement('a');
  link.href = URL.createObjectURL(new Blob([relatorioEmCsv(relatorio.dias)], { type: 'text/csv;charset=utf-8' }));
  link.download = `saldo-${relatorio.inicio}-a-${relatorio.fim}.csv`;
  link.click();
  setTimeout(() => URL.revokeObjectURL(link.href), 1000);
}

function mudarDia(passo) {
  const data = new Date(`${dia.value}T12:00:00Z`);
  data.setUTCDate(data.getUTCDate() + passo);
  abrirDia(data.toISOString().slice(0, 10));
}

// ---------- início

const loginForaDoAr = 'O serviço de login não respondeu. Confira se o sistema está ligado e tente de novo.';
$('entrar').addEventListener('click', () => entrar().catch(() => pedirLogin(loginForaDoAr)));
$('sair').addEventListener('click', sair);
$('anterior').addEventListener('click', () => mudarDia(-1));
$('seguinte').addEventListener('click', () => mudarDia(1));
dia.addEventListener('change', () => abrirDia(dia.value || hoje()));
novo.addEventListener('submit', registrar);
// Conteúdo diferente é outro lançamento, com outra chave.
novo.addEventListener('input', () => { chave = crypto.randomUUID(); });
periodo.addEventListener('submit', consultarPeriodo);
$('todos').addEventListener('change', () => { if (relatorio) mostrarPeriodo(); });
$('csv').addEventListener('click', baixarCsv);

try {
  const nome = await iniciar();
  if (nome === null) {
    pedirLogin();
  } else {
    $('nome').textContent = nome;
    $('conta').hidden = false;
    $('painel').hidden = false;
    periodo.inicio.value = `${hoje().slice(0, 7)}-01`;
    periodo.fim.value = hoje();
    await Promise.all([abrirDia(hoje()), consultarPeriodo()]);
  }
} catch (e) {
  pedirLogin(e instanceof SessaoEncerrada ? 'Não foi possível entrar. Tente de novo.' : loginForaDoAr);
}
