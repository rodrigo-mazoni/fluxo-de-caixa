// Atalhos para montar a página. Sempre textContent: texto livre nunca vira HTML.

export const $ = (id) => document.getElementById(id);

export function celula(texto, classe = '') {
  const td = document.createElement('td');
  td.textContent = texto;
  td.className = classe;
  return td;
}

export function linha(...celulas) {
  const tr = document.createElement('tr');
  tr.append(...celulas);
  return tr;
}

export const nomeDoTipo = (tipo) => (tipo === 'CREDITO' ? 'Entrada' : 'Saída');
