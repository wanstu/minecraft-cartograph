# Cartograph V4 first-preview installation, for this exact reviewed pair of JARs.
[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$ModsDirectory,
    [Parameter(Mandatory)][string]$PreviewJar,
    [ValidateSet('Plan','Install','Rollback','Recover')][string]$Action='Plan'
)
$ErrorActionPreference='Stop'
$legacy='Cartograph-V3.1-0.3.2-perf-rc3-mc1.21.1-neoforge.jar'
$preview='Cartograph-V4-Dev-0.4.0-dev.jar'
$legacyHash='7F440888F9990DA8CE18CDB010D5FA99547A551E06377B71E2B9F98344AE21BD'
$previewHash='A2006BBDE58459558D36383429EA8123F41CAE15454B13B09B8CB5F3B24AD7FC'
$mods=(Resolve-Path -LiteralPath $ModsDirectory).Path
if((Split-Path $mods -Leaf) -ne 'mods'){throw 'Expected a mods directory'}
$old=Join-Path $mods $legacy
$backup=Join-Path $mods "$legacy.disabled"
$new=Join-Path $mods $preview
$stage=Join-Path $mods "$preview.installing"
$park=Join-Path $mods "$preview.disabled"
function AssertHash([string]$Path,[string]$Expected){
    if(!(Test-Path -LiteralPath $Path -PathType Leaf) -or (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash -ne $Expected){throw "Missing or unexpected JAR: $Path"}
}
function ActiveCartograph {
    Get-ChildItem -LiteralPath $mods -File -Filter '*.jar' | Where-Object Name -match '^Cartograph-'
}
function AssertActive([string]$Expected){
    $files=@(ActiveCartograph)
    if($files.Count -ne 1 -or $files[0].Name -ne $Expected){throw 'Unexpected active Cartograph JAR set; no automatic replacement'}
}
function AssertGameStopped {
    # The HMCL launcher may stay open. Do not launch a game during this operation.
    $java=@(Get-CimInstance Win32_Process -Filter "Name='java.exe' or Name='javaw.exe'" | Where-Object {
        !$_.CommandLine -or $_.CommandLine -notmatch '(?i)HMCL[^"]*\.exe'
    })
    if($java.Count){throw 'Close Minecraft/other Java workloads before changing the mods directory'}
}
# Serialize installer invocations for this directory, including Plan.
$key=[Convert]::ToHexString([Security.Cryptography.SHA256]::HashData([Text.Encoding]::UTF8.GetBytes($mods.ToUpperInvariant())))
$mutex=[Threading.Mutex]::new($false,"Local\CartographPreview-$key")
$held=$false
try {
    try {$held=$mutex.WaitOne(0)} catch [Threading.AbandonedMutexException] {$held=$true}
    if(!$held){throw 'Another Cartograph installer is running'}
    if($Action -eq 'Recover'){
        AssertGameStopped
        $active=@(ActiveCartograph)
        if($active.Count -gt 1 -or ($active.Count -eq 1 -and $active[0].Name -ne $legacy)){throw 'Unexpected active JAR set; use Rollback for an installed preview'}
        if($active.Count -eq 0){
            AssertHash $backup $legacyHash
            if(Test-Path -LiteralPath $old){throw 'Recovery destination collision'}
            Move-Item -LiteralPath $backup -Destination $old
        }else{
            AssertHash $old $legacyHash
            if(Test-Path -LiteralPath $backup){throw 'Duplicate legacy backup; inspect manually'}
        }
        AssertActive $legacy
        AssertHash $old $legacyHash
        if(Test-Path -LiteralPath $stage){
            # Preserve incomplete or unfamiliar bytes; never activate them.
            if(!(Test-Path -LiteralPath $stage -PathType Leaf) -or (Get-FileHash -LiteralPath $stage).Hash -ne $previewHash -or (Test-Path -LiteralPath $park)){
                'RECOVERED_LEGACY_STAGE_RETAINED: inspect the .installing file before reinstalling'
                return
            }
            Move-Item -LiteralPath $stage -Destination $park
        }
        'RECOVER_OK'
        return
    }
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
    $src=(Resolve-Path -LiteralPath $PreviewJar).Path
    AssertHash $src $previewHash
    AssertActive $legacy
    AssertHash $old $legacyHash
    foreach($path in @($backup,$new,$stage)){if(Test-Path -LiteralPath $path){throw "Collision: $path; use Recover if interrupted"}}
    $reuse=Test-Path -LiteralPath $park
    if($reuse){AssertHash $park $previewHash}
    if($Action -eq 'Plan'){
        "PLAN_OK: $legacy -> $legacy.disabled; activate verified preview as $preview; saves and other mods untouched"
        return
    }
    AssertGameStopped
    if(!$reuse){Copy-Item -LiteralPath $src -Destination $stage}
    $candidate=if($reuse){$park}else{$stage}
    try {
        AssertHash $candidate $previewHash
        Move-Item -LiteralPath $old -Destination $backup
        try {Move-Item -LiteralPath $candidate -Destination $new}
        catch {Move-Item -LiteralPath $backup -Destination $old;throw}
    } catch {
        # Retain interrupted staging bytes; Recover restores the known legacy.
        throw
    }
    AssertActive $preview
    AssertHash $new $previewHash
    AssertHash $backup $legacyHash
    'INSTALL_OK'
} finally {
    if($held){$mutex.ReleaseMutex()}
    $mutex.Dispose()
}
