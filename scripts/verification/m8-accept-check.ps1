# m8-accept-check.ps1：完整回歸（run-all.ps1）的交付檢查（M8 T1，plan [P-3]）。只讀 <RunRoot>/console.log，不重跑任何 gate，也不改任何檔案。
# 核對三件事，預期值都由呼叫端給：
#   1. 恰一行 `END ALL exit=0 HEAD=<40 位 SHA>`，是最後一行，HEAD 與開頭 START 行的相同；
#   2. 恰一行 `SUMMARY …`，欄位 recovery、m5collapse、m7native、m7game（給了 -JUnit 才加 junit）逐字相符；
#   3. 恰一行 `M7_HOME_VERIFIED_COMPLETE PASS …`（m7-home-native step 的原生驗證行），rows、phases、negativeChecks 與 HEAD 相符。
# 每個項目印一行 `ACCEPT_ITEM <OK|FAIL> <項目> expected=… actual=…`，最後一行是 `ACCEPT_FAILS=0`（exit 0），或 `ACCEPT_FAILS=<n> <項目,…>`（exit 1）。
# console.log 不在，或 run-all 中途失敗而缺行時，也以具名項目失敗。
# 參數：
#   -RunRoot          run-all 印出的 RUN_ROOT（<EvidenceRoot>/run-all-<GUID>）
#   -Rows -Phases     M7 原生鏈的列數與 phase 數
#   -NegCount         原生驗證行的 negativeChecks
#   -M7Game           SUMMARY 行的 m7game 全文，例如 'Main:36,Corridor:37'
#   -RecoveryPhases   SUMMARY 行的 recovery
#   -CollapsePhases   SUMMARY 行的 m5collapse
#   -JUnit            SUMMARY 行的 junit；沒有給就不核對
#   -ExpectedHead     這次要驗的完整 SHA；給了就要求 START、END ALL 與原生驗證行的 HEAD 都等於它（防止誤給別的 pin 的 root），沒有給就只核對三者一致
param(
    [Parameter(Mandatory)][string]$RunRoot,
    [Parameter(Mandatory)][ValidateRange(1,[int]::MaxValue)][int]$Rows,
    [Parameter(Mandatory)][ValidateRange(1,[int]::MaxValue)][int]$Phases,
    [Parameter(Mandatory)][ValidateRange(1,[int]::MaxValue)][int]$NegCount,
    [Parameter(Mandatory)][ValidateNotNullOrEmpty()][string]$M7Game,
    [Parameter(Mandatory)][ValidateRange(1,[int]::MaxValue)][int]$RecoveryPhases,
    [Parameter(Mandatory)][ValidateRange(1,[int]::MaxValue)][int]$CollapsePhases,
    [ValidateRange(1,[int]::MaxValue)][Nullable[int]]$JUnit=$null,
    [string]$ExpectedHead
)
$ErrorActionPreference='Stop'
$fails=[Collections.Generic.List[string]]::new()
function Check([string]$Item,[string]$Expected,[string]$Actual) {
    $ok=$Actual -ceq $Expected
    if(-not $ok){$fails.Add($Item)}
    Write-Output "ACCEPT_ITEM $(if($ok){'OK'}else{'FAIL'}) $Item expected=$Expected actual=$Actual"
}
# 一行中以空白分隔的 name=value；沒有這個欄位（或出現兩次）時不會等於任何預期值。
function Field([string]$Line,[string]$Name) {
    $found=@($Line -csplit ' ' | Where-Object {$_.StartsWith("$Name=",[StringComparison]::Ordinal)})
    if($found.Count -ne 1){return "（$($found.Count) 個）"}
    return $found[0].Substring($Name.Length+1)
}
# 恰一行時回傳那一行，否則回空字串（行數由呼叫端的項目核對）。
function Single([string[]]$Lines){if($Lines.Count -eq 1){return $Lines[0]};return ''}

$console=Join-Path $RunRoot 'console.log'
$lines=@(if(Test-Path -LiteralPath $console -PathType Leaf){[IO.File]::ReadAllLines([IO.Path]::GetFullPath($console,$PWD.Path)) | Where-Object {$_ -cne ''}})
Check 'console' 'present' $(if($lines.Count){'present'}else{'missing'})

$starts=@($lines | Where-Object {$_ -cmatch '^START \S+ HEAD=[0-9a-f]{40}$'})
$head=if($starts.Count -eq 1){Field $starts[0] 'HEAD'}else{"（START 行 $($starts.Count) 個）"}
# 以「有沒有給」判斷，不看是不是空字串：變數沒設好而傳進空值時要失敗，不能變成不核對。
if($PSBoundParameters.ContainsKey('ExpectedHead')){Check 'start.head' $ExpectedHead $head;$head=$ExpectedHead}
$ends=@($lines | Where-Object {$_ -cmatch '^END ALL '})
Check 'endAll.count' '1' "$($ends.Count)"
Check 'endAll.line' "END ALL exit=0 HEAD=$head" $(if($lines.Count){$lines[-1]}else{''})

$summaries=@($lines | Where-Object {$_ -cmatch '^SUMMARY '});$summary=Single $summaries
Check 'summary.count' '1' "$($summaries.Count)"
Check 'summary.recovery' "$RecoveryPhases" (Field $summary 'recovery')
Check 'summary.m5collapse' "$CollapsePhases" (Field $summary 'm5collapse')
Check 'summary.m7native' "COMPLETE:$Rows" (Field $summary 'm7native')
Check 'summary.m7game' $M7Game (Field $summary 'm7game')
if($null -ne $JUnit){Check 'summary.junit' "$JUnit" (Field $summary 'junit')}

$natives=@($lines | Where-Object {$_ -cmatch '^M7_HOME_VERIFIED_COMPLETE PASS '});$native=Single $natives
Check 'native.count' '1' "$($natives.Count)"
Check 'native.rows' "$Rows" (Field $native 'rows')
Check 'native.phases' "$Phases" (Field $native 'phases')
Check 'native.negativeChecks' "$NegCount" (Field $native 'negativeChecks')
# 原生驗證行的 HEAD 之後直接接全形括號的說明，所以只取前 40 位。
Check 'native.head' $head ((Field $native 'HEAD') -creplace '^([0-9a-f]{40})（.*$','$1')

if($fails.Count){Write-Output "ACCEPT_FAILS=$($fails.Count) $($fails -join ',')";exit 1}
Write-Output 'ACCEPT_FAILS=0'
exit 0
