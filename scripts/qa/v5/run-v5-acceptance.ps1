param(
    [string]$SourceGameDir = 'D:\games\hmcl\cartograph-dev8-runtime-qa',
    [string]$QaGameDir = 'D:\games\hmcl\cartograph-v5-ui-qa',
    [string]$JavaExe = "$env:USERPROFILE\.gradle\jdks\eclipse_adoptium-21-amd64-windows.2\bin\javaw.exe",
    [switch]$ValidateOnly
)
$ErrorActionPreference = 'Stop'
$marker = Join-Path $QaGameDir '.disposable-cartograph-qa'
$launchArgs = Join-Path $SourceGameDir 'java-args.txt'
$qaJar = Join-Path $QaGameDir 'mods\Cartograph-V5-QA-Instrumented.jar'
$world = Join-Path $QaGameDir 'saves\cartograph-v5-acceptance\level.dat'
$quickPlay = Join-Path $QaGameDir 'quickplay\v5.json'
foreach ($path in @($marker,$launchArgs,$qaJar,$world,$quickPlay,$JavaExe)) {
    if (-not (Test-Path $path)) { throw "Required QA file missing: $path" }
}
$lines = Get-Content $launchArgs
$args = [System.Collections.Generic.List[string]]::new()
foreach ($line in $lines) {
    if ($line.StartsWith('"')) { $args.Add([string](ConvertFrom-Json -InputObject $line)) }
    else { $args.Add([string]$line) }
}
$hasGameDir = $false
for ($i=0; $i -lt $args.Count; $i++) {
    if ($args[$i] -match '^-D(java\.library\.path|jna\.tmpdir|org\.lwjgl\.system\.SharedLibraryExtractPath|io\.netty\.native\.workdir)=') {
        $args[$i] = ($args[$i] -split '=',2)[0]+'='+(Join-Path $QaGameDir 'natives')
    }
    switch ($args[$i]) {
        '--gameDir' { $args[$i+1] = $QaGameDir; $hasGameDir = $true }
        '--quickPlayPath' { $args[$i+1] = 'quickplay\v5.json' }
        '--quickPlaySingleplayer' { $args[$i+1] = 'cartograph-v5-acceptance' }
        '--width' { $args[$i+1] = '1280' }
        '--height' { $args[$i+1] = '720' }
    }
}
if (-not $hasGameDir) { throw 'Launch arguments do not contain --gameDir' }
$args.Insert(0,'-Dcartograph.v5.qa=true')
if (!(Test-Path (Join-Path $QaGameDir 'natives'))) { throw 'Missing isolated native libraries' }
if (@($args | Where-Object { $_.Contains($SourceGameDir,[StringComparison]::OrdinalIgnoreCase) }).Count) { throw 'Unresolved source-instance path in launch arguments' }
if ($ValidateOnly) { Write-Output 'QA launch validation PASS (no process started)'; return }
$games = @(Get-CimInstance Win32_Process | Where-Object {
    $_.Name -match '^java(w)?\.exe$' -and $_.CommandLine -match 'net\.minecraft\.client\.main\.Main|BootstrapLauncher|net\.caffeinemc\.sodium'
})
if ($games.Count -gt 0) {
    $ids = ($games | ForEach-Object { $_.ProcessId }) -join ', '
    throw "Minecraft is already running (PID $ids). Close it before starting the isolated QA client; no process was changed."
}
$psi = [System.Diagnostics.ProcessStartInfo]::new()
$psi.FileName = $JavaExe
$psi.WorkingDirectory = $QaGameDir
$psi.UseShellExecute = $false
$psi.CreateNoWindow = $true
foreach ($arg in $args) { [void]$psi.ArgumentList.Add($arg) }
$process = [System.Diagnostics.Process]::Start($psi)
@{ pid=$process.Id; started=(Get-Date).ToString('o'); gameDir=$QaGameDir; world='cartograph-v5-acceptance' } |
    ConvertTo-Json | Set-Content (Join-Path $QaGameDir 'v5-qa-process.json') -Encoding UTF8
Write-Output "Started isolated Cartograph V5 QA client. PID=$($process.Id)"
