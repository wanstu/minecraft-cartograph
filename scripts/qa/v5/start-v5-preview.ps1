param(
    [string]$PreviewGameDir = $PSScriptRoot,
    [string]$SourceGameDir = 'D:\games\hmcl\cartograph-dev8-runtime-qa',
    [string]$JavaExe = "$env:USERPROFILE\.gradle\jdks\eclipse_adoptium-21-amd64-windows.2\bin\javaw.exe",
    [switch]$ValidateOnly
)
$ErrorActionPreference='Stop'
$PreviewGameDir=(Resolve-Path -LiteralPath $PreviewGameDir).Path
$SourceGameDir=(Resolve-Path -LiteralPath $SourceGameDir).Path
$jar=Join-Path $PreviewGameDir 'mods\Cartograph-V5-RC1-preview.jar'
$expected='C13D3C7A8BA13C2F30B0E8CA05E8E10DB9C9848681006C5804C12C19F0C2AC2A'
$launchArgs=Join-Path $SourceGameDir 'java-args.txt'
foreach($p in @((Join-Path $PreviewGameDir '.cartograph-preview'),$jar,(Join-Path $PreviewGameDir 'saves\cartograph-v5-acceptance\level.dat'),$JavaExe,$launchArgs)){
    if(!(Test-Path -LiteralPath $p)){throw "Required preview file missing: $p"}
}
if((Get-FileHash -LiteralPath $jar -Algorithm SHA256).Hash -ne $expected){throw 'Preview JAR hash mismatch'}
$mods=@(Get-ChildItem (Join-Path $PreviewGameDir 'mods') -File -Filter '*.jar'|Where-Object {$_.Name -match 'cartograph'})
if($mods.Count -ne 1){throw 'Preview requires exactly one Cartograph JAR'}
# Reuse local launcher arguments without copying or logging credentials.
$arguments=[Collections.Generic.List[string]]::new()
foreach($line in Get-Content -LiteralPath $launchArgs){
    if($line.StartsWith('"')){$arguments.Add([string](ConvertFrom-Json -InputObject $line))}
    else{$arguments.Add($line)}
}
$foundGame=$false;$foundWorld=$false
for($i=0;$i -lt $arguments.Count;$i++){
    $arg=$arguments[$i]
    if($arg -match '^-D(java\.library\.path|jna\.tmpdir|org\.lwjgl\.system\.SharedLibraryExtractPath|io\.netty\.native\.workdir)='){
        $arguments[$i]=($arg -split '=',2)[0]+'='+(Join-Path $PreviewGameDir 'natives')
    }
    switch($arg){
        '--gameDir' {$arguments[$i+1]=$PreviewGameDir;$foundGame=$true}
        '--quickPlayPath' {$arguments[$i+1]='quickplay\v5.json'}
        '--quickPlaySingleplayer' {$arguments[$i+1]='cartograph-v5-acceptance';$foundWorld=$true}
        '--width' {$arguments[$i+1]='1280'}
        '--height' {$arguments[$i+1]='720'}
    }
}
if(!$foundGame -or !$foundWorld){throw 'Missing isolated launch path or world parameter'}
if(@($arguments|Where-Object {$_ -match 'cartograph\.v5\.qa|V5-QA-Instrumented'}).Count){throw 'QA automation present in preview launch arguments'}
if(@($arguments|Where-Object {$_.Contains($SourceGameDir,[StringComparison]::OrdinalIgnoreCase)}).Count){throw 'Unresolved source-instance path in launch arguments'}
if($ValidateOnly){Write-Output 'Preview launch validation PASS (no process started)';return}
$games=@(Get-CimInstance Win32_Process|Where-Object {$_.Name -match '^java(w)?\.exe$' -and $_.CommandLine -match 'net\.minecraft\.client\.main\.Main|BootstrapLauncher|net\.caffeinemc\.sodium'})
if($games.Count){throw 'Minecraft already running. Close it yourself before starting the preview.'}
$psi=[Diagnostics.ProcessStartInfo]::new()
$psi.FileName=$JavaExe
$psi.WorkingDirectory=$PreviewGameDir
$psi.UseShellExecute=$false
foreach($arg in $arguments){[void]$psi.ArgumentList.Add($arg)}
$process=[Diagnostics.Process]::Start($psi)
@{pid=$process.Id;gameDir=$PreviewGameDir;started=(Get-Date).ToString('o')}|ConvertTo-Json|Set-Content (Join-Path $PreviewGameDir 'preview-process.json') -Encoding UTF8
Write-Output "Started isolated manual preview: PID=$($process.Id). It will not stop automatically."