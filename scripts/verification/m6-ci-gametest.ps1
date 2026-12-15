# M6 與 legacy GameTest 的 CI 執行與結果檢查（測試分層整理 S2a：拿掉 JUnit 重跑、SelfTest、收據與日誌鑑識）。
# 預設：在全新世界跑 runGameTestLegacy 與 runGameTestM6；Gradle exit 0 之後，核對兩份 XML 是本次寫出、恰為原始碼宣告的集合、沒有 failure／error／skipped。
#   JUnit 不在這裡跑：同一個 job 前面的 build 已跑過全套，結果以那一步的 build/test-results 為準（ci-results-check.ps1 核對）。
# -VerifyOnly：只核對給的輸入。-GameTestXml：M6 精確集合、失敗 0（gates.ps1 -Mode M6GameTest 用，可帶 -Batch）；
#   -Artifacts：release 與 sources 兩個 JAR 不得含 testmod、gametest、fault mixin、probe 類別（ModPresenceProbe 是合法 main class）。
# 五個 Assert-M6* 函式的名稱與內容要留著：m6-ci-main-only.ps1 以 AST 取用前兩個，m7-ci-gametest.ps1 取用全部五個；Assert-M6OutputFresh 與 Assert-M6Runtime 本檔已不呼叫。
param([switch]$VerifyOnly, [string]$GameTestXml='', [string]$OutputRoot='', [string]$SourceRoot='', [string]$Batch='', [string[]]$Artifacts=@())
$ErrorActionPreference='Stop'
Set-StrictMode -Version Latest
$repo=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
# 僅新 M6 CI 路徑：目標與每層祖先直接看項目，斷鏈仍能看到 reparse。
function Assert-M6DirectoryPath([string]$Path,[string]$Code='M6_OUTPUT_UNSAFE'){
    $full=[IO.Path]::GetFullPath($Path)
    $comparison=if($IsWindows){[StringComparison]::OrdinalIgnoreCase}else{[StringComparison]::Ordinal}
    if(-not $full.StartsWith($repo+[IO.Path]::DirectorySeparatorChar,$comparison)){throw "${Code}：目標必須在 checkout 內：$full"}
    $cursor=$full
    while($cursor){
        $item=$null
        try{$item=Get-Item -LiteralPath $cursor -Force -ErrorAction Stop}
        catch [Management.Automation.ItemNotFoundException] { }
        catch {throw "${Code}：無法證明目錄安全：$cursor；$($_.Exception.Message)"}
        if($null -ne $item){
            if($item.Attributes -band [IO.FileAttributes]::ReparsePoint){throw "${Code}：拒絕 reparse：$cursor"}
            if(-not $item.PSIsContainer){throw "${Code}：拒絕非目錄：$cursor"}
        }
        $cursor=[IO.Path]::GetDirectoryName($cursor)
    }
    return $full
}
function Assert-M6FreshWorld([string]$World){
    $full=Assert-M6DirectoryPath $World 'M6_FRESH_ROOT_UNSAFE'
    $children=@()
    try{$children=@(Get-ChildItem -LiteralPath $full -Force -ErrorAction Stop)}
    catch [Management.Automation.ItemNotFoundException] { }
    catch {throw "M6_FRESH_ROOT_UNSAFE：無法證明世界為空：$full；$($_.Exception.Message)"}
    if($children.Count){throw "M6_FRESH_ROOT_REQUIRED：世界必須為空或不存在：$full"}
    return $full
}
function Assert-M6OutputFresh([string]$Path){
    try{$children=@(Get-ChildItem -LiteralPath $Path -Force -ErrorAction Stop)}
    catch{throw "M6_OUTPUT_NOT_FRESH：無法證明輸出為空：$Path；$($_.Exception.Message)"}
    if($children.Count){throw "M6_OUTPUT_NOT_FRESH：輸出已有子項，請使用新 root：$Path"}
}
if(-not $OutputRoot){$OutputRoot=Join-Path $repo 'build/m6-verification'}
$OutputRoot=Assert-M6DirectoryPath $OutputRoot
if(-not(Test-Path -LiteralPath $OutputRoot)){New-Item -ItemType Directory -Path $OutputRoot | Out-Null}
$gate=$OutputRoot
if(-not $SourceRoot){$SourceRoot=Join-Path $repo 'src/testmod/java'}
# 只載入同 checkout 的五個具名純 oracle 函式；不執行 Windows runtime／move 入口。
$tokens=$null;$parseErrors=$null
$ast=[Management.Automation.Language.Parser]::ParseFile((Join-Path $PSScriptRoot 'gates.ps1'),[ref]$tokens,[ref]$parseErrors)
if($parseErrors.Count){throw 'M6_ORACLE_PARSE_FAILED'}
foreach($name in @('Save-Json','Distinct-Count','Batch-Scope','Declared-GameTests','Assert-Scope')){
    $definitions=@($ast.FindAll({param($node) $node -is [Management.Automation.Language.FunctionDefinitionAst] -and $node.Name -ceq $name},$false))
    if($definitions.Count -ne 1){throw "M6_ORACLE_FUNCTION_MISSING：$name"}
    Invoke-Expression $definitions[0].Extent.Text
}
function Assert-M6Artifact([string]$Path){
    $hits=[Collections.Generic.List[string]]::new()
    $testPaths=@(Get-ChildItem -LiteralPath $SourceRoot -Recurse -File -Filter '*.java' | ForEach-Object {([IO.Path]::GetRelativePath($SourceRoot,$_.FullName).Replace('\','/') -replace '[.]java$','')})
    function Inspect-Zip($zip,[string]$prefix){
        foreach($entry in $zip.Entries){
            $name=$entry.FullName
            $classPath=$name -replace '[.](class|java)$',''
            if(@($testPaths | Where-Object {$classPath -ceq $_ -or $classPath.StartsWith($_+'$',[StringComparison]::Ordinal)}).Count -or $name -match '(?i)testmod|gametest|quantumchamber-test[.]mixins|m1_empty[.]nbt' -or ($name -match '(?i)probe' -and $name -notin @('dev/quantumchamber/compat/ModPresenceProbe.class','dev/quantumchamber/compat/ModPresenceProbe.java'))){$hits.Add($prefix+$name)}
            if($name -eq 'fabric.mod.json'){
                $stream=[IO.StreamReader]::new($entry.Open());try{$manifest=$stream.ReadToEnd()}finally{$stream.Dispose()}
                if($manifest -match '(?i)testmod|gametest|client[-_.]?probe'){$hits.Add($prefix+'fabric.mod.json:entrypoint')}
            }
            if($name.EndsWith('.jar',[StringComparison]::OrdinalIgnoreCase)){
                $memory=[IO.MemoryStream]::new();$stream=$entry.Open()
                try{$stream.CopyTo($memory);$memory.Position=0;$nested=[IO.Compression.ZipArchive]::new($memory,[IO.Compression.ZipArchiveMode]::Read,$true);try{Inspect-Zip $nested ($prefix+$name+'!')}finally{$nested.Dispose()}}finally{$stream.Dispose();$memory.Dispose()}
            }
        }
    }
    $zip=[IO.Compression.ZipFile]::OpenRead($Path)
    try{Inspect-Zip $zip ''; $count=$zip.Entries.Count}finally{$zip.Dispose()}
    if($hits.Count){throw "M6_TESTMOD_LEAK：$Path entries=[$($hits -join ',')]"}
    return [ordered]@{path=$Path;entries=$count;sha256=(Get-FileHash -LiteralPath $Path -Algorithm SHA256).Hash;testmodHits=0}
}
function Assert-M6Runtime([string]$Log,[string]$Root){
    $text=Get-Content -LiteralPath $Log -Raw
    $boundaries=@(Get-ChildItem -LiteralPath $Root -Filter 'm4-boundary-*.json' -File -ErrorAction SilentlyContinue)
    if($boundaries.Count -or $text.Contains('M5_UNIVERSE_SUITE_END')){throw 'M6_SCOPE_MISMATCH：M6 runtime 出現 M4／M5 observer'}
    $lines=@($text -split '\r?\n' | Where-Object {$_.Contains('GameTest tick 節流 結束：')})
    if($lines.Count -ne 1){throw 'M6_PACE_MISMATCH：結束 pace 必須恰一行'}
    $m=[regex]::Match($lines[0],'ticks=(?<ticks>\d+) waited=(?<waited>\d+) waitedMs=(?<waitedMs>\d+) elapsedMs=(?<elapsedMs>\d+) tps=(?<tps>\d+(?:[.]\d+)?) minTickMs=(?<minTickMs>\d+)\s*$')
    if(-not $m.Success){throw 'M6_PACE_MISMATCH：pace 格式不符'}
    $pace=[ordered]@{ticks=[long]$m.Groups['ticks'].Value;waited=[long]$m.Groups['waited'].Value;tps=[double]::Parse($m.Groups['tps'].Value,[Globalization.CultureInfo]::InvariantCulture);minTickMs=[int]$m.Groups['minTickMs'].Value}
    if($pace.waited -le 0 -or $pace.tps -gt 100.0 -or $pace.minTickMs -ne 10){throw 'M6_PACE_MISMATCH：必須 waited>0、tps<=100.0、minTickMs=10'}
    return $pace
}
if($VerifyOnly){
    # 什麼都沒核對卻 exit 0，等於測試沒跑到卻是綠燈。
    if(-not $GameTestXml -and -not $Artifacts.Count){throw 'M6_VERIFY_INPUT_REQUIRED：-VerifyOnly 至少要給 -GameTestXml 或 -Artifacts'}
}else{
    # 世界必須全新：沿用舊世界時，測試跑在不明的狀態上。
    Assert-M6FreshWorld (Join-Path $repo 'run/gametest-legacy/world') | Out-Null
    Assert-M6FreshWorld (Join-Path $repo 'run/gametest-m6/world') | Out-Null
    $gradle=Join-Path $repo $(if($IsWindows){'gradlew.bat'}else{'gradlew'})
    $launchStart=[DateTime]::UtcNow
    & $gradle runGameTestLegacy runGameTestM6 --rerun-tasks --no-daemon --console=plain 2>&1 | Tee-Object -FilePath (Join-Path $OutputRoot 'gradle.log')
    $exit=$LASTEXITCODE
    if($exit -ne 0){throw "M6_CI_GRADLE_FAILED exit=$exit"}
    $legacyXml=Join-Path $repo 'build/gametest-legacy-results.xml'
    $GameTestXml=Join-Path $repo 'build/gametest-m6-results.xml'
    # 只認本次寫出的 XML：讀到上一次留下的舊檔時，沒跑到的測試會被當成通過。
    foreach($xml in @($legacyXml,$GameTestXml)){
        if(-not(Test-Path -LiteralPath $xml -PathType Leaf) -or (Get-Item -LiteralPath $xml).LastWriteTimeUtc -lt $launchStart){throw "M6_SCOPE_MISMATCH：XML 不是本次執行寫出的：$xml"}
    }
    $gate=Join-Path $OutputRoot 'legacy'
    if(-not(Test-Path -LiteralPath $gate)){New-Item -ItemType Directory -Path $gate | Out-Null}
    $legacy=@(Assert-Scope $legacyXml 'legacy' $SourceRoot)
    Write-Output "M6_LEGACY_SCOPE PASS cases=$($legacy.Count) xml=$legacyXml"
    $gate=$OutputRoot
}
if($GameTestXml){
    $only=if($Batch){@($Batch.Split(','))}else{@()}
    $cases=@(Assert-Scope $GameTestXml 'm6' $SourceRoot $only)
    Write-Output "M6_SCOPE PASS cases=$($cases.Count) xml=$GameTestXml"
}
if($Artifacts.Count){
    if($Artifacts.Count -ne 2){throw "M6_TESTMOD_LEAK：必須核對 release 與 sources 兩個 JAR（收到 $($Artifacts.Count) 個）"}
    foreach($artifact in $Artifacts){
        $jar=Assert-M6Artifact $artifact
        Write-Output "M6_ARTIFACT PASS entries=$($jar.entries) path=$artifact"
    }
}
