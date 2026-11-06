# Cria uma tarefa no Agendador do Windows para rodar a fábrica todo dia às 06:00.
# O padrão é local e sem créditos/API paga; altere explicitamente -Modo se quiser Flow ou API.
# Uso: .\agendar_tarefa.ps1 -Hora "07:30" -Modo zero-creditos -Limite 1
param(
    [string]$Hora = "06:00",
    [ValidateSet("zero-creditos", "flow", "api")]
    [string]$Modo = "zero-creditos",
    [ValidateRange(1, 20)]
    [int]$Limite = 1,
    [bool]$Loop = $true
)

$dir = Split-Path -Parent $MyInvocation.MyCommand.Path
$py  = Join-Path $dir ".venv\Scripts\python.exe"
if (-not (Test-Path $py)) { Write-Error "Rode instalar.bat primeiro."; exit 1 }

$argumentos = "`"$dir\automatico.py`" --modo $Modo --limite $Limite"
if ($Loop) { $argumentos += " --loop" }
$acao    = New-ScheduledTaskAction -Execute $py -Argument $argumentos -WorkingDirectory $dir
$gatilho = New-ScheduledTaskTrigger -Daily -At $Hora
$config  = New-ScheduledTaskSettingsSet -StartWhenAvailable -ExecutionTimeLimit (New-TimeSpan -Hours 3)
$nomeTarefa = "FabricaAfiliados_PilotoAutomatico"
Register-ScheduledTask -TaskName $nomeTarefa -Action $acao -Trigger $gatilho -Settings $config `
    -Description "Gera videos de afiliado no modo $Modo" -Force | Out-Null
Write-Host "Tarefa '$nomeTarefa' agendada para todo dia as $Hora (modo $Modo, limite $Limite)."
Write-Host "Para remover: Unregister-ScheduledTask -TaskName $nomeTarefa"
