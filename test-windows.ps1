param([Parameter(Mandatory=$true)][string]$Jdk)
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$fixture = Join-Path 'data' ('test-windows-' + [guid]::NewGuid().ToString())
New-Item -ItemType Directory -Force -Path "$fixture/workspace","$fixture/outside" | Out-Null
[System.IO.File]::WriteAllText((Join-Path $PSScriptRoot "$fixture/outside/external.txt"), 'outside fixture')
$outside = (Resolve-Path "$fixture/outside").Path
New-Item -ItemType Junction -Path "$fixture/workspace/junction" -Target $outside | Out-Null
& (Join-Path $Jdk 'bin/java.exe') -ea -cp 'build/classes;build/test-classes;lib/*' filesense.WindowsIntegrationTest $fixture
if ($LASTEXITCODE -ne 0) { throw 'Windows integration failed.' }
$testName = Get-Content -LiteralPath "$fixture/trash-test-name.txt"
$shell = New-Object -ComObject Shell.Application
$matches = @($shell.Namespace(10).Items() | Where-Object { $_.Name -eq $testName -or $_.Name -eq [System.IO.Path]::GetFileNameWithoutExtension($testName) })
if ($matches.Count -ne 1) { throw 'Recycle Bin entry was not independently confirmed.' }
Write-Output "RECYCLE_BIN_CONFIRMED: $testName"
