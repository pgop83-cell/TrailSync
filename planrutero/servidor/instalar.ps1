# Actualiza el servidor de PlanRutero y pone el bot, sin tocar los datos. Uso: powershell -ExecutionPolicy Bypass -File instalar.ps1 <commit>
param([Parameter(Mandatory)][string]$Commit, [string]$Destino = 'C:\bots\planrutero')
$ErrorActionPreference = 'Stop'; $ProgressPreference = 'SilentlyContinue'
$U = "https://raw.githubusercontent.com/pgop83-cell/TrailSync/$Commit/planrutero"
$T = Join-Path $Destino 'nuevo'; if (Test-Path $T) { Remove-Item $T -Recurse -Force }; New-Item "$T\bot\datos", "$T\pagina" -ItemType Directory -Force | Out-Null
Invoke-WebRequest "$U/servidor/archivos.sha256" -OutFile "$T\archivos.sha256" -UseBasicParsing
foreach ($l in Get-Content "$T\archivos.sha256") {
  $h, $de, $a = $l -split '\s+'
  Invoke-WebRequest "$U/$de" -OutFile "$T\$a" -UseBasicParsing
  if ((Get-FileHash "$T\$a" -Algorithm SHA256).Hash -ne $h) { throw "No coincide $a" }
}
Write-Output "Descargado y comprobado en $T"
