# Rebuilds the Java 8-targeted classes and runs the full offline test suite.
& (Join-Path $PSScriptRoot "build.ps1") -SkipJars
exit $LASTEXITCODE
