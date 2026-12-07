param(
    [string]$SourceGameDir = 'D:\games\hmcl\cartograph-dev8-runtime-qa',
    [string]$QaGameDir = 'D:\games\hmcl\cartograph-v5-ui-qa',
    [string]$CandidateJar = 'v4\neoforge-1.21.1\build\libs\Cartograph-V4-Dev-0.4.0-dev.jar',
    [string]$QaClassesDir = 'v4\neoforge-1.21.1\build\v5-qa-classes'
)
$ErrorActionPreference = 'Stop'
if (Test-Path $QaGameDir) { throw "Refusing to overwrite existing QA directory: $QaGameDir" }
$sourceWorld = Join-Path $SourceGameDir 'saves\cartograph-dev8-probe'
foreach ($p in @((Join-Path $SourceGameDir 'java-args.txt'),(Join-Path $sourceWorld 'level.dat'),$CandidateJar,(Join-Path $QaClassesDir 'com\wanstu\cartograph\v4\neoforge\V5AcceptanceQa.class'))) {
    if (-not (Test-Path $p)) { throw "Required input missing: $p" }
}
New-Item -ItemType Directory -Force $QaGameDir | Out-Null
$excludedDirs = @('logs','output','native-qa-backup','.mixin.out','.sable','downloads','mods','saves','natives','canvas-browser','canvas-browser-81f6ef55','canvas-browser-b3412649') | ForEach-Object { Join-Path $SourceGameDir $_ }
$excludedFiles = @('java-args.txt','java-err.log','java-out.log','native-qa-process.json','native-java-err.log','native-java-out.log')
$robocopyArgs = @('/E','/COPY:DAT','/DCOPY:DAT','/R:1','/W:1','/XJ','/NFL','/NDL','/NJH','/NJS','/NP','/XD') + $excludedDirs + @('/XF') + $excludedFiles
& robocopy $SourceGameDir $QaGameDir @robocopyArgs
if ($LASTEXITCODE -ge 8) { throw "Copying QA configuration failed: robocopy $LASTEXITCODE" }
New-Item -ItemType Directory -Force (Join-Path $QaGameDir 'mods'),(Join-Path $QaGameDir 'saves'),(Join-Path $QaGameDir 'quickplay') | Out-Null
$modCount = 0
Get-ChildItem (Join-Path $SourceGameDir 'mods') -File -Filter '*.jar' |
    Where-Object { $_.Name -notlike 'Cartograph-V3.1-*' } |
    ForEach-Object {
        New-Item -ItemType HardLink -Path (Join-Path (Join-Path $QaGameDir 'mods') $_.Name) -Target $_.FullName | Out-Null
        $modCount++
    }
# Keep native extraction paths independent of the source game.
if (!(Test-Path (Join-Path $SourceGameDir 'natives'))) { throw 'Source native libraries missing' }
& robocopy (Join-Path $SourceGameDir 'natives') (Join-Path $QaGameDir 'natives') /E /COPY:DAT /DCOPY:DAT /R:1 /W:1 /XJ /NFL /NDL /NJH /NJS /NP
if ($LASTEXITCODE -ge 8) { throw 'Copying isolated QA natives failed' }
$worldTarget = Join-Path $QaGameDir 'saves\cartograph-v5-acceptance'
& robocopy $sourceWorld $worldTarget /E /COPY:DAT /DCOPY:DAT /R:1 /W:1 /XJ /NFL /NDL /NJH /NJS /NP
if ($LASTEXITCODE -ge 8) { throw "Copying disposable world failed: robocopy $LASTEXITCODE" }
$quick = Get-Content (Join-Path $SourceGameDir 'quickplay\dev8.json') -Raw | ConvertFrom-Json
$quick[0].id = 'cartograph-v5-acceptance'
$quick | ConvertTo-Json -Depth 5 | Set-Content (Join-Path $QaGameDir 'quickplay\v5.json') -Encoding UTF8
$qaJar = Join-Path $QaGameDir 'mods\Cartograph-V5-QA-Instrumented.jar'
Copy-Item $CandidateJar $qaJar
$javaHome = $env:JAVA_HOME
if (-not $javaHome) { $javaHome = "$env:USERPROFILE\.gradle\jdks\eclipse_adoptium-21-amd64-windows.2" }
$jarExe = Join-Path $javaHome 'bin\jar.exe'
if (-not (Test-Path $jarExe)) { throw "jar.exe missing under JAVA_HOME: $javaHome" }
& $jarExe uf $qaJar -C $QaClassesDir 'com/wanstu/cartograph/v4/neoforge/V5AcceptanceQa.class'
if ($LASTEXITCODE -ne 0) { throw 'QA hook injection failed' }
'DISPOSABLE-CARTOGRAPH-V5-QA' | Set-Content (Join-Path $QaGameDir '.disposable-cartograph-qa')
Write-Output "Prepared isolated QA copy. Mods=$modCount, regions=$((Get-ChildItem (Join-Path $worldTarget 'region') -Filter '*.mca').Count)"
