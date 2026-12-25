# Copia de la base y de los archivos a una carpeta. Primero la base y después los archivos (backend/README.md).
# Uso, desde la raíz del repositorio:  .\despliegue\copia.ps1 -EnvFile <ruta>\aulaquest.env -Destino <carpeta>
# Sale con 1 si algo falla: la tarea programada tiene que avisar. No cifra ni saca la copia del servidor.
param(
    [Parameter(Mandatory)] [string] $EnvFile,
    [Parameter(Mandatory)] [string] $Destino
)

$compose = @('compose', '--env-file', $EnvFile, '-f', (Join-Path $PSScriptRoot 'compose.yaml'))

function Paso([string] $que, [string[]] $argumentos) {
    & docker @compose @argumentos
    if ($LASTEXITCODE -ne 0) {
        Write-Host "FALLO la copia: $que (código $LASTEXITCODE)"
        exit 1
    }
}

$base = Join-Path $Destino 'base'
$archivos = Join-Path $Destino 'archivos'
New-Item -ItemType Directory -Force $base, $archivos -ErrorAction Stop | Out-Null
$volcado = Join-Path $base ("aulaquest-" + (Get-Date -Format 'yyyyMMdd-HHmm') + ".dump")

# El volcado se escribe adentro y se copia: redirigir la salida en PowerShell rompe un archivo binario.
Paso 'volcar la base' @('exec', '-T', 'postgres', 'sh', '-c', 'pg_dump --format=custom -U $POSTGRES_USER -f /tmp/aulaquest.dump $POSTGRES_DB')
Paso 'sacar el volcado' @('cp', 'postgres:/tmp/aulaquest.dump', $volcado)
Paso 'borrar el volcado de adentro' @('exec', '-T', 'postgres', 'rm', '/tmp/aulaquest.dump')
# Se suma sobre la copia anterior: lo que ya no está en el servidor no se borra acá.
Paso 'copiar los archivos' @('cp', 'backend:/datos/archivos/.', $archivos)

Write-Host "Copia lista: $volcado y $archivos"
