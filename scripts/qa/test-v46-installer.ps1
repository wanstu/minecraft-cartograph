[CmdletBinding()]
param(
    [Parameter(Mandatory)][string]$InstallerPath,
    [Parameter(Mandatory)][string]$PreviousJarPath,
    [Parameter(Mandatory)][string]$CandidatePath
)
$ErrorActionPreference = 'Stop'
$installer = (Resolve-Path -LiteralPath $InstallerPath).Path
$previous = (Resolve-Path -LiteralPath $PreviousJarPath).Path
$candidate = (Resolve-Path -LiteralPath $CandidatePath).Path
$oldName = 'Cartograph-V4-Dev-0.4.0-v45-rc1-gradle.jar'
$newName = 'Cartograph-V4-Dev-0.4.0-v46-rc1.jar'
$oldHash = '34D5E6994E46CDDB51E3EBBBBEAE3915FA998EB79093568C3D4AA9E861C597C8'
$newHash = 'F5E38E157561D514CFA6329F11885FCD6665B9145ED43A62C02667A28A8119AD'
if ((Get-FileHash $previous).Hash -ne $oldHash) { throw 'Previous fixture JAR hash mismatch.' }
if ((Get-FileHash $candidate).Hash -ne $newHash) { throw 'Candidate JAR hash mismatch.' }

$root = Join-Path ([IO.Path]::GetTempPath()) ("cartograph-v46-installer-test-" + [guid]::NewGuid().ToString('N'))
$mods = Join-Path $root 'mods'
New-Item -ItemType Directory -Path $mods -Force | Out-Null
try {
    Copy-Item -LiteralPath $previous -Destination (Join-Path $mods $oldName)
    $fixtureCandidate = Join-Path $root $newName
    Copy-Item -LiteralPath $candidate -Destination $fixtureCandidate

    & $installer -Action Plan -ModsPath $mods | Out-Host

    $refused = $false
    try { & $installer -Action Install -ModsPath $mods -CandidatePath $fixtureCandidate | Out-Host }
    catch { $refused = $true }
    if (-not $refused) { throw 'Install unexpectedly accepted missing -GameStopped.' }

    $bad = Join-Path $root 'bad-candidate.jar'
    [IO.File]::WriteAllText($bad, 'invalid candidate')
    $refused = $false
    try { & $installer -Action Install -ModsPath $mods -CandidatePath $bad -GameStopped | Out-Host }
    catch { $refused = $true }
    if (-not $refused) { throw 'Install unexpectedly accepted an invalid candidate hash.' }

    & $installer -Action Install -ModsPath $mods -CandidatePath $fixtureCandidate -GameStopped | Out-Host
    & $installer -Action Verify -ModsPath $mods | Out-Host
    & $installer -Action Rollback -ModsPath $mods -GameStopped | Out-Host
    & $installer -Action Plan -ModsPath $mods | Out-Host

    $files = @(Get-ChildItem -LiteralPath $mods -File | Select-Object -ExpandProperty Name)
    if ($files -notcontains $oldName -or $files -notcontains "$newName.disabled") {
        throw 'Rollback fixture does not contain the expected previous JAR and parked V4.5 JAR.'
    }
    if ((Get-FileHash (Join-Path $mods $oldName)).Hash -ne $oldHash) {
        throw 'Rollback fixture previous JAR hash changed.'
    }
    & $installer -Action Install -ModsPath $mods -GameStopped | Out-Host
    & $installer -Action Verify -ModsPath $mods | Out-Host
    & $installer -Action Rollback -ModsPath $mods -GameStopped | Out-Host
    if ((Get-FileHash (Join-Path $mods $oldName)).Hash -ne $oldHash) { throw 'Second rollback hash changed' }
    'WINDOWS_V46_FIXTURE_PASS'
} finally {
    Remove-Item -LiteralPath $root -Recurse -Force -ErrorAction SilentlyContinue
}
