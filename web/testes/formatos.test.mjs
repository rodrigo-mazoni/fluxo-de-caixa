import assert from 'node:assert/strict';
import { test } from 'node:test';
import { hoje, lerValor, relatorioEmCsv } from '../pagina/formatos.js';

test('lê o valor como se escreve no Brasil', () => {
  const casos = {
    '150,75': '150.75', '1.234,56': '1234.56', '1.234': '1234.00', '1234.56': '1234.56', '0,5': '0.50',
    'R$ 10': '10.00', '007': '7.00', '9.999.999.999.999,99': '9999999999999.99',
  };
  for (const [texto, esperado] of Object.entries(casos)) {
    assert.equal(lerValor(texto), esperado, texto);
  }
});

test('recusa o que não é um valor em vez de adivinhar', () => {
  for (const texto of ['', '0', '0,00', '-1', '1,234', '1.23.4', '12.34,5', '1e3', 'abc', '10000000000000']) {
    assert.equal(lerValor(texto), null, texto);
  }
});

test('hoje é o dia do Brasil, não o do UTC', () => {
  assert.equal(hoje(new Date('2026-12-29T00:30:00Z')), '2026-12-28');
});

test('o CSV abre no Excel em português', () => {
  const csv = relatorioEmCsv([{ data: '2026-01-10', saldoInicial: 0, totalCreditos: 1500.5, totalDebitos: 30,
    resultadoDoDia: 1470.5, saldoFinal: 1470.5, quantidadeLancamentos: 2 }]);
  assert.ok(csv.startsWith('\uFEFFData;Saldo inicial;'));
  assert.equal(csv.split('\r\n')[1], '10/01/2026;0,00;1500,50;30,00;1470,50;1470,50;2');
});
