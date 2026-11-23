# Possível implementação futura — Geração de cenas com Qwen (Qwen Chat / Wan Image-to-Video)

Registro de ideia para avaliação futura. Não está implementado no código atual; o app segue usando os motores configuráveis em `OrdemGeracao.kt` (`gemini`, `flow` e `local`).

## Motivação

Ter mais uma alternativa de geração de vídeo a partir das fotos reais do produto (Image-to-Video), reduzindo dependência do Google Flow e da cota diária do Gemini. O ecossistema **Qwen** (Qwen Chat / modelos **Wan** de geração de vídeo da Alibaba) oferece geração de cenas curtas a partir de imagem de referência, podendo servir como motor adicional na ordem de geração.

## Possíveis caminhos de integração

1. **Via API (DashScope / Model Studio / provedor compatível):**
   - Mais estável do que automação de interface por acessibilidade, sem depender da tela desbloqueada nem de mudanças de layout de aplicativo.
   - Fluxo: enviar a foto base aprovada (`FotosBase`) + prompt fiel (`PromptFlow.kt`, proibindo itens flutuando e exigindo manequim sem rosto ou apoio em cama/mesa) → consultar status da tarefa assíncrona → baixar o MP4 gerado diretamente para `FlowRepositorio.clipe(...)`.
2. **Via aplicativo / navegador (automação por acessibilidade, similar ao `GeminiAutomatico.kt`):**
   - Opção caso o foco seja usar a cota gratuita do **Qwen Chat** diretamente no celular, sem custo de API.
   - Exige mapeamento de tela (anexo da foto, campo de prompt, detecção de conclusão/erro de cota e download do vídeo) e tratamento de recusa/limite no `RecusaGeracao`.

## Pontos de encaixe no projeto atual

- **`OrdemGeracao.kt` e `MetodoGeracao.kt`:** adicionar um novo identificador de motor (ex.: `"qwen"`) à lista `OrdemGeracao.motores`, já herdando automaticamente o suporte a:
  - ordem personalizável no painel (`PainelActivity.kt`);
  - opção de ativar/desativar o motor individualmente (`FlowRepositorio.desativados`);
  - escolha específica ao refazer vídeo ou no modo noturno (`ConferenciaActivity.kt`, `ModoNoturno.kt`);
  - fallback automático para os demais motores ativos quando houver erro, falta de internet ou limite de cota.
- **`PromptFlow.kt`:** adicionar (ou reutilizar) o formato de prompt adequado à duração das cenas geradas pelo Qwen/Wan, mantendo as travas de fidelidade visual (mesmo produto real, sem marcas d'água, sem close de textura e sem roupas ou objetos flutuando).
- **`MontagemFlowWorker.kt` / `RevisaoVisual.kt`:** o vídeo retornado passa pelo mesmo pipeline existente de revisão visual, narração (`Narrador.kt`), trilha, legenda e conferência humana antes de entrar na agenda.
- **`Segredos.kt` / `SetupWizardActivity.kt`:** se a integração for via API, armazenar a chave no mesmo cofre criptografado já utilizado para as chaves de IA.
