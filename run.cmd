@echo off
setlocal
if "%JAVA_HOME%"=="" (
    if exist "D:\nam3\OpenJDK17U-jdk_x64_windows_hotspot_17.0.18_8\jdk-17.0.18+8" (
        set "JAVA_HOME=D:\nam3\OpenJDK17U-jdk_x64_windows_hotspot_17.0.18_8\jdk-17.0.18+8"
    )
)
if not "%JAVA_HOME%"=="" set "PATH=%JAVA_HOME%\bin;%PATH%"

set "MVN_CMD=mvn"
where mvn >nul 2>nul
if errorlevel 1 (
    set "MVN_CMD=%USERPROFILE%\.m2\wrapper\dists\apache-maven-3.9.14\ed7edd442f634ac1c1ef5ba2b61b6d690b5221091f1a8e1123f5fadcc967520d\bin\mvn.cmd"
)

if "%~1"=="" (
    call "%MVN_CMD%" spring-boot:run
) else (
    call "%MVN_CMD%" spring-boot:run "-Dspring-boot.run.arguments=%*"
)
