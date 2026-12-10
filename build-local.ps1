$ErrorActionPreference = "Stop"
$toolRoot = Join-Path $PSScriptRoot "work\toolchain"
$jdkHome = (Get-ChildItem (Join-Path $toolRoot "jdk") -Directory | Select-Object -First 1).FullName
if (-not $jdkHome) { throw "Project-local JDK was not found under work/toolchain/jdk." }
$env:JAVA_HOME = $jdkHome
$env:ANDROID_SDK_ROOT = Join-Path $toolRoot "android-sdk"
$env:GRADLE_USER_HOME = Join-Path $toolRoot "gradle-user-home"
$env:GRADLE_OPTS = "-Xmx3g -Dfile.encoding=UTF-8"
$env:Path = (Join-Path $jdkHome "bin") + ";" + (Join-Path $env:ANDROID_SDK_ROOT "platform-tools") + ";" + $env:Path
Push-Location $PSScriptRoot
try {
    & (Join-Path $PSScriptRoot "gradlew.bat") @args
    $buildExit = $LASTEXITCODE
} finally { Pop-Location }
exit $buildExit
