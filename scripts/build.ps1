param(
    [switch]$SkipTests,
    [switch]$SkipJars
)

# MyQQ offline-friendly build script. Works with JDK 8 and newer JDKs.
# No Maven/Gradle/Internet is required because dist\lib already contains the jars.

$ErrorActionPreference = "Stop"
$projectRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
. (Join-Path $PSScriptRoot "jdk-common.ps1")
$buildDir = Join-Path $projectRoot "build"
$distDir = Join-Path $projectRoot "dist"
$libDir = Join-Path $distDir "lib"
$commonSrc = Join-Path $projectRoot "common\src"
$p2pSrc = Join-Path $projectRoot "p2p\src"
$csSrc = Join-Path $projectRoot "cs\src"
$testsSrc = Join-Path $projectRoot "tests\src"
$sqlDir = Join-Path $projectRoot "sql"

function Invoke-Native {
    param(
        [Parameter(Mandatory = $true)][string]$Executable,
        [Parameter(Mandatory = $true)][string[]]$Arguments
    )
    $oldErrorAction = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        & $Executable @Arguments
        $exitCode = $LASTEXITCODE
    } finally {
        $ErrorActionPreference = $oldErrorAction
    }
    if ($exitCode -ne 0) {
        throw "Command failed with exit code $exitCode : $Executable $($Arguments -join ' ')"
    }
}

function Get-SourceFiles {
    param([string[]]$Roots)
    $files = @()
    foreach ($root in $Roots) {
        if (-not (Test-Path -LiteralPath $root)) {
            throw "Source directory not found: $root"
        }
        $files += (Get-ChildItem -LiteralPath $root -Recurse -Filter "*.java" | Sort-Object FullName | ForEach-Object { $_.FullName })
    }
    return $files
}

function Ensure-Dependency {
    param([string]$FileName, [string]$Url, [string]$ExpectedSha256)
    if (-not (Test-Path -LiteralPath $libDir)) {
        New-Item -ItemType Directory -Force -Path $libDir | Out-Null
    }
    $target = Join-Path $libDir $FileName
    if (Test-Path -LiteralPath $target) {
        $actual = (Get-FileHash -Algorithm SHA256 -LiteralPath $target).Hash.ToLowerInvariant()
        if ($actual -ne $ExpectedSha256.ToLowerInvariant()) {
            throw "SHA-256 mismatch for existing $target. Refusing to build with an unexpected jar."
        }
        return
    }
    Write-Host "Downloading $FileName ..."
    $oldProgress = $ProgressPreference
    $ProgressPreference = "SilentlyContinue"
    try {
        Invoke-WebRequest -Uri $Url -OutFile $target -UseBasicParsing
    } finally {
        $ProgressPreference = $oldProgress
    }
    $actual = (Get-FileHash -Algorithm SHA256 -LiteralPath $target).Hash.ToLowerInvariant()
    if ($actual -ne $ExpectedSha256.ToLowerInvariant()) {
        Remove-Item -LiteralPath $target -Force
        throw "Downloaded $FileName failed SHA-256 verification."
    }
}

function Write-Manifest {
    param([string]$Path, [string]$Content)
    [IO.File]::WriteAllText($Path, $Content, (New-Object Text.UTF8Encoding($false)))
}

Write-Host "MyQQ build - project: $projectRoot"

# --- JDK discovery (JAVA_HOME, then java.home reported by the java on PATH) ---
$jdkBin = Get-MyQQJdkBin
if (-not $jdkBin) {
    throw "javac not found. Install JDK 8/11/17/21 and set JAVA_HOME or PATH. A JRE alone cannot compile."
}
$javac = Join-Path $jdkBin "javac.exe"
$java = Join-Path $jdkBin "java.exe"
$jar = Join-Path $jdkBin "jar.exe"

$oldEap = $ErrorActionPreference
$ErrorActionPreference = "Continue"
$versionOutput = (& $javac -version 2>&1 | Out-String)
$ErrorActionPreference = $oldEap
if ($LASTEXITCODE -ne 0) { throw "Unable to run javac -version: $versionOutput" }
if ($versionOutput -match "javac\s+1\.8") {
    $javacFlags = @("-encoding", "UTF-8", "-source", "8", "-target", "8", "-Xlint:all,-options")
    Write-Host "Compiler: $versionOutput (JDK 8 mode)"
} else {
    $javacFlags = @("--release", "8", "-encoding", "UTF-8", "-Xlint:all,-options")
    Write-Host "Compiler: $versionOutput (targeting Java 8 API and bytecode)"
}

Ensure-Dependency -FileName "sqlite-jdbc-3.36.0.3.jar" `
    -Url "https://repo1.maven.org/maven2/org/xerial/sqlite-jdbc/3.36.0.3/sqlite-jdbc-3.36.0.3.jar" `
    -ExpectedSha256 "af3a3376391e186a0fed63ecd414b72a882bf452667b490a0be3abf85b637d3f"
Ensure-Dependency -FileName "flatlaf-3.4.1.jar" `
    -Url "https://repo1.maven.org/maven2/com/formdev/flatlaf/3.4.1/flatlaf-3.4.1.jar" `
    -ExpectedSha256 "8b4bbd34727f80e74555b2be3d8dcb994434654986c64f4298162247a9d35ffc"
$flatlafJar = Join-Path $libDir "flatlaf-3.4.1.jar"
$sqliteJar = Join-Path $libDir "sqlite-jdbc-3.36.0.3.jar"

if (-not (Test-Path -LiteralPath $buildDir)) {
    New-Item -ItemType Directory -Force -Path $buildDir | Out-Null
}
$p2pClasses = Join-Path $buildDir "p2p-classes"
$serverClasses = Join-Path $buildDir "server-classes"
$clientClasses = Join-Path $buildDir "client-classes"
$testClasses = Join-Path $buildDir "test-classes"
foreach ($dir in @($p2pClasses, $serverClasses, $clientClasses, $testClasses)) {
    if (Test-Path -LiteralPath $dir) {
        Remove-Item -LiteralPath $dir -Recurse -Force
    }
    New-Item -ItemType Directory -Force -Path $dir | Out-Null
}

# --- compile the two independent products ---
$commonFiles = @(Get-SourceFiles @($commonSrc))
$p2pFiles = @($commonFiles + @(Get-SourceFiles @($p2pSrc)))
Write-Host "Compiling P2P sources ..."
Invoke-Native -Executable $javac -Arguments ($javacFlags + @("-cp", $flatlafJar, "-d", $p2pClasses) + $p2pFiles)

$sharedFiles = @(Get-SourceFiles @($commonSrc, (Join-Path $csSrc "myqq\cs\shared")))
$serverFiles = @($sharedFiles + @(Get-SourceFiles @((Join-Path $csSrc "myqq\cs\server"))))
Write-Host "Compiling C/S server sources ..."
Invoke-Native -Executable $javac -Arguments ($javacFlags + @("-cp", ($flatlafJar + [IO.Path]::PathSeparator + $sqliteJar), "-d", $serverClasses) + $serverFiles)
$serverSqlDir = Join-Path $serverClasses "sql"
New-Item -ItemType Directory -Force -Path $serverSqlDir | Out-Null
Copy-Item -LiteralPath (Join-Path $sqlDir "sqlite-schema.sql") -Destination (Join-Path $serverSqlDir "sqlite-schema.sql") -Force

$clientFiles = @($sharedFiles + @(Get-SourceFiles @((Join-Path $csSrc "myqq\cs\client"))))
Write-Host "Compiling C/S client sources ..."
Invoke-Native -Executable $javac -Arguments ($javacFlags + @("-cp", ($flatlafJar + [IO.Path]::PathSeparator + $sqliteJar), "-d", $clientClasses) + $clientFiles)

# --- tests (real HTTP-free sockets + SQLite) ---
$testFiles = @(Get-SourceFiles @($testsSrc))
$testCompileCp = @($p2pClasses, $serverClasses, $clientClasses, $flatlafJar, $sqliteJar) -join [IO.Path]::PathSeparator
Write-Host "Compiling tests ..."
Invoke-Native -Executable $javac -Arguments ($javacFlags + @("-cp", $testCompileCp, "-d", $testClasses) + $testFiles)

if (-not $SkipTests) {
    Write-Host ""
    Write-Host "Running MyQQTestSuite (no Swing windows, temporary SQLite database) ..."
    $testRunCp = @($testClasses, $p2pClasses, $serverClasses, $clientClasses, $flatlafJar, $sqliteJar) -join [IO.Path]::PathSeparator
    Invoke-Native -Executable $java -Arguments @("-Djava.awt.headless=true", "-Dfile.encoding=UTF-8", "-cp", $testRunCp, "myqq.tests.MyQQTestSuite")
    Write-Host ""
}

if ($SkipJars) {
    Write-Host "Build complete (class directories only; tests skipped=$SkipTests)."
    exit 0
}

# --- jar manifests and jars (dependencies stay in dist\lib, so licenses stay intact) ---
$p2pManifest = Join-Path $buildDir "p2p-manifest.mf"
$serverManifest = Join-Path $buildDir "server-manifest.mf"
$clientManifest = Join-Path $buildDir "client-manifest.mf"
Write-Manifest -Path $p2pManifest -Content "Manifest-Version: 1.0`nMain-Class: myqq.p2p.P2PApplication`nClass-Path: lib/flatlaf-3.4.1.jar`n`n"
Write-Manifest -Path $clientManifest -Content "Manifest-Version: 1.0`nMain-Class: myqq.cs.client.ClientMain`nClass-Path: lib/flatlaf-3.4.1.jar`n`n"
Write-Manifest -Path $serverManifest -Content "Manifest-Version: 1.0`nMain-Class: myqq.cs.server.ServerMain`nClass-Path: lib/flatlaf-3.4.1.jar lib/sqlite-jdbc-3.36.0.3.jar`n`n"

Write-Host "Packaging runnable jars ..."
Invoke-Native -Executable $jar -Arguments @("cfm", (Join-Path $distDir "myqq-p2p.jar"), $p2pManifest, "-C", $p2pClasses, ".")
Invoke-Native -Executable $jar -Arguments @("cfm", (Join-Path $distDir "myqq-client.jar"), $clientManifest, "-C", $clientClasses, ".")
Invoke-Native -Executable $jar -Arguments @("cfm", (Join-Path $distDir "myqq-server.jar"), $serverManifest, "-C", $serverClasses, ".")

$distSql = Join-Path $distDir "sql"
New-Item -ItemType Directory -Force -Path $distSql | Out-Null
Copy-Item -LiteralPath (Join-Path $sqlDir "sqlite-schema.sql") -Destination (Join-Path $distSql "sqlite-schema.sql") -Force
Copy-Item -LiteralPath (Join-Path $sqlDir "sqlserver-schema.sql") -Destination (Join-Path $distSql "sqlserver-schema.sql") -Force
foreach ($batName in @("run-p2p.bat", "run-server.bat", "run-client.bat")) {
    Copy-Item -LiteralPath (Join-Path (Join-Path $PSScriptRoot "windows") $batName) -Destination (Join-Path $distDir $batName) -Force
}
Copy-Item -LiteralPath (Join-Path $PSScriptRoot "README-dist.txt") -Destination (Join-Path $distDir "README-DEMO.txt") -Force

$hashes = @()
foreach ($jarName in @("myqq-p2p.jar", "myqq-client.jar", "myqq-server.jar")) {
    $jarPath = Join-Path $distDir $jarName
    $info = Get-Item -LiteralPath $jarPath
    $hash = (Get-FileHash -Algorithm SHA256 -LiteralPath $jarPath).Hash
    $hashes += "$hash  $jarName"
    Write-Host ("  {0,-20} {1,8:N0} bytes  SHA256 {2}" -f $jarName, $info.Length, $hash)
}
[IO.File]::WriteAllLines((Join-Path $distDir "SHA256SUMS.txt"), [string[]]$hashes, (New-Object Text.UTF8Encoding($false)))
Write-Host ""
Write-Host "Build complete. Dist files are in: $distDir"
if (-not $SkipTests) {
    Write-Host "Next: double-click dist\run-server.bat and dist\run-client.bat (or run-p2p.bat)."
}
