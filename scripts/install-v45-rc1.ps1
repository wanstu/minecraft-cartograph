[CmdletBinding()]
param(
    [ValidateSet('Plan','Verify','Install','Rollback')]
    [string]$Action = 'Plan',
    [string]$ModsPath = 'D:\games\hmcl\.minecraft\versions\GeoWorld-Civilization-1.21.1\mods',
    [string]$CandidatePath,
    [switch]$GameStopped
)

$ErrorActionPreference = 'Stop'
$oldName = 'Cartograph-V4-Dev-0.4.0-dev-v43-cn-rc1.jar'
$newName = 'Cartograph-V4-Dev-0.4.0-v45-rc1-gradle.jar'
$oldHash = '6D058D725DEB8A0124D69033E805AC1BEF863B2163178F2CA510AD9652170A62'
$newHash = '34D5E6994E46CDDB51E3EBBBBEAE3915FA998EB79093568C3D4AA9E861C597C8'

function Get-Sha256([string]$Path) {
    (Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash
}
function Assert-Sha256([string]$Path, [string]$Expected) {
    if (-not (Test-Path -LiteralPath $Path -PathType Leaf)) { throw "Missing file: $Path" }
    if ((Get-Sha256 $Path) -ne $Expected) { throw "SHA-256 mismatch: $Path" }
}
function Assert-GameStopped {
    $games = @(Get-CimInstance Win32_Process -Filter "Name='java.exe' OR Name='javaw.exe'" |
        Where-Object { $_.CommandLine -match 'minecraft\.client\.main|BootstrapLauncher|GeoWorld-Civilization|net\.minecraft\.server\.Main|cpw\.mods\.modlauncher\.Launcher' })
    if ($games.Count -gt 0) { throw 'Minecraft/NeoForge process detected; close the game before changing mods.' }
    if (-not $GameStopped) { throw 'Pass -GameStopped only after confirming Minecraft is closed.' }
}
function Get-ActiveCartograph {
    @(Get-ChildItem -LiteralPath $ModsPath -File | Where-Object {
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
$lock = Join-Path $mods '.cartograph-v45-install.lock'

switch ($Action) {
    'Plan' {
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
            "PLAN_OK: $oldName -> $backup; activate $newName. Saves are not accessed."
        } else {
            throw 'Unexpected active Cartograph JAR set; refusing to proceed.'
        }
    }
    'Verify' {
        $active = Get-ActiveCartograph
        if ($active.Count -ne 1 -or $active[0].Name -ne $newName) { throw 'V4.5 is not the sole active Cartograph JAR.' }
        Assert-Sha256 $new $newHash
        Assert-Sha256 $backup $oldHash
        'VERIFY_OK: V4.5 active; V4.3 backup intact.'
    }
    'Install' {
        Assert-GameStopped
        $active = Get-ActiveCartograph
        if ($active.Count -ne 1 -or $active[0].Name -ne $oldName) { throw 'Unexpected active Cartograph JAR set.' }
        foreach ($path in @($backup, $new, $parked, $stage, $lock)) {
            if (Test-Path -LiteralPath $path) { throw "Unexpected existing path: $path" }
        }
        Assert-Sha256 $old $oldHash
        if (-not $CandidatePath) { throw 'Provide -CandidatePath for the verified V4.5 JAR.' }
        $candidate = (Resolve-Path -LiteralPath $CandidatePath).Path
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
            Copy-Item -LiteralPath $candidate -Destination $stage
            Assert-Sha256 $stage $newHash
            Assert-GameStopped
            Move-Item -LiteralPath $old -Destination $backup
            try {
                Move-Item -LiteralPath $stage -Destination $new
                Assert-Sha256 $new $newHash
                Assert-Sha256 $backup $oldHash
            } catch {
                if (Test-Path -LiteralPath $new) { Move-Item -LiteralPath $new -Destination $stage }
                Move-Item -LiteralPath $backup -Destination $old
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
        if ($active.Count -ne 1 -or $active[0].Name -ne $newName) { throw 'V4.5 is not the sole active Cartograph JAR.' }
        foreach ($path in @($old, $parked, $stage, $lock)) {
            if (Test-Path -LiteralPath $path) { throw "Unexpected existing path: $path" }
        }
        Assert-Sha256 $new $newHash
        Assert-Sha256 $backup $oldHash
        New-Item -ItemType Directory -Path $lock | Out-Null
        try {
            Move-Item -LiteralPath $new -Destination $parked
            try {
                Move-Item -LiteralPath $backup -Destination $old
                Assert-Sha256 $old $oldHash
            } catch {
                Move-Item -LiteralPath $parked -Destination $new
                throw
            }
            'ROLLBACK_OK'
        } finally {
            Remove-Item -LiteralPath $lock -Force
        }
    }
}
