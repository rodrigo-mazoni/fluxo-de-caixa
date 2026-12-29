// Conversões entre o que a pessoa lê e digita e o que a API usa. Sem acesso à página: testável sozinho.

const MOEDA = new Intl.NumberFormat('pt-BR', { style: 'currency', currency: 'BRL' });
const DIA_NO_BRASIL = new Intl.DateTimeFormat('en-CA', {
  timeZone: 'America/Sao_Paulo', year: 'numeric', month: '2-digit', day: '2-digit',
});
const MOMENTO = new Intl.DateTimeFormat('pt-BR', {
  timeZone: 'America/Sao_Paulo', dateStyle: 'short', timeStyle: 'medium',
});

const HORA = new Intl.DateTimeFormat('pt-BR', { timeZone: 'America/Sao_Paulo', timeStyle: 'short' });

export const moeda = (valor) => MOEDA.format(valor);

/** Hoje para o comerciante, no formato AAAA-MM-DD, qualquer que seja o fuso do computador. */
export const hoje = (agora = new Date()) => DIA_NO_BRASIL.format(agora);

export const dataCurta = (iso) => iso.split('-').reverse().join('/');

/** Só a hora quando o registro foi no próprio dia; num lançamento retroativo, a data também. */
export const horaDoRegistro = (iso, dia) =>
  (hoje(new Date(iso)) === dia ? HORA.format(new Date(iso)) : momento(iso));

export const momento = (iso) => MOMENTO.format(new Date(iso));

/**
 * Lê "1.234,56", "1234,56", "1234.56" ou "1234" e devolve "1234.56"; nulo se não for um valor válido.
 * "1.234" é mil duzentos e trinta e quatro, como se escreve no Brasil.
 */
export function lerValor(texto) {
  const limpo = texto.replace(/R\$|\s/g, '');
  let partes = /^(\d+|\d{1,3}(?:\.\d{3})+)(?:,(\d{1,2}))?$/.exec(limpo);
  if (!partes) {
    partes = /^(\d+)\.(\d{1,2})$/.exec(limpo);
  }
  if (!partes) {
    return null;
  }
  const inteiros = partes[1].replaceAll('.', '').replace(/^0+(?=\d)/, '');
  const centavos = (partes[2] ?? '').padEnd(2, '0');
  if (inteiros.length > 13 || (inteiros === '0' && centavos === '00')) {
    return null;
  }
  return `${inteiros}.${centavos}`;
}

/** Ponto e vírgula, vírgula decimal e BOM: é o que o Excel em português abre sem configurar nada. */
export function relatorioEmCsv(dias) {
  const numero = (valor) => valor.toFixed(2).replace('.', ',');
  const linhas = dias.map((d) => [dataCurta(d.data), numero(d.saldoInicial), numero(d.totalCreditos),
    numero(d.totalDebitos), numero(d.resultadoDoDia), numero(d.saldoFinal), d.quantidadeLancamentos].join(';'));
  return '\uFEFF' + ['Data;Saldo inicial;Créditos;Débitos;Resultado do dia;Saldo final;Lançamentos', ...linhas]
    .join('\r\n') + '\r\n';
}
