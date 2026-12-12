# dl.ps1 - One-click download & deploy CodeBlock Mod jar
# Auto version detect, aria2 16-thread, multi-source failover (ghfast.top -> gh-proxy.com -> direct)
# Usage: cd D:\CodeBlockMod-26.2; .\dl.ps1
$ver     = (Select-String -Path 'D:\CodeBlockMod-26.2\gradle.properties' -Pattern 'mod_version=(\S+)').Matches[0].Groups[1].Value
$aria2   = 'D:\tools\aria2-1.37.0-win-64bit-build1\aria2-1.37.0-win-64bit-build1\aria2c.exe'
$dst     = 'D:\mc\.minecraft\mods\codeblock-mod-26.2.jar'
$tmp     = "$dst.new"
$repo    = 'zsxydh/codeblock-mod'
$asset   = "codeblock-mod-$ver.jar"
$sources = @(
    "https://ghfast.top/https://github.com/$repo/releases/download/$ver/$asset",
    "https://gh-proxy.com/https://github.com/$repo/releases/download/$ver/$asset",
    "https://github.com/$repo/releases/download/$ver/$asset"
)

foreach ($url in $sources) {
    if (Test-Path $tmp) { Remove-Item $tmp -Force }
    & $aria2 -c -x16 -s16 -k1M --console-log-level=warn -d (Split-Path $tmp) -o (Split-Path $tmp -Leaf) $url 2>$null
    # valid only if >1MB (small file means error page / 404)
    if ($LASTEXITCODE -eq 0 -and (Test-Path $tmp) -and (Get-Item $tmp).Length -gt 1MB) {
        try {
            Copy-Item $tmp $dst -Force
            Remove-Item $tmp -Force
            $f = Get-Item $dst
            Write-Host "OK: v$ver $([Math]::Round($f.Length/1MB,1))MB $($f.LastWriteTime)"
            exit 0
        } catch {
            Write-Host "Downloaded but jar locked (game running?), new file at: $tmp"
            Write-Host "Close game then rerun, or replace manually: Copy-Item '$tmp' '$dst' -Force"
            exit 2
        }
    }
    Write-Host "[switch] source failed: $url"
}
Write-Host "[FAIL] all download sources unavailable"
exit 1
