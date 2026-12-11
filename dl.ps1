$ver = (Select-String -Path 'D:\CodeBlockMod-26.2\gradle.properties' -Pattern 'mod_version=(\S+)').Matches[0].Groups[1].Value
$url = "https://gh-proxy.com/https://github.com/Zhangky123789/codeblock-mod/releases/download/$ver/codeblock-mod-$ver.jar"
$dst = "D:\mc\.minecraft\mods\codeblock-mod-26.2.jar"
Invoke-WebRequest -Uri $url -OutFile $dst -UseBasicParsing -TimeoutSec 120
$s = (Get-Item $dst).Length
Write-Host "OK: $ver $([Math]::Round($s/1MB,1))MB"
