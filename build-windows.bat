@echo off
mvn clean package
if errorlevel 1 exit /b %errorlevel%
echo JAR: target\SelyuXSmpCore-1.1.0.jar
