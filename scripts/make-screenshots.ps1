# Rebuilds the app (without the long test run), then renders the real Swing
# windows with live local data into docs\screenshots\*.png.
# Needs an unlocked desktop; do not force -Djava.awt.headless=true.
param()

$ErrorActionPreference = "Stop"
$projectRoot = [IO.Path]::GetFullPath((Join-Path $PSScriptRoot ".."))
. (Join-Path $PSScriptRoot "jdk-common.ps1")

& (Join-Path $PSScriptRoot "build.ps1") -SkipTests
$jdkBin = Get-MyQQJdkBin
if (-not $jdkBin) {
    throw "A full JDK is required to compile the screenshot tool."
}
$java = Join-Path $jdkBin "java.exe"
$libDir = Join-Path (Join-Path $projectRoot "dist") "lib"
$classPath = @(
    (Join-Path (Join-Path $projectRoot "build") "test-classes"),
    (Join-Path (Join-Path $projectRoot "build") "p2p-classes"),
    (Join-Path (Join-Path $projectRoot "build") "client-classes"),
    (Join-Path (Join-Path $projectRoot "build") "server-classes"),
    (Join-Path $libDir "flatlaf-3.4.1.jar"),
    (Join-Path $libDir "sqlite-jdbc-3.36.0.3.jar")
) -join [IO.Path]::PathSeparator

Push-Location $projectRoot
try {
    & $java "-Dfile.encoding=UTF-8" "-Dstdout.encoding=UTF-8" "-Dstderr.encoding=UTF-8" -cp $classPath myqq.tests.UiSnapshotTool
    if ($LASTEXITCODE -ne 0) {
        throw "UiSnapshotTool exited with code $LASTEXITCODE"
    }
} finally {
    Pop-Location
}
