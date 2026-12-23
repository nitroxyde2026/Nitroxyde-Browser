@echo off
chcp 65001 >nul
title Nitroxyde Browser - construire l'APK Android
rem Outils (JDK 17, SDK Android) : %USERPROFILE%\nitroxyde-outils-android ; cle de signature : %USERPROFILE%\nitroxyde-signature-android
rem Avant une nouvelle version : modifier app\version.properties (versionName, et versionCode + 1).
cd /d "%~dp0"
set "T=%USERPROFILE%\nitroxyde-outils-android"
set "JAVA_HOME=%T%\jdk"
set "ANDROID_HOME=%T%\sdk"
if not exist "local.properties" echo sdk.dir=%T:\=\\%\\sdk> local.properties
if not exist "signature.properties" copy "%USERPROFILE%\nitroxyde-signature-android\signature.properties" signature.properties >nul
call gradlew.bat assembleRelease || goto erreur
echo.
echo TERMINE : app\build\outputs\apk\release\
echo Copie l'APK dans nitroxyde-site\telecharger\ et mets a jour la partie "android" de version.json.
pause
exit /b 0
:erreur
echo ECHEC : lis le message ci-dessus.
pause
exit /b 1
