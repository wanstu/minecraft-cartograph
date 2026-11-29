param(
    [Parameter(Mandatory=$true)][string]$Log,
    [ValidateRange(1,10000)][int]$MinWindows=3,
    [switch]$RequireArchive
)
$ErrorActionPreference='Stop'
$names=@('samples','tickMean','tickP95','tickP99','tickMax','captureMean','captureP95','captureP99','captureMax','over50ms','peakQueue','highPressureTicks')
$windows=[Collections.Generic.List[object]]::new()
$archive=@{}
$issues=[Collections.Generic.List[string]]::new()
$ready=$false
$stopped=$false
foreach($line in [IO.File]::ReadLines((Resolve-Path -LiteralPath $Log).Path)){
    if($line -match 'Done \(.+\)! For help'){$ready=$true}
    if($line -match 'Stopping server'){$stopped=$true}
    if($line -match 'V4 geographic IO failed|V4 geographic IO shutdown failed|V4 shutdown dirty handoff failed|V4 IO drain timed out|V4 pending shutdown handoff'){$issues.Add($line)}
    if($line -match 'V4 runtime timing \(ns\): Stats\[(.*)\]'){
        $values=@{}
        foreach($part in $Matches[1].Split(',')){
            if($part.Trim() -notmatch '^([A-Za-z0-9]+)=(\d+)$'){throw "Malformed timing field: $part"}
            $key=$Matches[1];$value=[long]$Matches[2]
            if($values.ContainsKey($key)){throw "Duplicate timing field: $key"}
            $values[$key]=$value
        }
        if($values.Count -ne $names.Count -or @($names | Where-Object {-not $values.ContainsKey($_)}).Count){throw 'Incomplete timing window'}
        if($values.samples -ne 200 -or $values.over50ms -gt 200 -or $values.highPressureTicks -gt 200 -or
           $values.tickP95 -gt $values.tickP99 -or $values.tickP99 -gt $values.tickMax -or $values.tickMean -gt $values.tickMax -or
           $values.captureP95 -gt $values.captureP99 -or $values.captureP99 -gt $values.captureMax -or $values.captureMean -gt $values.captureMax -or
           $values.captureMean -gt $values.tickMean -or $values.captureMax -gt $values.tickMax -or
           $values.captureP95 -gt $values.tickP95 -or $values.captureP99 -gt $values.tickP99){throw 'Invalid timing window'}
        $windows.Add([pscustomobject]$values)
    }
    if($line -match 'V4 archive (\S+): ArchiveProgress\[(.*)\]'){
        $dimension=$Matches[1];$body=$Matches[2]
        if($body -notmatch '(?:^|, )committed=(\d+)'){throw 'Missing archive committed count'}
        $committed=[long]$Matches[1]
        if($body -notmatch '(?:^|, )sourceErrors=(\d+)'){throw 'Missing archive error count'}
        $errors=[long]$Matches[1]
        if($archive.ContainsKey($dimension) -and $committed -lt $archive[$dimension].committed){$issues.Add("Archive counter reset in $dimension")}
        if($errors -gt 0){$issues.Add("Archive source errors in $dimension : $errors")}
        $archive[$dimension]=[pscustomobject]@{committed=$committed;sourceErrors=$errors}
    }
}
function MaxField($field){if($windows.Count){($windows|Measure-Object -Property $field -Maximum).Maximum}else{$null}}
function MeanMs($field){if($windows.Count){[math]::Round(($windows|Measure-Object -Property $field -Average).Average/1e6,4)}else{$null}}
function MaxMs($field){if($windows.Count){[math]::Round((MaxField $field)/1e6,4)}else{$null}}
$archiveTotal=0
foreach($entry in $archive.Values){$archiveTotal+=$entry.committed}
$complete=$ready -and $stopped -and $windows.Count -ge $MinWindows -and $issues.Count -eq 0 -and (-not $RequireArchive -or $archiveTotal -gt 0)
[pscustomobject]@{
    complete=$complete;ready=$ready;stopObserved=$stopped;windows=$windows.Count;observedTicks=$windows.Count*200
    tickMeanMs=(MeanMs 'tickMean');worstWindowTickP95Ms=(MaxMs 'tickP95');worstWindowTickP99Ms=(MaxMs 'tickP99');tickMaxMs=(MaxMs 'tickMax')
    captureMeanMs=(MeanMs 'captureMean');worstWindowCaptureP95Ms=(MaxMs 'captureP95');worstWindowCaptureP99Ms=(MaxMs 'captureP99');captureMaxMs=(MaxMs 'captureMax')
    ticksOver50ms=($windows|Measure-Object -Property over50ms -Sum).Sum
    peakQueue=(MaxField 'peakQueue');highPressureTicks=($windows|Measure-Object -Property highPressureTicks -Sum).Sum
    archiveCommittedLastObserved=$archiveTotal;archiveByDimension=$archive;issues=@($issues)
}|ConvertTo-Json -Depth 5
if(-not $complete){exit 2}
