// Pico do requisito: 50 req/s no consolidado, com menos de 5% de perda.
// O teste usa um limite mais rígido (1%) para sobrar margem.
import http from 'k6/http';
import { check } from 'k6';

const AUTENTICACAO = __ENV.AUTENTICACAO || 'http://localhost:8180/realms/fluxo-caixa/protocol/openid-connect/token';
const CONSOLIDADO = __ENV.CONSOLIDADO || 'http://localhost:8082';

export const options = {
  scenarios: {
    pico: {
      executor: 'constant-arrival-rate',
      rate: Number(__ENV.TAXA || 50), timeUnit: '1s', duration: __ENV.DURACAO || '3m',
      preAllocatedVUs: 50, maxVUs: 200,
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.01'],
    http_req_duration: ['p(95)<300'],
    dropped_iterations: [`rate<${Number(__ENV.TAXA || 50) * 0.01}`], // 1% da taxa
  },
};

export function setup() {
  const r = http.post(AUTENTICACAO, {
    grant_type: 'client_credentials', client_id: 'loja-a', client_secret: 'loja-a-segredo-local',
  });
  return { token: r.json('access_token') };
}

export default function ({ token }) {
  const fim = new Date().toISOString().slice(0, 10);
  const inicio = new Date(Date.now() - 30 * 86400000).toISOString().slice(0, 10);
  const r = http.get(`${CONSOLIDADO}/api/v1/consolidados?inicio=${inicio}&fim=${fim}`, {
    headers: { Authorization: `Bearer ${token}` }, timeout: '5s',
  });
  check(r, { 'status 200': (x) => x.status === 200 });
}
