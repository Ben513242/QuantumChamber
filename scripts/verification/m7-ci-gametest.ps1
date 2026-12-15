# M7 GameTest 段與規模段的執行與結果檢查（測試分層整理 S2b：拿掉 SelfTest、inputs.json 的 hash 清單、日誌鑑識，以及 Main 段的 JUnit 重跑與 JAR 掃描）。
# -Segment（必填，區分大小寫）：m7-inventory.json gametestSegments 的段名（GameTest 段），或 Scale。
#   GameTest 段：在全新世界 run/gametest-m7-<nonce> 跑 runGameTestM7；JVM 內由 M4LegacyGameTestFilterMixin 依同一份清單只留本段類別
#   （段名不在清單、段間類別重疊、清單的類別聯集與原始碼不符都 fail closed）。Windows 經 gates.ps1 -Mode M7Runtime（總時限 600 秒、idle 90 秒）。
#   Scale：只跑 scale 集合的 JUnit（M7HomeHistoryScaleTest、M7ExploreBudgetScaleTest）；Windows 經 gates.ps1 -Mode M7ScaleRuntime（總時限 600 秒、idle 90 秒）。
#   其他 M7 JUnit 與 release／sources JAR 的測試碼掃描不在這裡：同一個 SHA 的 windows-native 已做。
# 判定：Gradle exit 0，本次寫出的 XML 恰為清單的本段集合（缺案、多案、混入其他段的案例都不符），而且沒有 failure／error／skipped；通過才在 OutputRoot 寫 summary.json。
#   防的是 filter 或段名寫錯、測試沒跑到卻是綠燈。
# -VerifyOnly：不啟動 Gradle，重核 OutputRoot 裡留下的 XML 複本與 summary.json（CI 每段的「確認」step）。
# -PlatformSkipOnly：只判定 Ubuntu 是否略過本段（本平台沒有本段類別的案例；使用者 2026-11-29「Ubuntu 跳過 Passage 段（建議）」），CI 最後的核對 step 用。
param([ValidateSet('Windows','Ubuntu')][string]$Platform=$(if($IsWindows){'Windows'}else{'Ubuntu'}),
      [string]$Segment='',
      [switch]$VerifyOnly,[string]$OutputRoot='',[string]$Gradle='',[string]$ExpectedHead='',[string]$GameNonce='',[switch]$PlatformSkipOnly)
$ErrorActionPreference='Stop';Set-StrictMode -Version Latest
$repo=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
$head=(git -c "safe.directory=$repo" -C $repo rev-parse HEAD).Trim();if(-not $ExpectedHead){$ExpectedHead=$head}
$actualPlatform=if($IsWindows){'Windows'}else{'Ubuntu'}
if($Platform -cne $actualPlatform){throw 'M7_ACTUAL_PLATFORM'}
# 只讀載入 m6-ci-gametest.ps1 的三個路徑守門函式（不執行該 script）：路徑在 checkout 內、不經 reparse；世界與輸出都必須全新
# （沿用舊世界時測試跑在不明的狀態上；沿用舊 OutputRoot 時，留下的舊 summary.json 會讓沒跑到的段看起來通過）。
$tokens=$null;$errors=$null
$ast=[Management.Automation.Language.Parser]::ParseFile((Join-Path $PSScriptRoot 'm6-ci-gametest.ps1'),[ref]$tokens,[ref]$errors);if($errors.Count){throw 'M7_ORACLE_PARSE'}
foreach($name in @('Assert-M6DirectoryPath','Assert-M6FreshWorld','Assert-M6OutputFresh')){
    $d=@($ast.FindAll({param($n)$n -is [Management.Automation.Language.FunctionDefinitionAst] -and $n.Name -ceq $name},$false));if($d.Count -ne 1){throw 'M7_ORACLE_FUNCTION'};Invoke-Expression $d[0].Extent.Text
}
if(-not $OutputRoot){$OutputRoot=Join-Path $repo ('.superpowers/m7-'+[guid]::NewGuid().ToString('N'))}
$OutputRoot=Assert-M6DirectoryPath $OutputRoot
git -c "safe.directory=$repo" -C $repo check-ignore -q -- ([IO.Path]::GetRelativePath($repo,$OutputRoot).Replace('\','/')+'/x')
if($LASTEXITCODE -ne 0){throw 'M7_OUTPUT_NOT_IGNORED'}
$inventory=Get-Content -LiteralPath (Join-Path $PSScriptRoot 'm7-inventory.json') -Raw|ConvertFrom-Json
if($inventory.schema -ne 6){throw 'M7_INVENTORY_SCHEMA：m7-inventory.json 必須是 schema 6'}
$platformKey=$Platform.ToLowerInvariant()
$segmentTable=$inventory.gametestSegments
$segmentNames=@(if($null -ne $segmentTable){$segmentTable.PSObject.Properties.Name})
if(-not $Segment){throw "M7_SEGMENT_REQUIRED：-Segment 必須明確指定（Scale、$($segmentNames -join '、')）"}
if($Segment -cne 'Scale' -and $Segment -cnotin $segmentNames){throw "M7_SEGMENT_UNKNOWN：$Segment"}
$gameSegment=$Segment -cne 'Scale'
if($PlatformSkipOnly -and -not $gameSegment){throw 'M7_PLATFORM_SKIP_FORM：-PlatformSkipOnly 只接受 GameTest 段'}
function Exact-M7([string[]]$Expected,[string[]]$Actual,[string]$Code){
    if(-not $Expected.Count -or $Expected.Count -ne $Actual.Count -or @($Actual|Sort-Object -Unique).Count -ne $Actual.Count -or @(Compare-Object ($Expected|Sort-Object) ($Actual|Sort-Object) -CaseSensitive).Count){throw $Code}
}
# GameTest identity（template|類別小寫.方法，與 XML 的 classname|name 同形）取類別小寫。
function M7-GameClass([string]$Identity){$name=$Identity.Substring($Identity.IndexOf('|')+1);$dot=$name.IndexOf('.');if($dot -le 0){throw "M7_GAME_SEGMENT_FORM：$Identity"};return $name.Substring(0,$dot)}
# 段的類別清單：每段至少一個 M7…GameTests 類別、段間互斥（不分大小寫）。本段的精確集合＝清單裡本平台的 GameTest 中屬於本段類別的案例；一案都沒有是 M7_GAME_SEGMENT_EMPTY。
function Get-M7SegmentCases([string[]]$PlatformGame){
    $owner=[Collections.Generic.Dictionary[string,string]]::new([StringComparer]::Ordinal)
    foreach($property in $segmentTable.PSObject.Properties){
        $classes=@(if($property.Value -is [pscustomobject] -and $property.Value.PSObject.Properties.Name -ccontains 'classes'){$property.Value.classes})
        if($property.Name -cnotmatch '^[A-Z][A-Za-z0-9]*$' -or $property.Name -ceq 'Scale' -or -not $classes.Count -or @($classes|Where-Object {$_ -isnot [string] -or $_ -cnotmatch '^M7[A-Za-z0-9]*GameTests$'}).Count){throw "M7_GAME_SEGMENT_FORM：$($property.Name)"}
        foreach($class in $classes){$lower=$class.ToLowerInvariant();if($owner.ContainsKey($lower)){throw "M7_GAME_SEGMENT_OVERLAP：$class"};$owner[$lower]=$property.Name}
    }
    $own=@($owner.Keys|Where-Object {$owner[$_] -ceq $Segment})
    $cases=@($PlatformGame|Where-Object {(M7-GameClass $_) -cin $own})
    if(-not $cases.Count){throw "M7_GAME_SEGMENT_EMPTY：$Segment"}
    return $cases
}
# Ubuntu 略過：只有 Ubuntu、而且唯一的錯因是本段在本平台沒有案例時才略過；其他錯因照樣丟出，Windows 一律不略過。
function Test-M7PlatformSkip([string[]]$PlatformGame){
    if($Platform -cne 'Ubuntu'){return $false}
    try{Get-M7SegmentCases $PlatformGame|Out-Null;return $false}
    catch{if($_.Exception.Message -ceq "M7_GAME_SEGMENT_EMPTY：$Segment"){return $true};throw}
}
# XML 的案例恰為本段集合、沒有未通過的案例。GameTest 案例寫成 classname|name（與清單同形）；JUnit 寫成 class.method（去掉結尾的 ()）。
function Assert-M7Cases([string[]]$Paths){
    $cases=@();$notPassed=0
    foreach($path in $Paths){
        [xml]$xml=Get-Content -LiteralPath $path -Raw
        $notPassed+=@($xml.SelectNodes('//testcase/failure|//testcase/error|//testcase/skipped')).Count
        $cases+=@($xml.SelectNodes('//testcase')|ForEach-Object {if($gameSegment){$_.classname+'|'+$_.name}else{$_.classname+'.'+($_.name -replace '\(\)$','')}})
    }
    Exact-M7 $expected $cases $(if($gameSegment){'M7_GAME_SET'}else{'M7_JUNIT_SET'})
    if($notPassed){throw $(if($gameSegment){'M7_GAME_NOT_PASS'}else{'M7_JUNIT_NOT_PASS'})}
    return $cases
}
if($gameSegment){
    $platformGame=@(@($inventory.portable.gametest)+@($inventory.$platformKey.gametest))
    $skip=Test-M7PlatformSkip $platformGame
    $skipLine="M7_SEGMENT_PLATFORM_SKIP segment=$Segment platform=$Platform reason=本平台沒有本段類別的案例 HEAD=$ExpectedHead"
    if($PlatformSkipOnly){if($skip){$skipLine}else{"M7_SEGMENT_PLATFORM_REQUIRED segment=$Segment platform=$Platform HEAD=$ExpectedHead"};return}
    if($skip){$skipLine;return}
    $expected=@(Get-M7SegmentCases $platformGame)
    $copies=@(Join-Path $OutputRoot 'gametest.xml')
}else{
    $expected=@(@($inventory.scale.portable.junit)+@($inventory.scale.$platformKey.junit))
    $scaleClasses=@($expected|ForEach-Object {$_.Substring(0,$_.LastIndexOf('.'))}|Sort-Object -Unique -CaseSensitive)
    $copies=@($scaleClasses|ForEach-Object {Join-Path $OutputRoot "junit/TEST-$_.xml"})
}
if(-not $VerifyOnly){
    if($head -cne $ExpectedHead){throw 'M7_HEAD'}
    if(-not(Test-Path -LiteralPath $OutputRoot)){New-Item -ItemType Directory -Path $OutputRoot|Out-Null};Assert-M6OutputFresh $OutputRoot
    if(-not $Gradle){$Gradle=Join-Path $repo $(if($IsWindows){'gradlew.bat'}else{'gradlew'})}
    if($gameSegment){
        if(-not $GameNonce){$GameNonce=[guid]::NewGuid().ToString('N')};if($GameNonce -cnotmatch '^[0-9a-f]{32}$'){throw 'M7_NONCE'}
        $runtime=Assert-M6FreshWorld (Join-Path $repo "run/gametest-m7-$GameNonce")
        $sources=@(Join-Path $repo 'build/gametest-m7-results.xml')
    }else{
        if($GameNonce){throw 'M7_NONCE：Scale 段沒有 GameTest，不接受 -GameNonce'}
        $sources=@($scaleClasses|ForEach-Object {Join-Path $repo "build/test-results/test/TEST-$_.xml"})
    }
    $start=[DateTime]::UtcNow
    try{
        if($IsWindows -and $gameSegment){& (Join-Path $PSScriptRoot 'gates.ps1') -Mode M7Runtime -Label m7-runtime -EvidenceRoot $OutputRoot -Gradle $Gradle -M7Nonce $GameNonce -M7Segment $Segment}
        elseif($IsWindows){& (Join-Path $PSScriptRoot 'gates.ps1') -Mode M7ScaleRuntime -Label m7-scale-runtime -EvidenceRoot $OutputRoot -Gradle $Gradle -M7Tests $scaleClasses}
        else{
            $tasks=if($gameSegment){@('runGameTestM7',"-Pm7GameNonce=$GameNonce","-Pm7Head=$head","-Pm7GameSegment=$Segment")}else{@('test')+@($scaleClasses|ForEach-Object {'--tests';$_})}
            & $Gradle @tasks --rerun-tasks --console=plain *> (Join-Path $OutputRoot 'gradle.log')
            if($LASTEXITCODE -ne 0){throw "M7_RUNTIME_EXIT $LASTEXITCODE"}
        }
    }finally{
        # 非 Windows 沒有 gates.ps1 的取證：把伺服器 log 複製到 OutputRoot，失敗時診斷用。
        if($gameSegment -and -not $IsWindows -and (Test-Path -LiteralPath (Join-Path $runtime 'logs'))){Copy-Item -LiteralPath (Join-Path $runtime 'logs') -Destination (Join-Path $OutputRoot 'runtime-logs') -Recurse}
    }
    # 只認本次寫出的 XML：讀到上一次留下的舊檔時，沒跑到的測試會被當成通過。
    for($i=0;$i -lt $sources.Count;$i++){
        if(-not(Test-Path -LiteralPath $sources[$i] -PathType Leaf) -or (Get-Item -LiteralPath $sources[$i]).LastWriteTimeUtc -lt $start){throw "M7_NOT_CURRENT：XML 不是本次執行寫出的：$($sources[$i])"}
        New-Item -ItemType Directory -Path (Split-Path -Parent $copies[$i]) -Force|Out-Null
        Copy-Item -LiteralPath $sources[$i] -Destination $copies[$i]
    }
    $cases=@(Assert-M7Cases $copies)
    [ordered]@{schema=2;status='PASS';head=$ExpectedHead;platform=$Platform;segment=$Segment;cases=$cases}|ConvertTo-Json|Set-Content -LiteralPath (Join-Path $OutputRoot 'summary.json') -Encoding utf8
}else{
    # summary.json 只在執行通過時寫出；缺檔或身分不符都失敗。
    $summary=Get-Content -LiteralPath (Join-Path $OutputRoot 'summary.json') -Raw|ConvertFrom-Json
    if($summary.schema -ne 2 -or $summary.status -cne 'PASS' -or $summary.head -cne $ExpectedHead -or $summary.platform -cne $Platform -or $summary.segment -cne $Segment){throw 'M7_SAVED_SUMMARY'}
    $cases=@(Assert-M7Cases $copies)
}
if($gameSegment){"M7_VERIFIED PASS platform=$Platform segment=$Segment gametest=$($cases.Count) launched=$(-not $VerifyOnly) HEAD=$ExpectedHead root=$OutputRoot"}
else{"M7_SCALE_VERIFIED PASS platform=$Platform junit=$($cases.Count) launched=$(-not $VerifyOnly) HEAD=$ExpectedHead root=$OutputRoot"}
