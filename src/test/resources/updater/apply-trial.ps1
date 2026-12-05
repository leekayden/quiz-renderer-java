# Runs the updater's real apply script against a pretend install folder and
# a scratch part of the registry (removed again at the end).
# Usage: apply-trial.ps1 <apply script as the app writes it> <work dir>
param([string]$source, [string]$work)
$ErrorActionPreference = 'Stop'

$root = Join-Path $work 'install'
$staged = Join-Path $work 'update\staged'
$zip = Join-Path $work 'update\a.zip'
$log = Join-Path $work 'update\apply.log'
$scratch = 'SOFTWARE\QuizRendererUpdaterTrial\Uninstall'
$newVersion = '9.9.9'

# A pretend installed 0.0.1: its own package and an older leftover.
foreach ($dir in @((Join-Path $root 'app'), (Join-Path $root 'runtime'), (Join-Path $staged 'app'), (Split-Path $zip), (Split-Path $log))) {
    New-Item -ItemType Directory -Force -Path $dir | Out-Null
}
Set-Content -LiteralPath (Join-Path $root 'Quiz Renderer.exe') -Value 'old launcher'
Set-Content -LiteralPath (Join-Path $root 'runtime\old-runtime-file.dat') -Value 'old'
Set-Content -LiteralPath (Join-Path $root 'app\quiz-renderer-java-0.0.1-all.jar') -Value 'old'
Set-Content -LiteralPath (Join-Path $root 'app\quiz-renderer-java-0.0.0-all.jar') -Value 'older'
Set-Content -LiteralPath (Join-Path $root 'app\Quiz Renderer.cfg') -Value "java-options=-Djpackage.app-version=0.0.1"

# A pretend staged image: new launcher, new package, new config.
Set-Content -LiteralPath (Join-Path $staged 'Quiz Renderer.exe') -Value 'new launcher'
Set-Content -LiteralPath (Join-Path $staged 'app\quiz-renderer-java-9.9.9-all.jar') -Value 'new'
Set-Content -LiteralPath (Join-Path $staged 'app\Quiz Renderer.cfg') -Value "java-options=-Djpackage.app-version=$newVersion"
Set-Content -LiteralPath $zip -Value 'zip'

# The script hard-codes things this trial must not do: touch the real apps
# list, launch the app, ask for admin rights, wait for the app to exit, and
# write its log where the real app keeps it.
$script = [System.IO.File]::ReadAllText($source)
$swaps = @(
    @("'SOFTWARE\Microsoft\Windows\CurrentVersion\Uninstall'", "'$scratch'"),
    @('Start-Process -FilePath $exe -WorkingDirectory $root', "Write-Log 'launch skipped by trial'"),
    @('Start-Process -FilePath ''powershell.exe'' -Verb RunAs -ArgumentList $arguments', 'throw ''trial: the write test failed'''),
    @('Start-Sleep -Seconds 3', 'Start-Sleep -Milliseconds 100'),
    @('app-version=([0-9]+\.[0-9]+\.[0-9]+)', 'app-version=([0-9]+\.[0-9]+\.[0-9]+)'),
    @("TrimEnd('\')", "TrimEnd('\')")
)
foreach ($pair in $swaps) {
    if (-not $script.Contains($pair[0])) { throw ("script no longer contains: " + $pair[0]) }
    $script = $script.Replace($pair[0], $pair[1])
}
# The log line: replace the one line that sets $log.
$logLine = '$log = '
$lines = $script -split "`r?`n"
$hit = @($lines | Where-Object { $_.StartsWith($logLine) })
if ($hit.Count -ne 1) { throw ("expected exactly one log line, found " + $hit.Count) }
$script = $script.Replace($hit[0], ($logLine + "'" + $log + "'"))
$toRun = Join-Path $work 'apply-under-trial.ps1'
[System.IO.File]::WriteAllText($toRun, $script, (New-Object System.Text.UTF8Encoding($false)))

$base = [Microsoft.Win32.RegistryKey]::OpenBaseKey([Microsoft.Win32.RegistryHive]::CurrentUser, [Microsoft.Win32.RegistryView]::Registry64)
$parent = $base.CreateSubKey($scratch, $true)
try {
    # The real entry, one with a blank location, and two decoys.
    $entries = @{
        'right' = @{ Name = 'Quiz Renderer'; Location = ($root + '\') }
        'blank-location' = @{ Name = 'Quiz Renderer'; Location = '' }
        'decoy-other-folder' = @{ Name = 'Quiz Renderer'; Location = 'C:\somewhere else\' }
        'decoy-other-name' = @{ Name = 'Some Other App'; Location = ($root + '\') }
    }
    $guids = @{}
    $index = 0
    foreach ($label in $entries.Keys) {
        $index++
        $guid = '{22222222-0000-0000-0000-' + $index.ToString('D12') + '}'
        $guids[$label] = $guid
        $key = $parent.CreateSubKey($guid)
        $key.SetValue('DisplayName', $entries[$label].Name)
        $key.SetValue('InstallLocation', $entries[$label].Location)
        $key.SetValue('DisplayVersion', '0.0.1')
        $key.SetValue('EstimatedSize', 1, 'DWord')
    }

    & powershell.exe -NoProfile -ExecutionPolicy Bypass -File $toRun | Out-Null
    "script-exit-code: $LASTEXITCODE"

    foreach ($label in @('right', 'blank-location', 'decoy-other-folder', 'decoy-other-name')) {
        $key = $parent.OpenSubKey($guids[$label])
        $size = $key.GetValue('EstimatedSize')
        "entry {0}: DisplayVersion={1} EstimatedSize={2}" -f $label, $key.GetValue('DisplayVersion'), $size
    }
} finally {
    $base.DeleteSubKeyTree($scratch, $false)
    $base.DeleteSubKey('SOFTWARE\QuizRendererUpdaterTrial', $false)
    "scratch-key-removed: $(-not (Test-Path -LiteralPath 'Registry::HKEY_CURRENT_USER\SOFTWARE\QuizRendererUpdaterTrial'))"
}

"launcher-replaced: $((Get-Content -LiteralPath (Join-Path $root 'Quiz Renderer.exe')) -eq 'new launcher')"
"config-replaced: $((Select-String -LiteralPath (Join-Path $root 'app\Quiz Renderer.cfg') -Pattern 'app-version=9.9.9' -Quiet))"
"packages-left: " + ((Get-ChildItem -LiteralPath (Join-Path $root 'app') -Filter '*-all.jar' | ForEach-Object { $_.Name }) -join ', ')
"untouched-file-kept: $(Test-Path -LiteralPath (Join-Path $root 'runtime\old-runtime-file.dat'))"
"staged-removed: $(-not (Test-Path -LiteralPath $staged))"
"zip-removed: $(-not (Test-Path -LiteralPath $zip))"
"--- log"
Get-Content -LiteralPath $log
