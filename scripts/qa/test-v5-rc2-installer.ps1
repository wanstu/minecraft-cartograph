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
$oldName = 'Cartograph-V4-Dev-0.4.0-v46-rc2.jar'
$newName = 'Cartograph-V5-0.5.0-rc2-coverage-priority.jar'
$oldHash = '325C79BF89A1763E255973C740352B47E286329B3D520B97EF24962BE43421C5'
$newHash = 'B1E1FB682D78CEEAF66E5794CE46E1B3E8F145144E4BC4D62E6AE7580BF2EF92'
if ((Get-FileHash $previous).Hash -ne $oldHash) { throw 'Previous fixture JAR hash mismatch.' }
if ((Get-FileHash $candidate).Hash -ne $newHash) { throw 'Candidate JAR hash mismatch.' }

$root = Join-Path ([IO.Path]::GetTempPath()) ("cartograph-v5-installer-test-" + [guid]::NewGuid().ToString('N'))
$mods = Join-Path $root 'mods'
New-Item -ItemType Directory -Path $mods -Force | Out-Null
try {
    Copy-Item -LiteralPath $previous -Destination (Join-Path $mods $oldName)
    $fixtureCandidate = Join-Path $root $newName
    Copy-Item -LiteralPath $candidate -Destination $fixtureCandidate

    # Mock only process enumeration in this disposable fixture test.
    # The production installer always uses the real CIM query in normal execution.
    $simulatedGame = $true
    function Get-CimInstance {
        param($ClassName,$Filter)
        if ($ClassName -ne 'Win32_Process') { throw 'Unexpected fixture query' }
        if ($simulatedGame) { [pscustomobject]@{CommandLine='BootstrapLauncher'} }
    }
    & $installer -Action Plan -ModsPath $mods | Out-Host
    $refused = $false
    try { & $installer -Action Install -ModsPath $mods -CandidatePath $fixtureCandidate -GameStopped | Out-Host }
    catch { if ($_.ToString() -notmatch 'Minecraft/NeoForge process detected') { throw }; $refused = $true }
    if (-not $refused) { throw 'Active game guard failed.' }
    $simulatedGame = $false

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
        throw 'Rollback fixture does not contain the expected previous JAR and parked V5 JAR.'
    }
    if ((Get-FileHash (Join-Path $mods $oldName)).Hash -ne $oldHash) {
        throw 'Rollback fixture previous JAR hash changed.'
    }
    & $installer -Action Install -ModsPath $mods -GameStopped | Out-Host
    & $installer -Action Verify -ModsPath $mods | Out-Host
    & $installer -Action Rollback -ModsPath $mods -GameStopped | Out-Host
    if ((Get-FileHash (Join-Path $mods $oldName)).Hash -ne $oldHash) { throw 'Second rollback hash changed' }
    'WINDOWS_V5_RC2_FIXTURE_PASS'
} finally {
    Remove-Item -LiteralPath $root -Recurse -Force -ErrorAction SilentlyContinue
}
