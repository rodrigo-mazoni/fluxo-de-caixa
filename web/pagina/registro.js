// Formulário de novo lançamento.
import * as api from './api.js';
import { avisar, tentar } from './avisos.js';
import { $, nomeDoTipo } from './elementos.js';
import { dataCurta, lerValor, moeda } from './formatos.js';

const formulario = $('novo');

let chave; // a mesma até o registro dar certo: repetir não duplica
let data;
let aoRegistrar;

export function iniciarRegistro(registrou) {
  aoRegistrar = registrou;
  formulario.addEventListener('submit', (evento) => {
    evento.preventDefault();
    registrar();
  });
  // Conteúdo diferente é outro lançamento, com outra chave.
  formulario.addEventListener('input', renovarChave);
}

export function prepararRegistro(dia) {
  data = dia;
  renovarChave();
  $('registrar').textContent = `Registrar em ${dataCurta(dia)}`;
}

function renovarChave() {
  chave = crypto.randomUUID();
}

async function registrar() {
  const campos = new FormData(formulario);
  const valor = lerValor(campos.get('valor'));
  mostrarValidade(valor !== null);
  if (valor === null) {
    return;
  }
  $('registrar').disabled = true;
  avisar('');
  await tentar(async () => {
    const lancamento = await enviar({
      tipo: campos.get('tipo'), valor, data, descricao: campos.get('descricao').trim(),
    });
    if (lancamento) {
      avisar(`${nomeDoTipo(lancamento.tipo)} de ${moeda(lancamento.valor)} registrada.`);
      limpar();
      await aoRegistrar(lancamento);
    }
  });
  $('registrar').disabled = false;
}

/** @returns o lançamento, ou nulo se não dá para saber se foi gravado; a chave é mantida para repetir */
async function enviar(lancamento) {
  try {
    return (await api.registrar(chave, lancamento)).corpo;
  } catch (e) {
    if (e instanceof api.ErroDaApi && e.incerto) {
      avisar(`${e.message} Registrar de novo é seguro: não duplica.`, true);
      return null;
    }
    throw e;
  }
}

function mostrarValidade(valido) {
  formulario.valor.setAttribute('aria-invalid', !valido);
  $('erro-valor').textContent = valido ? '' : 'Informe um valor maior que zero, como 150,75.';
  if (!valido) {
    formulario.valor.focus();
  }
}

function limpar() {
  renovarChave();
  formulario.valor.value = '';
  formulario.descricao.value = '';
  formulario.valor.focus();
}
