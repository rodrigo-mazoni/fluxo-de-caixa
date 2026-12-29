// Login com OpenID Connect: código de autorização com PKCE. Os tokens ficam só na memória da página;
// ao recarregar, o Keycloak reconhece a sessão e devolve outros sem pedir a senha.

const TENTATIVA = 'login-em-andamento';
const ENTROU = 'ja-entrou';
const RETORNO = `${location.origin}/`;

let config;
let tokens;
let renovacao;

export class SessaoEncerrada extends Error {}

/** @returns {Promise<string|null>} nome de quem entrou, ou nulo se é preciso entrar */
export async function iniciar() {
  await carregarConfig();
  const parametros = new URLSearchParams(location.search);
  if (parametros.has('state')) {
    history.replaceState(null, '', '/');
    await concluirLogin(parametros);
    return nome();
  }
  if (sessionStorage.getItem(ENTROU)) {
    await entrar();
    return new Promise(() => {}); // a página está saindo para o Keycloak
  }
  return null;
}

export async function entrar() {
  await carregarConfig();
  const tentativa = { state: aleatorio(), nonce: aleatorio(), verificador: aleatorio() };
  sessionStorage.setItem(TENTATIVA, JSON.stringify(tentativa));
  const resumo = await crypto.subtle.digest('SHA-256', new TextEncoder().encode(tentativa.verificador));
  location.assign(`${endereco('auth')}?${new URLSearchParams({
    client_id: config.cliente, response_type: 'code', scope: 'openid', redirect_uri: RETORNO,
    state: tentativa.state, nonce: tentativa.nonce,
    code_challenge: base64url(new Uint8Array(resumo)), code_challenge_method: 'S256',
  })}`);
}

export function sair() {
  sessionStorage.removeItem(ENTROU);
  const dica = tokens?.id_token;
  tokens = undefined;
  location.assign(`${endereco('logout')}?${new URLSearchParams({
    client_id: config.cliente, post_logout_redirect_uri: RETORNO, ...(dica && { id_token_hint: dica }),
  })}`);
}

/** Token válido por pelo menos mais 30 s, renovado se preciso. */
export async function token() {
  if (!tokens) {
    throw new SessaoEncerrada();
  }
  if (Date.now() > tokens.venceEm - 30_000) {
    // Chamadas simultâneas esperam a mesma renovação.
    renovacao ??= pedirTokens({ grant_type: 'refresh_token', refresh_token: tokens.refresh_token })
      .finally(() => { renovacao = undefined; });
    await renovacao;
  }
  return tokens.access_token;
}

async function carregarConfig() {
  config ??= await (await fetch('/config.json')).json();
}

async function concluirLogin(parametros) {
  const tentativa = JSON.parse(sessionStorage.getItem(TENTATIVA) ?? 'null');
  sessionStorage.removeItem(TENTATIVA);
  sessionStorage.removeItem(ENTROU); // se algo falhar aqui, a próxima carga não entra em círculo
  if (!tentativa || parametros.get('state') !== tentativa.state || !parametros.has('code')) {
    throw new SessaoEncerrada();
  }
  await pedirTokens({
    grant_type: 'authorization_code', code: parametros.get('code'),
    redirect_uri: RETORNO, code_verifier: tentativa.verificador,
  });
  if (conteudo(tokens.id_token).nonce !== tentativa.nonce) {
    tokens = undefined;
    throw new SessaoEncerrada();
  }
  sessionStorage.setItem(ENTROU, '1');
}

async function pedirTokens(corpo) {
  const resposta = await fetch(endereco('token'), {
    method: 'POST', body: new URLSearchParams({ client_id: config.cliente, ...corpo }),
  });
  if (!resposta.ok) {
    tokens = undefined;
    sessionStorage.removeItem(ENTROU);
    throw new SessaoEncerrada();
  }
  const recebidos = await resposta.json();
  tokens = { ...recebidos, venceEm: Date.now() + recebidos.expires_in * 1000 };
}

const endereco = (operacao) => `${config.emissor}/protocol/openid-connect/${operacao}`;

const nome = () => conteudo(tokens.id_token).name;

const aleatorio = () => base64url(crypto.getRandomValues(new Uint8Array(32)));

const base64url = (bytes) => btoa(String.fromCharCode(...bytes))
  .replaceAll('+', '-').replaceAll('/', '_').replaceAll('=', '');

// Só para exibir o nome e conferir o nonce. Quem confere a assinatura são os serviços.
function conteudo(jwt) {
  const texto = atob(jwt.split('.')[1].replaceAll('-', '+').replaceAll('_', '/'));
  return JSON.parse(new TextDecoder().decode(Uint8Array.from(texto, (c) => c.charCodeAt(0))));
}
