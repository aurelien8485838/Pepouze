# No installation, publication, signing, or Git mutation.
param([switch]$Network)
$ErrorActionPreference = 'Stop'
$python = Get-Command python.exe -ErrorAction SilentlyContinue
if (-not $python) { throw 'Python 3.11+ est requis. Aucune installation automatique.' }
$arguments = @((Join-Path $PSScriptRoot 'validate-j1.py'))
if ($Network) { $arguments += '--network' }
& $python.Source @arguments
exit $LASTEXITCODE
