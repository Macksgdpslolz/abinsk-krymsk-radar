@echo off
chcp 65001 >nul
setlocal enabledelayedexpansion

set "VERSION=%~1"
if "%VERSION%"=="" (
  set /p "VERSION=Enter new release version (e.g. 2.5.1): "
)
if "%VERSION%"=="" (
  echo Version is empty. Aborted.
  exit /b 1
)

set "REPO=Macksgdpslolz/abinsk-krymsk-radar"
set "APK_NAME=Abinsk-Krymsk-Radar.apk"
set "ROOT=%~dp0"
cd /d "%ROOT%"

echo [1/4] Syncing index.html to www\index.html...
copy /Y "%ROOT%index.html" "%ROOT%www\index.html" >nul
call "%ROOT%node_modules\.bin\cap.cmd" sync android || exit /b 1

echo [2/4] Building APK with Gradle...
cd /d "%ROOT%android"
call gradlew.bat assembleDebug || exit /b 1
copy /Y "%ROOT%android\app\build\outputs\apk\debug\app-debug.apk" "%ROOT%%APK_NAME%" >nul
cd /d "%ROOT%"

echo [3/4] Publishing GitHub Release v%VERSION%...
gh release create "v%VERSION%" "%ROOT%%APK_NAME%" --repo "%REPO%" --title "Radar v%VERSION%" --notes "Auto-published update v%VERSION%" || exit /b 1

echo [4/4] Updating version.json on main (v2.5.0+ and Live Hot-Update compatible)...
set "DL_URL=https://github.com/%REPO%/releases/download/v%VERSION%/%APK_NAME%"
set "REL_URL=https://github.com/%REPO%/releases/tag/v%VERSION%"
powershell -NoProfile -Command "$vp='%ROOT%version.json'; $old=if(Test-Path $vp){try{Get-Content $vp -Raw -Encoding UTF8|ConvertFrom-Json}catch{$null}}else{$null}; $lb=if($old -and $old.liveBuild){[int]$old.liveBuild + 1}else{320}; $notes=if($old -and $old.notes){[string]$old.notes}else{'• Обновление приложения Радар КК v%VERSION%'}; $j=[ordered]@{ version='%VERSION%'; versionName='%VERSION%'; nativeVersion='%VERSION%'; liveBuild=$lb; apkUrl='%DL_URL%'; releaseUrl='%REL_URL%'; notes=$notes; updatedAt=(Get-Date).ToUniversalTime().ToString('o') }; [IO.File]::WriteAllText($vp, ($j | ConvertTo-Json -Depth 3), [Text.UTF8Encoding]::new($false))"
powershell -NoProfile -Command "$b64 = [Convert]::ToBase64String([IO.File]::ReadAllBytes('%ROOT%version.json')); $sha = ''; try { $sha = (gh api repos/%REPO%/contents/version.json --jq .sha) } catch {}; $tmp=[IO.Path]::GetTempFileName(); $body=@{ message='Bump version.json to v%VERSION%'; content=$b64; branch='main' }; if($sha){$body.sha=$sha}; [IO.File]::WriteAllText($tmp, ($body | ConvertTo-Json -Compress), [Text.UTF8Encoding]::new($false)); gh api -X PUT repos/%REPO%/contents/version.json --input $tmp --jq .content.html_url; Remove-Item $tmp -Force"

echo.
echo DONE! Release URL: https://github.com/%REPO%/releases/tag/v%VERSION%
endlocal
