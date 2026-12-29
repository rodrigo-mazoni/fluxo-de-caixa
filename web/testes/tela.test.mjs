// Navegador real contra o ambiente do Compose: docker compose --profile teste run --rm teste-tela
// Registra lançamentos na loja B, de demonstração. O livro é imutável: eles ficam lá, com saldo zero.
import assert from 'node:assert/strict';
import { readFile } from 'node:fs/promises';
import { after, afterEach, before, beforeEach, test } from 'node:test';
import { chromium } from 'playwright';

const TELA = process.env.TELA ?? 'http://localhost:8090/';
// O Node não passa pelo mapa de endereços do navegador.
const INTERNO = process.env.INTERNO ?? TELA;
const FOTOS = process.env.FOTOS;
const NOVO_SALDO = 10_000;
const esperar = (ms) => new Promise((pronto) => { setTimeout(pronto, ms); });

let navegador;
let contexto;
let pagina;
let falhas;

before(async () => {
  // O login só aceita o endereço "localhost"; dentro do Compose ele precisa apontar para os contêineres.
  navegador = await chromium.launch({ args: [`--host-resolver-rules=${process.env.ENDERECOS ?? ''}`] });
});
after(() => navegador.close());

beforeEach(async () => {
  contexto = await navegador.newContext({ locale: 'pt-BR', viewport: { width: 1200, height: 1000 } });
  pagina = await contexto.newPage();
  pagina.setDefaultTimeout(15_000);
  falhas = [];
  pagina.on('pageerror', (e) => falhas.push(e.message));
  pagina.on('console', (m) => { if (/Content Security Policy/.test(m.text())) falhas.push(m.text()); });
});
afterEach(async () => {
  await contexto.close();
  assert.deepEqual(falhas, []);
});

async function entrar(usuario) {
  await pagina.goto(TELA);
  await pagina.getByRole('button', { name: 'Entrar' }).click();
  await pagina.locator('#username').fill(usuario);
  await pagina.locator('#password').fill(`${usuario}-segredo-local`);
  await pagina.locator('#kc-login').click();
  await pagina.locator('#painel').waitFor();
  await pagina.waitForFunction(() => document.querySelector('#final').textContent !== '–');
}

async function registrar(tipo, valor, descricao) {
  await pagina.getByLabel(tipo, { exact: true }).check();
  await pagina.getByLabel('Valor (R$)').fill(valor);
  await pagina.getByLabel('Descrição (opcional)').fill(descricao);
  await pagina.getByRole('button', { name: /^Registrar em/ }).click();
}

// A linha do estorno cita a descrição do original; aqui interessa só o original.
const linha = (descricao) => pagina.locator('#extrato tbody tr')
  .filter({ has: pagina.getByRole('cell', { name: descricao, exact: true }) });

/** Em centavos, para comparar sem ponto flutuante. */
const saldo = async () => Number((await pagina.locator('#final').textContent()).replace(/[^\d-]/g, ''));

async function aguardarSaldo(esperado) {
  const limite = Date.now() + NOVO_SALDO;
  while (await saldo() !== esperado && Date.now() < limite) {
    await pagina.waitForTimeout(100);
  }
  assert.equal(await saldo(), esperado);
}

async function estornar(descricao) {
  await linha(descricao).getByRole('button', { name: 'Estornar' }).click();
  await pagina.locator('#confirmacao').getByRole('button', { name: 'Estornar' }).click();
  await linha(descricao).getByText('Estornado', { exact: true }).waitFor();
}

const foto = async (nome) => FOTOS && pagina.screenshot({ path: `${FOTOS}/${nome}.png`, fullPage: true });

test('registra, soma no saldo e estorna', async () => {
  await entrar('bruno');
  const inicial = await saldo();
  const descricao = `<img src=x onerror=alert(1)> ${Date.now()}`; // texto livre nunca vira HTML

  await registrar('Entrada', '1.234,56', descricao);
  await linha(descricao).waitFor();
  assert.match(await linha(descricao).textContent(), /\+ R\$\s1\.234,56/);
  await aguardarSaldo(inicial + 123456);
  // O relatório do período acompanha o saldo do dia.
  const final = await pagina.locator('#final').textContent();
  await pagina.locator('#relatorio tbody tr').last().getByText(final, { exact: true }).last().waitFor();
  await foto('dia');

  await estornar(descricao);
  await aguardarSaldo(inicial);
});

test('valor inválido é explicado sem chamar a API', async () => {
  await entrar('bruno');
  let chamadas = 0;
  await pagina.route('**/api/v1/lancamentos', (rota) => { chamadas++; return rota.continue(); });

  await registrar('Saída', '1,234', '');

  assert.match(await pagina.locator('#erro-valor').textContent(), /maior que zero/);
  assert.equal(chamadas, 0);
});

test('conexão que cai depois de gravar: repetir não duplica', async () => {
  await entrar('bruno');
  const descricao = `queda ${Date.now()}`;
  await pagina.route('**/api/v1/lancamentos', async (rota) => {
    await rota.fetch({ url: rota.request().url().replace(TELA, INTERNO) }); // o serviço gravou...
    await rota.abort(); // ...mas a resposta não chegou
  }, { times: 1 });

  await registrar('Saída', '10', descricao);
  await pagina.getByText('Registrar de novo é seguro').waitFor();
  await pagina.getByRole('button', { name: /^Registrar em/ }).click();

  await linha(descricao).waitFor();
  assert.equal(await linha(descricao).count(), 1);
  await estornar(descricao);
});

test('consolidado fora do ar não impede de lançar', async () => {
  await entrar('bruno');
  await pagina.route('**/api/v1/consolidados?*', (rota) => rota.fulfill({ status: 503, body: '{}' }));
  const descricao = `sem saldo ${Date.now()}`;

  await registrar('Entrada', '5', descricao);

  await linha(descricao).waitFor();
  await pagina.getByText('Você pode continuar lançando').waitFor();
  await foto('sem-saldo');
  await estornar(descricao);
});

test('baixa o período em CSV', async () => {
  await entrar('bruno');
  await pagina.getByLabel('De', { exact: true }).fill('2026-01-01');
  await pagina.getByLabel('até', { exact: true }).fill('2026-01-31');
  await pagina.getByRole('button', { name: 'Consultar' }).click();
  await pagina.getByText('Nenhum movimento no período').waitFor();
  await pagina.getByLabel('Mostrar também os dias sem movimento').check();
  await pagina.locator('#relatorio tbody tr').nth(30).waitFor();

  const [arquivo] = await Promise.all([pagina.waitForEvent('download'),
    pagina.getByRole('button', { name: 'Baixar CSV' }).click()]);

  assert.equal(arquivo.suggestedFilename(), 'saldo-2026-01-01-a-2026-01-31.csv');
  assert.equal((await readFile(await arquivo.path(), 'utf8')).trimEnd().split('\r\n').length, 32);
});

test('período longo demais mostra o motivo', async () => {
  await entrar('bruno');
  await pagina.getByLabel('De', { exact: true }).fill('2025-01-01');
  await pagina.getByRole('button', { name: 'Consultar' }).click();
  await pagina.getByText('O período máximo é de 93 dias').waitFor();
  assert.equal(await pagina.getByRole('button', { name: 'Baixar CSV' }).isDisabled(), true);
});

test('recarregar mantém a sessão; sair encerra', async () => {
  await entrar('bruno');
  await pagina.reload();
  await pagina.locator('#painel').waitFor();
  assert.equal(new URL(pagina.url()).search, '');

  await pagina.getByRole('button', { name: 'Sair' }).click();
  await pagina.getByRole('button', { name: 'Entrar' }).click();
  await pagina.locator('#password').waitFor(); // pede a senha de novo
  await foto('login');
});

test('saldo que já chega com o lançamento não é dado como atrasado', async () => {
  await entrar('bruno');
  const descricao = `rápido ${Date.now()}`;
  let leituras = 0;
  await pagina.route('**/api/v1/consolidados?**', async (rota) => {
    if (++leituras === 1) {
      await esperar(2_500); // o evento é somado antes desta primeira leitura
    }
    await rota.continue();
  });

  await registrar('Entrada', '2', descricao);
  await linha(descricao).waitFor();
  await esperar(9_000); // mais que todas as novas tentativas da tela
  assert.match(await pagina.locator('#atualidade').textContent(), /^Saldo atualizado em/);
  await estornar(descricao);
});

test('renova o token sozinho e, se não der, pede para entrar', async () => {
  await pagina.clock.install();
  await entrar('bruno');

  await pagina.clock.fastForward('14:45'); // o token vale 15 minutos
  const [renovacao] = await Promise.all([pagina.waitForResponse('**/token'),
    pagina.getByRole('button', { name: 'Dia anterior' }).click()]);
  assert.match(renovacao.request().postData(), /grant_type=refresh_token/);
  assert.equal(renovacao.status(), 200);

  await pagina.route('**/token', (rota) => rota.fulfill({ status: 400, body: '{}' }));
  await pagina.clock.fastForward('14:45');
  await pagina.getByRole('button', { name: 'Dia anterior' }).click();
  await pagina.getByText('Sua sessão terminou').waitFor();
});

test('uma loja não vê os lançamentos da outra', async () => {
  await entrar('bruno');
  const descricao = `só da loja B ${Date.now()}`;
  await registrar('Entrada', '1', descricao);
  await linha(descricao).waitFor();
  await estornar(descricao);
  await contexto.clearCookies();
  await pagina.evaluate(() => sessionStorage.clear());

  await entrar('ana');

  assert.match(await pagina.locator('#nome').textContent(), /Ana/);
  assert.equal(await linha(descricao).count(), 0);
});

test('cabe no celular e no modo escuro', async () => {
  await pagina.setViewportSize({ width: 360, height: 780 });
  await pagina.emulateMedia({ colorScheme: 'dark' });
  await entrar('bruno');
  await pagina.getByLabel('Mostrar também os dias sem movimento').check();
  await pagina.locator('#relatorio .final').first().waitFor();
  const cortados = await pagina.evaluate(() => [document.documentElement, ...document.querySelectorAll('.rolagem')]
    .filter((e) => e.scrollWidth > e.clientWidth).map((e) => e.className || e.tagName));
  assert.deepEqual(cortados, []);
  await foto('celular');
});
