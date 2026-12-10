@echo off
setlocal
set "PROJECT_ROOT=%~dp0"
set "TOOL_ROOT=%PROJECT_ROOT%work\toolchain"
set "JAVA_HOME="
for /d %%D in ("%TOOL_ROOT%\jdk\*") do if not defined JAVA_HOME set "JAVA_HOME=%%~fD"
if not defined JAVA_HOME (
  echo Project-local JDK was not found under work\toolchain\jdk.
  exit /b 1
)

set "ANDROID_SDK_ROOT=%TOOL_ROOT%\android-sdk"
set "GRADLE_USER_HOME=%TOOL_ROOT%\gradle-user-home"
set "GRADLE_OPTS=-Xmx3g -Dfile.encoding=UTF-8"
set "PATH=%JAVA_HOME%\bin;%ANDROID_SDK_ROOT%\platform-tools;%PATH%"

pushd "%PROJECT_ROOT%"
call "%PROJECT_ROOT%gradlew.bat" %*
set "BUILD_EXIT=%ERRORLEVEL%"
popd
exit /b %BUILD_EXIT%
