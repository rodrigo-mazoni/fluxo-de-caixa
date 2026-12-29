// O mesmo pico do requisito, agora na escrita: 50 lançamentos por segundo, sem perder nenhum.
// Grava cerca de 1.500 lançamentos de R$ 0,01 na loja B, e o livro não permite apagar: não use com dados reais.
import http from 'k6/http';
import { check } from 'k6';

const AUTENTICACAO = __ENV.AUTENTICACAO || 'http://localhost:8180/realms/fluxo-caixa/protocol/openid-connect/token';
const LANCAMENTOS = __ENV.LANCAMENTOS || 'http://localhost:8090';
const RODADA = Date.now();

export const options = {
  scenarios: {
    pico: {
      executor: 'constant-arrival-rate',
      rate: Number(__ENV.TAXA || 50), timeUnit: '1s', duration: __ENV.DURACAO || '30s',
      preAllocatedVUs: 50, maxVUs: 200,
    },
  },
  thresholds: { checks: ['rate==1'], http_req_duration: ['p(95)<300'], dropped_iterations: ['count==0'] },
};

export function setup() {
  const r = http.post(AUTENTICACAO, {
    grant_type: 'client_credentials', client_id: 'loja-b', client_secret: 'loja-b-segredo-local',
  });
  return { token: r.json('access_token') };
}

export default function ({ token }) {
  const r = http.post(`${LANCAMENTOS}/api/v1/lancamentos`,
    '{"tipo":"CREDITO","valor":0.01,"data":"2025-01-10","descricao":"carga"}', {
      headers: {
        Authorization: `Bearer ${token}`, 'Content-Type': 'application/json',
        'Idempotency-Key': `carga-${RODADA}-${__VU}-${__ITER}`,
      },
      timeout: '5s',
    });
  check(r, { 'gravado (201)': (x) => x.status === 201 });
}
