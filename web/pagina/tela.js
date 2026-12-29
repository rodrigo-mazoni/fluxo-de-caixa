// Ponto de partida: liga as partes da tela. Cada uma cuida de um assunto e não conhece as outras.
import { pedirLogin } from './avisos.js';
import { abrirDia, iniciarDia, recarregarDia } from './dia.js';
import { $ } from './elementos.js';
import { confirmarEstorno } from './estorno.js';
import { iniciarExtrato } from './extrato.js';
import { hoje } from './formatos.js';
import { abrirMesAtual, atualizarPeriodo, iniciarPeriodo } from './periodo.js';
import { iniciarRegistro, prepararRegistro } from './registro.js';
import { SessaoEncerrada, entrar, iniciar, sair } from './sessao.js';

const LOGIN_FORA_DO_AR = 'O serviço de login não respondeu. Confira se o sistema está ligado e tente de novo.';

/** O extrato muda na hora; o saldo e o relatório, quando o evento chega ao consolidado. */
async function atualizarApos(lancamento) {
  const entrarNoSaldo = await recarregarDia();
  entrarNoSaldo(lancamento).then((entrou) => entrou && atualizarPeriodo()); // sem prender o formulário
}

async function abrirPainel(nome) {
  $('nome').textContent = nome;
  $('conta').hidden = false;
  $('painel').hidden = false;
  await Promise.all([abrirDia(hoje()), abrirMesAtual()]);
}

$('entrar').addEventListener('click', () => entrar().catch(() => pedirLogin(LOGIN_FORA_DO_AR)));
$('sair').addEventListener('click', sair);
iniciarDia(prepararRegistro);
iniciarRegistro(atualizarApos);
iniciarExtrato((item, botao) => confirmarEstorno(item, botao, atualizarApos));
iniciarPeriodo();

try {
  const nome = await iniciar();
  if (nome === null) {
    pedirLogin();
  } else {
    await abrirPainel(nome);
  }
} catch (e) {
  pedirLogin(e instanceof SessaoEncerrada ? 'Não foi possível entrar. Tente de novo.' : LOGIN_FORA_DO_AR);
}
