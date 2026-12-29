// O que a pessoa vê quando algo dá certo, dá errado ou exige entrar de novo.
import { ErroDaApi } from './api.js';
import { $ } from './elementos.js';
import { SessaoEncerrada } from './sessao.js';

export function avisar(texto, falha = false) {
  $('aviso').textContent = texto;
  $('aviso').classList.toggle('falha', falha);
}

export function pedirLogin(texto) {
  $('painel').hidden = true;
  $('conta').hidden = true;
  $('entrada').hidden = false;
  if (texto) {
    $('motivo').textContent = texto;
  }
}

/** Executa uma ação da pessoa e transforma qualquer erro em texto na tela. */
export async function tentar(acao, mostrar = (texto) => avisar(texto, true)) {
  try {
    await acao();
  } catch (e) {
    if (e instanceof SessaoEncerrada) {
      pedirLogin('Sua sessão terminou. Entre de novo para continuar.');
    } else if (e instanceof ErroDaApi) {
      mostrar(e.message);
    } else {
      console.error(e);
      mostrar('Algo deu errado nesta página. Recarregue e tente novamente.');
    }
  }
}
