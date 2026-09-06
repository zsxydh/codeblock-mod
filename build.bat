@echo off
setlocal
REM 26.2 工程：必须用 JDK 25 编译（MC 26.2 是 Java 25 字节码）
set JAVA_HOME=E:/jdk-25/jdk-25.0.1+8
set PATH=%JAVA_HOME%\bin;%PATH%
if "%~1"=="" (
  E:/gradle-9.5/gradle-9.5.0/bin/gradle build
) else (
  E:/gradle-9.5/gradle-9.5.0/bin/gradle %*
)
