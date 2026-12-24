# upgrade-check.ps1：用已發布版本產生的世界，驗現在的程式能不能接手（1.4.0 W6 第 3 項）。
# 防的是升級之後舊世界打不開（例如平行宇宙的設定指紋對不上），或舊旅程、投影、探險紀錄讀錯而卡人、掉東西。平常的跨重啟鏈兩邊都是同一版，看不到這種問題。
# 做法：把已發布 tag 的原始碼展開到 build/upgrade/<tag>（內容完整就重用），在那裡跑一條跨重啟鏈的當機那一段（舊版產生世界並當機），把世界與收據複製過來，再由現在的程式跑重啟那一段。
#   w1  在走廊選好門、開始塌縮時當機：重啟之後從走廊回到艙內。
#   w6x 第一趟到新的平行宇宙已結束，第二趟去同一個宇宙、準備到一半時當機：重啟之後續行、穿過去、正常結束。
#   w7  通道開著、一人已到平行宇宙時當機：重啟之後他還在宇宙、探險紀錄還在，同一座艙再開新的一趟。
#   advanced  高階原艙（11×11×11）出發，投影寫到一半時當機：重啟之後照原本的大小重做，再穿過去、正常結束。
#   formal-home-trip  全程正式操作開出新宇宙、一人回家、收尾時當機：重啟之後宇宙開得起來、回程收據還在、兩人都在原處，再從投影艙出發。
# w1、w6x、w7、advanced 的平行宇宙是 M6 之前的格式（沒有設定指紋），只有 formal-home-trip 產生玩家現在會開出的那一種，所以都要跑。
# 只在本機跑、不進 CI；什麼時候要跑見 README「升級檢查」。結果看 exit code；證據是舊版的 halt.json 與現版的 final.json。失敗時兩邊的 root 與 evidence 都保留並印出路徑。
# 參數：
#   -From        已發布的 tag（預設 v1.6.0）。
#   -SourceRepo  有這個 tag 的 repo，只讀（預設是這支腳本所在的 repo）。
#   -Chains      只跑其中幾條。
param([string]$From = 'v1.6.0', [string]$SourceRepo = '', [string[]]$Chains = @('w1', 'w6x', 'w7', 'formal-home-trip', 'advanced'))
$ErrorActionPreference = 'Stop'
. (Join-Path $PSScriptRoot 'probe-common.ps1')
$project = (Resolve-Path -LiteralPath (Join-Path $PSScriptRoot '../..')).Path
$SourceRepo = if ($SourceRepo) { (Resolve-Path -LiteralPath $SourceRepo).Path } else { $project }
$Chains = @($Chains | ForEach-Object { $_ -split ',' } | ForEach-Object { $_.Trim() } | Where-Object { $_ })
$clock = [Diagnostics.Stopwatch]::StartNew()
$m5 = @{Phases=@('{0}-crash', '{0}-restart'); RootPrefix='m5-collapse'; EvidencePrefix='collapse'; Owner='.superpowers/sdd/2026-10-01-m5-collapse-passage'; Task='runM5Collapse'; PropertyPrefix='m5Collapse'; NonceProperty='quantumchamber.m5collapse.startupNonce'}
$m7 = @{Phases=@('crash', 'reopen'); RootPrefix='m7-home'; EvidencePrefix='m7-home'; Owner='.superpowers/verification'; Task='runM7HomeProbe'; PropertyPrefix='m7Home'; NonceProperty='quantumchamber.m7home.startupNonce'}
$m10 = @{Phases=@('{0}-crash', '{0}-restart'); RootPrefix='m10-advanced'; EvidencePrefix='advanced'; Owner='.superpowers/sdd/2026-12-15-m10-advanced-chamber'; Task='runM10Advanced'; PropertyPrefix='m10Advanced'; NonceProperty='quantumchamber.m10advanced.startupNonce'}
$probes = @{'advanced'=$m10; 'w1'=$m5; 'w6x'=$m5; 'w7'=$m5; 'formal-home-trip'=$m7}
foreach ($chain in $Chains) { if (-not $probes.ContainsKey($chain)) { throw "未知的 chain：$chain（可用：$(@($probes.Keys | Sort-Object) -join ', ')）" } }
# 同 m7-home-probe.ps1：M7 的鏈不和別的遊戲測試並行。
if (@($Chains | Where-Object { $probes[$_] -eq $m7 }).Count -and @(Get-CimInstance Win32_Process -Filter "Name='java.exe'" | Where-Object { $_.CommandLine -notmatch 'org.gradle.launcher.daemon.bootstrap.GradleDaemon' }).Count) {
    throw '已有非 Gradle daemon 的 Java 在跑；等它結束再跑，或先用 -Chains w1,w6x,w7'
}

# safe.directory 只在這一次呼叫生效，不改全域設定。
$sourceGit = @('-C', $SourceRepo, '-c', "safe.directory=$($SourceRepo.Replace('\', '/'))")
$commit = git @sourceGit rev-parse --verify --quiet "refs/tags/$From^{commit}"
if ($LASTEXITCODE -ne 0) { throw "$SourceRepo 沒有 tag ${From}；先取得 tag，或用 -SourceRepo 指定有它的 repo" }
# 先在暫名目錄展開、寫好 commit，最後才改名：正式名稱的目錄存在就是完整的。
$old = Join-Path $project "build/upgrade/$From"
$marker = Join-Path $old 'upgrade-source-commit.txt'
if (Test-Path -LiteralPath $old) {
    $known = if (Test-Path -LiteralPath $marker) { (Get-Content -LiteralPath $marker -Raw).Trim() } else { '沒有紀錄' }
    if ($known -cne $commit) { throw "$old 不是 $From（$commit）的原始碼（紀錄：$known）；確認之後自己移開再跑" }
    Write-Output "重用 $old"
} else {
    $partial = "$old.partial-$([guid]::NewGuid().ToString('N'))"
    New-Item -ItemType Directory -Path $partial | Out-Null
    git @sourceGit archive --format=zip "--output=$partial.zip" $commit
    if ($LASTEXITCODE -ne 0) { throw "git archive 失敗：$From（$commit）" }
    [IO.Compression.ZipFile]::ExtractToDirectory("$partial.zip", $partial)
    Remove-Item -LiteralPath "$partial.zip"
    $commit | Set-Content -LiteralPath (Join-Path $partial 'upgrade-source-commit.txt') -Encoding ASCII
    Move-Item -LiteralPath $partial -Destination $old
    Write-Output "已展開 $From（$commit）到 $old"
}
$old = (Resolve-Path -LiteralPath $old).Path
# 先單獨編譯：編譯錯誤在這裡就看得到，第一次的 Loom 準備也不算進 phase 的時限。
foreach ($side in @(@('old', $old), @('new', $project))) {
    $log = Join-Path $project "build/upgrade/compile-$($side[0]).log"
    & (Join-Path $side[1] 'gradlew.bat') -p $side[1] testmodClasses --console=plain *> $log
    if ($LASTEXITCODE -ne 0) { throw "$($side[1]) 編譯失敗：$log" }
}

function New-Side([string]$Root, $Probe) {
    $context = [pscustomobject]@{Project=$Root; Gradle=(Join-Path $Root 'gradlew.bat'); InitScript=(Join-Path $Root 'scripts/verification/runtime.init.gradle'); RunId=[guid]::NewGuid().ToString('N').Substring(0, 12)
        RootPrefix=$Probe.RootPrefix; EvidencePrefix=$Probe.EvidencePrefix; EvidenceOwner=''; Task=$Probe.Task; PropertyPrefix=$Probe.PropertyPrefix; NonceProperty=$Probe.NonceProperty
        IdleSeconds=90; PhaseMinutes=8; GradleEncoding=[Text.Encoding]::GetEncoding([Globalization.CultureInfo]::CurrentCulture.TextInfo.OEMCodePage); LogEncoding=[Text.Encoding]::UTF8}
    $context.EvidenceOwner = Resolve-Evidence -Context $context -Path (Join-Path $Root $Probe.Owner)
    return $context
}
function Invoke-Side($Context, [string]$Nonce, [string]$Phase, [string]$Root, [int]$JavaExit, [string]$Receipt, [string]$Status) {
    $state = Invoke-OwnedPhase -Context $Context -Nonce $Nonce -Phase $Phase -Root $Root
    $path = Join-Path $state.PhaseEvidence $Receipt
    # 世界開不起來時連收據都沒有，原因只在 log：帶出第一個 ERROR 與它的下一行。
    $observed = if (Test-Path -LiteralPath $path) { (Get-Content -LiteralPath $path -Raw | ConvertFrom-Json).status }
        else { "沒有這個檔；log 的第一個 ERROR：$(Select-String -LiteralPath (Join-Path $Root 'logs/latest.log') -Pattern '/ERROR\]' -Context 0, 1 | Select-Object -First 1 | ForEach-Object { "$($_.Line) $($_.Context.PostContext)" })" }
    if ($state.JavaProcess.ExitCode -ne $JavaExit -or $observed -cne $Status) {
        throw "$Phase 的 JVM exit $($state.JavaProcess.ExitCode)（預期 $JavaExit）、$Receipt 的 status：$observed（預期 $Status）；$(Get-PhaseFailureNote -Context $Context -State $state)"
    }
}
$failed = [Collections.Generic.List[string]]::new()
foreach ($chain in $Chains) {
    $start = $clock.Elapsed; $probe = $probes[$chain]; $crash, $restart = $probe.Phases | ForEach-Object { $_ -f $chain }
    $oldSide = New-Side $old $probe; $newSide = New-Side $project $probe
    $made = New-OwnedRoot -Context $oldSide -Suffix $chain
    $root = Join-Path $project "run/$($probe.RootPrefix)-$($made.nonce)"
    $oldEvidence, $newEvidence = $oldSide, $newSide | ForEach-Object { Join-Path $_.EvidenceOwner "$($probe.EvidencePrefix)-$($made.nonce)" }
    try {
        Invoke-Side $oldSide $made.nonce $crash $made.root 77 'halt.json' 'HALT'
        $null = Assert-OwnedRunAncestor -Context $newSide
        Copy-Item -LiteralPath $made.root -Destination $root -Recurse
        Copy-Item -LiteralPath $oldEvidence -Destination $newEvidence -Recurse
        Invoke-Side $newSide $made.nonce $restart $root 0 'final.json' 'PASS'
        Write-Output "PASS $chain：$From 的世界由現在的程式接手（$([int]($clock.Elapsed - $start).TotalSeconds) 秒）"
    } catch {
        $failed.Add($chain)
        Write-Output "FAIL ${chain}：$($_.Exception.Message)`n  舊版 root：$($made.root)`n  現版 root：$root`n  舊版 evidence：$oldEvidence`n  現版 evidence：$newEvidence"
    }
}
if ($failed.Count) { throw "UPGRADE_FAIL：$($failed -join ', ')（$From → 現在的程式）" }
Write-Output "UPGRADE PASS $From → 現在的程式：$($Chains -join ', ')（共 $([int]$clock.Elapsed.TotalSeconds) 秒）"
