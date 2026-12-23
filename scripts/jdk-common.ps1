# Locates a complete JDK bin directory (javac + java + jar), even when PATH
# points at the Oracle javapath shim which has no jar.exe/jlink.exe.
function Get-MyQQJdkBin {
    $candidates = New-Object "System.Collections.Generic.List[string]"
    if ($env:JAVA_HOME) {
        $candidates.Add($env:JAVA_HOME)
    }
    $javaCommand = Get-Command java.exe -ErrorAction SilentlyContinue
    if ($javaCommand) {
        $oldErrorAction = $ErrorActionPreference
        $ErrorActionPreference = "Continue"
        try {
            $settings = (& $javaCommand.Source -XshowSettings:properties -version 2>&1 | Out-String)
        } finally {
            $ErrorActionPreference = $oldErrorAction
        }
        $match = [regex]::Match($settings, "(?m)^\s*java\.home\s*=\s*(.+?)\s*$")
        if ($match.Success) {
            $detectedHome = $match.Groups[1].Value.Trim()
            $candidates.Add($detectedHome)
            $parent = Split-Path -Parent $detectedHome
            if ($parent) {
                # On JDK 8, java.home is the nested jre directory.
                $candidates.Add($parent)
            }
        }
    }
    foreach ($jdkHome in $candidates) {
        if (-not $jdkHome) { continue }
        $bin = Join-Path $jdkHome "bin"
        if ((Test-Path -LiteralPath (Join-Path $bin "javac.exe")) -and
            (Test-Path -LiteralPath (Join-Path $bin "java.exe")) -and
            (Test-Path -LiteralPath (Join-Path $bin "jar.exe"))) {
            return $bin
        }
    }
    return $null
}
