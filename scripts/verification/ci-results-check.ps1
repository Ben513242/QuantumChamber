# CI 結果檢查（測試分層整理 S2a）：防「filter、scope flag 或 task 寫錯，測試沒跑到卻是綠燈」。測試本身的成敗看 Gradle exit code。
# 1. 每份結果的實際通過數不少於下限，而且沒有失敗：
#    GameTest XML 的 failure／error／skipped 一律算失敗（沒有 required=false 的案例，skipped 只會是失敗的選用案例）；
#    JUnit 的 skipped 是平台條件略過（@EnabledOnOs／@DisabledOnOs），不算失敗、也不算通過，所以 Windows 原生的 checkpoint 測試若被略過，通過數會掉到下限以下。
# 2. 同一個 GameTest 案例不得出現在兩份 XML：scope flag 接錯時，某個 run 會跑到別的 run 的案例，案數照樣過下限。
# 下限是 2026-12-15 Windows 的實際數（GameTest 與原始碼宣告相同；JUnit 1,480 案其中 2 案在 Windows 依平台略過）。Linux 支援 L1（2026-12-16）之後，
# Windows 依平台略過的是兩個 POSIX checkpoint 測試類別（PosixPlayerCheckpointStoreTest、PosixPlayerCheckpointVerifierTest）。刪測試時同步調低，新增測試不必改。
# -Only 只核對列出的項目（本機只跑了部分 run 時用）；-Root 預設是本 checkout。
param([string]$Root='', [string[]]$Only=@())
$ErrorActionPreference='Stop'
Set-StrictMode -Version Latest
$floors=[ordered]@{
    default=@{path='build/gametest-results.xml';min=199}
    normal=@{path='build/gametest-m4-normal-results.xml';min=13}
    legacy=@{path='build/gametest-legacy-results.xml';min=1}
    m5=@{path='build/gametest-m5-results.xml';min=104}
    m6=@{path='build/gametest-m6-results.xml';min=35}
    junit=@{path='build/test-results/test';min=1478}
}
if(-not $Root){$Root=Join-Path $PSScriptRoot '../..'}
$Root=[IO.Path]::GetFullPath($Root)
$names=if($Only.Count){@($Only | ForEach-Object {$_.Split(',')} | Where-Object {$_})}else{@($floors.Keys)}
foreach($name in $names){if(-not $floors.Contains($name)){throw "CI_RESULTS_UNKNOWN：不認得的項目 $name（可用：$(@($floors.Keys) -join ', ')）"}}
$problems=[Collections.Generic.List[string]]::new()
$owners=@{}
foreach($name in $names){
    $path=Join-Path $Root $floors[$name].path
    $files=@(if($name -ceq 'junit'){Get-ChildItem -LiteralPath $path -File -Filter 'TEST-*.xml' -ErrorAction SilentlyContinue}elseif(Test-Path -LiteralPath $path -PathType Leaf){Get-Item -LiteralPath $path})
    if(-not $files.Count){$problems.Add("${name}：找不到結果檔 $path");continue}
    $total=0;$passed=0;$skipped=0;$failed=[Collections.Generic.List[string]]::new();$shared=[Collections.Generic.List[string]]::new()
    foreach($file in $files){
        [xml]$xml=Get-Content -LiteralPath $file.FullName -Raw
        foreach($case in @($xml.SelectNodes('//testcase'))){
            $total++
            $identity="$($case.GetAttribute('classname'))|$($case.GetAttribute('name'))"
            if($case.SelectSingleNode('failure|error')){$failed.Add($identity)}
            elseif($case.SelectSingleNode('skipped')){if($name -ceq 'junit'){$skipped++}else{$failed.Add($identity)}}
            else{$passed++}
            if($name -cne 'junit'){
                if($owners.ContainsKey($identity) -and $owners[$identity] -cne $name){$shared.Add("$($owners[$identity])：$identity")}
                else{$owners[$identity]=$name}
            }
        }
    }
    if($failed.Count){$problems.Add("${name}：$($failed.Count) 案失敗：$(@($failed | Select-Object -First 10) -join '; ')")}
    if($shared.Count){$problems.Add("${name}：$($shared.Count) 案也出現在別的 run 的 XML（scope 接錯？），例如 $(@($shared | Select-Object -First 3) -join '; ')")}
    if($passed -lt $floors[$name].min){$problems.Add("${name}：通過 $passed 案，少於下限 $($floors[$name].min)（共 $total 案，略過 $skipped 案）；測試沒跑到？確定是刪測試才調低下限")}
    Write-Output "CI_RESULTS $name total=$total passed=$passed skipped=$skipped failed=$($failed.Count) min=$($floors[$name].min) files=$($files.Count)"
}
if($problems.Count){throw ("CI_RESULTS_FAIL（$($problems.Count) 項）：`n"+($problems -join "`n"))}
Write-Output "CI_RESULTS PASS $($names -join ',')"
