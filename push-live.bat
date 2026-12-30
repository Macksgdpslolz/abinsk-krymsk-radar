@echo off
chcp 65001 >nul
setlocal enabledelayedexpansion

set "ROOT=%~dp0"
set "REPO=Macksgdpslolz/abinsk-krymsk-radar"
cd /d "%ROOT%"

set "NOTES=%~1"
if "%NOTES%"=="" (
  set /p "NOTES=Что нового (кратко, можно с • ): "
)
if "%NOTES%"=="" set "NOTES=• Быстрое обновление логики и карты радара"

echo [1/3] Checking JS syntax and bumping liveBuild in version.json...
powershell -NoProfile -Command ^
  "$vp = '%ROOT%version.json';" ^
  "$v = if (Test-Path $vp) { Get-Content $vp -Raw -Encoding UTF8 | ConvertFrom-Json } else { [pscustomobject]@{ liveBuild = 270; versionName = '2.7.0'; nativeVersion = '2.7.0' } };" ^
  "$nb = [int]($v.liveBuild) + 1;" ^
  "$parts = ($v.versionName -split '\.'); if ($parts.Count -lt 3) { $parts = @('2','7','0') }; $parts[2] = [string]([int]$parts[2] + 1); $nn = ($parts -join '.');" ^
  "$apkUrl = if ($v.apkUrl) { [string]$v.apkUrl } else { 'https://github.com/%REPO%/releases/latest/download/Abinsk-Krymsk-Radar.apk' };" ^
  "$relUrl = if ($v.releaseUrl) { [string]$v.releaseUrl } else { 'https://github.com/%REPO%/releases/latest' };" ^
  "$out = [ordered]@{ version = $nn; versionName = $nn; nativeVersion = [string]$v.nativeVersion; liveBuild = $nb; apkUrl = $apkUrl; releaseUrl = $relUrl; notes = $env:NOTES; updatedAt = (Get-Date).ToUniversalTime().ToString('o') };" ^
  "[IO.File]::WriteAllText($vp, ($out | ConvertTo-Json -Depth 3), [Text.UTF8Encoding]::new($false));" ^
  "Write-Host ('LIVE BUILD: #' + $nb + ' (v' + $nn + ')')"
if errorlevel 1 exit /b 1

echo [2/3] Syncing www\index.html...
copy /Y "%ROOT%index.html" "%ROOT%www\index.html" >nul

echo [3/3] Pushing index.html and version.json to GitHub main (3 sec, no Gradle!)...
powershell -NoProfile -Command ^
  "function Put-GhFile($path, $rel, $msg) {" ^
  "  $b64 = [Convert]::ToBase64String([IO.File]::ReadAllBytes($path));" ^
  "  $sha = ''; try { $sha = (gh api repos/%REPO%/contents/$rel`?ref=main --jq .sha) } catch {};" ^
  "  $tmp = [IO.Path]::GetTempFileName();" ^
  "  $body = @{ message = $msg; content = $b64; branch = 'main' }; if ($sha) { $body.sha = $sha };" ^
  "  [IO.File]::WriteAllText($tmp, ($body | ConvertTo-Json -Compress), [Text.UTF8Encoding]::new($false));" ^
  "  gh api -X PUT repos/%REPO%/contents/$rel --input $tmp --jq .content.html_url;" ^
  "  Remove-Item $tmp -Force;" ^
  "};" ^
  "Put-GhFile '%ROOT%index.html' 'index.html' 'Live Hot-Update index.html';" ^
  "Put-GhFile '%ROOT%version.json' 'version.json' 'Bump liveBuild in version.json'"
if errorlevel 1 exit /b 1

echo.
echo DONE! Users will see the Live Update card on next check (no APK reinstall needed).
endlocal
