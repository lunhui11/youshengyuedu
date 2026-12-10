@echo off
setlocal
set "SOURCE_ROOT=%~dp0"
if exist V:\ (
  echo Drive V: is already in use. Please disconnect it and retry.
  exit /b 1
)
subst V: "%SOURCE_ROOT:~0,-1%"
if errorlevel 1 exit /b %ERRORLEVEL%

set "JAVA_HOME="
for /d %%D in ("V:\work\toolchain\jdk\*") do if not defined JAVA_HOME set "JAVA_HOME=%%~fD"
set "ANDROID_SDK_ROOT=V:\work\toolchain\android-sdk"
set "GRADLE_USER_HOME=V:\work\toolchain\gradle-user-home"
set "GRADLE_OPTS=-Xmx3g -Dfile.encoding=UTF-8"
if not exist V:\work\java-tmp mkdir V:\work\java-tmp
set "JDK_JAVA_OPTIONS=%JDK_JAVA_OPTIONS% -Djdk.net.unixdomain.tmpdir=V:/work/java-tmp -Djava.io.tmpdir=V:/work/java-tmp"
set "PATH=%JAVA_HOME%\bin;%ANDROID_SDK_ROOT%\platform-tools;%PATH%"

pushd V:\
call V:\gradlew.bat %*
set "BUILD_EXIT=%ERRORLEVEL%"
popd
subst V: /d
exit /b %BUILD_EXIT%
