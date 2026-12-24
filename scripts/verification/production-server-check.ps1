# 用打包好的正式 JAR 開一台正式版專用伺服器，確認開得起來、存得了檔、正常關閉（1.6.0 C2）。
# 防的是：JAR 用 1.21 編出，在 1.21.1 卻因為原版改了名稱或混入點而開不了服；開發版的測試用另一套名稱，看不到這種問題。
# 判定：exit code 0，而且 log 有開服完成、宇宙就緒、全部存完，沒有 ERROR。失敗時印出 log 結尾並保留資料夾。
#   -Jar        正式 JAR（不是 -sources）。
#   -Minecraft  正式伺服器的版本；-FabricApi 是配它的 Fabric API 版本。
param([Parameter(Mandatory)][string]$Jar, [string]$Minecraft = '1.21.1', [string]$FabricApi = '0.116.19+1.21.1', [string]$Loader = '0.17.2', [int]$StartSeconds = 240)
$ErrorActionPreference = 'Stop'
$Jar = (Resolve-Path -LiteralPath $Jar).Path
$root = Join-Path ([IO.Path]::GetTempPath()) "qc-production-$Minecraft-$([guid]::NewGuid().ToString('N').Substring(0, 8))"
New-Item -ItemType Directory -Path (Join-Path $root 'mods') -Force | Out-Null
Copy-Item -LiteralPath $Jar -Destination (Join-Path $root 'mods')
# -MaximumRetryCount 只在收到 HTTP 錯誤碼時重試；斷線與 DNS 失敗也要再試，才不會把網路問題當成 JAR 壞掉。
function Get-File([string]$Uri, [string]$Path) {
    foreach ($attempt in 1..4) {
        try { Invoke-WebRequest $Uri -OutFile $Path; return }
        catch { if ($attempt -eq 4) { throw "下載失敗 ${Uri}：$($_.Exception.Message)" }; Start-Sleep -Seconds (5 * $attempt) }
    }
}
Get-File "https://meta.fabricmc.net/v2/versions/loader/$Minecraft/$Loader/1.0.3/server/jar" (Join-Path $root 'server.jar')
$api = [uri]::EscapeDataString($FabricApi)
Get-File "https://maven.fabricmc.net/net/fabricmc/fabric-api/fabric-api/$api/fabric-api-$api.jar" (Join-Path $root 'mods/fabric-api.jar')
'eula=true' | Set-Content -LiteralPath (Join-Path $root 'eula.txt')
"server-port=0`nserver-ip=127.0.0.1`nonline-mode=false`nview-distance=4`nsimulation-distance=4" | Set-Content -LiteralPath (Join-Path $root 'server.properties')

$start = [Diagnostics.ProcessStartInfo]::new($(if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin/java' } else { 'java' }))
foreach ($argument in '-Xmx2G', '-jar', 'server.jar', 'nogui') { $start.ArgumentList.Add($argument) }
$start.WorkingDirectory = $root
$start.UseShellExecute = $false
$start.RedirectStandardInput = $true
$server = [Diagnostics.Process]::Start($start)
$log = Join-Path $root 'logs/latest.log'
function Read-Log { if (Test-Path -LiteralPath $log) { $stream = [IO.File]::Open($log, 'Open', 'Read', 'ReadWrite'); try { [IO.StreamReader]::new($stream).ReadToEnd() } finally { $stream.Dispose() } } else { '' } }
try {
    $clock = [Diagnostics.Stopwatch]::StartNew()
    while ((Read-Log) -notmatch 'M3_UNIVERSE_BOOTSTRAP_READY') {
        if ($server.HasExited) { throw "伺服器還沒開好就結束了：exit $($server.ExitCode)" }
        if ($clock.Elapsed.TotalSeconds -gt $StartSeconds) { throw "$StartSeconds 秒還沒開好" }
        Start-Sleep -Seconds 1
    }
    $server.StandardInput.WriteLine('stop')
    if (-not $server.WaitForExit(60000)) { throw '60 秒還沒關好' }
    $text = Read-Log
    if ($server.ExitCode -ne 0) { throw "exit $($server.ExitCode)" }
    foreach ($expected in "Loading Minecraft $Minecraft ", 'Done (', 'All dimensions are saved') { if (-not $text.Contains($expected)) { throw "log 沒有「$expected」" } }
    $errors = @($text -split "`n" | Where-Object { $_ -match '/(ERROR|FATAL)\]' })
    if ($errors.Count) { throw "log 有 ERROR：$($errors[0])" }
    Write-Output "PRODUCTION_SERVER PASS Minecraft $Minecraft $(Split-Path -Leaf $Jar)（$([int]$clock.Elapsed.TotalSeconds) 秒）"
} catch {
    Write-Output "保留 $root"
    Get-Content -LiteralPath $log -Tail 40 -ErrorAction SilentlyContinue
    throw
} finally { if (-not $server.HasExited) { $server.Kill($true) } }
Remove-Item -LiteralPath $root -Recurse -Force
