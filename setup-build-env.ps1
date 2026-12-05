<#
.SYNOPSIS
    Sets up everything needed to build OpenPnP from source on Windows.

.DESCRIPTION
    Checks for and, where missing, installs:
      - Git            (winget: Git.Git)
      - JDK 11 or newer (winget: EclipseAdoptium.Temurin.17.JDK), and sets JAVA_HOME
      - Apache Maven   (latest 3.9.x from Maven Central, SHA-512 verified, installed
                        per user under %LOCALAPPDATA%\Programs\Maven, added to the user PATH)

    Tools that are already present in a suitable version are left alone.
    Everything else (libraries, Maven plugins, OpenCV) is downloaded by Maven on the first build.

    Optionally builds OpenPnP right away (-Build).

.PARAMETER Build
    After setup, run "mvn -B package" in the repository folder (runs the tests, then builds target\openpnp-gui-*.jar).

.PARAMETER SkipTests
    With -Build: skip the tests.

.PARAMETER RepoPath
    The OpenPnP repository folder. Defaults to the folder this script is in.

.EXAMPLE
    powershell -ExecutionPolicy Bypass -File .\setup-build-env.ps1 -Build
#>
[CmdletBinding()]
param(
    [switch]$Build,
    [switch]$SkipTests,
    [string]$RepoPath = $PSScriptRoot
)

$ErrorActionPreference = 'Stop'
$ProgressPreference = 'SilentlyContinue'  # makes Invoke-WebRequest much faster in Windows PowerShell 5.1
[Net.ServicePointManager]::SecurityProtocol = [Net.ServicePointManager]::SecurityProtocol -bor [Net.SecurityProtocolType]::Tls12

$MinJavaMajor = 11
$JdkWingetId = 'EclipseAdoptium.Temurin.17.JDK'
$GitWingetId = 'Git.Git'
$MavenRepo = 'https://repo.maven.apache.org/maven2/org/apache/maven/apache-maven'
$MavenInstallRoot = Join-Path $env:LOCALAPPDATA 'Programs\Maven'

function Write-Step([string]$Text) { Write-Host "==> $Text" -ForegroundColor Cyan }
function Write-Ok([string]$Text) { Write-Host "    $Text" -ForegroundColor Green }

function Update-SessionPath {
    # Pick up PATH changes made by installers without opening a new console.
    $machine = [Environment]::GetEnvironmentVariable('Path', 'Machine')
    $user = [Environment]::GetEnvironmentVariable('Path', 'User')
    $env:Path = (@($machine, $user) | Where-Object { $_ }) -join ';'
    foreach ($name in 'JAVA_HOME', 'MAVEN_HOME') {
        $value = [Environment]::GetEnvironmentVariable($name, 'User')
        if (-not $value) { $value = [Environment]::GetEnvironmentVariable($name, 'Machine') }
        if ($value) { Set-Item -Path "Env:$name" -Value $value }
    }
}

function Add-ToUserPath([string]$Dir) {
    $user = [Environment]::GetEnvironmentVariable('Path', 'User')
    $parts = @()
    if ($user) { $parts = $user -split ';' | Where-Object { $_ } }
    # Drop older Maven installs made by this script, then prepend the new one.
    $parts = $parts | Where-Object { $_ -ne $Dir -and $_ -notlike "$MavenInstallRoot\*" }
    [Environment]::SetEnvironmentVariable('Path', (@($Dir) + $parts) -join ';', 'User')
}

function Assert-Winget {
    if (-not (Get-Command winget -ErrorAction SilentlyContinue)) {
        throw 'winget was not found. Install "App Installer" from the Microsoft Store, then run this script again.'
    }
}

function Install-WithWinget([string]$Id) {
    Assert-Winget
    winget install --id $Id --exact --silent --accept-package-agreements --accept-source-agreements
    if ($LASTEXITCODE -ne 0) { throw "winget install $Id failed (exit code $LASTEXITCODE)." }
    Update-SessionPath
}

# Returns the major version of a java.exe, or 0 if it can't be run.
function Get-JavaMajor([string]$JavaExe) {
    if (-not $JavaExe -or -not (Test-Path $JavaExe)) { return 0 }
    # java -version writes to stderr; in Windows PowerShell 5.1 that must not be treated as an error.
    $ErrorActionPreference = 'Continue'
    $out = (& $JavaExe -version 2>&1 | Out-String)
    if ($out -match 'version "(\d+)(\.(\d+))?') {
        $major = [int]$Matches[1]
        if ($major -eq 1 -and $Matches[3]) { $major = [int]$Matches[3] }  # "1.8.0_x" -> 8
        return $major
    }
    return 0
}

function Find-Jdk {
    # Prefer JAVA_HOME, then the java on PATH. Only accept a JDK (javac present), not a bare JRE.
    $candidates = @()
    if ($env:JAVA_HOME) { $candidates += $env:JAVA_HOME }
    $javaCmd = Get-Command java -ErrorAction SilentlyContinue
    if ($javaCmd) { $candidates += (Split-Path (Split-Path $javaCmd.Source -Parent) -Parent) }
    $candidates += Get-ChildItem 'C:\Program Files\Eclipse Adoptium' -Directory -Filter 'jdk-*' -ErrorAction SilentlyContinue |
        Sort-Object Name -Descending | ForEach-Object FullName
    foreach ($jdkHome in $candidates) {
        if (-not $jdkHome) { continue }
        $java = Join-Path $jdkHome 'bin\java.exe'
        $javac = Join-Path $jdkHome 'bin\javac.exe'
        if ((Test-Path $javac) -and (Get-JavaMajor $java) -ge $MinJavaMajor) { return $jdkHome }
    }
    return $null
}

function Get-MavenVersion {
    $mvn = Get-Command mvn -ErrorAction SilentlyContinue
    if (-not $mvn) { return $null }
    $ErrorActionPreference = 'Continue'
    $out = (& $mvn.Source -v 2>&1 | Out-String)
    if ($out -match 'Apache Maven (\d+\.\d+\.\d+)') { return [version]$Matches[1] }
    return $null
}

# --- Git ---------------------------------------------------------------------------------------
Write-Step 'Git'
if (Get-Command git -ErrorAction SilentlyContinue) {
    Write-Ok ((git --version) -join ' ')
}
else {
    Install-WithWinget $GitWingetId
    Write-Ok ((git --version) -join ' ')
}

# --- JDK ---------------------------------------------------------------------------------------
Write-Step "JDK $MinJavaMajor or newer"
$jdk = Find-Jdk
if (-not $jdk) {
    Write-Host "    No suitable JDK found, installing $JdkWingetId (may ask for admin rights) ..."
    Install-WithWinget $JdkWingetId
    $jdk = Find-Jdk
    if (-not $jdk) { throw 'The JDK was installed but could not be found. Open a new console and run the script again.' }
}
if ($env:JAVA_HOME -ne $jdk) {
    [Environment]::SetEnvironmentVariable('JAVA_HOME', $jdk, 'User')
    $env:JAVA_HOME = $jdk
    Write-Ok "JAVA_HOME set to $jdk"
}
# Make sure this JDK comes first in the current session.
$env:Path = "$jdk\bin;$env:Path"
Write-Ok "Java $(Get-JavaMajor (Join-Path $jdk 'bin\java.exe')) at $jdk"

# --- Maven -------------------------------------------------------------------------------------
Write-Step 'Apache Maven'
$mvnVersion = Get-MavenVersion
if ($mvnVersion -and $mvnVersion -ge [version]'3.6.3') {
    Write-Ok "Maven $mvnVersion is already installed"
}
else {
    # Latest stable 3.9.x. "release" in the metadata may be a 4.0 release candidate, so filter.
    [xml]$meta = (Invoke-WebRequest -UseBasicParsing "$MavenRepo/maven-metadata.xml").Content
    $version = $meta.metadata.versioning.versions.version |
        Where-Object { $_ -match '^3\.9\.\d+$' } |
        Sort-Object { [version]$_ } | Select-Object -Last 1
    if (-not $version) { throw 'Could not determine the latest Maven 3.9.x version.' }

    $zipName = "apache-maven-$version-bin.zip"
    $zipUrl = "$MavenRepo/$version/$zipName"
    $zipPath = Join-Path $env:TEMP $zipName
    Write-Host "    Downloading Maven $version ..."
    Invoke-WebRequest -UseBasicParsing $zipUrl -OutFile $zipPath

    $expected = ((Invoke-WebRequest -UseBasicParsing "$zipUrl.sha512").Content -split '\s+')[0].Trim().ToLower()
    $actual = (Get-FileHash $zipPath -Algorithm SHA512).Hash.ToLower()
    if ($expected -ne $actual) {
        Remove-Item $zipPath -Force
        throw "SHA-512 mismatch for $zipName. Download aborted."
    }
    Write-Ok 'SHA-512 verified'

    New-Item -ItemType Directory -Force -Path $MavenInstallRoot | Out-Null
    $mavenHome = Join-Path $MavenInstallRoot "apache-maven-$version"
    if (Test-Path $mavenHome) { Remove-Item $mavenHome -Recurse -Force }
    Expand-Archive -Path $zipPath -DestinationPath $MavenInstallRoot -Force
    Remove-Item $zipPath -Force

    [Environment]::SetEnvironmentVariable('MAVEN_HOME', $mavenHome, 'User')
    $env:MAVEN_HOME = $mavenHome
    Add-ToUserPath "$mavenHome\bin"
    $env:Path = "$mavenHome\bin;$env:Path"
    Write-Ok "Maven $version installed to $mavenHome"
}

Write-Step 'Summary'
$ErrorActionPreference = 'Continue'
& mvn -v 2>&1 | ForEach-Object { Write-Host "    $_" }
$ErrorActionPreference = 'Stop'
Write-Host ''
Write-Host 'New consoles pick up JAVA_HOME, MAVEN_HOME and PATH automatically.' -ForegroundColor Yellow

# --- Optional build ----------------------------------------------------------------------------
if ($Build) {
    if (-not (Test-Path (Join-Path $RepoPath 'pom.xml'))) { throw "No pom.xml in $RepoPath. Pass -RepoPath <OpenPnP folder>." }
    Write-Step "Building OpenPnP in $RepoPath"
    Push-Location $RepoPath
    try {
        $mvnArgs = @('-B', 'package')
        if ($SkipTests) { $mvnArgs += '-DskipTests' }
        & mvn @mvnArgs
        if ($LASTEXITCODE -ne 0) { throw "Maven build failed (exit code $LASTEXITCODE)." }
    }
    finally {
        Pop-Location
    }
    Write-Ok 'Build OK. Start OpenPnP with: .\openpnp.bat'
}
