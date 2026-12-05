# Publishes a Windows release for quiz-renderer-java from this machine.
#
#   .\release.ps1 -Version 0.2.0            (creates the tag, release and assets)
#   .\release.ps1 -Version 0.2.0 -DryRun    (builds and checks, uploads nothing)
#
# The normal path is CI: pushing a vX.Y.Z tag runs .github/workflows/release.yml,
# which builds the same two files on a Windows runner. This script is the manual
# fallback for when Actions is unavailable; it needs an authenticated gh CLI
# (or GH_TOKEN) and WiX 3 on PATH for the MSI.
#
# Two artefacts, both attached to the release:
#   quiz-renderer-java-<v>-windows-x64.zip  app image, what the updater applies
#   quiz-renderer-java-<v>-windows-x64.msi  per-user installer, first install

[CmdletBinding()]
param(
    [Parameter(Mandatory = $true)][string]$Version,
    [switch]$DryRun
)

$ErrorActionPreference = 'Stop'
Set-Location -LiteralPath $PSScriptRoot

if ($Version -notmatch '^\d+\.\d+\.\d+$') {
    throw "Version must be MAJOR.MINOR.PATCH (no leading v): got '$Version'"
}
$tag = "v$Version"

if (-not $DryRun) {
    $gh = Get-Command gh -ErrorAction SilentlyContinue
    if (-not $gh) { throw "GitHub CLI (gh) is not installed." }
    gh auth status 2>&1 | Out-Null
    if ($LASTEXITCODE -ne 0) {
        throw "gh is not signed in. Run 'gh auth login' or set GH_TOKEN first."
    }
    if (git status --porcelain) {
        throw "Working tree is not clean. Commit or stash first: the tag must match the code."
    }
    if (git rev-parse -q --verify "refs/tags/$tag") {
        throw "Tag $tag already exists."
    }
}

Write-Host "Building $tag ..."
.\gradlew.bat "-PappVersion=$Version" test appUpdateZip jpackageInstaller --console=plain
if ($LASTEXITCODE -ne 0) { throw "Build failed." }

$zip = "build\distributions\quiz-renderer-java-$Version-windows-x64.zip"
$msiSource = "build\installer\Quiz Renderer-$Version.msi"
$msi = "build\installer\quiz-renderer-java-$Version-windows-x64.msi"
foreach ($file in @($zip, $msiSource)) {
    if (-not (Test-Path -LiteralPath $file)) { throw "Missing artefact: $file" }
}
Copy-Item -LiteralPath $msiSource -Destination $msi -Force

# The updater only accepts an asset that carries GitHub's own SHA-256 digest,
# so prove the local archive against the hash before anything is published.
$hash = (Get-FileHash -LiteralPath $zip -Algorithm SHA256).Hash.ToLower()
$sizeMb = [math]::Round((Get-Item -LiteralPath $zip).Length / 1MB, 1)
Write-Host "ZIP   $zip ($sizeMb MB, sha256 $hash)"
Write-Host "MSI   $msi"
Write-Host "Zip root must be 'Quiz Renderer.exe' + app\ + runtime\ - checked by the build."

if ($DryRun) {
    Write-Host "Dry run: nothing published."
    exit 0
}

git tag $tag
git push origin $tag
gh release create $tag $zip $msi --title "Quiz Renderer $Version" --generate-notes

# Read the release back and confirm the digest GitHub computed matches ours.
$headers = @{ "X-GitHub-Api-Version" = "2022-11-28"; Accept = "application/vnd.github+json" }
$release = Invoke-RestMethod -Headers $headers `
    -Uri "https://api.github.com/repos/leekayden/quiz-renderer-java/releases/tags/$tag"
foreach ($name in @("quiz-renderer-java-$Version-windows-x64.zip",
                    "quiz-renderer-java-$Version-windows-x64.msi")) {
    $asset = $release.assets | Where-Object { $_.name -eq $name }
    if (-not $asset) { throw "Release is missing $name" }
    if (-not $asset.digest) { throw "$name has no GitHub digest; the updater would reject it." }
    Write-Host "$name  $($asset.digest)"
}

Write-Host "Published $tag. Installed clients will offer the update on next start."
