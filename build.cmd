@echo off
rem Build the Android project with a local toolchain/ if present, otherwise use the Gradle wrapper.
rem Usage: build.cmd                 -> assembleRelease
rem        build.cmd testReleaseUnitTest -> any other Gradle task(s)
setlocal
set "ROOT=%~dp0"
set "TASK=%~1"
if "%TASK%"=="" set "TASK=assembleRelease"
if exist "%ROOT%toolchain\gradle-8.7\bin\gradle.bat" (
  set "JAVA_HOME=%ROOT%toolchain\jdk\jdk-17.0.2"
  set "ANDROID_HOME=%ROOT%toolchain\sdk"
  set "ANDROID_SDK_ROOT=%ROOT%toolchain\sdk"
  set "ANDROID_USER_HOME=%ROOT%toolchain\android-home"
  set "GRADLE_USER_HOME=%ROOT%toolchain\gradle-home"
  call "%ROOT%toolchain\gradle-8.7\bin\gradle.bat" -p "%ROOT%." -Duser.home="%ROOT%toolchain\user-home" %TASK% %2 %3 %4 %5 --no-daemon --console=plain
) else (
  call "%ROOT%gradlew.bat" -p "%ROOT%." %TASK% %2 %3 %4 %5 --no-daemon --console=plain
)
endlocal