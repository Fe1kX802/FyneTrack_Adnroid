@echo off
setlocal
set GRADLE_VERSION=9.3.1
set CACHE=%USERPROFILE%\.gradle\fyne-track-wrapper
set GRADLE_HOME=%CACHE%\gradle-%GRADLE_VERSION%\gradle-%GRADLE_VERSION%
if not exist "%GRADLE_HOME%\bin\gradle.bat" (
  if not exist "%CACHE%" mkdir "%CACHE%"
  powershell -NoProfile -ExecutionPolicy Bypass -Command "Invoke-WebRequest 'https://services.gradle.org/distributions/gradle-%GRADLE_VERSION%-bin.zip' -OutFile '%CACHE%\gradle.zip'; Expand-Archive -Force '%CACHE%\gradle.zip' '%CACHE%\gradle-%GRADLE_VERSION%'; Remove-Item '%CACHE%\gradle.zip'"
)
call "%GRADLE_HOME%\bin\gradle.bat" %*
endlocal
