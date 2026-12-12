# run-all.ps1：在目前 HEAD 依序 fresh 執行全部 automated gates（Full、Legacy、M5 GameTest、Main＋main-only oracle、M3、M4 recovery、
# M5 collapse probe、CI 綠燈規則 Windows／Ubuntu 兩個 step），最後以唯讀 summary 彙整並核對數字；任何步驟失敗即停止，保留所有 root。
# M5 GameTest（M5 F3c，plan 決策 6）：獨立的 fresh 世界執行 batch 前綴 m5_universe 的 test；CI 規則同時讀 default 與 M5 兩份 XML。
# M5 collapse probe（M5 F6-1）：跨 JVM 的塌縮 crash／restart probe，全部 chain；summary 核對每個 phase 依 chain 表的預期結束（halt／stop）。
# 本次 run root＝<EvidenceRoot>/run-all-<GUID>，console.log、各 gate root、recovery 與 collapse 彙整、CI root 與 summary.json 都在其中。
# 結束時印 END ALL exit=0 HEAD=<sha>。
# 來源：.superpowers/sdd/2026-09-21-m4-candidate-doors/ifix4-final-green.ps1（SHA-256 dcdc2bbbd7c7461cea3712c0f4bc3e67c91d033437c6ee8f2d82464ffdd2b53d）；
# summary 改寫自同目錄 ifix3-build-summary.ps1（SHA-256 63de6da09187a39a4f4b2f472daa2143bca78ff36ae98d6b0daa5b659fab7bc5）§1–§8，
# 移除該輪固定數量、RED/GREEN、pre-commit CI、舊 workflow 對照與 evidence manifest 等一次性核對；預期數字見 README。
# 參數：
#   -EvidenceRoot  run root 的上層；必須在 repo 內且被 gitignore，預設 <repo>/.superpowers/verification
#   -Gradle        傳給 gates.ps1／m4-recovery-probe.ps1／m5-collapse-probe.ps1（空字串＝各自預設）
param([string]$EvidenceRoot='',[string]$Gradle='',[switch]$PreflightOnly,
      [ValidateSet('None','RootSuccess','StartFailure')][string]$CiCwdProbeTestMode='None')
$ErrorActionPreference='Stop'
function Assert-CiCwdProbeTestMode([string]$Mode,[bool]$StopAfterPreflight){
    if($Mode -ne 'None' -and -not $StopAfterPreflight){throw 'M6_CI_CWD_TEST_REQUIRES_PREFLIGHT_ONLY：受控adapter只准在明確停止模式使用'}
}
Assert-CiCwdProbeTestMode -Mode $CiCwdProbeTestMode -StopAfterPreflight ([bool]$PreflightOnly)

. (Join-Path $PSScriptRoot 'gate-evidence.ps1')
# 不設定 onlyBatches（先移除 JAVA_TOOL_OPTIONS），default／legacy 皆為完整 suite。
Remove-Item Env:JAVA_TOOL_OPTIONS -ErrorAction SilentlyContinue
$repo=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
foreach($marker in 'build.gradle','settings.gradle'){if(-not(Test-Path -LiteralPath (Join-Path $repo $marker) -PathType Leaf)){throw "repo root 缺少 ${marker}：$repo"}}
# evidence 目錄必須在 repo 內、路徑無 reparse，且被 gitignore（不得落在 tracked tree）。
if(-not $EvidenceRoot){$EvidenceRoot=Join-Path $repo '.superpowers/verification'}
$EvidenceRoot=[IO.Path]::GetFullPath($EvidenceRoot)
if(-not $EvidenceRoot.StartsWith($repo+[IO.Path]::DirectorySeparatorChar,[StringComparison]::OrdinalIgnoreCase)){throw "evidence 目錄必須在 repo 內：$EvidenceRoot"}
$cursor=$EvidenceRoot
while($cursor){ if((Test-Path -LiteralPath $cursor) -and ((Get-Item -LiteralPath $cursor -Force).Attributes -band [IO.FileAttributes]::ReparsePoint)){throw "拒絕 reparse：$cursor"}; $parent=[IO.Path]::GetDirectoryName($cursor); if($parent -eq $cursor){break}; $cursor=$parent }
git -c "safe.directory=$repo" -C $repo check-ignore -q -- ([IO.Path]::GetRelativePath($repo,$EvidenceRoot).Replace('\','/')+'/x')
if($LASTEXITCODE -ne 0){throw "evidence 目錄未被 gitignore：$EvidenceRoot"}
if(-not(Test-Path -LiteralPath $EvidenceRoot)){New-Item -ItemType Directory -Path $EvidenceRoot | Out-Null}
$runRoot=Join-Path $EvidenceRoot ('run-all-'+[Guid]::NewGuid().ToString('N'))
New-Item -ItemType Directory -Path $runRoot | Out-Null
$log=Join-Path $runRoot 'console.log'
if(Test-Path -LiteralPath $log){throw "console log 已存在，禁止覆寫：$log"}
function Say([string]$text){ $text | Add-Content -LiteralPath $log -Encoding utf8; Write-Output $text }
$startHead=(git -c "safe.directory=$repo" -C $repo rev-parse HEAD).Trim()
Say "START $([DateTimeOffset]::Now.ToString('o')) HEAD=$startHead"
Say "STATUS $((@(git -c "safe.directory=$repo" -C $repo status --porcelain --untracked-files=no)) -join ' | ')"
Say "RUN_ROOT=$runRoot"
foreach($file in Get-ChildItem -LiteralPath $PSScriptRoot -File | Sort-Object Name){ Say "HARNESS $($file.Name) sha256=$((Get-FileHash -LiteralPath $file.FullName -Algorithm SHA256).Hash.ToLowerInvariant())" }
function Step([string]$name,[scriptblock]$body) {
    Say "BEGIN $name $([DateTimeOffset]::Now.ToString('o'))"
    try { & $body 2>&1 | ForEach-Object { Say "$_" }; Say "END $name exit=0 $([DateTimeOffset]::Now.ToString('o'))" }
    catch { Say "END $name FAIL $($_.Exception.Message)"; throw }
}
# root 名稱＝前綴＋32 位 GUID（＋副檔名）；本次 run root 內必須恰一個。
function One([string]$prefix,[string]$suffix=''){ $d=@(Get-ChildItem -LiteralPath $runRoot | Where-Object {$_.Name -match ('^'+[regex]::Escape($prefix)+'[0-9a-f]{32}'+[regex]::Escape($suffix)+'$')}); if($d.Count -ne 1){throw "root 必須恰一個：$prefix（$($d.Count)）"}; return $d[0].FullName }
function Read-Json([string]$path){return Get-Content -LiteralPath $path -Raw | ConvertFrom-Json -DateKind String}
function Hash([string]$path){return (Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash.ToLowerInvariant()}
# M7 T4 B2b-4（B2b3-M2）：summary step 唯讀重驗 m7-home-native step 留下的那一份 summary（恰一份、-RequireComplete；負控已在該 step 跑過，這裡不再跑），
# 回傳寫進 summary.json 的 m7HomeNative（路徑、SHA-256、86 列、172 phase、COMPLETE；T4B 起多 restart-close-unloaded-b 一列，T5-5 起多 corridor 族 10 列，T6-7a 起多 transfer 族 7 列，
# T7-4 起多 entry 族 1 列，M8 T13 起多 explore 族 13 列，M8 T14 起多 explore-trip 族 8 列）。
function Get-M7HomeNativeProof([string]$ExpectedHead) {
    $files=@(Get-ChildItem -LiteralPath $runRoot -File | Where-Object {$_.Name -cmatch '^m7-home-run-[0-9a-f]{12}\.json$'})
    if($files.Count -ne 1){throw "M7_HOME_RUNALL_SUMMARY：run root 必須恰一份 m7-home-run summary（$($files.Count)）"}
    $file=$files[0].FullName;$sha=Hash $file
    $verify=@(& (Join-Path $PSScriptRoot 'm7-home-probe.ps1') -VerifySummary $file -ExpectedHead $ExpectedHead -RequireComplete)
    $line=@($verify | Where-Object {"$_" -cmatch ('^M7_HOME_VERIFIED_COMPLETE PASS rows=86 phases=172 .* selection=all HEAD='+[regex]::Escape($ExpectedHead)+'（')})
    if($line.Count -ne 1){throw 'M7_HOME_RUNALL_NOT_COMPLETE：summary step 重驗沒有恰一行 86 列的 M7_HOME_VERIFIED_COMPLETE PASS'}
    $saved=Read-Json $file
    if((Hash $file) -cne $sha -or $saved.head -cne $ExpectedHead -or @($saved.rows).Count -ne 86 -or $saved.phaseCount -ne 172){throw 'M7_HOME_RUNALL_SUMMARY_CHANGED：重驗前後 summary 不同或內容不符'}
    return [ordered]@{summary=$file;sha256=$sha;rows=@($saved.rows).Count;phases=$saved.phaseCount;status='COMPLETE';verify="$($line[0])"}
}
function Assert-W10FullEvidence($Collapse,[string]$ExpectedHead) {
    # 獨立終局oracle：不呼producer/import helper，不以summary或validation的PASS代替原件。
    $w=$Collapse.w10
    if ($w.contract -cne 'w10-fixed-m5-full-v1' -or $w.parentRunId -cne $Collapse.runId -or $w.nonce -cnotmatch '^[0-9a-f]{32}-w10$' -or $w.nonce -ceq '625a9f816af14087bc50e66896bd137b-w10') { throw 'W10_FULL_CONTRACT' }
    $old=[IO.Path]::GetFullPath('C:/Users/Ben/Documents/minecraft QuantumChamber/.worktrees/m6-w10-m5-producer')
    $source=Join-Path $old "run/m5-collapse-$($w.nonce)"; $dest=Join-Path $repo "run/m5-collapse-$($w.nonce)"
    $sep=Join-Path $old ".superpowers/sdd/2026-10-01-m5-collapse-passage/collapse-$($w.nonce)"
    $dep=Join-Path $repo ".superpowers/sdd/2026-10-01-m5-collapse-passage/collapse-$($w.nonce)"
    if ($w.sourceRoot -cne $source -or $w.destRoot -cne $dest -or $w.sourceEvidence -cne $sep -or $w.destEvidence -cne $dep) { throw 'W10_FULL_ROOT' }
    foreach ($pair in @(@('bridge','bridge-import.json'),@('validation','automated-prestart.json'),@('result','bridge-result.json'))) {
        if ($w.($pair[0]) -cne (Join-Path $dep $pair[1])) { throw 'W10_FULL_PATH' }
    }
    foreach ($name in @('bridge','validation','result','provenance')) { if ((Hash $w.$name) -cne $w.($name+'Sha256').ToLowerInvariant()) { throw "W10_FULL_HASH：$name" } }
    $b=Read-Json $w.bridge; $v=Read-Json $w.validation; $r=Read-Json $w.result; $p=Read-Json $w.provenance
    $m=Read-Json (Join-Path $sep 'producer.json'); $a=Read-Json (Join-Path $dep 'resume-attempt.json')
    if ($m.status -cne 'HALT_ONLY' -or $m.completeChain -ne $false -or $m.nonce -cne $w.nonce -or $m.sourceRoot -cne $source -or $m.sourceEvidence -cne $sep -or $m.ownerCount -ne 0 -or $m.locksReleased -ne $true) { throw 'W10_FULL_PRODUCER' }
    if ($b.bridgeContract -cne $w.contract -or $b.status -cne 'IMPORTED_ONLY' -or $b.completeChain -ne $false -or $b.restartStarted -ne $false -or $b.nonce -cne $w.nonce -or $b.sourceRoot -cne $source -or $b.destRoot -cne $dest -or $b.sourceEvidence -cne $sep -or $b.destEvidence -cne $dep) { throw 'W10_FULL_BRIDGE' }
    if ($v.verificationKind -cne 'AUTOMATED_PRESTART' -or $v.status -cne 'PASS' -or $v.contract -cne $w.contract -or $v.parentRunId -cne $Collapse.runId -or $v.nonce -cne $w.nonce -or $v.sourceRoot -cne $source -or $v.destRoot -cne $dest -or $v.bridgeSha256 -cne $w.bridgeSha256 -or $v.provenancePath -cne $w.provenance -or $v.provenanceSha256 -cne $w.provenanceSha256) { throw 'W10_FULL_VALIDATION' }
    if ($a.status -cne 'ATTEMPT_RESERVED' -or $a.nonce -cne $w.nonce -or $a.bridgeSha256 -cne $w.bridgeSha256 -or $r.status -cne 'RESTART_ONLY_IMPORT' -or $r.bridgeContract -cne $w.contract -or $r.nonce -cne $w.nonce -or $r.sourceRoot -cne $source -or $r.destRoot -cne $dest -or $r.bridgeSha256 -cne $w.bridgeSha256 -or -not $r.sourceUnchanged -or $r.ownerCount -ne 0 -or -not $r.locksReleased) { throw 'W10_FULL_RESULT' }
    if ($p.contract -cne $w.contract -or $p.parentRunId -cne $Collapse.runId -or $p.nonce -cne $w.nonce -or $p.outerExit -ne 0 -or $p.timedOut -ne $false -or (Hash $p.processPath) -cne $p.processSha256.ToLowerInvariant()) { throw 'W10_FULL_PROVENANCE' }
    foreach ($kind in @('Roots','Evidence')) {
        $before=@($p.('before'+$kind)); $after=@($p.('after'+$kind)); $new=@($after | Where-Object { $_ -cnotin $before })
        if (@($before | Where-Object { $_ -cnotin $after }).Count -or $new.Count -ne 1 -or $new[0] -cne $w.nonce) { throw 'W10_FULL_FRESH_SET' }
    }
    $process=Read-Json $p.processPath
    if ($process.pid -le 0 -or $process.cwd -cne $old -or $process.outerExit -ne 0 -or $process.timedOut -ne $false -or $process.elapsedSeconds -gt 600 -or (Canon $process.beforeRoots) -cne (Canon $p.beforeRoots) -or (Canon $process.afterRoots) -cne (Canon $p.afterRoots) -or (Canon $process.beforeEvidence) -cne (Canon $p.beforeEvidence) -or (Canon $process.afterEvidence) -cne (Canon $p.afterEvidence)) { throw 'W10_FULL_PROCESS' }
    $manifestSha=Hash (Join-Path $sep 'producer.json')
    foreach ($obj in @($b,$v,$p)) { if ($obj.producerManifestSha256.ToLowerInvariant() -cne $manifestSha) { throw 'W10_FULL_MANIFEST_SHA' } }
    $fixed='a2d2b404329d2574469fca064a663e21fe89f333'
    $pin=$w.producerPin
    if ($pin.codeSha -cne $fixed -or $pin.tagTarget -cne $fixed -or $pin.tagObject -cne '15c2943ce37950f468b030c5d194485a328c1705' -or $pin.runnerSha256 -cne '6036C012B890080DFD15168B6E90D42856698B062BAA2405BBB44B38F3E7FE7E' -or $pin.runnerPatchSha256 -cne '54993C33BE32E74FEF571804C91E527C912C721440F8E7B17FEDD3115EA01670') { throw 'W10_FULL_PRODUCER_PIN' }
    foreach ($obj in @($b,$v,$r,$a,$p)) { if ((Canon $obj.producerPin) -cne (Canon $pin) -or (Canon $obj.consumerPin) -cne (Canon $w.consumerPin)) { throw 'W10_FULL_DUAL_PIN' } }
    if ((Canon $m.pin) -cne (Canon $pin) -or $w.consumerPin.codeSha -cne $ExpectedHead -or (Hash (Join-Path $PSScriptRoot 'm5-collapse-probe.ps1')) -cne $w.consumerPin.runnerSha256.ToLowerInvariant()) { throw 'W10_FULL_CONSUMER_PIN' }
    foreach ($project in @($old,$repo)) {
        $observedHead=(& git -C $project rev-parse HEAD).Trim(); if ($LASTEXITCODE) { throw 'W10_FULL_GIT' }
        $wanted=if ($project -ceq $old) { $fixed } else { $ExpectedHead }
        $wantedStatus=if ($project -ceq $old) { ' M scripts/verification/m5-collapse-probe.ps1' } else { '' }
        $status=@(& git -C $project status --porcelain --untracked-files=all)
        if ($LASTEXITCODE -or $observedHead -cne $wanted -or ($status -join "`n") -cne $wantedStatus) { throw 'W10_FULL_GIT' }
        $tag=(& git -C $project rev-parse m5).Trim(); if ($LASTEXITCODE -or $tag -cne $pin.tagObject) { throw 'W10_FULL_TAG' }
    }
    if ((Hash (Join-Path $old 'scripts/verification/m5-collapse-probe.ps1')) -cne $pin.runnerSha256.ToLowerInvariant()) { throw 'W10_FULL_RUNNER' }
    $oldDiff=@(& git -C $old diff --no-ext-diff --binary HEAD -- scripts/verification/m5-collapse-probe.ps1) -join "`n"
    if ($LASTEXITCODE -or [Convert]::ToHexString([Security.Cryptography.SHA256]::HashData([Text.Encoding]::UTF8.GetBytes($oldDiff))) -cne $pin.runnerPatchSha256) { throw 'W10_FULL_PATCH' }
    # 逐層唯讀枚舉source全集合，以及dest copied crash；consumer world在restart後可合法改變。
    $inventory=[Collections.Generic.Dictionary[string,object]]::new([StringComparer]::Ordinal)
    foreach ($area in @(@('root',$source,@('world','eula.txt','server.properties')),@('crash',(Join-Path $sep 'w10-crash'),@('')))) {
        foreach ($relative in $area[2]) {
            $pending=[Collections.Generic.Queue[string]]::new(); $pending.Enqueue((Join-Path $area[1] $relative))
            while ($pending.Count) {
                $path=$pending.Dequeue(); $cursor=$path
                while ($cursor) { $i=Get-Item -LiteralPath $cursor -Force; if ($i.Attributes -band [IO.FileAttributes]::ReparsePoint) { throw 'W10_FULL_REPARSE' }; $cursor=[IO.Path]::GetDirectoryName($cursor) }
                $item=Get-Item -LiteralPath $path -Force
                if ($item.PSIsContainer) { foreach ($child in Get-ChildItem -LiteralPath $path -Force) { $pending.Enqueue($child.FullName) }; continue }
                $key=$area[0]+'/'+[IO.Path]::GetRelativePath($area[1],$path); $inventory.Add($key,@{length=$item.Length;sha256=Hash $path})
            }
        }
    }
    foreach ($required in @('root/world\level.dat','root/world\session.lock','root/world\data\quantumchamber_sessions.dat','root/eula.txt','root/server.properties','crash/halt.json','crash/launcher.json','crash/receipt.nbt','crash/w10-batch.nbt')) { if (-not $inventory.ContainsKey($required)) { throw 'W10_FULL_MANDATORY' } }
    if (-not @($inventory.Keys | Where-Object { $_ -cmatch '^root/world\\playerdata\\.+\.dat$' }).Count) { throw 'W10_FULL_PLAYERDATA' }
    foreach ($files in @(@{rows=@($m.files)},@{rows=@($b.files)})) {
        $keys=@($files.rows | ForEach-Object { $_.area+'/'+$_.relative }); if ((($keys | Sort-Object) -join '|') -cne (($inventory.Keys | Sort-Object) -join '|')) { throw 'W10_FULL_FILE_SET' }
        foreach ($f in $files.rows) { $actual=$inventory[$f.area+'/'+$f.relative]; if ($actual.length -ne $f.length -or $actual.sha256 -cne $f.sha256.ToLowerInvariant()) { throw 'W10_FULL_SOURCE_SHA' } }
    }
    $crash=Join-Path $dep 'w10-crash'
    $copyQueue=[Collections.Generic.Queue[string]]::new();$copyQueue.Enqueue($crash);$copied=[Collections.Generic.List[object]]::new()
    while($copyQueue.Count){$path=$copyQueue.Dequeue();$cursor=$path;while($cursor){$i=Get-Item -LiteralPath $cursor -Force;if($i.Attributes -band [IO.FileAttributes]::ReparsePoint){throw 'W10_FULL_REPARSE'};$cursor=[IO.Path]::GetDirectoryName($cursor)};$item=Get-Item -LiteralPath $path -Force;if($item.PSIsContainer){foreach($child in Get-ChildItem -LiteralPath $path -Force){$copyQueue.Enqueue($child.FullName)}}else{$copied.Add($item)}}
    $wanted=@($m.files | Where-Object area -ceq 'crash')
    if ((@($copied | ForEach-Object { [IO.Path]::GetRelativePath($crash,$_.FullName) } | Sort-Object) -join '|') -cne (@($wanted.relative | Sort-Object) -join '|')) { throw 'W10_FULL_COPIED_SET' }
    foreach ($f in $wanted) { $path=Join-Path $crash $f.relative; if ((Get-Item -LiteralPath $path).Length -ne $f.length -or (Hash $path) -cne $f.sha256.ToLowerInvariant()) { throw 'W10_FULL_COPIED_SHA' } }
    $rows=@($Collapse.phases | Where-Object { $_.phase -cin @('w10-crash','w10-restart') })
    if ($rows.Count -ne 2 -or $rows[0].phase -cne 'w10-crash' -or $rows[1].phase -cne 'w10-restart' -or $rows[0].root -cne $source -or $rows[1].root -cne $dest -or $rows[0].codeSha -cne $fixed -or $rows[1].codeSha -cne $ExpectedHead -or -not $rows[0].javaStartTimeUtc -or -not $rows[1].javaStartTimeUtc -or "$($rows[0].javaPid)@$($rows[0].javaStartTimeUtc)" -ceq "$($rows[1].javaPid)@$($rows[1].javaStartTimeUtc)" -or $rows[0].startupNonce -ceq $rows[1].startupNonce) { throw 'W10_FULL_PHASE_PAIR' }
    for ($ix=0;$ix -lt 2;$ix++) {
        $row=$rows[$ix]; $phase=if ($ix -eq 0) { $r.producerPhase } else { $r.consumerPhase }; $evidence=if ($ix -eq 0) { Join-Path $sep 'w10-crash' } else { Join-Path $dep 'w10-restart' }
        $receipt=Join-Path $evidence $(if ($ix -eq 0) { 'halt.json' } else { 'final.json' }); $raw=Read-Json $receipt; $launcher=Read-Json (Join-Path $evidence 'launcher.json')
        if ($row.receipt -cne $receipt -or $row.nonce -cne $w.nonce -or $row.parentRunId -cne $Collapse.runId -or $row.runnerSha256 -cne $(if ($ix -eq 0) { $pin.runnerSha256 } else { $w.consumerPin.runnerSha256 }) -or (Canon $launcher) -cne (Canon $phase)) { throw 'W10_FULL_PHASE_ORIGINAL' }
        foreach ($field in $launcher.PSObject.Properties.Name) { if ((Canon $row.$field) -cne (Canon $launcher.$field)) { throw 'W10_FULL_ROW' } }
        if ($raw.root -cne $row.root -or $raw.nonce -cne $w.nonce -or $raw.pid -ne $row.javaPid -or $raw.startupNonce -cne $row.startupNonce -or (Hash $receipt) -cne $row.receiptSha256.ToLowerInvariant() -or (Canon $raw.phaseTable) -cne (Canon @($Collapse.phases.phase))) { throw 'W10_FULL_RECEIPT' }
        if ($ix -eq 0) { if ($raw.status -cne 'HALT' -or $raw.window -cne 'M4_RECEIPT_STEP' -or $row.javaExitCode -ne 77 -or $row.gradleExitCode -eq 0 -or $raw.hit -ne 1 -or @($raw.failures).Count -or $raw.crashPointFailure -cne 'none') { throw 'W10_FULL_HALT' } }
        elseif ($raw.status -cne 'PASS' -or $row.javaExitCode -ne 0 -or $row.gradleExitCode -ne 0 -or -not $raw.stopRequested -or -not $raw.stoppingSeen -or -not $raw.stoppedSeen) { throw 'W10_FULL_STOP' }
    }
    foreach ($projectRoot in @($source,$dest)) { foreach ($lockPath in Get-ChildItem -LiteralPath (Join-Path $projectRoot 'world') -Filter session.lock -Recurse -Force -File) { $handle=[IO.File]::Open($lockPath.FullName,[IO.FileMode]::Open,[IO.FileAccess]::Read,[IO.FileShare]::None); $handle.Dispose() } }
    $owners=@(Get-CimInstance Win32_Process -Filter "Name='java.exe' OR Name='javaw.exe'" | Where-Object { -not $_.CommandLine -or $_.CommandLine -notmatch 'org\.gradle\.launcher\.daemon\.bootstrap\.GradleDaemon' -or $_.CommandLine.Contains($old) -or $_.CommandLine.Contains($repo) })
    if ($owners.Count) { throw 'W10_FULL_OWNER' }
}
function Canon($value) {
    if($null -eq $value){return 'null'}
    if($value -is [System.Management.Automation.PSCustomObject]) {
        $names=@($value.PSObject.Properties.Name | Sort-Object)
        return '{'+(($names | ForEach-Object {'"'+$_+'":'+(Canon $value.$_)}) -join ',')+'}'
    }
    if($value -is [System.Collections.IList]){return '['+((@($value) | ForEach-Object {Canon $_}) -join ',')+']'}
    return ($value | ConvertTo-Json -Compress)
}
function Xml-Cases([string]$path){[xml]$x=Get-Content -LiteralPath $path -Raw;return @($x.SelectNodes('//testcase'))}
function Server-Pid([string]$gate) {
    $server=@(Read-Json (Join-Path $gate 'execution/processes.json') | Where-Object {$_.commandLine -match 'net.fabricmc.devlaunchinjector.Main'})
    if($server.Count -ne 1){throw "必須恰有一個 server JVM：$gate"}
    return $server[0]
}
function Receipts([string]$gate,$server,[string[]]$expected) {
    $dirs=@(Get-ChildItem -LiteralPath (Join-Path $gate 'execution') -Directory -Filter "m4-per-test-$($server.pid)-*")
    if($dirs.Count -ne 1){throw "per-test receipt 目錄必須恰一個：$gate"}
    $nonce=$dirs[0].Name.Substring(("m4-per-test-$($server.pid)-").Length)
    $finals=@(Get-ChildItem -LiteralPath $dirs[0].FullName -File -Filter '*.json' | Where-Object {$_.Name -notlike '*.before.json'})
    $befores=@(Get-ChildItem -LiteralPath $dirs[0].FullName -File -Filter '*.before.json')
    $names=@($finals | ForEach-Object {$_.BaseName} | Sort-Object)
    if(($names -join ',') -cne (($expected | Sort-Object) -join ',') -or $befores.Count -ne $expected.Count){throw "receipt 名稱集合不符：$gate"}
    $stdout=Read-GateRuntimeLog -Evidence (Join-Path $gate 'execution')
    foreach($file in $finals | Sort-Object Name) {
        $r=Read-Json $file.FullName
        $b=Read-Json (Join-Path $dirs[0].FullName ($file.BaseName+'.before.json'))
        if($r.testName -cne $file.BaseName -or $r.pid -ne $server.pid -or $r.startupNonce -ne $nonce -or $r.runtimeScope -ne 'testmod-present'){throw "receipt 身分不符：$($file.FullName)"}
        if((Canon $b.before) -cne (Canon $r.before) -or $b.status -ne 'BEFORE'){throw "before receipt 不一致：$($file.FullName)"}
        if($r.status -ne 'PASS' -or $r.snapshotExactUnchanged -ne $true -or $r.runtimeHandlesExactUnchanged -ne $true -or (Canon $r.before) -cne (Canon $r.after)){throw "receipt 非 exact PASS：$($file.FullName)"}
        if([regex]::Matches($stdout,"M4_PER_TEST_BEGIN name=$($file.BaseName) receipt=").Count -ne 1 -or [regex]::Matches($stdout,"M4_PER_TEST_END name=$($file.BaseName) status=PASS receipt=").Count -ne 1){throw "per-test log 不唯一：$($file.BaseName)"}
    }
    return $finals.Count
}

# 同一張表同時決定啟動前的真實 cwd 布局與最後的 CI 規則案例。
$ciCases=@(
    [pscustomobject]@{label='normal-drop-red';kind='normal-negative';step='確認 Windows 原生案例確實執行';platform='Windows';mutation='drop';expected='M4_NORMAL_XML_MISMATCH'},
    [pscustomobject]@{label='normal-wrong-scope-red';kind='normal-negative';step='確認 Windows 原生案例確實執行';platform='Windows';mutation='wrong-scope';expected='M4_NORMAL_XML_MISMATCH'},
    [pscustomobject]@{label='win-green';kind='legacy';step='確認 Windows 原生案例確實執行';platform='Windows';mutation='none';expected=''},
    [pscustomobject]@{label='ubuntu-green';kind='legacy';step='確認非 Windows 跨平台案例確實執行';platform='Ubuntu';mutation='none';expected=''},
    [pscustomobject]@{label='windows-m6-green';kind='m6';step='確認 Windows M6 精確集合與隔離';platform='Windows';mutation='none';expected=''},
    [pscustomobject]@{label='ubuntu-m6-green';kind='m6';step='確認 Ubuntu M6 精確集合與隔離';platform='Ubuntu';mutation='none';expected=''},
    [pscustomobject]@{label='main-missing-receipt-red';kind='main-negative';step='確認 Windows M6 精確集合與隔離';platform='Windows';mutation='missing-receipt';expected='M6_MAIN_RECEIPT_MISSING'},
    [pscustomobject]@{label='main-wrong-head-red';kind='main-negative';step='確認 Windows M6 精確集合與隔離';platform='Windows';mutation='wrong-head';expected='M6_MAIN_HEAD_MISMATCH'},
    [pscustomobject]@{label='main-gametest-red';kind='main-negative';step='確認 Windows M6 精確集合與隔離';platform='Windows';mutation='gametest';expected='M6_MAIN_SCOPE_MISMATCH'},
    [pscustomobject]@{label='main-testmod-red';kind='main-negative';step='確認 Windows M6 精確集合與隔離';platform='Windows';mutation='testmod';expected='M6_MAIN_TESTMOD_LEAK'},
    [pscustomobject]@{label='main-stop-red';kind='main-negative';step='確認 Windows M6 精確集合與隔離';platform='Windows';mutation='stop';expected='M6_MAIN_STOP_MISMATCH'},
    [pscustomobject]@{label='main-restore-red';kind='main-negative';step='確認 Windows M6 精確集合與隔離';platform='Windows';mutation='restore';expected='M6_MAIN_RESTORE_MISMATCH'},
    [pscustomobject]@{label='main-missing-evidence-red';kind='main-negative';step='確認 Windows M6 精確集合與隔離';platform='Windows';mutation='missing-evidence';expected='M6_MAIN_EVIDENCE_MISSING'}
)
$ciCases += [pscustomobject]@{label='native-green';kind='native';step='確認 Windows M6 原生鏈精確收據';platform='Windows';mutation='none';expected=''}
foreach($mutation in @('mode','schema','chain','phase','receipt','restore','hash')) {
    $expected=switch($mutation){ 'phase' {'M6_SAVED_RECEIPT_IDENTITY'} 'receipt' {'M6_SAVED_RECEIPT_IDENTITY'} 'restore' {'M6_SAVED_PRESERVATION'} 'hash' {'M6_SAVED_RECEIPT_HASH'} default {'M6_SAVED_MANIFEST'} }
    $ciCases += [pscustomobject]@{label="native-$mutation-red";kind='native-negative';step='確認 Windows M6 原生鏈精確收據';platform='Windows';mutation=$mutation;expected=$expected}
}
function Assert-CiCwdStartable {
    # cwd-map- 與 run-all- 等長；兄弟 root 的真實字元／layout 完全相同，不混入 One() 的結果。
    $layout=Join-Path $EvidenceRoot ('cwd-map-'+[guid]::NewGuid().ToString('N'))
    $rows=[Collections.Generic.List[object]]::new()
    $failure=$null
    try {
        foreach($case in $ciCases){
            $cwd=Join-Path $layout ("ci-$($case.label)-$([guid]::NewGuid().ToString('N'))/fixture")
            New-Item -ItemType Directory -Path $cwd | Out-Null
            $row=[ordered]@{label=$case.label;cwd=$cwd;requestedWorkingDirectory=$cwd;effectiveWorkingDirectory=$cwd;testMode=$CiCwdProbeTestMode;effectiveCwdExisted=$null;characters=$cwd.Length;fileName='pwsh';arguments=@('-NoProfile','-NonInteractive','-Command','exit 0');started=$false;pid=$null;exitCode=$null;nativeErrorCode=$null;timedOut=$false;stdout='';stderr='';error=$null}
            $rows.Add($row)
            $process=$null
            try {
                $info=[Diagnostics.ProcessStartInfo]::new('pwsh')
                foreach($argument in $row.arguments){$info.ArgumentList.Add($argument)}
                $info.Environment['GITHUB_SHA']=$startHead
                $info.WorkingDirectory=$cwd;$info.UseShellExecute=$false;$info.RedirectStandardOutput=$true;$info.RedirectStandardError=$true
                # 受控transport仍是真Process.Start；只有PreflightOnly允許改effective cwd。
                if($CiCwdProbeTestMode -eq 'RootSuccess'){
                    $info.WorkingDirectory=[IO.Path]::GetPathRoot($repo)
                    if(-not(Test-Path -LiteralPath $info.WorkingDirectory -PathType Container)){throw 'M6_CI_CWD_TEST_ROOT_UNAVAILABLE'}
                } elseif($CiCwdProbeTestMode -eq 'StartFailure'){
                    $info.WorkingDirectory=Join-Path $runRoot ('intentionally-absent-'+[guid]::NewGuid().ToString('N'))
                    if(Test-Path -LiteralPath $info.WorkingDirectory){throw 'M6_CI_CWD_TEST_TARGET_EXISTS'}
                }
                $row.effectiveWorkingDirectory=$info.WorkingDirectory
                $row.effectiveCwdExisted=Test-Path -LiteralPath $info.WorkingDirectory -PathType Container
                $process=[Diagnostics.Process]::Start($info)
                $row.started=$true;$row.pid=$process.Id
                $stdout=$process.StandardOutput.ReadToEndAsync();$stderr=$process.StandardError.ReadToEndAsync()
                if(-not $process.WaitForExit(10000)){
                    $row.timedOut=$true
                    # 此 handle 只屬於本次 exit 0 的 process-only 子程序，沒有 Java／世界操作。
                    $process.Kill();$process.WaitForExit()
                    throw 'M6_CI_CWD_UNSUPPORTED：process-only 子程序超過10秒'
                }
                $row.exitCode=$process.ExitCode;$row.stdout=$stdout.GetAwaiter().GetResult();$row.stderr=$stderr.GetAwaiter().GetResult()
                if($row.exitCode -ne 0){throw "M6_CI_CWD_UNSUPPORTED：process-only exit=$($row.exitCode)"}
            } catch {
                $exception=$_.Exception
                while($exception.InnerException){$exception=$exception.InnerException}
                if($exception -is [ComponentModel.Win32Exception]){$row.nativeErrorCode=$exception.NativeErrorCode}
                $row.error=$_.Exception.Message
                throw "M6_CI_CWD_UNSUPPORTED：label=$($case.label) requestedCwd=$cwd effectiveCwd=$($row.effectiveWorkingDirectory) native=$($row.nativeErrorCode) error=$($row.error)"
            } finally {if($process){$process.Dispose()}}
        }
    } catch {$failure=$_.Exception.Message}
    [ordered]@{status=$(if($failure){'FAIL'}else{'PASS'});head=$startHead;testMode=$CiCwdProbeTestMode;layoutEvidence=$(if($CiCwdProbeTestMode -eq 'None'){'REAL_PROJECTED_CWD'}else{'CONTROLLED_TRANSPORT_ONLY'});layoutRoot=$layout;expectedLabels=@($ciCases.label);worldOperations=@();gradleStarted=$false;rows=@($rows.ToArray());failure=$failure} |
        ConvertTo-Json -Depth 8 | Set-Content -LiteralPath (Join-Path $runRoot 'ci-cwd-preflight.json') -Encoding utf8
    if($failure){throw $failure}
    Say "CI_CWD_PREFLIGHT PASS cases=$($rows.Count) LAYOUT=$layout"
}
Assert-CiCwdStartable
Step 'w10-preflight' { & (Join-Path $PSScriptRoot 'm5-collapse-probe.ps1') -Only w10 -PreflightOnly -Gradle $Gradle }
if($PreflightOnly){Say "END PREFLIGHT exit=0 HEAD=$startHead";return}

$gates=Join-Path $PSScriptRoot 'gates.ps1'
# M7 GameTest 段名（使用者 2026-11-25「拆成兩段」）：段名與類別只在 m7-inventory.json 的 gametestSegments；Main 必須存在（含 JUnit 與 JAR）。
$m7GameSegments=@((Read-Json (Join-Path $PSScriptRoot 'm7-inventory.json')).gametestSegments.PSObject.Properties.Name)
if('Main' -cnotin $m7GameSegments){throw 'M7_SEGMENT_TABLE：gametestSegments 必須有 Main'}
function M7-SegmentRoot([string]$Segment){ if($Segment -ceq 'Main'){return 'm7'}; return 'm7-'+$Segment.ToLowerInvariant() }
Step 'full' { & $gates -Mode Full -Label full -EvidenceRoot $runRoot -Gradle $Gradle }
Step 'm4-normal' { & $gates -Mode M4NormalGameTest -Label m4-normal -EvidenceRoot $runRoot -Gradle $Gradle }
Step 'legacy' { & $gates -Mode Legacy -Label legacy -EvidenceRoot $runRoot -Gradle $Gradle }
Step 'm5-gametest' { & $gates -Mode M5GameTest -Label m5-gametest -EvidenceRoot $runRoot -Gradle $Gradle }
Step 'm6-oracle-and-safety' {
    & (Join-Path $PSScriptRoot 'm6-ci-gametest.ps1') -Platform Windows -SelfTest -OutputRoot (Join-Path $runRoot 'm6-oracle-selftest')
    foreach($case in @('move-fresh','owned-root','optional-probe-properties','ci-cwd-preflight')){& (Join-Path $PSScriptRoot 'm6-harness-safety-check.ps1') -Case $case -Label "full-$case"}
}
Step 'm6-gametest' { & $gates -Mode M6GameTest -Label m6-gametest -EvidenceRoot $runRoot -Gradle $Gradle }
# 使用者 2026-11-25 裁示「拆成兩段」：M7 GameTest 依 m7-inventory.json gametestSegments 的順序逐段執行（各自 Gradle 呼叫、root、600 秒／idle 90 秒）。
# Main 的 step 與 root 維持 m7-home／m7（另含非規模 JUnit 與兩 JAR），其他段是 m7-<段名小寫>；summary step 核對各段聯集恰為全部 M7 GameTest。
foreach($m7Segment in $m7GameSegments){
    $m7Root=Join-Path $runRoot (M7-SegmentRoot $m7Segment)
    Step $(if($m7Segment -ceq 'Main'){'m7-home'}else{'m7-'+$m7Segment.ToLowerInvariant()}) {
        & (Join-Path $PSScriptRoot 'm7-ci-gametest.ps1') -Platform Windows -Segment $m7Segment -Gradle $Gradle -OutputRoot $m7Root -ExpectedHead $startHead
        & (Join-Path $PSScriptRoot 'm7-ci-gametest.ps1') -Platform Windows -Segment $m7Segment -VerifyOnly -SelfTest -OutputRoot $m7Root -ExpectedHead $startHead
    }
}
# M7 T4 B2b-5（使用者 2026-11-18 裁示「規模測試獨立一段」）：M7HomeHistoryScaleTest 不在 m7-home 內，緊接著以自己的 Gradle 呼叫（總時限 600 秒、idle 90 秒）與 root 執行並自測。
Step 'm7-scale' {
    & (Join-Path $PSScriptRoot 'm7-ci-gametest.ps1') -Platform Windows -Segment Scale -Gradle $Gradle -OutputRoot (Join-Path $runRoot 'm7-scale') -ExpectedHead $startHead
    & (Join-Path $PSScriptRoot 'm7-ci-gametest.ps1') -Platform Windows -Segment Scale -VerifyOnly -SelfTest -OutputRoot (Join-Path $runRoot 'm7-scale') -ExpectedHead $startHead
}
Step 'main' { & (Join-Path $PSScriptRoot 'm6-ci-main-only.ps1') -EvidenceRoot $runRoot -Gradle $Gradle -ExpectedHead $startHead }
Step 'main-oracle' {
    $main=One 'gate-main-only-'
    Write-Output "MAIN_GATE=$main"
    & (Join-Path $PSScriptRoot 'm6-ci-main-only.ps1') -VerifyOnly -Receipt (Join-Path $runRoot 'main-ci-receipt.json') -ExpectedHead $startHead | Out-Null
    Write-Output "MAIN_ORACLE=$(Join-Path $main 'main-only-oracle.json')"
}
Step 'm3' { & $gates -Mode M3 -Label m3 -EvidenceRoot $runRoot -Gradle $Gradle }
# M9 Step0b：先跑 readback-fault 當次日誌的合成跨日正例與負控（不啟動 Gradle），再跑 25 個 phase。
Step 'recovery' {
    & (Join-Path $PSScriptRoot 'm4-recovery-probe.ps1') -SelfTest -EvidenceRoot $runRoot -Gradle $Gradle
    & (Join-Path $PSScriptRoot 'm4-recovery-probe.ps1') -EvidenceRoot $runRoot -Gradle $Gradle
}
Step 'm5-collapse' { & (Join-Path $PSScriptRoot 'm5-collapse-probe.ps1') -EvidenceRoot $runRoot -Gradle $Gradle }
Step 'm6-native' { & (Join-Path $PSScriptRoot 'm6-universe-probe.ps1') -AllEnabled -EvidenceRoot $runRoot -Gradle $Gradle }
# M7 T4 B2b-3：Windows 原生 M7 回程終局跨 JVM 鏈，完整 86 列（T4B 起 47 列，T5-5 起多 corridor 族 10 列，T6-7a 起多 transfer 族 7 列，T7-4 起多 entry 族 1 列，M8 T13 起多 explore 族 13 列，M8 T14 起多 explore-trip 族 8 列）一次跑完；
# 唯一一份 summary 必須是 T4 完整 PASS
# （-RequireComplete：分片 PASS 不算），並跑全部負控。
Step 'm7-home-native' {
    & (Join-Path $PSScriptRoot 'm7-home-probe.ps1') -EvidenceRoot $runRoot -Gradle $Gradle
    $m7Summaries=@(Get-ChildItem -LiteralPath $runRoot -File | Where-Object {$_.Name -cmatch '^m7-home-run-[0-9a-f]{12}\.json$'})
    if($m7Summaries.Count -ne 1){throw "M7_HOME_RUNALL_SUMMARY：run root 必須恰一份 m7-home-run summary（$($m7Summaries.Count)）"}
    $m7Verify=@(& (Join-Path $PSScriptRoot 'm7-home-probe.ps1') -VerifySummary $m7Summaries[0].FullName -ExpectedHead $startHead -RequireComplete -SelfTest)
    $m7Verify
    if(@($m7Verify | Where-Object {"$_" -cmatch ('^M7_HOME_VERIFIED_COMPLETE PASS rows=86 phases=172 .* selection=all HEAD='+[regex]::Escape($startHead)+'（')}).Count -ne 1){throw 'M7_HOME_RUNALL_NOT_COMPLETE：沒有恰一行 86 列的 M7_HOME_VERIFIED_COMPLETE PASS'}
}
Step 'ci-rule' {
    $normal=One 'gate-m4-normal-'; $full=One 'gate-full-'; $m5=One 'gate-m5-gametest-'
    $xml=Join-Path $full 'result-build/gametest-results.xml'; $junit=Join-Path $full 'result-build/test-results/test'
    $normalXml=Join-Path $normal 'result-build/gametest-m4-normal-results.xml'; $m5Xml=Join-Path $m5 'result-build/gametest-m5-results.xml'
    $workflow=Join-Path $repo '.github/workflows/build.yml'; $src=Join-Path $repo 'src/testmod/java'
    $check=Join-Path $PSScriptRoot 'ci-rule-check.ps1'
    $m6=One 'gate-m6-gametest-'
    $m6Arguments=@{M6GameTestXml=(Join-Path $m6 'result-build/gametest-m6-results.xml');M6RuntimeLog=(Join-Path $m6 'execution/runtime-logs/latest.log');M6RuntimeRoot=(Join-Path $m6 'world-fresh/..');M6Artifacts=@(Get-ChildItem -LiteralPath (Join-Path $full 'result-build/libs') -File -Filter '*.jar' | ForEach-Object FullName)}
    foreach($case in $ciCases){
        $arguments=@{Label=$case.label;Workflow=$workflow;Step=$case.step;GameTestXml=$xml;M5GameTestXml=$m5Xml;M4NormalGameTestXml=$normalXml;JUnitDir=$junit;SourceRoot=$src;EvidenceRoot=$runRoot}
        if($case.kind -cin @('m6','main-negative')){
            foreach($key in $m6Arguments.Keys){$arguments[$key]=$m6Arguments[$key]}
            if($case.platform -ceq 'Windows'){$arguments.MainReceipt=Join-Path $runRoot 'main-ci-receipt.json'}
        }
        if($case.kind -ceq 'normal-negative'){$arguments.Mutation=$case.mutation;$arguments.MutationXml='normal';$arguments.MutationTarget='m4candidatedoorgametests.native_selection_all_25_cells_first_wins_and_measured_freeze_windows'}
        if($case.kind -ceq 'main-negative'){$arguments.MainMutation=$case.mutation}
        if($case.kind -cin @('native','native-negative')){$arguments.M6NativeSummary=One 'm6-native-run-' '.json';$arguments.NativeMutation=$case.mutation}
        & $check @arguments
        $r=Read-Json (Join-Path (One "ci-$($case.label)-") 'result.json')
        if($case.kind -ceq 'normal-negative'){
            if($r.verdict -cne 'FAIL' -or $r.mutation -cne $case.mutation -or -not $r.output.Contains($case.expected)){throw 'normal CI反例未具名拒絕'}
        } elseif($case.kind -ceq 'native-negative'){
            if($r.verdict -cne 'FAIL' -or $r.nativeMutation -cne $case.mutation -or -not $r.output.Contains($case.expected)){throw 'Native CI反例未具名拒絕'}
        } elseif($case.kind -ceq 'main-negative'){
            if($r.verdict -cne 'FAIL' -or $r.mainMutation -cne $case.mutation -or -not $r.output.Contains($case.expected)){throw "Main CI反例未具名拒絕：$($case.mutation)"}
        } else {
            if($r.verdict -cne 'PASS' -or $r.head -cne $startHead -or $r.mutation -cne 'none' -or $r.sourceMutation -cne 'none'){throw "CI規則未原樣通過：$($case.label)"}
            if($case.kind -ceq 'm6' -and $case.platform -ceq 'Windows' -and ($r.mainMutation -cne 'none' -or -not $r.mainReceiptSha256)){throw 'M6 CI規則缺少正式Main receipt'}
        }
    }
}
Step 'summary' {
    # 唯讀：只讀本次 run root 的原始 XML／receipt／JAR／oracle／CI 結果，任何不符直接 throw；不改寫任何 gate root。
    $head=(git -c "safe.directory=$repo" -C $repo rev-parse HEAD).Trim()
    if($head -cne $startHead){throw "HEAD 在執行期間改變：$startHead -> $head"}
    $normal=One 'gate-m4-normal-'; $full=One 'gate-full-'; $legacy=One 'gate-legacy-'; $m5=One 'gate-m5-gametest-'; $m6=One 'gate-m6-gametest-'; $main=One 'gate-main-only-'; $m3=One 'gate-m3-'; $recoveryFile=One 'recovery-run-' '.json'; $collapseFile=One 'collapse-run-' '.json'
    foreach($gate in @([pscustomobject]@{root=$full;mode='Full'},[pscustomobject]@{root=$normal;mode='M4NormalGameTest'},[pscustomobject]@{root=$legacy;mode='Legacy'},[pscustomobject]@{root=$m5;mode='M5GameTest'},[pscustomobject]@{root=$m6;mode='M6GameTest'},[pscustomobject]@{root=$main;mode='Main'},[pscustomobject]@{root=$m3;mode='M3'})) {
        $g=Read-Json (Join-Path $gate.root 'gate.json'); if($g.status -ne 'PASS' -or $g.mode -ne $gate.mode){throw "gate 狀態不符：$($gate.root)"}
    }
    foreach($swap in @([pscustomobject]@{root=$full;tag='world'},[pscustomobject]@{root=$normal;tag='world'},[pscustomobject]@{root=$legacy;tag='world'},[pscustomobject]@{root=$m5;tag='world'},[pscustomobject]@{root=$m6;tag='world'},[pscustomobject]@{root=$main;tag='server'})) {
        $r=Read-Json (Join-Path $swap.root "$($swap.tag)-restore.json"); if(-not $r.exactRestored -or $r.deleted){throw "restore 不符：$($swap.root)"}
    }
    foreach($runtimeGate in @($full,$normal,$legacy,$m5,$m6,$main)){Read-GateRuntimeLog -Evidence (Join-Path $runtimeGate 'execution') | Out-Null}
    $normalExec=Read-Json (Join-Path $normal 'execution/execution.json'); $fullExec=Read-Json (Join-Path $full 'execution/execution.json'); $legacyExec=Read-Json (Join-Path $legacy 'execution/execution.json'); $m5Exec=Read-Json (Join-Path $m5 'execution/execution.json')
    if($normalExec.exitCode -ne 0 -or $fullExec.exitCode -ne 0 -or $legacyExec.exitCode -ne 0 -or $m5Exec.exitCode -ne 0){throw 'gate exit 非0'}
    if($normalExec.command -notmatch '"runGameTestM4Normal" "--rerun-tasks"' -or $fullExec.command -notmatch '"clean" "test" "runGameTest" "build" "--rerun-tasks"' -or $legacyExec.command -notmatch '"runGameTestLegacy" "--rerun-tasks"' -or $m5Exec.command -notmatch '"runGameTestM5" "--rerun-tasks"'){throw 'gate 指令不符'}
    # 1. GameTest XML：全部 case 無 failure／error／skipped，名稱唯一。
    $defaultXml=Join-Path $full 'result-build/gametest-results.xml'; $legacyXml=Join-Path $legacy 'result-build/gametest-legacy-results.xml'; $normalXml=Join-Path $normal 'result-build/gametest-m4-normal-results.xml'; $m5Xml=Join-Path $m5 'result-build/gametest-m5-results.xml'
    $normalCases=@(Xml-Cases $normalXml); $defaultCases=@(Xml-Cases $defaultXml); $legacyCases=@(Xml-Cases $legacyXml); $m5Cases=@(Xml-Cases $m5Xml)
    $m6Xml=Join-Path $m6 'result-build/gametest-m6-results.xml';$m6Cases=@(Xml-Cases $m6Xml)
    $m6Exec=Read-Json (Join-Path $m6 'execution/execution.json')
    if($m6Exec.configuredTimeoutSeconds -ne 180 -or $m6Exec.configuredIdleSeconds -ne 90){throw 'M6_PHASE_BUDGET_MISMATCH：必須180秒／idle90秒'}
    if($m6Exec.exitCode -ne 0 -or $m6Exec.command -notmatch '"runGameTestM6" "--rerun-tasks"'){throw 'M6 gate 指令或 exit 不符'}
    $bad=@($defaultCases+$normalCases+$legacyCases+$m5Cases+$m6Cases | Where-Object {$_.SelectSingleNode('failure') -or $_.SelectSingleNode('error') -or $_.SelectSingleNode('skipped')})
    if($normalCases.Count -ne 13 -or $defaultCases.Count -eq 0 -or $legacyCases.Count -eq 0 -or $m5Cases.Count -eq 0 -or $m6Cases.Count -eq 0 -or $bad.Count -ne 0){throw "GameTest XML 不符：default=$($defaultCases.Count) legacy=$($legacyCases.Count) m5=$($m5Cases.Count) bad=$($bad.Count)"}
    if(@($defaultCases | ForEach-Object name | Sort-Object -Unique).Count -ne $defaultCases.Count -or @($m5Cases | ForEach-Object name | Sort-Object -Unique).Count -ne $m5Cases.Count){throw 'default／M5 XML case 名稱不唯一'}
    $windowsCases=@($defaultCases | Where-Object {$_.name -like '*_windows'}).Count
    # 1b. batch 前綴矩陣（plan 決策 6）：三個 GameTest gate 各自核對過 XML 等於原始碼中屬於該 run 的宣告；這裡確認完整 suite（沒有 onlyBatches）與數量。
    $scopes=[ordered]@{}
    foreach($s in @([pscustomobject]@{root=$full;scope='default';count=$defaultCases.Count},[pscustomobject]@{root=$normal;scope='normal';count=$normalCases.Count},[pscustomobject]@{root=$legacy;scope='legacy';count=$legacyCases.Count},[pscustomobject]@{root=$m5;scope='m5';count=$m5Cases.Count},[pscustomobject]@{root=$m6;scope='m6';count=$m6Cases.Count})) {
        $r=Read-Json (Join-Path $s.root 'scope.json')
        if($r.status -ne 'PASS' -or $r.scope -cne $s.scope -or @($r.onlyBatches).Count -ne 0 -or $r.actual -ne $s.count -or $r.expected -ne $s.count){throw "batch 範圍不符：$($s.scope)"}
        $scopes[$s.scope]=$r.expected
    }
    $m6Oracle=Read-Json (Join-Path $m6 'm6-summary.json')
    if($m6Oracle.status -ne 'PASS' -or $m6Oracle.head -cne $head -or $m6Oracle.runtimeScope -ne 'testmod-present' -or $m6Oracle.boundaryReceipts -ne 0 -or $m6Oracle.m5SuiteEnds -ne 0 -or $m6Oracle.pacing.waited -le 0 -or $m6Oracle.pacing.tps -gt 100.0 -or $m6Oracle.xmlSha256.ToLowerInvariant() -cne (Hash $m6Xml)){throw 'M6 oracle 不是同 HEAD 完整 PASS'}
    $m6Scope=Read-Json (Join-Path $m6 'scope.json')
    $identities=@($m6Cases | ForEach-Object {$_.classname+'|'+$_.name} | Sort-Object)
    if(($identities -join ',') -cne ((@($m6Scope.expectedCases)|Sort-Object) -join ',') -or $m6Scope.head -cne $head){throw 'M6_SCOPE_MISMATCH：summary exact 集合／HEAD 不符'}
    # 1c. M5 run 的 oracle：沒有 M4 boundary receipt，每個 M5 test 的 catalog 增量與 suite 結束時的 catalog 都已核對。
    $m5Oracle=Read-Json (Join-Path $m5 'm5-oracle.json')
    if($m5Oracle.status -ne 'PASS' -or $m5Oracle.boundaryReceipts -ne 0 -or $m5Oracle.tests -ne $m5Cases.Count -or @($m5Oracle.deltas).Count -ne $m5Cases.Count -or $null -eq $m5Oracle.suiteEnd -or $m5Oracle.suiteEnd.records -ne $m5Oracle.finalRecordCount){throw 'M5 oracle 不是完整 PASS'}
    # 2. per-test Universe probe receipts：每個呼叫 M4PerTestUniverseProbe.begin 的 GameTest 都有 exact PASS receipt。
    $pattern='(?s)@GameTest\((?<a>[^)]*)\)\s+public void (?<name>\w+)\(TestContext context\)\s*\{\s*(?<gate>if\(!Platform\.isWindows\(\)\)\s*\{[^{}]*\}\s*)?M4PerTestUniverseProbe\.begin\(context,"(?<begin>\w+)"\);'
    $tests=@(); $beginCalls=0
    foreach($file in Get-ChildItem -LiteralPath (Join-Path $repo 'src/testmod/java') -Recurse -File -Filter '*.java') {
        $source=Get-Content -LiteralPath $file.FullName -Raw
        $beginCalls+=([regex]::Matches($source,'M4PerTestUniverseProbe\.begin\(')).Count
        foreach($m in [regex]::Matches($source,$pattern)) {
            if($m.Groups['name'].Value -cne $m.Groups['begin'].Value){throw "begin 名稱不符：$($m.Groups['name'].Value)"}
            if($m.Groups['gate'].Success -and $m.Groups['gate'].Value -notmatch 'context\.complete\(\)|platformSkip\(context'){throw "平台 gate 不是單純略過：$($m.Groups['name'].Value)"}
            $tests+=[pscustomobject]@{class=$file.BaseName;name=$m.Groups['name'].Value;normal=($m.Groups['a'].Value -match 'batchId="m4_normal_');legacy=($m.Groups['a'].Value -match 'batchId="m4_legacy_runtime"')}
        }
    }
    if($tests.Count -eq 0 -or $tests.Count -ne $beginCalls){throw "per-test begin 呼叫 $beginCalls 個，可解析的宣告 $($tests.Count) 個"}
    $defaultNames=@($tests | Where-Object {-not $_.legacy -and -not $_.normal} | ForEach-Object name | Sort-Object)
    $legacyNames=@($tests | Where-Object {$_.legacy} | ForEach-Object name | Sort-Object)
    $normalNames=@($tests | Where-Object {$_.normal} | ForEach-Object name | Sort-Object)
    foreach($t in @($tests | Where-Object {$_.normal})){if(@($normalCases | Where-Object {$_.name -ceq ($t.class.ToLowerInvariant()+'.'+$t.name)}).Count -ne 1){throw "normal XML 缺 $($t.name)"}}
    $normalReceipts=Receipts $normal (Server-Pid $normal) $normalNames

    foreach($t in @($tests | Where-Object {-not $_.legacy -and -not $_.normal})){if(@($defaultCases | Where-Object {$_.name -eq ($t.class.ToLowerInvariant()+'.'+$t.name)}).Count -ne 1){throw "default XML 缺 $($t.name)"}}
    foreach($t in @($tests | Where-Object {$_.legacy})){if(@($legacyCases | Where-Object {$_.name -eq ($t.class.ToLowerInvariant()+'.'+$t.name)}).Count -ne 1){throw "legacy XML 缺 $($t.name)"}}
    $fullReceipts=Receipts $full (Server-Pid $full) $defaultNames
    $legacyReceipts=Receipts $legacy (Server-Pid $legacy) $legacyNames
    # 3. JUnit：0 failure／error；skip 只允許 NonWindowsPlayerCheckpointStoreTest；Windows checkpoint 三個 class 必須實際執行。
    $junit=@(); $skips=@(); $failures=0; $errors=0
    foreach($file in Get-ChildItem -LiteralPath (Join-Path $full 'result-build/test-results/test') -Filter 'TEST-*.xml') {
        [xml]$x=Get-Content -LiteralPath $file.FullName -Raw
        $failures+=[int]$x.testsuite.failures; $errors+=[int]$x.testsuite.errors
        $junit+=[pscustomobject]@{class=$x.testsuite.name;tests=[int]$x.testsuite.tests;skipped=[int]$x.testsuite.skipped}
        foreach($case in $x.SelectNodes('//testcase')){if($case.SelectSingleNode('skipped')){$skips+=[pscustomobject]@{class=$case.classname;name=$case.name}}}
    }
    $junitTotal=($junit | Measure-Object tests -Sum).Sum; $junitSkipped=($junit | Measure-Object skipped -Sum).Sum
    if($junit.Count -eq 0 -or $failures -ne 0 -or $errors -ne 0){throw "JUnit failures=$failures errors=$errors"}
    if($skips.Count -ne $junitSkipped -or @($skips | Where-Object {$_.class -ne 'dev.quantumchamber.persistence.NonWindowsPlayerCheckpointStoreTest'}).Count -ne 0){throw 'JUnit skip 只允許 NonWindowsPlayerCheckpointStoreTest'}
    $windowsClasses=@('dev.quantumchamber.persistence.WindowsPlayerCheckpointVerifierTest','dev.quantumchamber.persistence.PlayerCheckpointStoreTest','dev.quantumchamber.persistence.PlayerRecoveryCheckpointTest')
    $windows=@($junit | Where-Object {$_.class -in $windowsClasses})
    $windowsTests=($windows | Measure-Object tests -Sum).Sum
    if($windows.Count -ne 3 -or ($windows | Measure-Object skipped -Sum).Sum -ne 0){throw 'Windows checkpoint 三個 test class 必須實際執行'}
    # 4. JAR：testmod／gametest／probe 命中為0（production compat/ModPresenceProbe 為已知合法）。
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $testPaths=@(Get-ChildItem -LiteralPath (Join-Path $repo 'src/testmod/java') -Recurse -File -Filter '*.java' | ForEach-Object {[IO.Path]::GetRelativePath((Join-Path $repo 'src/testmod/java'),$_.FullName).Replace('\','/').Replace('.java','')})
    $allowedProbe=@('dev/quantumchamber/compat/ModPresenceProbe.class','dev/quantumchamber/compat/ModPresenceProbe.java')
    $jars=@()
    foreach($file in Get-ChildItem -LiteralPath (Join-Path $full 'result-build/libs') -File -Filter '*.jar') {
        $zip=[IO.Compression.ZipFile]::OpenRead($file.FullName)
        try {
            $entries=@($zip.Entries.FullName | Sort-Object); $hits=@(); $probeHits=@()
            # clientProbe 的資源檔名同為 fabric.mod.json；只查 mod 身分與 entrypoint 欄位，不掃任意資源全文。
            $manifestEntry=$zip.GetEntry('fabric.mod.json')
            if($manifestEntry) {
                $reader=[IO.StreamReader]::new($manifestEntry.Open())
                try {$manifest=$reader.ReadToEnd() | ConvertFrom-Json} finally {$reader.Dispose()}
                $entrypoints=@(foreach($property in @($manifest.entrypoints.PSObject.Properties)) {
                    foreach($point in @($property.Value)) {
                        if($point -is [string]){$point}
                        elseif($null -ne $point -and 'value' -in $point.PSObject.Properties.Name){[string]$point.value}
                    }
                })
                $clientProbeEntrypoints=@($entrypoints | Where-Object {$_ -match '(?i)client[-_.]?probe'})
                if($manifest.id -match '(?i)client[-_.]?probe' -or $clientProbeEntrypoints.Count){throw "JAR clientProbe manifest 污染：$($file.Name) id=$($manifest.id) entrypoints=$($clientProbeEntrypoints -join ',')"}
            }
            foreach($entry in $entries){
                $entryClass=$entry -replace '\.(class|java)$',''
                if($entry -match '(?i)testmod|gametest|quantumchamber-test\.mixins|m1_empty\.nbt' -or @($testPaths | Where-Object {$entryClass -eq $_ -or $entryClass.StartsWith($_+'$')}).Count){$hits+=$entry}
                if($entry -match '(?i)probe' -and $entry -notin $allowedProbe){$probeHits+=$entry}
            }
            if($hits.Count -or $probeHits.Count){throw "JAR testmod／gametest／probe entry 污染：$($file.Name) $(($hits+$probeHits) -join ',')"}
            $jars+=[pscustomobject]@{name=$file.Name;sources=($file.Name -like '*-sources.jar');entries=$entries.Count;classes=@($entries | Where-Object {$_ -like '*.class'}).Count;testmodHits=0;sha256=Hash $file.FullName}
        } finally {$zip.Dispose()}
    }
    if($jars.Count -ne 2 -or @($jars | Where-Object {$_.sources}).Count -ne 1){throw '必須恰有 release 與 sources 兩個 JAR'}
    $release=@($jars | Where-Object {-not $_.sources})[0]; $sources=@($jars | Where-Object {$_.sources})[0]
    # 5. main-only 三層 oracle＋world key oracle。
    $oracle=Read-Json (Join-Path $main 'main-only-oracle.json')
    if($oracle.status -ne 'PASS' -or $oracle.layer1TestmodLoaded -or @($oracle.layer2RuntimePathHits).Count -ne 0 -or @($oracle.layer3ClassLoadHits).Count -ne 0 -or -not $oracle.worldKeysExact -or -not $oracle.exactRestore){throw 'main-only oracle 不是完整 PASS'}
    & (Join-Path $PSScriptRoot 'm6-ci-main-only.ps1') -VerifyOnly -Receipt (Join-Path $runRoot 'main-ci-receipt.json') -ExpectedHead $head | Out-Null
    # 6. M3 lifecycle 與 transfer receipts（evidenceOwner＝testmod 固定的 M4 plan 目錄）。
    $probeOwner=[IO.Path]::GetFullPath((Join-Path $repo '.superpowers/sdd/2026-09-21-m4-candidate-doors'))
    $m3Names=@('universe-create-save','universe-reload-read','universe-unload-replace','universe-final-verify','transfer-setup-catalog','transfer-success-roundtrip','transfer-target-not-full','transfer-post-move-authority-loss','transfer-stale-service-receipt')
    foreach($name in $m3Names){ $r=Read-Json (Join-Path $m3 "$name.json"); if($r.status -ne 'PASS' -or $r.evidenceOwner -ne $probeOwner){throw "M3 receipt 不符：$name"} }
    # 7. M4 recovery：全部 phases PASS、各自獨立 JVM、receipt hash 對上 launcher。
    $recovery=Read-Json $recoveryFile
    if($recovery.status -ne 'PASS' -or @($recovery.only).Count -ne 0 -or $recovery.phaseCount -ne 25){throw 'recovery summary 不是完整 PASS'}
    $phases=@($recovery.phases)
    $expectedPhases=@('chain:select','chain:recover','chain:verify','chain:dormant-reentry','native-save:select','native-save:native-write-fail','native-save:recover-after-write-fail','native-save:verify',
        'low:low','buff:buff','disconnect:disconnect','dirty-candidate:dirty-candidate','dirty-selection:dirty-selection','entropy-missing:entropy-missing','entropy-corrupt:entropy-corrupt','discovery-corrupt:discovery-corrupt','journal-corrupt:journal-corrupt',
        'selection-flush-fault:selection-flush-fault','selection-flush-fault:selection-fault-restart','readback-fault:readback-fault','readback-fault:recover','readback-fault:verify',
        'readback-crash:readback-crash','readback-crash:recover','readback-crash:verify')
    $observed=@($phases | ForEach-Object {($_.nonce -replace '^[0-9a-f]{32}-','')+':'+$_.phase})
    if(($observed -join ',') -cne ($expectedPhases -join ',')){throw "recovery phases 不符：$($observed -join ',')"}
    if(@($phases | ForEach-Object {"$($_.javaPid)@$($_.javaStartTimeUtc)"} | Sort-Object -Unique).Count -ne $phases.Count){throw 'recovery phases 必須各自使用不同 JVM (PID, StartTime)'}
    if(@($phases | ForEach-Object startupNonce | Sort-Object -Unique).Count -ne $phases.Count){throw 'recovery phases 必須各自使用不同 startupNonce'}
    foreach($phase in $phases) {
        $receipt=Read-Json $phase.receipt
        if($phase.phase -ceq 'readback-fault') {
            # T4 P2（使用者 2026-11-17 裁示「改 M4 測試，一律不崩潰」）：原生 save 不丟出、不寫入，停服正常完成（Gradle／JVM 0、pending-stopped.json），磁碟上仍是那份 exact attempt。
            $pendingRoot=Split-Path $phase.receipt
            if($receipt.status -cne 'EXPECTED_PENDING_RESTART_REQUIRED' -or -not $receipt.normalStop -or -not $phase.normalStop -or -not $receipt.ownerAbsent -or -not $receipt.lockReleased -or $receipt.gradleExitCode -ne 0 -or $receipt.javaExitCode -ne 0 -or
                 (Hash $phase.receipt) -cne $phase.receiptSha256.ToLowerInvariant() -or $receipt.pid -ne $phase.javaPid -or $receipt.startupNonce -cne $phase.startupNonce -or $receipt.runtimeScope -cne 'testmod-present'){throw 'M4_PENDING_SUMMARY：專用receipt不符'}
            $required=@('pending-prestop.json','pending-injected-fault.txt','pending-native-refusal.txt','pending-other-refusal.txt','pending-exact-stack.txt','pending-stopped.json','latest.log','runtime-log.json','runtime-full.log','events.jsonl','process.json','pending-journal.dat')
            if((@($receipt.evidence|ForEach-Object {[IO.Path]::GetFileName($_.path)}|Sort-Object) -join ',') -cne (($required|Sort-Object) -join ',')){throw 'M4_PENDING_SUMMARY：原件集合不符'}
            foreach($item in $receipt.evidence){if((Split-Path $item.path) -cne $pendingRoot -or (Hash $item.path) -cne $item.sha256.ToLowerInvariant()){throw 'M4_PENDING_SUMMARY：原件來源/hash不符'}}
            $pre=Read-Json (Join-Path $pendingRoot 'pending-prestop.json')
            if($pre.status -cne 'PENDING_PRESTOP' -or $pre.pid -ne $phase.javaPid -or $pre.startupNonce -cne $phase.startupNonce -or @($pre.failures).Count -ne 0 -or $pre.faultCount -ne 1 -or -not $pre.noUniverseAllocation -or -not $pre.currentNotSelected -or -not $pre.flushedUnchanged -or $pre.journalHash -cne $receipt.journalHash -or (Hash (Join-Path $pendingRoot 'pending-journal.dat')) -cne $receipt.journalHash -or $pre.nativeRefusedWithoutThrow -ne $true){throw 'M4_PENDING_SUMMARY：prestop權威不符'}
            $stopped=Read-Json (Join-Path $pendingRoot 'pending-stopped.json')
            if($stopped.status -cne 'PENDING_STOPPED' -or $stopped.pid -ne $phase.javaPid -or $stopped.startupNonce -cne $phase.startupNonce -or @($stopped.failures).Count -ne 0 -or $stopped.stoppedSeen -ne $true -or $stopped.stoppingSeen -ne $true -or
                $stopped.journalHashAfterStop -cne $receipt.journalHash -or $stopped.exactAttemptKept -ne $true -or $stopped.pendingKept -ne $true -or $stopped.levelSaved -ne $true -or $stopped.nativeErrorsAfterStop -ne 1){throw 'M4_PENDING_SUMMARY：停服後的 exact attempt 或停寫不符'}
            # T4 B2b-3（B2b1-M4）：與 m4-recovery-probe.ps1 對齊，summary 也直接核停服存檔確實進入 journal save、停服沒有改 Universe catalog／world keys。
            if($stopped.PSObject.Properties.Name -cnotcontains 'stopSaveCalls' -or $stopped.stopSaveCalls -lt 1 -or $stopped.universeUnchanged -ne $true){throw "M4_PENDING_SUMMARY：停服存檔沒有進入 journal save 或停服改了 Universe（stopSaveCalls=$($stopped.stopSaveCalls) universeUnchanged=$($stopped.universeUnchanged)）"}
            $exact=Get-Content -LiteralPath (Join-Path $pendingRoot 'pending-exact-stack.txt') -Raw
            if($exact -notmatch 'CandidateDoorInteraction.failSession' -or $exact -notmatch 'JOURNAL_PENDING_EXACT_ATTEMPT_RESTART_REQUIRED'){throw 'M4_PENDING_SUMMARY：首次exact拒寫缺失'}
            foreach($kind in @('native-refusal','other-refusal')) {
                $stack=Get-Content -LiteralPath (Join-Path $pendingRoot "pending-$kind.txt") -Raw
                if($stack -notmatch 'JOURNAL_PENDING_RESTART_REQUIRED' -or $stack -match 'JOURNAL_PENDING_EXACT_ATTEMPT_RESTART_REQUIRED'){throw 'M4_PENDING_SUMMARY：後續拒寫缺失'}
            }
            if((Get-Content -LiteralPath (Join-Path $pendingRoot 'pending-injected-fault.txt') -Raw) -notmatch 'beforeJournalReadback'){throw 'M4_PENDING_SUMMARY：fault來源不符'}
            # M9 Step0b：讀本 phase 的當次日誌（Read-GateRuntimeLog 重驗 piece 與串接結果），不再只讀 latest.log，跨午夜時午夜前的 ERROR 也看得到。
            $log=Read-GateRuntimeLog -Evidence $pendingRoot
            $errorRows=@([regex]::Matches($log,'(?m)^.*?/ERROR\].*$')|ForEach-Object Value)
            if($errorRows.Count -ne 2 -or @($errorRows|Where-Object {$_ -notmatch '走廊保留租約等待安全返還：|原生存檔（autosave、/save-all 或停服）的 journal 寫出失敗'}).Count -or
                @($errorRows|Where-Object {$_ -match '原生存檔（autosave、/save-all 或停服）的 journal 寫出失敗' -and $_ -match '需要重啟伺服器才能收斂'}).Count -ne 1 -or [regex]::Matches($log,'Exception stopping the server').Count -ne 0){throw 'M4_PENDING_SUMMARY：額外ERROR或停服崩潰'}
            if((Get-Content -LiteralPath (Join-Path $pendingRoot 'pending-native-refusal.txt') -Raw) -notmatch 'MinecraftServer.save' -or (Get-Content -LiteralPath (Join-Path $pendingRoot 'pending-native-refusal.txt') -Raw) -notmatch '需要重啟伺服器才能收斂' -or (Get-Content -LiteralPath (Join-Path $pendingRoot 'pending-other-refusal.txt') -Raw) -notmatch 'SessionRecoveryState.flush'){throw 'M4_PENDING_SUMMARY：拒寫呼叫來源不符'}
            continue
        }
        if($receipt.status -ne 'PASS' -or (Hash $phase.receipt) -ne $phase.receiptSha256.ToLowerInvariant() -or $receipt.pid -ne $phase.javaPid -or $receipt.startupNonce -ne $phase.startupNonce -or $receipt.runtimeScope -ne 'testmod-present'){throw "recovery receipt 不符：$($phase.receipt)"}
    }
    # 7b. M5 collapse probe：全部 chain 的 phases 依 chain 表的預期結束（halt＝JVM exit 77＋halt.json 窗口相符且乾淨：hit 1、failures 空、crash 點沒有失敗；stop＝exit 0＋final.json PASS）、
    #     各自獨立 JVM（PID@StartTime 與 startupNonce 都不同）、receipt hash 對上 launcher。
    $collapse=Read-Json $collapseFile
    if($collapse.status -ne 'PASS' -or @($collapse.only).Count -ne 0){throw 'M5 collapse summary 不是完整 PASS'}
    $collapsePhases=@($collapse.phases)
    $expectedCollapse=@('w1:w1-crash:halt:COLLAPSING_COMMITTED','w1:w1-restart:stop:','w2:w2-crash:halt:ALLOCATION_APPENDED','w2:w2-restart:stop:',
        'w3:w3-crash:halt:CATALOG_ALLOCATED','w3:w3-restart:stop:','w5:w5-crash:halt:DISCOVERY_APPENDED','w5:w5-restart:stop:',
        'w4:w4-crash:halt:PROJECTION_CELL_WRITTEN','w4:w4-restart:stop:','w4b:w4b-crash:halt:DESTINATION_CHECKPOINT','w4b:w4b-restart:stop:',
        'w6:w6-crash:halt:PROJECTION_COMPLETE','w6:w6-restart:stop:','w6x:w6x-crash:halt:PROJECTION_REPAIRED','w6x:w6x-restart:stop:',
        'degraded:deg-setup:stop:','degraded:deg-restart:stop:','unload:unload-takeback:stop:','unload:unload-shutdown:stop:',
        'w7:w7-crash:halt:CROSSED_COMMITTED','w7:w7-restart:stop:','readycommit:readycommit-crash:halt:READY_COMMITTED','readycommit:readycommit-restart:stop:',
        'terminaldoor:terminaldoor-crash:halt:PASSAGE_TERMINATED','terminaldoor:terminaldoor-restart:stop:','crossedpending:crossedpending-crash:halt:CROSSED_UNCONFIRMED',
        'crossedpending:crossedpending-restart:stop:','trr:trr-crash:halt:RECOVERY_SEALED','trr:trr-restart:stop:','trrpending:trrpending-crash:halt:RECOVERY_REJECTED',
        'trrpending:trrpending-restart:stop:','h6race:h6race-starts:stop:','w8:w8-crash:halt:DORMANT_STEP','w8:w8-restart:stop:',
        'w9:w9-crash:halt:MATERIALIZE_SEALED','w9:w9-restart:stop:','w9io:w9io-crash:halt:MATERIALIZE_SEALED','w9io:w9io-restart:stop:',
        'w9cd:w9cd-crash:halt:CATALOG_DISABLED','w9cd:w9cd-restart:stop:','unreadable:unreadable-crash:halt:SEALED_STEP','unreadable:unreadable-restart:stop:',
        'w8late:w8late-crash:halt:DORMANT_STEP','w8late:w8late-restart:stop:','unreadablelate:unreadablelate-crash:halt:SEALED_STEP','unreadablelate:unreadablelate-restart:stop:',
        'waitinglate:waitinglate-crash:halt:DISCOVERY_APPENDED','waitinglate:waitinglate-restart:stop:',
        'waitingdoor:waitingdoor-crash:halt:READY_HELD','waitingdoor:waitingdoor-restart:stop:','preparedoor:preparedoor-crash:halt:READY_HELD','preparedoor:preparedoor-restart:stop:',
        'sealclose:sealclose-crash:halt:UNREADABLE_SEALED','sealclose:sealclose-restart:stop:','sealdoorway:sealdoorway-crash:halt:UNREADABLE_SEALED_DOORWAY','sealdoorway:sealdoorway-restart:stop:',
        'sealmembrane:sealmembrane-crash:halt:PROJECTION_SEALED','sealmembrane:sealmembrane-restart:stop:','sealmembranejoined:sealmembranejoined-crash:halt:PROJECTION_SEALED',
        'sealmembranejoined:sealmembranejoined-restart:stop:','w10:w10-crash:halt:M4_RECEIPT_STEP','w10:w10-restart:stop:',
        'w11:w11-setup:stop:','w11:w11-crash:halt:FIRST_LEDGER_CREATED','w11:w11-unreadable:stop:','w11:w11-restart:stop:','w12:w12-crash:halt:DISCOVERY_CONVERGED','w12:w12-restart:stop:')
    $observedCollapse=@($collapsePhases | ForEach-Object {($_.nonce -replace '^[0-9a-f]{32}-','')+':'+$_.phase+':'+$_.ending+':'+$_.window})
    if(($observedCollapse -join ',') -cne ($expectedCollapse -join ',')){throw "M5 collapse phases 不符：$($observedCollapse -join ',')"}
    # 以已核對 chain/ending/window 的實際 phases 推導名稱，交叉核每份 Java phaseTable。
    $expectedPhaseTable=@($collapsePhases | ForEach-Object phase)
    if(@($collapsePhases | ForEach-Object {"$($_.javaPid)@$($_.javaStartTimeUtc)"} | Sort-Object -Unique).Count -ne $collapsePhases.Count){throw 'M5 collapse phases 必須各自使用不同 JVM (PID, StartTime)'}
    if(@($collapsePhases | ForEach-Object startupNonce | Sort-Object -Unique).Count -ne $collapsePhases.Count){throw 'M5 collapse phases 必須各自使用不同 startupNonce'}
    foreach($phase in $collapsePhases) {
        $receipt=Read-Json $phase.receipt
        $phaseTable=@($receipt.phaseTable)
        if($phaseTable.Count -ne $expectedPhaseTable.Count){throw "M5 collapse phaseTable 不符：$($phase.phase)；Count=$($phaseTable.Count)，預期 $($expectedPhaseTable.Count)"}
        for($index=0;$index -lt $expectedPhaseTable.Count;$index++){
            if($phaseTable[$index] -isnot [string] -or -not [string]::Equals($phaseTable[$index],$expectedPhaseTable[$index],[StringComparison]::Ordinal)){throw "M5 collapse phaseTable 不符：$($phase.phase)；index=$index"}
        }
        if((Hash $phase.receipt) -ne $phase.receiptSha256.ToLowerInvariant() -or $receipt.pid -ne $phase.javaPid -or $receipt.startupNonce -ne $phase.startupNonce -or $receipt.runtimeScope -ne 'testmod-present' -or $receipt.phase -cne $phase.phase){throw "M5 collapse receipt 不符：$($phase.receipt)"}
        $halted=$phase.ending -eq 'halt' -and $receipt.status -eq 'HALT' -and $receipt.window -ceq $phase.window -and $phase.javaExitCode -eq 77 -and $phase.gradleExitCode -ne 0 -and (Split-Path -Leaf $phase.receipt) -eq 'halt.json' -and $receipt.hit -eq 1 -and @($receipt.failures).Count -eq 0 -and $receipt.crashPointFailure -ceq 'none'
        $stopped=$phase.ending -eq 'stop' -and $receipt.status -eq 'PASS' -and $phase.javaExitCode -eq 0 -and $phase.gradleExitCode -eq 0 -and (Split-Path -Leaf $phase.receipt) -eq 'final.json'
        if(-not ($halted -or $stopped)){throw "M5 collapse phase 沒有依預期結束：$($phase.phase) ending=$($phase.ending) status=$($receipt.status) javaExit=$($phase.javaExitCode)"}
    }
    Assert-W10FullEvidence $collapse $head
    # 7c. M9 T14（使用者第 34 題「另立清單，既有 69 項與 W10 都不動（建議）」）：takeover 鏈在另立的 phase 表，結果在 collapse summary 的 m9Phases（不在 phases）；上面的 7b、
    #     $expectedCollapse 與 Assert-W10FullEvidence 不動。exact：chain/phase/結束/窗口、每份 receipt 的 phaseTable 等於 M9 的表、producer、halt／stop 的結束條件同 7b，
    #     JVM (PID, StartTime) 與 startupNonce 與 M5 的 phases 合起來互不相同。
    $m9Phases=@($collapse.m9Phases)
    $expectedM9=@('takeover:takeover-crash:halt:DESTINATION_CHECKPOINT','takeover:takeover-restart:stop:')
    $observedM9=@($m9Phases | ForEach-Object {($_.nonce -replace '^[0-9a-f]{32}-','')+':'+$_.phase+':'+$_.ending+':'+$_.window})
    if(($observedM9 -join ',') -cne ($expectedM9 -join ',')){throw "M9 takeover phases 不符：$($observedM9 -join ',')"}
    $expectedM9Table=@('takeover-crash','takeover-restart')
    $allCollapse=@($collapsePhases)+@($m9Phases)
    if(@($allCollapse | ForEach-Object {"$($_.javaPid)@$($_.javaStartTimeUtc)"} | Sort-Object -Unique).Count -ne $allCollapse.Count){throw 'M9 takeover phases 必須各自使用不同 JVM (PID, StartTime)'}
    if(@($allCollapse | ForEach-Object startupNonce | Sort-Object -Unique).Count -ne $allCollapse.Count){throw 'M9 takeover phases 必須各自使用不同 startupNonce'}
    foreach($phase in $m9Phases) {
        $receipt=Read-Json $phase.receipt
        $phaseTable=@($receipt.phaseTable)
        if($phaseTable.Count -ne $expectedM9Table.Count){throw "M9 takeover phaseTable 不符：$($phase.phase)；Count=$($phaseTable.Count)，預期 $($expectedM9Table.Count)"}
        for($index=0;$index -lt $expectedM9Table.Count;$index++){
            if($phaseTable[$index] -isnot [string] -or -not [string]::Equals($phaseTable[$index],$expectedM9Table[$index],[StringComparison]::Ordinal)){throw "M9 takeover phaseTable 不符：$($phase.phase)；index=$index"}
        }
        if((Hash $phase.receipt) -ne $phase.receiptSha256.ToLowerInvariant() -or $receipt.pid -ne $phase.javaPid -or $receipt.startupNonce -ne $phase.startupNonce -or $receipt.runtimeScope -ne 'testmod-present' -or $receipt.phase -cne $phase.phase -or $receipt.producer -cne 'M9TakeoverRecoveryProbe'){throw "M9 takeover receipt 不符：$($phase.receipt)"}
        $halted=$phase.ending -eq 'halt' -and $receipt.status -eq 'HALT' -and $receipt.window -ceq $phase.window -and $phase.javaExitCode -eq 77 -and $phase.gradleExitCode -ne 0 -and (Split-Path -Leaf $phase.receipt) -eq 'halt.json' -and $receipt.hit -eq 1 -and @($receipt.failures).Count -eq 0 -and $receipt.crashPointFailure -ceq 'none'
        $stopped=$phase.ending -eq 'stop' -and $receipt.status -eq 'PASS' -and $phase.javaExitCode -eq 0 -and $phase.gradleExitCode -eq 0 -and (Split-Path -Leaf $phase.receipt) -eq 'final.json'
        if(-not ($halted -or $stopped)){throw "M9 takeover phase 沒有依預期結束：$($phase.phase) ending=$($phase.ending) status=$($receipt.status) javaExit=$($phase.javaExitCode)"}
    }
    # 8. CI 綠燈規則：以 HEAD workflow 原文逐字執行，對本次 full gate XML。
    $workflowHash=(Get-FileHash -LiteralPath (Join-Path $repo '.github/workflows/build.yml') -Algorithm SHA256).Hash
    $ci=[ordered]@{}
    foreach($label in 'win-green','ubuntu-green'){
        $r=Read-Json (Join-Path (One "ci-$label-") 'result.json')
        if($r.verdict -ne 'PASS' -or $r.mutation -ne 'none' -or $r.sourceMutation -ne 'none' -or $r.workflowSha256 -ne $workflowHash -or $r.gameTestXmlSha256.ToLowerInvariant() -ne (Hash $defaultXml) -or $r.m4NormalGameTestXmlSha256.ToLowerInvariant() -ne (Hash $normalXml) -or $r.m5GameTestXmlSha256.ToLowerInvariant() -ne (Hash $m5Xml)){throw "CI 規則結果不符：$label verdict=$($r.verdict) mutation=$($r.mutation) sourceMutation=$($r.sourceMutation)"}
        $ci[$label]=$r.verdict
    }
    foreach($case in @($ciCases | Where-Object {$_.kind -ceq 'normal-negative'})) {
        $r=Read-Json (Join-Path (One "ci-$($case.label)-") 'result.json')
        if($r.head -cne $head -or $r.workflowSha256 -cne $workflowHash -or $r.m4NormalGameTestXmlSha256.ToLowerInvariant() -cne (Hash $normalXml) -or $r.mutationXml -cne 'normal' -or $r.mutation -cne $case.mutation -or $r.verdict -cne 'FAIL' -or -not $r.output.Contains($case.expected)){throw 'normal CI反例身分／具名拒絕不符'}
        $ci[$case.label]='KILLED'
    }
    foreach($platform in @('windows','ubuntu')){
        $r=Read-Json (Join-Path (One "ci-$platform-m6-green-") 'result.json')
        if($r.verdict -ne 'PASS' -or $r.head -cne $head -or $r.workflowSha256 -ne $workflowHash -or $r.m6GameTestXmlSha256.ToLowerInvariant() -cne (Hash $m6Xml) -or $r.m6RuntimeLogSha256.ToLowerInvariant() -cne (Hash (Join-Path $m6 'execution/runtime-logs/latest.log'))){throw "M6 CI fixture SHA／原件不符：$platform"}
        $ci["$platform-m6"]=$r.verdict
    }
    # 逐鏈分開DIAGNOSTIC與FUNCTIONAL；同一oracle保留歷史收據與最終原檔的不同時間語意。
    $nativeFile=One 'm6-native-run-' '.json';$native=Read-Json $nativeFile
    foreach($case in @($ciCases | Where-Object {$_.kind -cin @('native','native-negative')})) {
        $r=Read-Json (Join-Path (One "ci-$($case.label)-") 'result.json')
        if($r.head -cne $head -or $r.workflowSha256 -cne $workflowHash -or $r.nativeSummarySha256.ToLowerInvariant() -cne (Hash $nativeFile) -or $r.nativeMutation -cne $case.mutation -or $r.nativeFixtureRuntimeLaunched){throw 'M6_NATIVE_CI_FIXTURE_IDENTITY'}
        $expectedVerdict=if($case.kind -ceq 'native'){'PASS'}else{'FAIL'}
        if($r.verdict -cne $expectedVerdict){throw 'M6_NATIVE_CI_FIXTURE_VERDICT'}
        $ci[$case.label]=$r.verdict
    }
    & (Join-Path $PSScriptRoot 'm6-universe-probe.ps1') -VerifySummary $nativeFile -ExpectedHead $head -SelfTest |
        Tee-Object -FilePath (Join-Path $runRoot 'm6-native-verify.log')
    $m7Fresh=@(& (Join-Path $PSScriptRoot 'm7-ci-gametest.ps1') -Platform Windows -Segment Main -VerifyOnly -OutputRoot (Join-Path $runRoot 'm7') -ExpectedHead $head -PassThru|Where-Object {$_ -isnot [string] -and $_.scope -ceq 'm7_home' -and $_.segment -ceq 'Main'})
    if($m7Fresh.Count -ne 1 -or $m7Fresh[0].head -cne $head -or $m7Fresh[0].status -cne 'PASS'){throw 'M7_FINAL_PROOF'}
    # 使用者 2026-11-25「拆成兩段」：唯讀重驗其他 GameTest 段的 root（不再跑負控），結果寫進 summary.json 的 m7HomeSegments；
    # 各段 gameCases 互斥、聯集恰為 m7-inventory.json 的全部 Windows M7 GameTest（M7_SEGMENT_COVERAGE），漏跑任何一段都不會通過。
    $m7Segments=[ordered]@{}
    foreach($m7Segment in @($m7GameSegments|Where-Object {$_ -cne 'Main'})){
        # T5-5 Step 0（拆段審查 M4）：段的 root 缺席時以具名錯因失敗（原本是 m7-ci-gametest.ps1 讀不到 summary.json 的本地化 IO 訊息）。
        $m7SegmentRoot=Join-Path $runRoot (M7-SegmentRoot $m7Segment)
        if(-not(Test-Path -LiteralPath $m7SegmentRoot -PathType Container)){throw "M7_SEGMENT_FINAL_PROOF：$m7Segment root 缺席（$m7SegmentRoot）"}
        $m7Proof=@(& (Join-Path $PSScriptRoot 'm7-ci-gametest.ps1') -Platform Windows -Segment $m7Segment -VerifyOnly -OutputRoot $m7SegmentRoot -ExpectedHead $head -PassThru|Where-Object {$_ -isnot [string] -and $_.scope -ceq 'm7_home' -and $_.segment -ceq $m7Segment})
        if($m7Proof.Count -ne 1 -or $m7Proof[0].head -cne $head -or $m7Proof[0].status -cne 'PASS' -or -not @($m7Proof[0].gameCases).Count){throw "M7_SEGMENT_FINAL_PROOF：$m7Segment"}
        $m7Segments[$m7Segment]=$m7Proof[0]
    }
    $m7Inventory=Read-Json (Join-Path $PSScriptRoot 'm7-inventory.json')
    $m7AllGame=@(@($m7Inventory.portable.gametest)+@($m7Inventory.windows.gametest))
    $m7Covered=@(@($m7Fresh[0].gameCases)+@($m7Segments.Values|ForEach-Object {@($_.gameCases)}))
    if(-not $m7AllGame.Count -or $m7Covered.Count -ne $m7AllGame.Count -or @($m7Covered|Sort-Object -Unique -CaseSensitive).Count -ne $m7Covered.Count -or @(Compare-Object ($m7AllGame|Sort-Object) ($m7Covered|Sort-Object) -CaseSensitive).Count){throw "M7_SEGMENT_COVERAGE：各段 $($m7Covered.Count) 案，全部 $($m7AllGame.Count) 案"}
    $m7GameLine=(@("Main:$(@($m7Fresh[0].gameCases).Count)")+@($m7Segments.Keys|ForEach-Object {"${_}:$(@($m7Segments[$_].gameCases).Count)"})) -join ','
    # T4 B2b-5：唯讀重驗 m7-scale step 的同一個 root（不再跑負控），結果寫進 summary.json 的 m7HomeScale。
    $m7Scale=@(& (Join-Path $PSScriptRoot 'm7-ci-gametest.ps1') -Platform Windows -Segment Scale -VerifyOnly -OutputRoot (Join-Path $runRoot 'm7-scale') -ExpectedHead $head -PassThru|Where-Object {$_ -isnot [string] -and $_.scope -ceq 'm7_scale'})
    if($m7Scale.Count -ne 1 -or $m7Scale[0].head -cne $head -or $m7Scale[0].status -cne 'PASS' -or -not @($m7Scale[0].junitCases).Count){throw 'M7_SCALE_FINAL_PROOF'}
    $m7Native=Get-M7HomeNativeProof $head
    $m7LiveHead=(git -c "safe.directory=$repo" -C $repo rev-parse HEAD).Trim()
    if($LASTEXITCODE -ne 0 -or $m7LiveHead -cne $head -or $m7LiveHead -cne $startHead){throw 'M7_HEAD_CHANGED'}
    $summary=[ordered]@{status='PASS';head=$head;runRoot=$runRoot
        gameTest=[ordered]@{normal=$normalCases.Count;normalXmlSha256=Hash $normalXml;default=$defaultCases.Count;defaultPassed=$defaultCases.Count-$bad.Count;windows=$windowsCases;legacy=$legacyCases.Count;m5=$m5Cases.Count;m6=$m6Cases.Count;m6XmlSha256=Hash $m6Xml;m6Pacing=$m6Oracle.pacing;m6Cases=$identities;defaultXmlSha256=Hash $defaultXml;legacyXmlSha256=Hash $legacyXml;m5XmlSha256=Hash $m5Xml;perTestReceipts=[ordered]@{default=$fullReceipts;normal=$normalReceipts;legacy=$legacyReceipts};scope=$scopes;m5CatalogDeltas=@($m5Oracle.deltas);m5SuiteEnd=$m5Oracle.suiteEnd}
        junit=[ordered]@{total=$junitTotal;failures=$failures;errors=$errors;skipped=$junitSkipped;skippedCases=$skips;windowsCheckpointTests=$windowsTests}
        jars=$jars;mainOnly=[ordered]@{ciReceipt=(Join-Path $runRoot 'main-ci-receipt.json');ciReceiptSha256=Hash (Join-Path $runRoot 'main-ci-receipt.json');status=$oracle.status;fabricLoadedModIds=@($oracle.fabricLoadedModIds);staleDatapackWarnings=$oracle.warningCount}
        m3=[ordered]@{lifecycle=4;transfer=5;evidenceOwner=$probeOwner};recovery=[ordered]@{summary=$recoveryFile;runId=$recovery.runId;phaseCount=$phases.Count}
        m7Home=$m7Fresh[0]
        m7HomeNative=$m7Native
        m7HomeScale=$m7Scale[0]
        m7HomeSegments=$m7Segments
        m6Native=[ordered]@{summary=$nativeFile;sha256=Hash $nativeFile;mode='PER_CHAIN';phaseCount=$native.phaseCount;chains=$native.chains;functionalAssertionsRemainRed=$true}
        m5Collapse=[ordered]@{summary=$collapseFile;runId=$collapse.runId;phaseCount=$collapsePhases.Count;halts=@($collapsePhases | Where-Object {$_.ending -eq 'halt'}).Count};ci=$ci
        m9Takeover=[ordered]@{summary=$collapseFile;phaseCount=$m9Phases.Count;halts=@($m9Phases | Where-Object {$_.ending -eq 'halt'}).Count}
        roots=[ordered]@{full=$full;normal=$normal;legacy=$legacy;m5=$m5;m6=$m6;main=$main;m3=$m3}}
    $summary | ConvertTo-Json -Depth 10 | Set-Content -LiteralPath (Join-Path $runRoot 'summary.json') -Encoding utf8
    Write-Output "SUMMARY default=$($defaultCases.Count-$bad.Count)/$($defaultCases.Count) windows=$windowsCases legacy=$($legacyCases.Count)/$($legacyCases.Count) m5=$($m5Cases.Count)/$($m5Cases.Count) m6=$($m6Cases.Count)/$($m6Cases.Count) m6pace=$($m6Oracle.pacing.tps) normal=$($normalCases.Count)/13 perTest=$fullReceipts+$normalReceipts+$legacyReceipts junit=$junitTotal failures=$failures errors=$errors skipped=$junitSkipped windowsCheckpoint=$windowsTests release=$($release.entries)entries/$($release.classes)classes sources=$($sources.entries) testmodHits=0 mainOnly=$($oracle.status) m3=4+5 recovery=$($phases.Count) m5collapse=$($collapsePhases.Count) m6native=DIAGNOSTIC:$(@($native.phases | Where-Object expectedMode -CEQ 'DIAGNOSTIC').Count),FUNCTIONAL:$(@($native.phases | Where-Object expectedMode -CEQ 'FUNCTIONAL').Count) ci=win:$($ci['win-green']),ubuntu:$($ci['ubuntu-green']) m7native=$($m7Native.status):$($m7Native.rows) m7scale=$($m7Scale[0].status):$(@($m7Scale[0].junitCases).Count) m7game=$m7GameLine m9takeover=$($m9Phases.Count)"
}
Say "END ALL exit=0 HEAD=$((git -c "safe.directory=$repo" -C $repo rev-parse HEAD).Trim())"
