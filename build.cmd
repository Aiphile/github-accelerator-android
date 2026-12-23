@echo off
rem Build the Android project with the bundled toolchain (JDK 17 + Gradle 8.7 + Android SDK).
rem Usage: build.cmd                 -> assembleRelease
rem        build.cmd assembleDebug   -> any other Gradle task(s)
setlocal
set "ROOT=%~dp0"
set "JAVA_HOME=%ROOT%toolchain\jdk\jdk-17.0.2"
set "ANDROID_HOME=%ROOT%toolchain\sdk"
set "ANDROID_SDK_ROOT=%ROOT%toolchain\sdk"
set "ANDROID_USER_HOME=%ROOT%toolchain\android-home"
set "GRADLE_USER_HOME=%ROOT%toolchain\gradle-home"
if "%~1"=="" (
  call "%ROOT%toolchain\gradle-8.7\bin\gradle.bat" -p "%ROOT%." -Duser.home="%ROOT%toolchain\user-home" assembleRelease --no-daemon --console=plain
) else (
  call "%ROOT%toolchain\gradle-8.7\bin\gradle.bat" -p "%ROOT%." -Duser.home="%ROOT%toolchain\user-home" %* --no-daemon --console=plain
)
endlocal