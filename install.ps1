#Requires -Version 7.0

[CmdletBinding()]
param(
    [ValidateSet('Demo', 'Live')]
    [string] $Mode = 'Demo',

    [ValidateRange(1, 65535)]
    [int] $Port = 3000
)

$ErrorActionPreference = 'Stop'
Push-Location -LiteralPath $PSScriptRoot
try {
    if ($Mode -eq 'Demo') {
        if (-not (Get-Command node -ErrorAction SilentlyContinue)) {
            throw 'Install Node.js 22 or later with npm, then run this script again.'
        }

        $nodeMajor = & node -p "Number(process.versions.node.split('.')[0])"
        if ($LASTEXITCODE -ne 0 -or [int] $nodeMajor -lt 22) {
            throw 'Node.js 22 or later is required.'
        }

        $npm = if ($IsWindows) { 'npm.cmd' } else { 'npm' }
        if (-not (Get-Command $npm -ErrorAction SilentlyContinue)) {
            throw 'npm was not found. Install npm with Node.js and try again.'
        }

        & $npm ci --no-audit --no-fund
        if ($LASTEXITCODE -ne 0) {
            throw 'npm ci failed.'
        }

        $previousMode = $env:NEXT_PUBLIC_GUILINGO_API_MODE
        try {
            $env:NEXT_PUBLIC_GUILINGO_API_MODE = 'demo'
            Write-Host "Demo: http://localhost:${Port}/"
            & $npm run dev -- --hostname 127.0.0.1 --port $Port
            if ($LASTEXITCODE -ne 0) {
                throw 'The frontend failed to start.'
            }
        } finally {
            $env:NEXT_PUBLIC_GUILINGO_API_MODE = $previousMode
        }
        return
    }

    if (-not (Get-Command docker -ErrorAction SilentlyContinue)) {
        throw 'Install Docker with Docker Compose v2.20 or later.'
    }

    & docker compose version --short
    if ($LASTEXITCODE -ne 0) {
        throw 'Docker Compose is unavailable.'
    }

    $composeEnvPath = Join-Path $PSScriptRoot 'deploy/.env'
    if (-not (Test-Path -LiteralPath $composeEnvPath -PathType Leaf)) {
        [IO.File]::Copy((Join-Path $PSScriptRoot 'deploy/.env.example'), $composeEnvPath, $false)
        throw 'Created deploy/.env. Set MYSQL_ROOT_PASSWORD, MYSQL_PASSWORD, DEEPSEEK_API_KEY and AMAP_WEB_SERVICE_KEY, then run again.'
    }

    & docker info --format '{{.ServerVersion}}'
    if ($LASTEXITCODE -ne 0) {
        throw 'Start the Docker engine and run this script again.'
    }

    $composeArgs = @('compose', '--env-file', $composeEnvPath, '-f', 'deploy/compose.yaml')
    & docker @composeArgs config --quiet
    if ($LASTEXITCODE -ne 0) {
        throw 'Check the required variables in deploy/.env.'
    }

    & docker @composeArgs up -d --build --wait
    if ($LASTEXITCODE -ne 0) {
        throw 'The full stack failed to start. Review the Compose output above.'
    }

    & docker @composeArgs ps
    Write-Host 'Full stack: http://localhost/ by default. Use the configured GUILINGO_SITE_ADDRESS if changed.'
} finally {
    Pop-Location
}
