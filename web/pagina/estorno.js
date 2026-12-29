// Confirmação e envio do estorno.
import * as api from './api.js';
import { avisar, tentar } from './avisos.js';
import { $, nomeDoTipo } from './elementos.js';
import { dataCurta, moeda } from './formatos.js';

const dialogo = $('confirmacao');

export function confirmarEstorno(item, botao, aoEstornar) {
  $('detalhe-estorno').textContent = `${nomeDoTipo(item.tipo)} de ${moeda(item.valor)}`
    + `${item.descricao ? ` – ${item.descricao}` : ''}, de ${dataCurta(item.data)}.`;
  dialogo.returnValue = 'nao';
  dialogo.onclose = () => {
    if (dialogo.returnValue === 'sim') {
      estornar(item, botao, aoEstornar);
    }
  };
  dialogo.showModal();
}

async function estornar(item, botao, aoEstornar) {
  botao.disabled = true;
  await tentar(async () => {
    const { corpo: estorno, novo } = await api.estornar(item.id);
    avisar(novo ? `Estorno de ${moeda(estorno.valor)} registrado em ${dataCurta(estorno.data)}.`
      : `Este lançamento já tinha sido estornado em ${dataCurta(estorno.data)}.`);
    await aoEstornar(estorno);
  });
  botao.disabled = false;
}
