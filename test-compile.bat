@echo off
chcp 65001
set JAVA_TOOL_OPTIONS=-Dfile.encoding=UTF-8
echo Testing compilation with UTF-8 encoding...

echo Testing LoadBalancerService syntax...
javac -encoding UTF-8 -cp "." -d temp src/main/java/com/ronin/service/LoadBalancerService.java 2>error.log

if %ERRORLEVEL% NEQ 0 (
    echo Compilation failed. Error details:
    type error.log
) else (
    echo Compilation successful!
)

pause