# cross-restart-check.ps1：確認 CI 的 cross-restart-native job 三條原生跨 JVM 鏈都跑到（測試分層整理 S3；預期清單由退場的 run-all.ps1 summary 移來）。
# 防的是 gates.ps1 的 mode、m5-collapse-probe.ps1 的 -Only 清單寫錯，或之後新增 chain 時漏加，某條鏈沒跑到卻是綠燈。各鏈的成敗本身看執行 step 的 exit code；
# 這裡只核「都跑到、失敗 0」，不重驗 receipt 的 hash、JVM 身分或 W10 證據。
#   M3：-EvidenceRoot 下恰一個 gate-m3-<id>，gate.json 是 M3 PASS，九份 receipt 都 PASS。
#   M4：恰一份 recovery-run-<id>.json，PASS、沒有 -Only、恰 25 個 phase，每個 phase 正常停止（Gradle exit 0）。
#   M5：恰一份 collapse-run-<id>.json，PASS（CI 一律帶 -Only，summary 的 only 欄位不是空的，不核它）。phases 依序恰為下方 67 列（chain:phase:結束:窗口；
#       W10 不在 CI 跑），m9Phases 恰為 takeover 2 列，m10Phases 恰為 advanced 與 corridorunselected 各 2 列（M10 P6、1.4.0 W6）；halt 的 JVM exit 77、stop 的 JVM exit 0。另核 probe 的 phase 表（receipt 的 phaseTable，probe 已核它與
#       chain 表相同）去掉 W10 之後等於本檔清單：probe 新增或刪除 chain 而本檔與 build.yml 的 -Only 沒有跟上時紅燈。
param([Parameter(Mandatory)][string]$EvidenceRoot)
$ErrorActionPreference='Stop'
$EvidenceRoot=[IO.Path]::GetFullPath($EvidenceRoot)
$m3Receipts=@('universe-create-save','universe-reload-read','universe-unload-replace','universe-final-verify','transfer-setup-catalog','transfer-success-roundtrip','transfer-target-not-full','transfer-post-move-authority-loss','transfer-stale-service-receipt')
$expectedM5=@('w1:w1-crash:halt:COLLAPSING_COMMITTED','w1:w1-restart:stop:','w2:w2-crash:halt:ALLOCATION_APPENDED','w2:w2-restart:stop:',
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
    'sealmembranejoined:sealmembranejoined-restart:stop:',
    'w11:w11-setup:stop:','w11:w11-crash:halt:FIRST_LEDGER_CREATED','w11:w11-unreadable:stop:','w11:w11-restart:stop:','w12:w12-crash:halt:DISCOVERY_CONVERGED','w12:w12-restart:stop:')
$expectedM9=@('takeover:takeover-crash:halt:DESTINATION_CHECKPOINT','takeover:takeover-restart:stop:')
$expectedM10=@('advanced:advanced-crash:halt:PROJECTION_CELL_WRITTEN','advanced:advanced-restart:stop:',
    'corridorunselected:corridorunselected-crash:halt:CORRIDOR_UNSELECTED','corridorunselected:corridorunselected-restart:stop:')
$problems=[Collections.Generic.List[string]]::new()
function Read-Json([string]$Path){Get-Content -LiteralPath $Path -Raw | ConvertFrom-Json -DateKind String}
function Find-One([string]$Filter,[switch]$Directory){
    $items=@(Get-ChildItem -LiteralPath $EvidenceRoot -Filter $Filter -Directory:$Directory -File:(-not $Directory) -ErrorAction SilentlyContinue)
    if($items.Count -ne 1){throw "$Filter 必須恰一個，找到 $($items.Count) 個（$EvidenceRoot）"}
    return $items[0].FullName
}
function Check([string]$Name,[scriptblock]$Body){
    try{$detail=& $Body;Write-Output "CROSS_RESTART $Name PASS $detail"}catch{$problems.Add("${Name}：$($_.Exception.Message)")}
}
function Assert-Rows([string]$Label,[object[]]$Phases,[string[]]$Expected){
    $observed=@($Phases | ForEach-Object {($_.nonce -replace '^[0-9a-f]{32}-','')+':'+$_.phase+':'+$_.ending+':'+$_.window})
    if(($observed -join ',') -cne ($Expected -join ',')){
        throw "$Label 的 phase 不是預期的序列（跑到 $($observed.Count)／預期 $($Expected.Count)）：缺 [$(@($Expected | Where-Object {$_ -cnotin $observed}) -join ', ')]，多 [$(@($observed | Where-Object {$_ -cnotin $Expected}) -join ', ')]"
    }
    $bad=@($Phases | Where-Object {$_.javaExitCode -ne $(if($_.ending -ceq 'halt'){77}else{0})})
    if($bad.Count){throw "$Label 的 phase 沒有依預期結束：$(@($bad | ForEach-Object {"$($_.phase) javaExit=$($_.javaExitCode)"}) -join ', ')"}
    $table=@((Read-Json $Phases[0].receipt).phaseTable | Where-Object {$_ -cnotlike 'w10-*'})
    $names=@($Expected | ForEach-Object {$_.Split(':')[1]})
    if(($table -join ',') -cne ($names -join ',')){
        throw "$Label 的預期清單與 probe 的 phase 表不同：只在 probe [$(@($table | Where-Object {$_ -cnotin $names}) -join ', ')]，只在本檔 [$(@($names | Where-Object {$_ -cnotin $table}) -join ', ')]；增刪 chain 時同時改 build.yml 的 -Only 與本檔清單"
    }
}
Check 'M3' {
    $gate=Find-One 'gate-m3-*' -Directory
    $g=Read-Json (Join-Path $gate 'gate.json')
    if($g.mode -cne 'M3' -or $g.status -cne 'PASS'){throw "gate.json 不是 M3 PASS（mode=$($g.mode) status=$($g.status)）"}
    $bad=@($m3Receipts | Where-Object {$path=Join-Path $gate "$_.json";-not(Test-Path -LiteralPath $path -PathType Leaf) -or (Read-Json $path).status -cne 'PASS'})
    if($bad.Count){throw "receipt 缺少或不是 PASS：$($bad -join ', ')"}
    "receipts=$($m3Receipts.Count)"
}
Check 'M4' {
    $s=Read-Json (Find-One 'recovery-run-*.json')
    $phases=@($s.phases)
    if($s.status -cne 'PASS' -or @($s.only).Count -ne 0 -or $phases.Count -ne 25){throw "summary 不是完整 25 phase 的 PASS（status=$($s.status) only=[$(@($s.only) -join ',')] phases=$($phases.Count)）"}
    $bad=@($phases | Where-Object {$_.gradleExitCode -ne 0 -or $_.normalStop -ne $true})
    if($bad.Count){throw "phase 沒有正常停止：$(@($bad | ForEach-Object phase) -join ', ')"}
    "phases=$($phases.Count)"
}
Check 'M5' {
    $s=Read-Json (Find-One 'collapse-run-*.json')
    if($s.status -cne 'PASS'){throw "summary status=$($s.status)"}
    Assert-Rows 'M5' @($s.phases) $expectedM5
    Assert-Rows 'M9 接管' @($s.m9Phases) $expectedM9
    Assert-Rows 'M10 另立表' @($s.m10Phases) $expectedM10
    "phases=$(@($s.phases).Count) m9=$(@($s.m9Phases).Count) m10=$(@($s.m10Phases).Count)"
}
if($problems.Count){throw ("CROSS_RESTART_FAIL（$($problems.Count) 項）：`n"+($problems -join "`n"))}
Write-Output 'CROSS_RESTART PASS M3,M4,M5'
