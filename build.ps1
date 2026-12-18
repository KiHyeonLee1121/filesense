param([string]$Jdk = '', [switch]$Test)
$ErrorActionPreference = 'Stop'
Set-Location $PSScriptRoot
if ($Jdk) { $javac = Join-Path $Jdk 'bin/javac.exe'; $jar = Join-Path $Jdk 'bin/jar.exe'; $java = Join-Path $Jdk 'bin/java.exe' }
elseif (Get-Command javac -ErrorAction SilentlyContinue) { $javac = 'javac'; $jar = 'jar'; $java = 'java' }
elseif (Test-Path 'runtime/bin/javac.exe') { $javac = './runtime/bin/javac.exe'; $jar = './runtime/bin/jar.exe'; $java = './runtime/bin/java.exe' }
else { throw 'JDK 17+ required. Run build.ps1 -Jdk <JDK directory> or configure the JDK in Eclipse.' }
New-Item -ItemType Directory -Force -Path build/classes,build/test-classes,dist | Out-Null
$sources = @(Get-ChildItem src -Recurse -Filter '*.java' | ForEach-Object FullName)
if ($sources.Count -eq 0) { throw 'No implementation sources yet (expected RED baseline).' }
& $javac --release 17 -encoding UTF-8 -cp 'lib/*' -d build/classes @sources
if ($LASTEXITCODE -ne 0) { throw 'Compilation failed.' }
Copy-Item resources/* build/classes -Recurse -Force
& $jar --create --file dist/FileSense.jar --main-class filesense.App -C build/classes .
if ($LASTEXITCODE -ne 0) { throw 'Packaging failed.' }
if ($Test) {
    $tests = @(Get-ChildItem test -Recurse -Filter '*.java' | ForEach-Object FullName)
    & $javac --release 17 -encoding UTF-8 -cp 'build/classes;lib/*' -d build/test-classes @tests
    if ($LASTEXITCODE -ne 0) { throw 'Test compilation failed.' }
    foreach ($suite in @('CoreTest','UiTest','SemanticTest','RegressionTest','GuideTest','FormatTest','PurposeTest','DuplicateTest','InteractionTest','PerformanceTest','StartupTest','TranslationTest','DragTest','LocalFilesTest','OrganizeTest')) {
        if (Test-Path "build/test-classes/filesense/$suite.class") {
            & $java -ea -cp 'build/classes;build/test-classes;lib/*' "filesense.$suite"
            if ($LASTEXITCODE -ne 0) { throw "Test failed: $suite" }
        }
    }
}
Write-Output 'BUILD OK'
