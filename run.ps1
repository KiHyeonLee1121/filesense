param([switch]$Check)
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
$javaCommand = Get-Command java -ErrorAction SilentlyContinue
$javaExe = if ($javaCommand) { $javaCommand.Source } else { $null }
if (Test-Path 'runtime/bin/java.exe') { $javaExe = (Resolve-Path 'runtime/bin/java.exe').Path }
if (!$javaExe) {
    $patterns = @(
        "$env:ProgramFiles/Java/*/bin/java.exe",
        "$env:ProgramFiles/Eclipse Adoptium/*/bin/java.exe",
        "$env:ProgramFiles/Microsoft/jdk-*/bin/java.exe",
        "$env:ProgramFiles/Android/openjdk/*/bin/java.exe",
        "$env:LOCALAPPDATA/Programs/Eclipse Adoptium/*/bin/java.exe"
    )
    $javaExe = $patterns | ForEach-Object { Get-Item $_ -ErrorAction SilentlyContinue } | Select-Object -ExpandProperty FullName -First 1
}
if (!$javaExe) { throw 'Java 17+ is required. Install an existing Java runtime or place it in the runtime folder. See README.md.' }
if ($Check) { & $javaExe -cp 'dist/FileSense.jar;lib/*' filesense.App --check; exit $LASTEXITCODE }
$javaw = Join-Path (Split-Path $javaExe) 'javaw.exe'
if (Test-Path $javaw) { Start-Process -FilePath $javaw -ArgumentList '-cp','"dist/FileSense.jar;lib/*"','filesense.App' -WorkingDirectory $PSScriptRoot -WindowStyle Hidden }
else { & $javaExe -cp 'dist/FileSense.jar;lib/*' filesense.App }
