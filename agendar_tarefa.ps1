# Cria uma tarefa no Agendador do Windows para rodar a fábrica todo dia às 06:00.
# Uso (PowerShell):  .\agendar_tarefa.ps1            (ou -Hora "07:30")
param([string]$Hora = "06:00")

$dir = Split-Path -Parent $MyInvocation.MyCommand.Path
$py  = Join-Path $dir ".venv\Scripts\python.exe"
if (-not (Test-Path $py)) { Write-Error "Rode instalar.bat primeiro."; exit 1 }

$acao    = New-ScheduledTaskAction -Execute $py -Argument "`"$dir\automatico.py`"" -WorkingDirectory $dir
$gatilho = New-ScheduledTaskTrigger -Daily -At $Hora
$config  = New-ScheduledTaskSettingsSet -StartWhenAvailable -ExecutionTimeLimit (New-TimeSpan -Hours 3)
Register-ScheduledTask -TaskName "FabricaAfiliados" -Action $acao -Trigger $gatilho -Settings $config `
    -Description "Gera videos de afiliado (Veo + Gemini)" -Force | Out-Null
Write-Host "Tarefa 'FabricaAfiliados' agendada para todo dia as $Hora."
Write-Host "Para remover: Unregister-ScheduledTask -TaskName FabricaAfiliados"
