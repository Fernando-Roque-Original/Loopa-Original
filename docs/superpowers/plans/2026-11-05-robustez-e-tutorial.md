# Robustez e tutorial de postagem Implementation Plan

> Para execução: aplicar as tarefas em sequência e verificar cada etapa.

**Goal:** Corrigir falhas reais de robustez e segurança no pipeline e entregar um tutorial prático para o primeiro vídeo em Shopee e TikTok.

**Architecture:** Manter a arquitetura atual e aplicar mudanças pequenas em módulos centrais: configuração tolerante a valores inválidos, verificação visual fail-closed, validação segura de caminhos HTTP, correção da sincronização móvel e auto-download limitado à ação iniciada pelo operador. A documentação operacional ficará em um novo guia dentro de `cofre/`.

**Tech Stack:** Python 3.12, servidor `http.server`, FFmpeg, extensão Chrome Manifest V3, Markdown.

**Spec:** `C:/Users/ferna/Desktop/relatorio_geral_fabrica_afiliados.md`

## Global Constraints

- Preservar o fluxo oficial de postagem e não automatizar login, captcha ou bypass de plataforma.
- Não apagar artefatos; descartes continuam indo para `saida/.lixeira/`.
- Falhas de auditoria visual devem bloquear a liberação automática para postagem.
- Usar caminhos confinados à raiz do projeto nas rotas de mídia, publicação e fila.

## Review Focus

- Valores inválidos no `.env` não podem derrubar o painel na inicialização.
- Auditoria sem foto/vídeo ou com FFmpeg ausente deve pedir revisão manual.
- Requisições de mídia com `..`, prefixos parecidos ou ranges inválidos não podem ler arquivos fora da raiz.
- Auto-download da extensão só pode ser armado depois de “Injetar & Gerar Auto”.

### Task 1: Robustez de configuração e sincronização

**Files:** `fabrica/config.py`, `fabrica/planilha.py`, `fabrica.py`

- [ ] Adicionar parsers tolerantes para inteiros e floats e validar resolução.
- [ ] Fazer `planilha.ler` retornar lista vazia quando o CSV ainda não existe.
- [ ] Corrigir a chamada de `sincronizar_pasta_celular` com a assinatura real.

### Task 2: Auditoria visual fail-closed

**Files:** `fabrica/verificador.py`

- [ ] Retornar `aprovado=False` e `requer_revisao=True` quando não houver arquivos ou a extração falhar.
- [ ] Manter o score heurístico somente quando houver frames comparáveis e sinalizar que ele é uma triagem.

### Task 3: Segurança das rotas do painel

**Files:** `painel.py`, `extensao_chrome/content.js`

- [ ] Confinar `/midia/`, `/api/publicar` e operações de arquivo à raiz permitida.
- [ ] Validar ranges HTTP antes de abrir o arquivo.
- [ ] Escapar valores vindos da API antes de usar `innerHTML` na extensão.

### Task 4: Documentação operacional

**Files:** `cofre/25 - Primeiro vídeo Shopee e TikTok.md`

- [ ] Documentar preparação, geração, auditoria, postagem como vendedor e afiliado Shopee, postagem no TikTok, rotina de conta nova e checklist de publicação.
