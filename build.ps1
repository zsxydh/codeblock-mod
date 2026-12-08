# CodeBlock Mod build script - timeout auto-kill, reusable
# Usage: .\build.ps1           -> build + deploy + push
#        .\build.ps1 -NoPush   -> build + deploy only
#        .\build.ps1 -Timeout 300 -> custom timeout (seconds)

param(
    [switch]$NoPush,
    [int]$Timeout = 180
)

$proj = 'D:\CodeBlockMod-26.2'
$jar  = "$proj\build\libs\codeblock-mod-0.1.1.jar"
$dst  = 'D:\mc\.minecraft\mods\codeblock-mod-26.2.jar'

Write-Host "=== CodeBlock Mod Build ===" -ForegroundColor Cyan
Write-Host "Timeout: ${Timeout}s"

# Build (auto-kill on timeout)
$proc = Start-Process -FilePath 'cmd.exe' -ArgumentList "/c cd /d $proj && .\gradlew.bat build --no-daemon --console=plain -x test" -PassThru -WindowStyle Hidden -RedirectStandardOutput "$env:TEMP\cb-build.log" -RedirectStandardError "$env:TEMP\cb-build-err.log"

if (-not $proc.WaitForExit($Timeout * 1000)) {
    Write-Host "::error::Build timeout (${Timeout}s), killing..." -ForegroundColor Red
    Stop-Process -Id $proc.Id -Force -ErrorAction SilentlyContinue
    Get-CimInstance Win32_Process | Where-Object { $_.ParentProcessId -eq $proc.Id } | ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }
    Write-Host "Killed." -ForegroundColor Yellow
    exit 1
}

$buildLog = Get-Content "$env:TEMP\cb-build.log" -Raw -ErrorAction SilentlyContinue
if ($buildLog -match 'BUILD SUCCESSFUL') {
    Write-Host "::notice::Build SUCCESSFUL" -ForegroundColor Green
} else {
    Write-Host "::error::Build FAILED" -ForegroundColor Red
    $buildLog -split "`n" | Where-Object { $_ -match 'error|FAILURE' } | Select-Object -First 5 | ForEach-Object { Write-Host "  $_" -ForegroundColor Red }
    exit 1
}

if (-not (Test-Path $jar)) {
    Write-Host "::error::jar not found" -ForegroundColor Red
    exit 1
}
$jarInfo = Get-Item $jar
Write-Host "jar: $($jarInfo.Length) bytes $($jarInfo.LastWriteTime.ToString('HH:mm:ss'))" -ForegroundColor Green

$ts = Get-Date -Format 'yyyyMMdd-HHmmss'
Copy-Item $dst "$dst.bak-$ts" -Force
Copy-Item $jar $dst -Force
Write-Host "deployed (backup .bak-$ts)" -ForegroundColor Green

if (-not $NoPush) {
    Set-Location $proj
    $changes = git status --short
    if ($changes) {
        git add -A
        git commit -m "build: $(Get-Date -Format 'yyyy-MM-dd HH:mm')" 2>&1 | Out-Null
        Write-Host "pushing..." -ForegroundColor Cyan
        git push github master:main 2>&1 | Select-Object -Last 3
        Write-Host "pushed" -ForegroundColor Green
    } else {
        Write-Host "no changes to push" -ForegroundColor Yellow
    }
} else {
    Write-Host "skipped push (-NoPush)" -ForegroundColor Yellow
}

Write-Host "=== Done ===" -ForegroundColor Cyan
