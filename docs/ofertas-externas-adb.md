# Como abastecer ofertas no ShopeeMachine (Celular ou PC opcional)

O **ShopeeMachine** foi feito para funcionar **100% no celular**, sem depender de nenhum computador ou servidor externo. Se você quiser apenas instalar o APK e trabalhar no aparelho, siga a Opção 1.

Se você já mantém uma lista de ofertas no computador (planilha CSV exportada do portal de afiliados da Shopee, arquivo JSON ou raspador pessoal) e quer filtrar produtos indisponíveis antes de enviá-los ao celular, use a Opção 2.

---

## Opção 1 — 100% no celular (padrão, sem PC)

Você tem três formas nativas dentro do próprio aplicativo:

1. **Compartilhar direto da Shopee:** abra um produto no app da Shopee, toque em **Compartilhar** e escolha **ShopeeMachine**. O link entra automaticamente na fila.
2. **Colar link no painel:** toque em **Colar link de um produto** na tela inicial do app.
3. **Modo Noturno (Garimpo automático no aparelho):** ative em [docs/modo-noturno.md](modo-noturno.md) para o próprio celular garimpar tendências e preparar vídeos na madrugada.

---

## Opção 2 — Alimentação externa via PC / USB (Opcional)

Na pasta `tools/offer_feeder/` existe um utilitário independente em Python (sem bibliotecas extras obrigatórias) que:

- Lê seu próprio arquivo `.json` ou `.csv` de ofertas;
- **Filtra automaticamente** itens esgotados (`estoque = 0`), marcados como indisponíveis, com comissão zerada, nota `< 4.4` ou mais antigos que 48h;
- **Ranqueia** os melhores produtos usando pontuação composta de 6 fatores (demanda/vendas, comissão + faixa de impulso R$ 25–190, confiança/nota, potencial visual para vídeo curto, frescor e diversidade de subcategorias);
- Envia o top N selecionado diretamente para a fila do app conectado via cabo USB (`adb`).

### Formato do arquivo de ofertas (`ofertas.json`)

```json
{
  "ofertas": [
    {
      "shop_id": "345678901",
      "item_id": "22446688001",
      "produto": "Mini Processador Triturador Elétrico USB Recarregável 250ml",
      "categoria": "Cozinha",
      "preco": 34.9,
      "comissao": 12.0,
      "nota": 4.9,
      "vendas": 4200,
      "desconto_pct": 35,
      "estoque": 150
    }
  ]
}
```

> Também aceita o campo `"url"` (ex.: `https://shopee.com.br/product/345678901/22446688001`) no lugar de `shop_id` + `item_id`, ou um arquivo `.csv` com as mesmas colunas.

### Passo a passo

1. Conecte o celular ao PC com **Depuração USB** ligada e confirme com `adb devices`.
2. Teste o ranking e os descartes primeiro sem enviar nada (`--dry-run`):

```bash
python3 tools/offer_feeder/enviar_ofertas_adb.py \
  --input tools/offer_feeder/ofertas_exemplo.json \
  --limit 5 \
  --dry-run
```

3. Para enviar de fato para a fila do celular (com verificação HTTP das imagens):

```bash
python3 tools/offer_feeder/enviar_ofertas_adb.py \
  --input caminho/para/suas_ofertas.json \
  --limit 5 \
  --check-live
```

4. Se quiser que os itens já entrem autorizados na fila de produção (requer **Modo Trabalho** ligado no app), acrescente `--auto-start`.

### Segurança do receptor ADB

O receptor `ExternalOfferReceiver` exige a permissão `android.permission.DUMP` no `AndroidManifest.xml`, o que significa que **nenhum outro aplicativo instalado no celular** consegue acioná-lo — apenas comandos explícitos enviados pelo cabo USB via `adb shell`.
