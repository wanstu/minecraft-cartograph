[CmdletBinding()]
param(
    [ValidateSet('Plan','Verify','Install','Rollback')]
    [string]$Action = 'Plan',
    [string]$ModsPath = 'D:\games\hmcl\.minecraft\versions\GeoWorld-Civilization-1.21.1\mods',
    [string]$CandidatePath,
    [switch]$GameStopped
)

$ErrorActionPreference = 'Stop'
$oldName = 'Cartograph-V4-Dev-0.4.0-v46-rc2.jar'
$newName = 'Cartograph-V5-0.5.0-rc2-coverage-priority.jar'
$oldHash = '325C79BF89A1763E255973C740352B47E286329B3D520B97EF24962BE43421C5'
$newHash = 'B1E1FB682D78CEEAF66E5794CE46E1B3E8F145144E4BC4D62E6AE7580BF2EF92'

function Get-Sha256([string]$Path) {
    (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash
}
function Assert-Sha256([string]$Path, [string]$Expected) {
    if (-not (Test-Path -LiteralPath $Path -PathType Leaf)) { throw "Missing file: $Path" }
    if ((Get-Item -LiteralPath $Path).Attributes -band [IO.FileAttributes]::ReparsePoint) { throw "Refusing linked file: $Path" }
    if ((Get-Sha256 $Path) -ne $Expected) { throw "SHA-256 mismatch: $Path" }
}
function Assert-GameStopped {
    $games = @(Get-CimInstance Win32_Process -Filter "Name='java.exe' OR Name='javaw.exe'" |
        Where-Object { -not $_.CommandLine -or $_.CommandLine -match 'minecraft\.client\.main|BootstrapLauncher|GeoWorld-Civilization|net\.minecraft\.server\.Main|cpw\.mods\.modlauncher\.Launcher' })
    if ($games.Count -gt 0) { throw 'Minecraft/NeoForge process detected; close the game before changing mods.' }
    if (-not $GameStopped) { throw 'Pass -GameStopped only after confirming Minecraft is closed.' }
}
function Get-ActiveCartograph {
    @(Get-ChildItem -LiteralPath $mods -File | Where-Object {
        $_.Name -match '^Cartograph-.*\.jar$'
    })
}

$mods = (Resolve-Path -LiteralPath $ModsPath).Path
if ((Split-Path $mods -Leaf) -ne 'mods') { throw 'ModsPath must point to an existing mods directory.' }
$old = Join-Path $mods $oldName
$new = Join-Path $mods $newName
$backup = "$old.disabled"
$parked = "$new.disabled"
$stage = "$new.installing"
$lock = Join-Path $mods '.cartograph-v5-install.lock'

switch ($Action) {
    'Plan' {
        if ((Test-Path $stage) -or (Test-Path $lock)) { throw "Unfinished transaction; inspect manually." }
        $active = Get-ActiveCartograph
        if ($active.Count -eq 1 -and $active[0].Name -eq $newName) {
            Assert-Sha256 $new $newHash
            Assert-Sha256 $backup $oldHash
            'ALREADY_INSTALLED'
        } elseif ($active.Count -eq 1 -and $active[0].Name -eq $oldName) {
            Assert-Sha256 $old $oldHash
            if ((Test-Path $backup) -or (Test-Path $new) -or (Test-Path $stage) -or (Test-Path $lock)) {
                throw 'Unexpected backup/staging/lock file; inspect manually.'
            }
            if (Test-Path $parked) { Assert-Sha256 $parked $newHash }
            "PLAN_OK: $oldName -> $backup; activate $newName. Saves are not accessed."
        } else {
            throw 'Unexpected active Cartograph JAR set; refusing to proceed.'
        }
    }
    'Verify' {
        if ((Test-Path $stage) -or (Test-Path $lock) -or (Test-Path $parked)) { throw "Unexpected transaction files." }
        $active = Get-ActiveCartograph
        if ($active.Count -ne 1 -or $active[0].Name -ne $newName) { throw 'V5 RC2 priority is not the sole active Cartograph JAR.' }
        Assert-Sha256 $new $newHash
        Assert-Sha256 $backup $oldHash
        'VERIFY_OK: V5 RC2 priority active; V4.6 RC2 backup intact.'
    }
    'Install' {
        Assert-GameStopped
        $active = Get-ActiveCartograph
        if ($active.Count -ne 1 -or $active[0].Name -ne $oldName) { throw 'Unexpected active Cartograph JAR set.' }
        foreach ($path in @($backup, $new, $stage, $lock)) {
            if (Test-Path -LiteralPath $path) { throw "Unexpected existing path: $path" }
        }
        Assert-Sha256 $old $oldHash
        if (Test-Path -LiteralPath $parked) {
            Assert-Sha256 $parked $newHash
            $candidate = $parked
        } else {
            if (-not $CandidatePath) { throw 'Provide -CandidatePath for the verified V5 RC2 priority JAR.' }
            $candidate = (Resolve-Path -LiteralPath $CandidatePath).Path
        }
        Assert-Sha256 $candidate $newHash
        Add-Type -AssemblyName System.IO.Compression.FileSystem
        $zip = [System.IO.Compression.ZipFile]::OpenRead($candidate)
        try {
            if (-not ($zip.Entries | Where-Object FullName -eq 'META-INF/neoforge.mods.toml')) {
                throw 'Candidate JAR is missing NeoForge mod metadata.'
            }
        } finally { $zip.Dispose() }

        New-Item -ItemType Directory -Path $lock | Out-Null
        try {
            if ($candidate -eq $parked) {
                $source = $parked
            } else {
                [IO.File]::Copy($candidate,$stage,$false)
                $source = $stage
            }
            Assert-Sha256 $source $newHash
            Assert-GameStopped
            $active = Get-ActiveCartograph
            if ($active.Count -ne 1 -or $active[0].Name -ne $oldName) { throw 'Active JAR changed during preparation.' }
            Assert-Sha256 $old $oldHash
            [IO.File]::Move($old,$backup)
            try {
                [IO.File]::Move($source,$new)
                Assert-Sha256 $new $newHash
                Assert-Sha256 $backup $oldHash
            } catch {
                if (Test-Path -LiteralPath $new) { [IO.File]::Move($new,$source) }
                [IO.File]::Move($backup,$old)
                throw
            }
            'INSTALL_OK'
        } finally {
            Remove-Item -LiteralPath $lock -Force
        }
    }
    'Rollback' {
        Assert-GameStopped
        $active = Get-ActiveCartograph
        if ($active.Count -ne 1 -or $active[0].Name -ne $newName) { throw 'V5 RC2 priority is not the sole active Cartograph JAR.' }
        foreach ($path in @($old, $parked, $stage, $lock)) {
            if (Test-Path -LiteralPath $path) { throw "Unexpected existing path: $path" }
        }
        Assert-Sha256 $new $newHash
        Assert-Sha256 $backup $oldHash
        New-Item -ItemType Directory -Path $lock | Out-Null
        try {
            Assert-GameStopped
            $active = Get-ActiveCartograph
            if ($active.Count -ne 1 -or $active[0].Name -ne $newName) { throw 'Active JAR changed during preparation.' }
            Assert-Sha256 $new $newHash
            Assert-Sha256 $backup $oldHash
            [IO.File]::Move($new,$parked)
            try {
                [IO.File]::Move($backup,$old)
                Assert-Sha256 $old $oldHash
            } catch {
                if (Test-Path -LiteralPath $old) { [IO.File]::Move($old,$backup) }
                [IO.File]::Move($parked,$new)
                throw
            }
            'ROLLBACK_OK'
        } finally {
            Remove-Item -LiteralPath $lock -Force
        }
    }
}
