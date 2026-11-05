# 12 - Repositórios avaliados

↩ [[00 - Início]]

Análise feita em 01/11/2026, com base nas descrições públicas dos projetos.

| Repositório | O que faz | Decisão |
|---|---|---|
| [harry0703/MoneyPrinterTurbo](https://github.com/harry0703/MoneyPrinterTurbo) | Gera vídeos curtos (roteiro LLM, TTS, legendas, FFmpeg) | 💡 Inspiração para a parte de edição |
| [topics/shopee-affiliate](https://github.com/topics/shopee-affiliate) | Geradores de link e buscadores de oferta | ✅ Mesma abordagem usada em `shopee.py` (Open API oficial) |
| `nsiregar/shpee`, `bcat95/shopee-aff` | Wrappers da Open API de Afiliados | ✅ Referência para a assinatura da API |
| [haziq-exe/TikTokAutoUploader](https://github.com/haziq-exe/TikTokAutoUploader) | Posta com navegador "camuflado" (Phantomwright), resolve captcha, usa proxy | ❌ Burla a detecção de robôs: risco de banimento e viola os termos |
| [etomun/tokvideo](https://github.com/etomun/tokvideo) | Baixa vídeos de terceiros no TikTok e posta na Shopee via Appium | ❌ Direito autoral + automação proibida |
| [Aglorios17/TikTok_Generator](https://github.com/Aglorios17/TikTok_Generator) | Vídeos a partir de templates + uploader | ⚠️ Só a ideia de templates; o uploader não |
| [topics/tiktok-autoposter](https://github.com/topics/tiktok-autoposter) | A maioria são uploaders não oficiais | ⚠️ Exceção: **Postiz** (código aberto, usa a API oficial) |
| [congminh1254/shopee-sdk](https://github.com/congminh1254/shopee-sdk) | SDK da Shopee Open API v2 **para vendedores** | ❌ Não serve para afiliado (só se um dia você abrir uma loja) |
| `Natan-Asrat/n8n_ai_video_generator`, `ezedinff/TikTok-Forge` | n8n + Veo, roteiro para vídeo | 💡 Alternativa se quiser migrar para n8n |

## Critério usado
Só entra no projeto o que usa **meios oficiais** (APIs oficiais, apps oficiais, uso manual). Ferramentas que escondem automação, burlam detecção ou reaproveitam conteúdo de outros foram descartadas: o risco (banimento ligado ao CPF e perda de comissões) é maior do que o ganho.

## Alternativas oficiais para postagem
- **TikTok Studio (web):** agendamento até 10 dias antes, grátis
- **TikTok Content Posting API:** exige app aprovado (auditoria); sem aprovação, posta só como privado
- **Postiz** (self-hosted) ou agendadores parceiros oficiais do TikTok
