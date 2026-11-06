# 14 - Piloto Automático Completo

↩ [[00 - Início]]

O **Piloto Automático** (`automatico.py` / `RODAR_TUDO_AUTOMATICO.bat`) é o comando mestre que integra todo o sistema em uma única execução contínua, sem você precisar tocar em nada.

---

## ⚙️ O que ele faz sozinho (ciclo completo)

```mermaid
flowchart TD
    A["Início (Duplo clique ou Agendador)"] --> B{"Tem produtos 'novo' na planilha?"}
    B -->|Não / Faltam itens| C["1. Auto-Mineração: busca produtos bombando, baixa fotos HD e extrai dores"]
    B -->|Sim| D["2. Esteira de Produção"]
    C --> D
    D --> E{"Modo Configurado"}
    E -->|"API Veo"| F["Gera roteiros com Gemini -> Veo cria clipes -> FFmpeg edita vídeo pronto"]
    E -->|"Flow"| G["Gera roteiros e organiza prompts do Flow"]
    F --> H["3. Notificação no Telegram com o resumo"]
    G --> H
    H --> I["Fim: vídeos prontos para postar"]
```

---

## 🚀 Como Executar

### 1. Manualmente (Quando quiser rodar agora)
Basta dar dois cliques no arquivo:
👉 **`RODAR_TUDO_AUTOMATICO.bat`**

Ou via terminal:
```bash
python automatico.py          # Modo API (100% autônomo com Veo)
python automatico.py --flow   # Modo Flow (Google AI Pro)
python automatico.py --teste  # Modo simulação (custo zero)
```

---

### 2. Agendado Todo Dia (100% no background)
Para que o seu computador gere os vídeos todos os dias sozinho (ex: às 06:00 da manhã):

Abra o PowerShell como Administrador e rode:
```powershell
.\agendar_tarefa.ps1 -Hora "06:00"
```

A partir desse momento:
- Todo dia às 06:00, o Windows acorda o script.
- Ele minera produtos bombando, baixa as fotos, analisa com o Gemini, produz os vídeos com o Veo, edita e salva em `saida/`.
- Manda uma mensagem no seu Telegram: *"🤖 Piloto Automático Concluído! 3 vídeos novos prontos na pasta."*

Para cancelar o agendamento a qualquer momento:
```powershell
Unregister-ScheduledTask -TaskName FabricaAfiliados_PilotoAutomatico
```
