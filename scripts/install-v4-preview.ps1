# Cartograph V4 first-preview installation, for this exact reviewed pair of JARs.
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$ModsDirectory,
    [Parameter(Mandatory)][string]$PreviewJar,
    [ValidateSet('Plan','Install','Rollback')][string]$Action='Plan'
)
$ErrorActionPreference='Stop'
$legacy='Cartograph-V3.1-0.3.2-perf-rc3-mc1.21.1-neoforge.jar'
$preview='Cartograph-V4-Dev-0.4.0-dev.jar'
$legacyHash='7F440888F9990DA8CE18CDB010D5FA99547A551E06377B71E2B9F98344AE21BD'
$previewHash='A2006BBDE58459558D36383429EA8123F41CAE15454B13B09B8CB5F3B24AD7FC'
$mods=(Resolve-Path -LiteralPath $ModsDirectory).Path
$src=(Resolve-Path -LiteralPath $PreviewJar).Path
if((Split-Path $mods -Leaf) -ne 'mods'){throw 'Expected a mods directory'}
$old=Join-Path $mods $legacy
$backup=Join-Path $mods "$legacy.disabled"
$new=Join-Path $mods $preview
$stage=Join-Path $mods "$preview.installing"
$park=Join-Path $mods "$preview.disabled"
function AssertHash([string]$Path,[string]$Expected){
    if(!(Test-Path -LiteralPath $Path -PathType Leaf) -or (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash -ne $Expected){throw "Missing or unexpected JAR: $Path"}
}
function AssertActive([string]$Expected){
    $files=@(Get-ChildItem -LiteralPath $mods -File -Filter '*.jar' | Where-Object Name -match '^Cartograph-')
    if($files.Count -ne 1 -or $files[0].Name -ne $Expected){throw 'Unexpected active Cartograph JAR set; no automatic replacement'}
}
function AssertGameStopped {
    # A launcher may stay open; any other Java game process conservatively blocks mutation.
    $java=@(Get-CimInstance Win32_Process -Filter "Name='java.exe' or Name='javaw.exe'" | Where-Object {
        !$_.CommandLine -or $_.CommandLine -notmatch '(?i)HMCL[^"]*\.exe'
    })
    if($java.Count){throw 'Close Minecraft/other Java workloads before changing the mods directory'}
}
AssertHash $src $previewHash
if($Action -eq 'Rollback'){
    AssertActive $preview
    AssertHash $new $previewHash
    AssertHash $backup $legacyHash
    if((Test-Path -LiteralPath $old) -or (Test-Path -LiteralPath $park) -or (Test-Path -LiteralPath $stage)){throw 'Rollback collision; no files changed'}
    AssertGameStopped
    Move-Item -LiteralPath $new -Destination $park
    try {Move-Item -LiteralPath $backup -Destination $old}
    catch {Move-Item -LiteralPath $park -Destination $new;throw}
    AssertActive $legacy
    AssertHash $old $legacyHash
    AssertHash $park $previewHash
    'ROLLBACK_OK'
    return
}
AssertActive $legacy
AssertHash $old $legacyHash
foreach($path in @($backup,$new,$stage,$park)){if(Test-Path -LiteralPath $path){throw "Collision: $path"}}
if($Action -eq 'Plan'){
    "PLAN_OK: $legacy -> $legacy.disabled; copy verified preview as $preview; saves and other mods untouched"
    return
}
AssertGameStopped
Copy-Item -LiteralPath $src -Destination $stage
try {
    AssertHash $stage $previewHash
    Move-Item -LiteralPath $old -Destination $backup
    try {Move-Item -LiteralPath $stage -Destination $new}
    catch {Move-Item -LiteralPath $backup -Destination $old;throw}
} catch {
    if(Test-Path -LiteralPath $stage){Remove-Item -LiteralPath $stage}
    throw
}
AssertActive $preview
AssertHash $new $previewHash
AssertHash $backup $legacyHash
'INSTALL_OK'
