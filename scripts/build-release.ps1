[CmdletBinding(DefaultParameterSetName = 'GitHub')]
param(
    [Parameter(Mandatory)]
    [ValidatePattern('^(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)\.(0|[1-9][0-9]*)$')]
    [string]$Version,

    [Parameter(Mandatory)]
    [string]$PublicKeyPath,

    [Parameter(Mandatory, ParameterSetName = 'GitHub')]
    [ValidatePattern('^[A-Za-z0-9_.-]+/[A-Za-z0-9_.-]+$')]
    [string]$GitHubRepo,

    [Parameter(Mandatory, ParameterSetName = 'Host')]
    [uri]$FeedUrl,

    [Parameter(Mandatory, ParameterSetName = 'Host')]
    [uri]$AssetBaseUrl,

    [string]$Notes = ''
)

$ErrorActionPreference = 'Stop'
$project = Split-Path -Parent $PSScriptRoot
$publicKey = (Get-Content -LiteralPath $PublicKeyPath -Raw).Trim()
if ([string]::IsNullOrWhiteSpace($env:TAURI_SIGNING_PRIVATE_KEY)) {
    throw 'Set TAURI_SIGNING_PRIVATE_KEY to your Tauri private key path in this shell.'
}
if (!$publicKey) { throw 'The Tauri public key file is empty.' }
[void][Convert]::FromBase64String($publicKey)

if ($PSCmdlet.ParameterSetName -eq 'GitHub') {
    $FeedUrl = "https://github.com/$GitHubRepo/releases/latest/download/latest.json"
    $AssetBaseUrl = "https://github.com/$GitHubRepo/releases/download/v$Version/"
}
foreach ($address in @($FeedUrl, $AssetBaseUrl)) {
    if (!$address.IsAbsoluteUri -or $address.Scheme -ne 'https' -or !$address.Host -or $address.UserInfo -or $address.Fragment) {
        throw 'Use absolute HTTPS release URLs without credentials or fragments.'
    }
}
if ($AssetBaseUrl.Query) { throw 'The asset base URL must not include a query.' }

$tauriConfig = Get-Content -LiteralPath (Join-Path $project 'src-tauri/tauri.conf.json') -Raw | ConvertFrom-Json
$configuredUpdater = $tauriConfig.plugins.updater
if ($configuredUpdater.endpoints -contains $FeedUrl.AbsoluteUri -and $configuredUpdater.pubkey -ne $publicKey) {
    throw 'Use the signing key whose public key is already configured for this release feed.'
}

$installerName = "EclipeClient-$Version-x64-setup.exe"
$downloadUrl = $AssetBaseUrl.AbsoluteUri.TrimEnd('/') + '/' + $installerName
$releaseDirectory = Join-Path $project "src-tauri/target/signed-releases/$Version"
$configurationPath = Join-Path $releaseDirectory 'tauri.release.json'
$utf8 = [Text.UTF8Encoding]::new($false)
$configuration = @{
    version = $Version
    bundle = @{ createUpdaterArtifacts = $true }
    plugins = @{
        updater = @{
            pubkey = $publicKey
            endpoints = @($FeedUrl.AbsoluteUri)
            requireSignedVersion = $true
            windows = @{ installMode = 'passive' }
        }
    }
}

[void][IO.Directory]::CreateDirectory($releaseDirectory)
[IO.File]::WriteAllText($configurationPath, ($configuration | ConvertTo-Json -Depth 6), $utf8)
Push-Location -LiteralPath $project
try {
    & '.\game-menu\gradlew.bat' -p game-menu "-PclientVersion=$Version" build bundleLauncher
    if ($LASTEXITCODE -ne 0) { throw 'The in-game client build failed.' }

    $originalPath = $env:Path
    try {
        $cargo = Join-Path $env:USERPROFILE '.cargo/bin'
        if (Test-Path -LiteralPath $cargo -PathType Container) { $env:Path = "$cargo;$originalPath" }
        & npm.cmd run tauri build -- --config $configurationPath
        if ($LASTEXITCODE -ne 0) { throw 'The signed Windows build failed.' }
    } finally {
        $env:Path = $originalPath
    }

    $targetDirectory = if ($env:CARGO_TARGET_DIR) { $env:CARGO_TARGET_DIR } else { 'src-tauri/target' }
    $installer = Join-Path $targetDirectory "release/bundle/nsis/Eclipe Client_${Version}_x64-setup.exe"
    $signature = (Get-Content -LiteralPath "$installer.sig" -Raw).Trim()
    if (!$signature) { throw 'Tauri did not produce a signed installer.' }
    [void][Convert]::FromBase64String($signature)
    $manifest = @{
        version = $Version
        notes = $Notes
        pub_date = [DateTime]::UtcNow.ToString("yyyy-MM-dd'T'HH:mm:ss'Z'")
        platforms = @{
            'windows-x86_64' = @{ url = $downloadUrl; signature = $signature }
        }
    }
    Copy-Item -LiteralPath $installer -Destination (Join-Path $releaseDirectory $installerName) -Force
    Copy-Item -LiteralPath "$installer.sig" -Destination (Join-Path $releaseDirectory "$installerName.sig") -Force
    [IO.File]::WriteAllText((Join-Path $releaseDirectory 'latest.json'), ($manifest | ConvertTo-Json -Depth 6), $utf8)
    Write-Output "Signed release files are ready in $releaseDirectory"
} finally {
    Pop-Location
}
