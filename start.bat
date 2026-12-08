@echo off
chcp 65001 > nul
java -Dfile.encoding=UTF-8 -jar target\java-sql-assistant-1.0.0-SNAPSHOT.jar
pause