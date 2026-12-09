# M7 T4 Phase B1／B2a／P1：Windows 原生跨 JVM 鏈。close 矩陣 close-{ordinary|sealed|passable}-{cut}（39 列，B1）與 B2a 的其餘鏈（restart-*、receipt-*，5 列），
# 以及 T4 P1 的 receipt-mismatch-stop（收據不符時正常停服；halt 點在停服完成之後）、T4 P2 的 receipt-write-fail-stop（journal 正式寫出故障期間正常停服）
# 與 T4B 的 restart-close-unloaded-b（reopen 時 B 無人無票，由正式 B 收尾票收尾）；T5-5 起另有 corridor 族 10 列（corridor-*：開服接手與走廊恢復，plan :327，
# M7HomeCorridorPhases；crash 在入場、選門、返還與清理的各切點 halt，reopen 由正式 attach／返還引擎從磁碟續做），合計 57 列；T6-7a 起另有 transfer 族 7 列
# （M7HomeTransferPhases；HomePassage 真的推進：跨越窗口的三個 cut、READY 之後 AUTHORITY_UNREADABLE 封存的期限前／後、HOME_CHECK_WAIT 之後的續行、開服掃描之後的 B 端再操作），
# 合計 64 列；T7-4 起另有 entry 族 1 列（M7HomeEntryPhases 的 formal-home-trip：正式 A 旅程產生 B COMPLETE → 真實協調器出發的正式回程 → PARTICIPANT_CLOSED
# 收尾，在 after-remove halt；reopen 核 B latch 來自磁碟、開服後原玩家在 B 不出發、親手開關才有新 SID），合計 65 列。M8 T13 起另有 explore 族 13 列（M7ExplorePhases：
# 從投影艙出發的一般門旅程的跨 JVM 狀態窗口；設計見 M8 SDD t13/design.md）。M8 T14 起另有 explore-trip 族 8 列（M7ExploreTripPhases：B→C 的三個移動存檔窗口、一般門列的
# CLOSE 縫隙與 V11 的正式 A→B→C→A；設計見 M8 SDD t14/design.md），合計 86 列（M8 T13 起到 M8 T14 之前是 78 列）。
# 每列一個全新 owned root（永久保留），兩個 phase 各一個獨立 JVM：crash 在預定點 halt(77)，reopen 以新 JVM 重開、正常停服 exit 0。沿 probe-common.ps1 的 owned phase 機制
# （PID＋啟動時間身分、逾時停止、log 收集）與 m6-universe-probe.ps1 的 readonly summary＋VerifySummary＋SelfTest 做法。
# 參數：
#   -Only <列名,...>     只跑指定列（manifest 順序）；-DoorState ordinary|sealed|passable 只跑 close 矩陣該門態的 13 列（B2 CI 分片）；
#   -Family close|restart|receipt|corridor|transfer|entry|explore|explore-trip 只跑該族的列（close＝39 列、corridor＝10 列、transfer＝7 列、entry＝1 列、explore＝13 列、
#                        explore-trip＝8 列）。三個 -DoorState 分片與 restart、receipt、corridor、transfer、entry、explore、explore-trip 七族的聯集恰為全部列、互不重疊。
#   -VerifySummary <檔>  唯讀重驗已存 summary（逐列、逐 phase、逐退出碼與 receipt hash／內容）；-SelfTest 另跑負控（不改原件）。只有選擇 all、恰為 windows.native 全部 86 列（M8 T14 起；M8 T13 起到 M8 T14 之前是 78 列；T7-4 起到 M8 T13 之前是 65 列）、
#                        treeClean=true 的那一份才輸出 M7_HOME_VERIFIED_COMPLETE PASS（T4 完整 PASS）；其他（-Only、-DoorState、-Family）只輸出 M7_HOME_VERIFIED_SHARD PASS
#                        （分片 PASS）。-RequireComplete 時分片以 M7_HOME_NOT_COMPLETE 失敗。treeClean 不是 true 的 summary 一律以 M7_HOME_SAVED_TREE_DIRTY 拒絕。
#   -VerifyAggregate <檔,...>  唯讀彙總多份分片 summary（T4 B2b-2）：成員全部 treeClean、同一個 HEAD、各自通過單份驗證，列的聯集恰為 windows.native、沒有重疊；
#                        合法組合只有「三個 -DoorState 分片＋restart＋receipt＋corridor＋transfer＋entry＋explore＋explore-trip」與「close＋restart＋receipt＋corridor＋transfer＋entry＋explore＋explore-trip」。PASS 輸出 M7_HOME_AGGREGATE_COMPLETE PASS（T4 完整 PASS）。
#                        -SelfTest 另跑彙總負控與每一份成員的單份負控。
#   SelfTest 預算（使用者 2026-11-19 11:5x 裁示「上限改 1000 個＋時限 120 秒」）：每一次 -VerifySummary -SelfTest 或 -VerifyAggregate -SelfTest 呼叫各自最多
#                        1000 個負控、SelfTest 計時 120 秒；超過個數以 M7_HOME_SELFTEST_BUDGET、超過時限以 M7_HOME_SELFTEST_TIME 失敗，不抽樣、不略過負控。
#   -ExpectedHead <sha>  summary 的 HEAD；未給時用目前 HEAD
# phase receipt 位置由 testmod M7HomeProbe 固定為 <repo>/.superpowers/verification/m7-home-<nonce>/<phase>/（halt.json 或 final.json）。
param([string[]]$Only=@(),[ValidateSet('','ordinary','sealed','passable')][string]$DoorState='',[ValidateSet('','close','restart','receipt','corridor','transfer','entry','explore','explore-trip')][string]$Family='',
      [string]$VerifySummary='',[string[]]$VerifyAggregate=@(),[switch]$RequireComplete,[string]$ExpectedHead='',[switch]$SelfTest,
      [string]$EvidenceRoot='',[string]$Gradle='',
      [int]$IdleSeconds=90,[int]$PhaseMinutes=5,[int]$BlockMinutes=240,
      [int]$GradleCodePage=[Globalization.CultureInfo]::CurrentCulture.TextInfo.OEMCodePage)
$ErrorActionPreference='Stop'
Set-StrictMode -Version Latest
$Only=@($Only | ForEach-Object { $_ -split ',' } | ForEach-Object { $_.Trim() } | Where-Object { $_ })
$VerifyAggregate=@($VerifyAggregate | ForEach-Object { $_ -split ',' } | ForEach-Object { $_.Trim() } | Where-Object { $_ })
if($SelfTest -and -not $VerifySummary -and -not $VerifyAggregate.Count){throw 'M7_HOME_VERIFY_SCOPE：SelfTest 僅供唯讀 VerifySummary／VerifyAggregate'}
if($RequireComplete -and -not $VerifySummary){throw 'M7_HOME_VERIFY_SCOPE：RequireComplete 僅供 VerifySummary（VerifyAggregate 本身就要求完整）'}
if($VerifySummary -and $VerifyAggregate.Count){throw 'M7_HOME_VERIFY_SCOPE：VerifySummary 與 VerifyAggregate 只能擇一'}
if(($VerifySummary -or $VerifyAggregate.Count) -and ($Only.Count -or $DoorState -or $Family)){throw 'M7_HOME_VERIFY_SCOPE：唯讀驗證不得混入 runtime 選擇'}
if(@(@(($Only.Count -gt 0),[bool]$DoorState,[bool]$Family) | Where-Object {$_}).Count -gt 1){throw 'M7_HOME_SELECTION_MIXED：-Only、-DoorState、-Family 只能指定一個'}
$project=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
. (Join-Path $PSScriptRoot 'probe-common.ps1')
# Step 0（使用者 2026-12-01 收斂裁示第 6 條）：phase 的 server log 沿用 gate-evidence.ps1 的輪替檔選取（見 Read-M7PhaseRuntimeLog）。
. (Join-Path $PSScriptRoot 'gate-evidence.ps1')

# 固定矩陣：三門態 × 十三 cut（逐字沿 plan Task 4），之後是 B2a 的其餘鏈。Java 的 rowTable（M7HomeClosurePhases.rows）與 inventory 的 windows.native 必須與它逐項相同。
$doors=@('ordinary','sealed','passable')
$cuts=@('before-close','after-close','before-door','after-door','before-checkpoint','after-checkpoint','after-temp-force','before-publish','after-publish','after-readback','after-recheck','before-remove','after-remove')
$initialDoor=@{ordinary='CLOSED/NONE';sealed='OPEN/SEALED_X';passable='OPEN/PASSABLE_X'}
$fromExisting=@('before-door','after-door','before-checkpoint','after-checkpoint','verify-existing','after-recheck','before-remove','after-remove')
# B2a 的其餘鏈（M7HomeChainPhases.Chain；預期終局見 SDD t4b2a-report.md）：crash 的 halt 點與事件、reopen 的事件與第一次改門的 outcome、兩個 phase 必須成立的 Java 斷言。
$extraSetup=@('originRegistered','projectionWritten','entryValid','bDoorInitial','checkedArming','checkedDormant','participantInB','baselineShape')
$readySetup=@('checkedReturned2','checkedCollapsing','checkedReady','checkedPartialCrossed')
$extraReopen=@('crashReceiptMatches','homeChunksStable','journalBytesFromCrash','registryBytesFromCrash','receiptsFromCrash','bMaterializedAtStart','bDoorDiskState',
    'participantLoginPose','participantStill','activeRemoved','reopenEvents','reopenDoorOutcome','reopenCheckpoint','noEarlyUnlock','receiptClose','receiptSession','receiptFiles',
    'bDoorClosedOut','aDoorUntouched','registryEnd','resourcesReleased','playerClosedDoorKept','noRepairAfterRemoval')
$extras=@(
    [pscustomobject]@{row='restart-enable-before-entry';family='restart';door='ordinary';cut='registry-saved';index=-1;crash=@();reopen=@($cuts);outcome=@('APPLIED')
        crashObserved=@($extraSetup+@('baselineEnabled','disableNotAcked','registryDisabledInMemory','stopNotWritten','eventQueued','journalFileUnchanged','registryFileRewritten'))
        reopenObserved=@($extraReopen+@('aDoorAtStart','playerClosedDoor','earlyRowFromCrash','earlyRegistryDisabled','enableBeforeScanPending','scanLatchedStop','registryStillDisabled','resumeRejected','repairAfterScan'))}
    [pscustomobject]@{row='restart-ready-stop-crossed';family='restart';door='passable';cut='repaired-saved';index=-1;crash=@();reopen=@($cuts);outcome=@('APPLIED')
        crashObserved=@($extraSetup+$readySetup+@('disableAcked','readyStopLatched','repairAcked','stopKeptAfterRepair','baselineRepaired','aDoorUnchanged'))
        reopenObserved=@($extraReopen+@('aDoorAtStart','playerClosedDoor','readyStopFromCrash','registryRepaired','inStartupSet','crossedKept'))}
    [pscustomobject]@{row='restart-ready-low-no-root';family='restart';door='passable';cut='low-saved';index=-1;crash=@();reopen=@($cuts);outcome=@('APPLIED')
        crashObserved=@($extraSetup+$readySetup+@('spawnChunkRadiusZero','spawnSearchAvoidsA','aPowered','poweredNoLatch','aLow','lowNoLatch','baselineLow','aDoorUnchanged'))
        reopenObserved=@($extraReopen+@('playerClosedDoor','readyLowFromCrash','scanNoLatchOnLow','aNotLoadedAtStart','spawnSearchAvoidsA','aNotLoadedAfterLogin','inStartupSet','crossedKept','aNeverLoadedDuringClose'))}
    # T4B（spec v1.6 C）：READY 時 crash，reopen 時 B 無人無票（不讀 B 門、參與者收尾之後才登入），正式 B 收尾票載入 B 收尾；所以沒有 bDoorDiskState。
    [pscustomobject]@{row='restart-close-unloaded-b';family='restart';door='passable';cut='ready-saved';index=-1;crash=@();reopen=@($cuts);outcome=@('APPLIED')
        crashObserved=@($extraSetup+$readySetup+@('baselineReady','aDoorUnchanged'))
        reopenObserved=@(@($extraReopen | Where-Object {$_ -cne 'bDoorDiskState'})+@('aDoorAtStart','playerClosedDoor','readyFromCrash','inStartupSet','bNotLoadedAtStart','crossedKept','bClosedByTheEntryTicket'))}
    [pscustomobject]@{row='receipt-existing';family='receipt';door='ordinary';cut='remove-rejected';index=-1;crash=@($cuts[0..11]+@('remove-rejected'));reopen=$fromExisting;outcome=@('UNCHANGED')
        crashObserved=@($extraSetup+@('disableAcked','stopLatched'))
        reopenObserved=@($extraReopen+@('aDoorAtStart','playerClosedDoor','closeFromCrash','busyAtStart'))}
    [pscustomobject]@{row='receipt-player-closed';family='receipt';door='ordinary';cut='player-closed';index=-1;crash=@($cuts);reopen=@();outcome=@()
        crashObserved=@($extraSetup+@('disableAcked','stopLatched','participantStill','crashEventsFull','crashReceiptRoot','crashClosedOutOpen','crashPlayerClosedDoor'))
        reopenObserved=@($extraReopen+@('aDoorAtStart','journalEmptyAtStart','notBusyAtStart','closedDoorKeptAfterRestart'))}
    # T4 P1：熱列移除失敗（RESTORED，journal dirty）之後竄改收據、放標記與 gamerule，正常停服；halt 點 stopped 在停服完成（SERVER_STOPPED）之後。
    [pscustomobject]@{row='receipt-mismatch-stop';family='receipt';door='ordinary';cut='stopped';index=-1;crash=@($cuts[0..11]+@('remove-rejected'));reopen=$fromExisting;outcome=@('UNCHANGED')
        crashObserved=@($extraSetup+@('disableAcked','stopLatched','removalRestored','receiptPublishedExact','receiptTampered','markersPlaced','stopCompleted','journalCleanAfterStop',
            'journalRowAfterStop','receiptKeptAfterStop','adminErrorOnce','receiptRestored'))
        reopenObserved=@($extraReopen+@('aDoorAtStart','playerClosedDoor','closeFromCrash','busyAtStart','stopSavedLevel','stopSavedMarkers'))}
    # T4 P2：熱列移除失敗（RESTORED，journal dirty）之後武裝 journal 正式寫出的 atomic move 故障，autosave 一次（失敗、保留 pending）、放標記與 gamerule，正常停服；
    # halt 點 stopped 在停服完成（SERVER_STOPPED）之後。
    [pscustomobject]@{row='receipt-write-fail-stop';family='receipt';door='ordinary';cut='stopped';index=-1;crash=@($cuts[0..11]+@('remove-rejected'));reopen=$fromExisting;outcome=@('UNCHANGED')
        crashObserved=@($extraSetup+@('disableAcked','stopLatched','removalRestored','receiptPublishedExact','autosaveNoThrow','autosaveKeptPending','markersPlaced','stopCompleted',
            'stopRetriedWrite','journalHeldAfterStop','journalFileUnchangedAfterStop','journalRowAfterStop','receiptKeptAfterStop','nativeErrorOnce','noSessionError'))
        reopenObserved=@($extraReopen+@('aDoorAtStart','playerClosedDoor','closeFromCrash','busyAtStart','stopSavedLevel','stopSavedMarkers'))}
)
# T5-5：corridor 族（M7HomeCorridorPhases；設計稿 7.1、7.4）。crash／reopen 的事件序列只有 HOME checkpoint 的 HEAD／RETURN（本 SID）與第 10 列的 close 13 cut；
# readback 通知只當 cut、不錄。crashObserved／reopenObserved 是兩個 phase 必須成立的 Java 斷言。
$cpHead='home-checkpoint-head';$cpReturn='home-checkpoint-return'
$corridorCrashSetup=@('freshJournal','freshCatalog','freshReceipts','originRegistered','projectionWritten','entryValid','bDoorClosed','bPowered','participantsInB','baselineSaved','homeStarted')
$corridorSelect=@('corridorBaselineSaved','selectAccepted')
$corridorReopen=@('crashReceiptMatches','journalBytesFromCrash','bMaterializedAtStart','journalRowFromCrash','reservationRestoredAtStart','corridorProtectedAtStart','noTicketBeforeLifecycle',
    'busyAtStart','aPresenceBusy','bTicketFormal','bLoadedByFormalTicket','participantLoginPose','fenceReadyAtFirstMove','neverInA','returnedToB','participantsAvailable','checkpointOnce',
    'corridorClearedAtEnd','quietKept','bNotLoadedAtStart')
$corridorNoClose=@('noEntryTicket','noRootTicket','noCloseEvents')
$corridorRemoved=@('convertedToReturning','releaseAcked','ticketReleased','notBusy')
$corridorDormant=@('selectionKept','ticketReleased','dormantLockHeld')
$corridorSpecs=[ordered]@{
    'arming'=@(@('checkedArming','recordVersionThree'),@($corridorNoClose+$corridorRemoved+@('aDoorUnchanged','stayedInB')),@())
    'superposition'=@(@('corridorBaselineSaved','recordVersionThree'),@($corridorNoClose+$corridorRemoved+@('aDoorUnchanged','doorWitnessPrecondition','restoredHomeDoorConsumed','entranceDoorNotHome')),@())
    'select-pending'=@(@($corridorSelect+@('selectPendingAtHalt')),@($corridorNoClose+$corridorRemoved+@('noSelectionEver')),@())
    'select-unconfirmed'=@(@($corridorSelect+@('selectUnconfirmedAtHalt')),@($corridorNoClose+$corridorDormant+@('selectionFromDisk')),@())
    'measured'=@(@($corridorSelect+@('selectedNoneReturned')),@($corridorNoClose+$corridorDormant),@())
    'partial-returned'=@(@($corridorSelect+@('selectedNoneReturned','secondDisconnected','firstReturnedInB')),@($corridorNoClose+$corridorDormant+@('firstStayedInB','secondReturnedNextTick')),@())
    'cleanup-before'=@(@($corridorSelect+@('selectedNoneReturned','cleanupBeforeAtHalt')),@($corridorNoClose+$corridorDormant+@('stayedInB')),@($cpHead))
    'cleanup-after'=@(@($corridorSelect+@('selectedNoneReturned','cleanupAfterAtHalt')),@($corridorNoClose+$corridorDormant+@('stayedInB')),@($cpHead,$cpReturn))
    'collapsing-partial'=@(@($corridorSelect+@('selectedNoneReturned','secondDisconnected','firstReturnedInB','checkedCollapsing')),@($corridorNoClose+@('ticketHeld','collapsingLockHeld','noPrepare','firstStayedInB','secondReturnedNextTick')),@())
    'measured-stopped'=@(@($corridorSelect+@('selectedNoneReturned','rootDisabledAcked','stopLatchedDurable','registrySaved')),
        @('sourceTicketReleasedBeforeClose','entryTicketNeverTaken','closedByRootDisabled','registryStillDisabled','aDoorUnchanged','bDoorOpen','notBusy'),@())
}
$corridors=@(foreach($cut in $corridorSpecs.Keys){
    $s=$corridorSpecs[$cut]
    [pscustomobject]@{row="corridor-$cut";family='corridor';door='ordinary';cut=$cut;index=-1;players=$(if($cut -cin @('partial-returned','collapsing-partial')){2}else{1})
        crash=@($s[2]);reopen=@(@($cpHead,$cpReturn)+$(if($cut -ceq 'measured-stopped'){$cuts}else{@()}))
        crashObserved=@($corridorCrashSetup+$s[0]);reopenObserved=@($corridorReopen+$s[1])}
})
# T6-7a：transfer 族（M7HomeTransferPhases；T6 設計稿 9.1）。列名就是 cut 名。crash 的事件序列是 HomePassage 的錄製事件（root-ticket-acquired、ready-committed）與 cut 點；
# reopen 是回程終局 owner 的 close 13 cut（第 6 列續行到 READY、不收尾：root-ticket-acquired、ready-committed）。crashObserved／reopenObserved 是兩個 phase 必須成立的 Java 斷言。
$transferCrashCommon=@('freshJournal','freshCatalog','freshReceipts','originRegistered','projectionWritten','entryValid','bDoorClosed','bPowered','transferBaselineSaved','cutReached')
$transferEntry=@('participantsInB','baselineSaved','homeStarted','selectAccepted','collapsingCommitted','returnedToB','readyCommitted')
$transferDormant=@('checkedDormant','participantOutsideB','baselineSaved','dormantObservedOutside','participantEnteredB')
$transferUnreadable=@('collapsingCommitted','readyCommitted','authorityUnreadableArmed','sealedUnreadableChecked')
$transferReopenCommon=@('crashReceiptMatches','journalBytesFromCrash','bMaterializedAtStart','busyAtStart','loginPose','crossedFromDisk','neverReplayed','homePassageTicks',
    'passageStepsClean','closedBy','rootTicketReleased','rootTicketReleasedAtStop','quietKept')
$transferReady=@('root-ticket-acquired','ready-committed')
$transferSpecs=[ordered]@{
    'move-before-crossed'=@(@($transferEntry+@('crossedNotWritten','movedToA','playerDataStillB')),@('journalRowFromCrash','timingKept','stayedInB','bDoorOpenAtEnd'),
        @($transferReady+@('move-before-crossed')))
    'crossed-before-player-save'=@(@($transferEntry+@('crossedChecked','movedToA','savePlayerDataNotReached')),@('journalRowFromCrash','timingKept','stayedInB','bDoorOpenAtEnd'),
        @($transferReady+@('move-before-crossed','crossed-before-player-save')))
    'move-and-save'=@(@($transferEntry+@('crossedChecked','playerDataSavedAtCut')),@('journalRowFromCrash','timingKept','arrivedInA'),
        @($transferReady+@('move-before-crossed','crossed-before-player-save','move-and-save')))
    'ready-unreadable-early'=@(@($transferDormant+$transferUnreadable),@('journalRowFromCrash','timingKept','restartVerified','noReopen','bDoorClosedOnDisk'),@($transferReady+@('sealed-unreadable')))
    'ready-unreadable-late'=@(@($transferDormant+$transferUnreadable+@('timeSetPastExpiry')),
        @('journalRowFromCrash','timingKept','restartVerified','noReopen','expiredAtStart','bNotLoadedAtStart','entryTicketTaken'),@($transferReady+@('sealed-unreadable')))
    'late-full-prepare'=@(@($transferDormant+@('rootFullArmed','checkWaitEntered','rootFullWasBlocked','prepareMembraneAtCut')),
        @('journalRowFromCrash','bDoorMembraneOnDisk','startupDoorNormalized','reacquiredAfterCheckWait','openedAfterReacquire','noStopReason','readyTicketHeldBeforeStop'),
        @('root-ticket-acquired','check-wait'))
    'b-reentry-after-enable'=@(@('checkedDormant','participantInB','baselineEnabled','disableNotAcked','registryDisabledInMemory','stopNotWritten','eventQueued','journalFileUnchanged',
        'registryFileRewritten'),@('earlyRowFromCrash','earlyRegistryDisabled','enableBeforeScanPending','scanLatchedStop','registryStillDisabled','participantInsideAtStart',
        'startupTriggerBeforeClose','noCollapsingAfterTrigger','repairAfterTrigger','timingKept'),@())
}
$transfers=@(foreach($cut in $transferSpecs.Keys){
    $s=$transferSpecs[$cut]
    [pscustomobject]@{row=$cut;family='transfer';door='ordinary';cut=$cut;index=-1;players=1;crash=@($s[2]);reopen=@($(if($cut -ceq 'late-full-prepare'){$transferReady}else{$cuts}))
        crashObserved=@($transferCrashCommon+$s[0]);reopenObserved=@($transferReopenCommon+$s[1])}
})
# T7-4：entry 族（M7HomeEntryPhases；T7 設計稿 10.1 第 1 列，收斂裁示第 2 條只此一列）。crash 的事件序列是回程終局 owner 的 13 個 cut（PARTICIPANT_CLOSED 收尾，在 after-remove halt），
# reopen 沒有收尾事件。crashObserved／reopenObserved 是兩個 phase 必須成立的 Java 斷言（含 T7-3 規格席 D-1 的 (a)(b)(c)）。
$entries=@([pscustomobject]@{row='formal-home-trip';family='entry';door='ordinary';cut='after-remove';index=-1;players=2;crash=@($cuts);reopen=@()
    crashObserved=@('freshJournal','freshCatalog','freshReceipts','originRegistered','participantsInA','aDoorOpenedByHand','aNotStartedWhileOpen','aDoorClosedByHand','aStartedByHandClose',
        'newDoorSelected','aResolved','aPassageReady','bComplete','aTripEnded','participantsInB','bNotStartedWhileOpen','bDoorClosedByHand','bStartedByCoordinator','homeRowIdentity',
        'uniqueHomeDoor','homeSelectAccepted','homeReady','titleSent','p2StillInB','rowRemoved','receiptParticipantClosed','bLatched','p2InB','p2BuffActive','bDoorClosed','bPowered',
        'p1InA','p1DiskInA','p2DiskInB','aUnchangedAtHalt')
    reopenObserved=@('crashReceiptMatches','journalBytesFromCrash','receiptsFromCrash','latchFromDiskWithoutClose','bMaterializedAtStart','receiptExact','loginFromDisk1','loginFromDisk2',
        'reopenPrecondition','p1InASameXyz','aUnchanged','noStartBeforeReclose','entryEvaluated','evaluatedAfterAttach','entryAllBeforeFirstEvaluation','p2DoorOpenedByHand',
        'p2DoorClosedByHand','newSidAfterReclose')})
# M8 T13：explore 族（M7ExplorePhases；SDD t13/design.md 第 2、6 節）。列名是 explore-<cut>。crash 的事件是讀回故障、原生存檔、M5 crash 窗口或 HomePassage 的 cut，
# reopen 的事件是 READY 的錄製或回程終局 owner 的 13 個 cut。end 是 reopen 的終局種類（COLLAPSING、READY、REMOVED、SEALED）。crashObserved／reopenObserved 是兩個 phase 必須成立的 Java 斷言。
$exploreCrashCommon=@('freshJournal','freshCatalog','freshReceipts','originRegistered','projectionWritten','entryValid','bDoorClosed','bPowered','baselineSaved','cutReached')
$exploreReopenCommon=@('crashReceiptMatches','journalBytesFromCrash','bMaterializedAtStart','journalRowFromCrash','busyAtStart','rootUntouched','noStepFailures')
$exploreDeparted=@('homeStarted','corridorReady','recordVersionThree')
$exploreMoved=@('readbackFaulted','selectNotConfirmed','pendingIsAttempt','diskIsAttempt','firstToldSelectFailed','otherRejected')
$exploreMovedReopen=@('selectionFromDisk','attachKeptSelection','neverInA','returnedToB','leasesCleared','committedFromDisk')
$exploreReady=@('readyCommitted','projectionComplete','bDoorPassable')
$exploreRestart=@('participantLoginPose','restartClosed','receiptIsExplore','removedAtEnd','bDoorOpenAtEnd','bLatchedAtEnd','stayedInB','quietKept')
# 第 6 列的 cut 位置，必須與 M7ExplorePhases.SOURCE_CUT_AFTER_CHECKPOINT 相同（設計稿 2.6）：$true＝主案（checkpoint 之後、移除之前），$false＝備案（改門之後、checkpoint 之前）。
$exploreSourceAfterCheckpoint=$true
$exploreSpecs=[ordered]@{
    'select-moved'=@(2,@('journal-readback-fault'),@(),@($exploreDeparted+$exploreMoved),$exploreMovedReopen,'COLLAPSING')
    'select-moved-saved'=@(2,@('journal-readback-fault','native-save-exact-attempt'),@(),@($exploreDeparted+$exploreMoved+@('nativeSaveExactAttempt','restartRequired','laterCommitFails')),
        $exploreMovedReopen,'COLLAPSING')
    'home-select-pending'=@(2,@('journal-readback-fault'),@(),@($exploreDeparted+@('homeSelectAccepted','otherToldHomeSelecting','holderToldChecking','journalUnchangedByClicks',
            'readbackFaulted','selectNotConfirmed','pendingIsHomeEdge','diskIsHomeEdge','firstToldSelectFailed','occupancyReleased','otherRejected')),
        @('homeSelectionFromDisk','attachKeptSelection','neverInA','returnedToB','leasesCleared','m7RowContinued'),'COLLAPSING')
    'selected-returning'=@(2,@(),@(),@($exploreDeparted+@('generalSelected','secondDisconnected','committedLive','firstReturnedInB')),
        @('attachKeptSelection','firstStayedInB','neverInA','secondReturned','leasesCleared','destinationKept'),'COLLAPSING')
    'selected-dormant'=@(1,@(),@(),@('provisionalClaimed','checkedDormant','participantOutsideB'),
        @('noTicketAtStart','participantLoginPose','noCommitWhileOutside','enteredB','committedOnEntry'),'COLLAPSING')
    'source-after-door'=@(1,@(if($exploreSourceAfterCheckpoint){'destination-checkpoint','source-remove-fault'}else{'destination-checkpoint'}),@('destination-checkpoint'),
        @(@('provisionalClaimed','checkedCollapsing','sourceDestination','doorChangedAtCut','notRemovedAtCut','noLatchNoReceipt')+@(if($exploreSourceAfterCheckpoint){'removeFaultArmed','removeFaulted'})),
        @(@('bNotLoadedAtStart','bTicketFormal','bLoadedByFormalTicket',$(if($exploreSourceAfterCheckpoint){'bDoorOpenAtStart'}else{'bDoorClosedAtStart'}),'bUnpoweredBeforeRedo','participantOffline',
            'redoCheckpointOnce','removedAtEnd','bDoorOpenAtEnd','noLatchNoReceipt','authoritiesUnchanged','quietKept')+@(if($exploreSourceAfterCheckpoint){'doorKeptOpenDuringRedo'})),'REMOVED')
    'after-materialize'=@(1,@('discovery-appended'),@('ready-committed'),
        @('provisionalClaimed','checkedCollapsing','participantOutsideB','discoveryAppendedAtCut','catalogActiveAtCut','worldMaterializedAtCut','noProjectionAtCut'),
        @(@('participantLoginPose','noCommitWhileOutside','enteredB','resolveIdempotent')+$exploreReady),'READY')
    'before-complete'=@(1,@('destination-checkpoint'),@('ready-committed'),@('provisionalClaimed','checkedCollapsing','projectionPendingAtCut','membraneAtCut','notReadyAtCut'),
        @(@('pendingFromDisk','participantLoginPose','firstWriteAgain')+$exploreReady),'READY')
    'ready-restart'=@(1,@(),@($cuts),@('provisionalClaimed','checkedReady','passableSaved','noCrossed'),$exploreRestart,'REMOVED')
    'ready-unreadable'=@(1,@('sealed-unreadable'),@($cuts),@('provisionalClaimed','checkedReady','authorityUnreadableArmed','sealedUnreadableChecked','bDoorClosedAtCut'),
        @($exploreRestart+@('noReopen')),'REMOVED')
    'dead-root-selected'=@(1,@(),@('ready-committed'),@('provisionalClaimed','rootDismantled','checkedDormant','participantOutsideB','rootRemovedSaved'),
        @(@('rootAbsentAtStart','participantLoginPose','noCommitWhileOutside','noStopLatched','enteredB','committedOnEntry')+$exploreReady),'READY')
    'unreadable-invalid'=@(1,@(),@(),@('provisionalClaimed','checkedCollapsing','participantOutsideB','sealedUnreadableNeverOpened'),
        @('mismatchedAtStart','participantLoginPose','noCommitWhileOutside','enteredB','retriedOnce','resealedPermanent','adminErrorOnce','noDestinationProgress','rootReleasable'),'SEALED')
    'old-unselected'=@(1,@(),@(),@($exploreDeparted+@('cancelAccepted','provisionalClaimed','m7FormatRow')),
        @('m7RowFromDisk','convertedToReturning','neverInA','returnedToB','m7RowNeverUpgraded','removedAtEnd','quietKept'),'REMOVED')
}
$explores=@(foreach($cut in $exploreSpecs.Keys){
    $s=$exploreSpecs[$cut]
    [pscustomobject]@{row="explore-$cut";family='explore';door='ordinary';cut=$cut;index=-1;players=$s[0];crash=@($s[1]);reopen=@($s[2]);end=$s[5]
        crashObserved=@($exploreCrashCommon+$s[3]);reopenObserved=@($exploreReopenCommon+$s[4])}
})
# M8 T14：explore-trip 族（M7ExploreTripPhases；SDD t14/design.md 第 2、4 節）。列名不含數字（T4 檔 nonce 樣式）。crash 的事件是 READY 的錄製、
# 跨越的三個存檔窗口與（close 列）到 cut 為止的結案事件；reopen 的事件是之後的結案事件（沿 close 矩陣的分組）。終局一律 REMOVED。
$tripCrashCommon=@('freshJournal','freshCatalog','freshReceipts','originRegistered','projectionWritten','entryValid','bDoorClosed','bPowered','cutReached')
$tripReopenCommon=@('crashReceiptMatches','journalBytesFromCrash','loginPose','neverReplayed','noStepFailures','removedAtEnd','quietKept')
$tripReady=@('provisionalClaimed','checkedCollapsing','readyCommitted','baselineSaved')
$tripMoves=@('ready-committed','move-before-crossed','crossed-before-player-save','move-and-save')
$exploreTripSpecs=[ordered]@{
    'move-before-crossed'=@(@($tripMoves[0..1]),@($cuts),'RESTART_CLOSED',@($tripReady+@('crossedNotWritten','movedToC','playerDataStillB')),@('busyAtStart','crossedFromDisk','stayedInB','bLatchedAtEnd'))
    'crossed-before-save'=@(@($tripMoves[0..2]),@($cuts),'ALL_CROSSED',@($tripReady+@('crossedChecked','movedToC','savePlayerDataNotReached')),@('busyAtStart','crossedFromDisk','stayedInB','bLatchedAtEnd'))
    'move-and-save'=@(@($tripMoves),@($cuts),'ALL_CROSSED',@($tripReady+@('crossedChecked','playerDataSavedAtCut')),@('busyAtStart','crossedFromDisk','arrivedInC','bLatchedAtEnd'))
    'close-before-close'=@(@($tripMoves+@($cuts[0..0])),@($cuts),'ALL_CROSSED',@($tripReady+@('crossedChecked','noCloseAtCut')),@('busyAtStart','crossedFromDisk','arrivedInC','bLatchedAtEnd'))
    'close-after-door'=@(@($tripMoves+@($cuts[0..3])),@($cuts[2..12]),'ALL_CROSSED',@($tripReady+@('crossedChecked','closeCommittedAtCut','bDoorChangedAtCut')),
        @('busyAtStart','crossedFromDisk','arrivedInC','receiptExact','bLatchedAtEnd'))
    'close-after-publish'=@(@($tripMoves+@($cuts[0..8])),@($fromExisting),'ALL_CROSSED',@($tripReady+@('crossedChecked','receiptPublishedAtCut')),
        @('busyAtStart','crossedFromDisk','arrivedInC','receiptExact','bLatchedAtEnd'))
    'close-after-remove'=@(@($tripMoves+@($cuts)),@(),'ALL_CROSSED',@($tripReady+@('crossedChecked','removedAtCut','receiptPublishedAtCut')),
        @('arrivedInC','receiptExact','bLatchFromDisk'))
    'continuous-trip'=@(@(@('a-arrived-b','b-departed','general-selected','ready-committed','arrived-c','c-departed','home-selected','home-arrived')+@($cuts)),@(),'ALL_CROSSED',
        @('aTripArrivedB','bDepartedByHand','generalSelectedAtB','arrivedC','contextIsCatalogC','existingPoolLegal','cDepartedByHand','homeSelectedRv2','arrivedAtSameXyz',
          'homeArrivedTitle','closedAllCrossed','receiptRv2'),@('cLatchFromDisk','originalPlayerStill','noNewSid'))
}
$exploreTrips=@(foreach($cut in $exploreTripSpecs.Keys){
    $s=$exploreTripSpecs[$cut]
    $name=if($cut -ceq 'continuous-trip'){'formal-continuous-trip'}else{"explore-$cut"}
    [pscustomobject]@{row=$name;family='explore-trip';door='ordinary';cut=$cut;index=-1;players=1;crash=@($s[0]);reopen=@($s[1]);reason=$s[2];end='REMOVED'
        crashObserved=@($tripCrashCommon+$s[3]);reopenObserved=@($tripReopenCommon+$s[4])}
})
$manifest=@(@(foreach($door in $doors){for($i=0;$i -lt $cuts.Count;$i++){[pscustomobject]@{row="close-$door-$($cuts[$i])";family='close';door=$door;cut=$cuts[$i];index=$i}}})+$extras+$corridors+$transfers+$entries+$explores+$exploreTrips)
$inventory=Get-Content -LiteralPath (Join-Path $PSScriptRoot 'm7-inventory.json') -Raw | ConvertFrom-Json
if(@($inventory.windows.native).Count -ne $manifest.Count -or (@($inventory.windows.native) -join ',') -cne ($manifest.row -join ',')){throw 'M7_HOME_INVENTORY：m7-inventory.json windows.native 與固定矩陣不符'}
$shards=@(@(foreach($door in $doors){,@($manifest | Where-Object {$_.family -ceq 'close' -and $_.door -ceq $door} | ForEach-Object row)})+@(foreach($name in 'restart','receipt','corridor','transfer','entry','explore','explore-trip'){,@($manifest | Where-Object family -CEQ $name | ForEach-Object row)}))
if(((@($shards | ForEach-Object {$_.Count})) -join ',') -cne '13,13,13,4,4,10,7,1,13,8' -or ((@($shards | ForEach-Object {$_}) | Sort-Object) -join ',') -cne (($manifest.row | Sort-Object) -join ',') -or @($shards | ForEach-Object {$_} | Sort-Object -Unique).Count -ne $manifest.Count){throw 'M7_HOME_SHARDS：三個 -DoorState 分片與 restart、receipt、corridor、transfer、entry、explore、explore-trip 七族的聯集必須恰為全部列且互不重疊'}

function Get-M7Group($spec) {
    if($spec.family -cne 'close'){return $spec.family.ToUpperInvariant()}
    if($spec.index -eq 0){return 'A'}
    if($spec.index -le $cuts.IndexOf('before-publish')){return 'B'}
    if($spec.index -le $cuts.IndexOf('before-remove')){return 'C'}
    return 'D'
}
function Get-M7CrashEvents($spec) { if($spec.family -cne 'close'){return @($spec.crash)}; return @($cuts[0..$spec.index]) }
function Get-M7ReopenEvents($spec) {
    if($spec.family -cne 'close'){return @($spec.reopen)}
    switch(Get-M7Group $spec){
        'A' {return @($cuts)}
        'B' {return @($cuts[2..12])}
        'C' {return $fromExisting}
        default {return @()}
    }
}
function Get-M7Selection {
    if($Only.Count){
        foreach($name in $Only){if($name -cnotin $manifest.row){throw "M7_HOME_ROW_UNKNOWN：$name"}}
        if(@($Only | Sort-Object -Unique).Count -ne $Only.Count){throw 'M7_HOME_ROW_DUPLICATE'}
        return [pscustomobject]@{mode='only';doorState='';family='';rows=@($manifest | Where-Object {$_.row -cin $Only} | ForEach-Object row)}
    }
    if($DoorState){return [pscustomobject]@{mode='doorState';doorState=$DoorState;family='';rows=@($manifest | Where-Object {$_.family -ceq 'close' -and $_.door -ceq $DoorState} | ForEach-Object row)}}
    if($Family){return [pscustomobject]@{mode='family';doorState='';family=$Family;rows=@($manifest | Where-Object family -CEQ $Family | ForEach-Object row)}}
    return [pscustomobject]@{mode='all';doorState='';family='';rows=@($manifest.row)}
}
function Get-M7Spec([string]$Name) {
    $spec=@($manifest | Where-Object row -CEQ $Name)
    if($spec.Count -ne 1){throw "M7_HOME_ROW_UNKNOWN：$Name"}
    return $spec[0]
}
function Test-M7Json($a,$b) { return (ConvertTo-Json -InputObject $a -Depth 20 -Compress) -ceq (ConvertTo-Json -InputObject $b -Depth 20 -Compress) }
function Get-M7Names($files) { return @(@($files) | ForEach-Object name) }
function Assert-M7Identity($receipt,$spec,[string]$Phase,[string]$Nonce,[string]$StartupNonce) {
    if($receipt.producer -cne 'M7HomeProbe' -or $receipt.m7ProbeSchema -ne 1 -or $receipt.row -cne $spec.row -or $receipt.door -cne $spec.door -or $receipt.cut -cne $spec.cut -or $receipt.group -cne (Get-M7Group $spec) -or $receipt.phase -cne $Phase -or $receipt.nonce -cne $Nonce -or $receipt.startupNonce -cne $StartupNonce){throw "M7_HOME_RECEIPT_IDENTITY：$($spec.row)/$Phase"}
    if((@($receipt.rowTable) -join ',') -cne ($manifest.row -join ',')){throw "M7_HOME_ROW_TABLE：$($spec.row)/$Phase"}
    if($receipt.runtimeScope -cne 'testmod-present' -or 'quantumchamber-testmod' -cnotin @($receipt.loadedModIds)){throw "M7_HOME_RUNTIME_SCOPE：$($spec.row)/$Phase"}
    if(@($receipt.failures).Count){throw "M7_HOME_JAVA_FAILURES：$($spec.row)/$Phase $(@($receipt.failures) -join ' | ')"}
}
# 正式 checkpoint 呼叫：relevant 集合只含 B、等於 homeChunks，而且涵蓋 B 門 25 格所在的每一個 chunk（setup.doorChunks 由 Java 以幾何獨立計算，不經 production，B1 審查 M2）。
function Assert-M7Checkpoint($call,$setup,[bool]$ReceiptPresent) {
    $worlds=@($call.worlds)
    if($worlds.Count -ne 1 -or $worlds[0].world -cne $setup.entryWorld -or (@($worlds[0].chunks) -join '|') -cne (@($setup.homeChunks) -join '|') -or $call.activeClose -ne $true -or $call.bDoor -cne 'OPEN/NONE' -or $call.receiptPresent -ne $ReceiptPresent){throw 'M7_HOME_CHECKPOINT'}
    $door=@($setup.doorChunks)
    if($door.Count -eq 0 -or @($door | Where-Object {$_ -cnotin @($worlds[0].chunks)}).Count){throw 'M7_HOME_CHECKPOINT_DOOR_CHUNKS'}
}
# crash：halt 乾淨、事件序列恰為 cut 之前的前綴、crash 當下的磁碟／記憶體狀態依預期終局表。
function Assert-M7Crash($receipt,$spec,[string]$Nonce,[string]$StartupNonce) {
    Assert-M7Identity $receipt $spec 'crash' $Nonce $StartupNonce
    if($receipt.status -cne 'HALT' -or $receipt.ending -cne 'HALT' -or $receipt.hit -ne 1 -or @($receipt.refused).Count){throw "M7_HOME_HALT_NOT_CLEAN：$($spec.row)"}
    $names=@($receipt.events | ForEach-Object event)
    if(($names -join ',') -cne ((Get-M7CrashEvents $spec) -join ',')){throw "M7_HOME_CRASH_EVENTS：$($spec.row) $($names -join ',')"}
    $door=@($receipt.events | Where-Object event -CEQ 'after-door' | ForEach-Object detail)
    if($spec.index -ge $cuts.IndexOf('after-door') -and ($door -join ',') -cne 'APPLIED'){throw "M7_HOME_CRASH_DOOR_OUTCOME：$($spec.row)"}
    $b=$receipt.baseline;$h=$receipt.atHalt;$setup=$receipt.setup
    if($b.bDoorInitial -cne $initialDoor[$spec.door] -or $b.registryEnabled -ne $false -or $b.busy -ne $true -or @($b.receipts).Count -ne 0){throw "M7_HOME_BASELINE：$($spec.row)"}
    $closeKind=if($spec.index -eq 0){'NONE'}elseif($spec.index -eq 12){'ABSENT'}else{'CLOSE'}
    $flushedKind=if($h.flushed.present){$h.flushed.close.kind}else{'ABSENT'}
    if($flushedKind -cne $closeKind -or $h.current.present -ne $h.flushed.present -or $h.pending -or $h.rollForwardPending -or $h.quarantined){throw "M7_HOME_CRASH_JOURNAL：$($spec.row) $flushedKind"}
    if($closeKind -ceq 'CLOSE' -and ($h.flushed.close.reason -cne 'ROOT_DISABLED' -or $h.flushed.close.doorGoal -cne 'OPEN' -or $h.flushed.stopReason -cne 'ROOT_DISABLED')){throw "M7_HOME_CRASH_CLOSE：$($spec.row)"}
    $dat="$($setup.sid).dat";$names=Get-M7Names $h.receipts
    $kinds=@(foreach($name in $names){if($name -ceq $dat){'dat'}elseif($name -cmatch '^publish-.*\.tmp$'){'tmp'}else{"other:$name"}})
    $expectedKinds=@(if($spec.index -lt 6){}elseif($spec.index -lt 8){'tmp'}elseif($spec.index -lt 10){'dat','tmp'}else{'dat'})
    if(($kinds -join ',') -cne ($expectedKinds -join ',')){throw "M7_HOME_CRASH_RECEIPTS：$($spec.row) $($kinds -join ',')"}
    if($expectedKinds.Count -eq 2 -and @($h.receipts)[0].sha256 -cne @($h.receipts)[1].sha256){throw "M7_HOME_CRASH_RECEIPT_LINK：$($spec.row)"}
    if([bool]$h.receipt.present -ne ($spec.index -ge 8)){throw "M7_HOME_CRASH_RECEIPT_LOOKUP：$($spec.row)"}
    $bDoor=if($spec.index -ge $cuts.IndexOf('after-door')){'OPEN/NONE'}else{$initialDoor[$spec.door]}
    if($h.bDoor -cne $bDoor -or $h.aDoor -cne $b.aDoor -or -not (Test-M7Json $h.pose $b.pose) -or $h.busy -ne ($spec.index -ne 12)){throw "M7_HOME_CRASH_STATE：$($spec.row) bDoor=$($h.bDoor)"}
    $calls=@($receipt.checkpoints)
    if($calls.Count -ne $(if($spec.index -ge $cuts.IndexOf('before-checkpoint')){1}else{0})){throw "M7_HOME_CRASH_CHECKPOINTS：$($spec.row)"}
    foreach($call in $calls){Assert-M7Checkpoint $call $setup $false}
}
# reopen：從磁碟續做的事件序列、收據與檔案、兩側門格、資源、零移動與「移除後不修舊門」依預期終局表。
function Assert-M7Reopen($receipt,$spec,$crash,[string]$Nonce,[string]$StartupNonce) {
    Assert-M7Identity $receipt $spec 'reopen' $Nonce $StartupNonce
    if($receipt.status -cne 'PASS' -or $receipt.ending -cne 'STOP' -or $receipt.stopRequested -ne $true -or $receipt.stoppingSeen -ne $true -or $receipt.stoppedSeen -ne $true){throw "M7_HOME_REOPEN_FAILED：$($spec.row)"}
    if(-not (Test-M7Json $receipt.setup $crash.setup)){throw "M7_HOME_REOPEN_SETUP：$($spec.row)"}
    $group=Get-M7Group $spec
    $names=@($receipt.events | ForEach-Object event)
    if(($names -join ',') -cne ((Get-M7ReopenEvents $spec) -join ',')){throw "M7_HOME_REOPEN_EVENTS：$($spec.row) $($names -join ',')"}
    $door=@($receipt.events | Where-Object event -CEQ 'after-door' | ForEach-Object detail)
    $outcome=if($group -ceq 'D'){''}elseif($spec.index -ge $cuts.IndexOf('after-checkpoint')){'UNCHANGED'}else{'APPLIED'}
    if(($door -join ',') -cne $outcome){throw "M7_HOME_REOPEN_DOOR_OUTCOME：$($spec.row) $($door -join ',')"}
    if($receipt.startFiles.journalSha256 -cne $crash.atHalt.journalSha256 -or -not (Test-M7Json @($receipt.startFiles.receipts) @($crash.atHalt.receipts))){throw "M7_HOME_REOPEN_START_FILES：$($spec.row)"}
    $diskDoor=if($spec.index -ge $cuts.IndexOf('after-checkpoint')){'OPEN/NONE'}else{$initialDoor[$spec.door]}
    $s=$receipt.start
    if($s.bDoor -cne $diskDoor -or $s.aDoor -cne $crash.baseline.aDoor -or $s.busy -ne ($group -cne 'D') -or -not (Test-M7Json $s.pose $crash.baseline.pose)){throw "M7_HOME_REOPEN_START：$($spec.row) bDoor=$($s.bDoor)"}
    $e=$receipt.end
    if($e.current.present -or $e.flushed.present -or $e.pending -or $e.rollForwardPending -or $e.quarantined -or $e.journalSessions -ne 0 -or $e.bDoor -cne 'OPEN/NONE' -or $e.aDoor -cne $crash.baseline.aDoor -or $e.busy -or $e.rootTicketLease -or -not (Test-M7Json $e.pose $crash.baseline.pose)){throw "M7_HOME_REOPEN_END：$($spec.row)"}
    $close=$e.receipt.close
    if(-not $e.receipt.present -or $close.kind -cne 'CLOSE' -or $close.reason -cne 'ROOT_DISABLED' -or $close.doorGoal -cne 'OPEN' -or $close.evidence -cne "RootStop[reason=ROOT_DISABLED, observedAtGameTime=$($crash.baseline.stoppedAt)]" -or $e.receipt.session -cne $crash.baseline.stoppedRow){throw "M7_HOME_REOPEN_RECEIPT：$($spec.row)"}
    switch($group){
        'A' {if([long]$close.closedAt -lt [long]$s.gameTime){throw "M7_HOME_REOPEN_CLOSE_ORIGIN：$($spec.row)"}}
        'D' {if(-not (Test-M7Json $close $crash.atHalt.receipt.close)){throw "M7_HOME_REOPEN_CLOSE_ORIGIN：$($spec.row)"}}
        default {if(-not (Test-M7Json $close $crash.atHalt.flushed.close)){throw "M7_HOME_REOPEN_CLOSE_ORIGIN：$($spec.row)"}}
    }
    $dat="$($crash.setup.sid).dat";$end=@($e.receipts);$atCrash=@($crash.atHalt.receipts)
    $filesOk=switch($group){
        'A' {(Get-M7Names $end) -join ',' -ceq $dat}
        'B' {
            if($atCrash.Count -eq 0){(Get-M7Names $end) -join ',' -ceq $dat}
            else{$end.Count -eq 2 -and $atCrash.Count -eq 1 -and (Test-M7Json @($end | Where-Object name -CNE $dat) @($atCrash)) -and @($end | Where-Object name -CEQ $dat)[0].sha256 -ceq $atCrash[0].sha256}
        }
        default {Test-M7Json $end $atCrash}
    }
    if(-not $filesOk){throw "M7_HOME_REOPEN_RECEIPT_FILES：$($spec.row)"}
    $calls=@($receipt.checkpoints)
    if($calls.Count -ne $(if($group -ceq 'D'){0}else{1})){throw "M7_HOME_REOPEN_CHECKPOINTS：$($spec.row)"}
    foreach($call in $calls){Assert-M7Checkpoint $call $crash.setup ($group -ceq 'C')}
    if($receipt.quiet.bDoor -cne 'CLOSED/NONE' -or $receipt.quiet.ticks -ne 40){throw "M7_HOME_REOPEN_QUIET：$($spec.row)"}
    foreach($key in @('journalBytesFromCrash','receiptsFromCrash','journalRowFromCrash','bDoorDiskState','participantLoginPose','activeRemoved','reopenEvents','reopenCheckpoint','receiptClose','receiptCloseOrigin','receiptSession','receiptFiles','resourcesReleased','noRepairAfterRemoval')){
        if($receipt.observed.PSObject.Properties.Name -cnotcontains $key -or $receipt.observed.$key -ne $true){throw "M7_HOME_REOPEN_OBSERVED：$($spec.row) $key"}
    }
}
function Assert-M7Observed($receipt,$spec,[string]$Phase,[string[]]$Keys,[string]$Code) {
    foreach($key in $Keys){
        if($receipt.observed.PSObject.Properties.Name -cnotcontains $key -or $receipt.observed.$key -ne $true){throw "$($Code)：$($spec.row) $key"}
    }
}
function Get-M7Events($receipt,[string]$Name) { return @(@($receipt.events) | Where-Object event -CEQ $Name) }
# B2a 其餘鏈的 crash：halt 乾淨、事件序列恰為預定、各列 crash 當下的磁碟／記憶體狀態依 t4b2a-report.md 的預期終局表。
function Assert-M7ExtraCrash($receipt,$spec,[string]$Nonce,[string]$StartupNonce) {
    Assert-M7Identity $receipt $spec 'crash' $Nonce $StartupNonce
    if($receipt.status -cne 'HALT' -or $receipt.ending -cne 'HALT' -or $receipt.hit -ne 1 -or @($receipt.refused).Count){throw "M7_HOME_HALT_NOT_CLEAN：$($spec.row)"}
    $names=@($receipt.events | ForEach-Object event)
    if(($names -join ',') -cne ((Get-M7CrashEvents $spec) -join ',')){throw "M7_HOME_CRASH_EVENTS：$($spec.row) $($names -join ',')"}
    Assert-M7Observed $receipt $spec 'crash' $spec.crashObserved 'M7_HOME_CRASH_OBSERVED'
    $b=$receipt.baseline;$h=$receipt.atHalt;$setup=$receipt.setup
    if($setup.chain -cne $spec.row -or $b.bDoor -cne $initialDoor[$spec.door] -or @($b.receipts).Count -ne 0 -or $b.busy -ne $true){throw "M7_HOME_BASELINE：$($spec.row)"}
    $dat="$($setup.sid).dat"
    $ok=switch($spec.row){
        'restart-enable-before-entry' {
            $h.flushed.present -and $h.flushed.stopReason -ceq 'NONE' -and $h.flushed.close.kind -ceq 'NONE' -and $h.current.text -ceq $h.flushed.text -and $h.flushed.text -ceq $b.row -and
            $h.queued -eq $true -and $h.registryEnabled -eq $false -and $b.registryEnabled -eq $true -and $h.journalSha256 -ceq $b.journalSha256 -and $h.registrySha256 -cne $b.registrySha256 -and
            @($h.receipts).Count -eq 0 -and $h.busy -eq $true -and $h.bDoor -ceq 'CLOSED/NONE'
        }
        'restart-ready-stop-crossed' {
            $h.flushed.present -and $h.flushed.state -ceq 'PASSAGE_READY' -and $h.flushed.stopReason -ceq 'ROOT_DISABLED' -and $h.flushed.close.kind -ceq 'NONE' -and $h.flushed.text -ceq $b.row -and
            $h.queued -eq $false -and $h.registryEnabled -eq $true -and @($b.crossed).Count -eq 1 -and @($b.crossed)[0] -ceq $setup.crossedOffline -and @($h.receipts).Count -eq 0 -and $h.busy -eq $true -and $h.bDoor -ceq 'OPEN/PASSABLE_X'
        }
        'restart-ready-low-no-root' {
            $h.flushed.present -and $h.flushed.state -ceq 'PASSAGE_READY' -and $h.flushed.stopReason -ceq 'NONE' -and $h.flushed.text -ceq $b.row -and $h.queued -eq $false -and
            $h.registryEnabled -eq $true -and $h.registryPowerState -ceq 'RETURNING' -and @($b.crossed).Count -eq 1 -and @($h.receipts).Count -eq 0 -and $h.busy -eq $true -and $h.bDoor -ceq 'OPEN/PASSABLE_X'
        }
        'restart-close-unloaded-b' {
            $h.flushed.present -and $h.flushed.state -ceq 'PASSAGE_READY' -and $h.flushed.stopReason -ceq 'NONE' -and $h.flushed.close.kind -ceq 'NONE' -and $h.flushed.text -ceq $b.row -and
            $h.queued -eq $false -and $h.registryEnabled -eq $true -and @($b.crossed).Count -eq 1 -and @($h.receipts).Count -eq 0 -and $h.busy -eq $true -and $h.bDoor -ceq 'OPEN/PASSABLE_X' -and
            $h.entryTicketLease -eq $false
        }
        'receipt-existing' {
            $h.flushed.present -and $h.current.present -and $h.current.text -ceq $h.flushed.text -and $h.flushed.close.kind -ceq 'CLOSE' -and $h.flushed.close.reason -ceq 'ROOT_DISABLED' -and
            -not $h.pending -and -not $h.rollForwardPending -and -not $h.quarantined -and ((Get-M7Names $h.receipts) -join ',') -ceq $dat -and $h.receipt.present -eq $true -and
            $h.bDoor -ceq 'OPEN/NONE' -and $h.busy -eq $true -and ((@(Get-M7Events $receipt 'after-door') | ForEach-Object detail) -join ',') -ceq 'APPLIED' -and
            ((@(Get-M7Events $receipt 'remove-rejected') | ForEach-Object detail) -join ',') -ceq 'RESTORED'
        }
        'receipt-player-closed' {
            -not $h.flushed.present -and -not $h.current.present -and $h.journalSessions -eq 0 -and ((Get-M7Names $h.receipts) -join ',') -ceq $dat -and $h.receipt.present -eq $true -and
            $h.bDoor -ceq 'CLOSED/NONE' -and $h.busy -eq $false
        }
        'receipt-mismatch-stop' {
            # 記憶體欄位是停服前的快照；journal／registry／收據清單是停服、還原收據之後的檔案。停服時收據仍是竄改後那份、管理員 ERROR 恰一則；之後還原成原本那份。
            $st=$receipt.stop
            $h.flushed.present -and $h.current.present -and $h.current.text -ceq $h.flushed.text -and $h.flushed.close.kind -ceq 'CLOSE' -and $h.flushed.close.reason -ceq 'ROOT_DISABLED' -and
            -not $h.pending -and -not $h.rollForwardPending -and -not $h.quarantined -and ((Get-M7Names $h.receipts) -join ',') -ceq $dat -and $h.receipt.present -eq $true -and
            $h.bDoor -ceq 'OPEN/NONE' -and $h.busy -eq $true -and ((@(Get-M7Events $receipt 'after-door') | ForEach-Object detail) -join ',') -ceq 'APPLIED' -and
            ((@(Get-M7Events $receipt 'remove-rejected') | ForEach-Object detail) -join ',') -ceq 'RESTORED' -and $receipt.stoppingSeen -eq $true -and $receipt.stoppedSeen -eq $true -and
            $st.tamperedReceiptSha256 -cne $st.originalReceiptSha256 -and $st.receiptAfterStopSha256 -ceq $st.tamperedReceiptSha256 -and @($h.receipts)[0].sha256 -ceq $st.originalReceiptSha256 -and
            $st.adminErrors -eq 1 -and @($st.adminErrorEntries).Count -eq 1 -and @($st.adminErrorEntries)[0].StartsWith('QUANTUMCHAMBER_COLLAPSE|',[StringComparison]::Ordinal)
        }
        'receipt-write-fail-stop' {
            # 記憶體欄位是停服前的快照（autosave 的寫出已失敗、保留 pending）；journal／registry／收據清單是停服、解除故障之後的檔案。停服時的存檔重試寫出又失敗：
            # journal 檔與停服前相同、收據不變、原生存檔的 ERROR（TICK marker）恰一則、這個 SID 沒有收據 ERROR。
            $st=$receipt.stop
            $h.flushed.present -and $h.current.present -and $h.current.text -ceq $h.flushed.text -and $h.flushed.close.kind -ceq 'CLOSE' -and $h.flushed.close.reason -ceq 'ROOT_DISABLED' -and
            $h.pending -eq $true -and -not $h.rollForwardPending -and -not $h.quarantined -and ((Get-M7Names $h.receipts) -join ',') -ceq $dat -and $h.receipt.present -eq $true -and
            $h.bDoor -ceq 'OPEN/NONE' -and $h.busy -eq $true -and ((@(Get-M7Events $receipt 'after-door') | ForEach-Object detail) -join ',') -ceq 'APPLIED' -and
            ((@(Get-M7Events $receipt 'remove-rejected') | ForEach-Object detail) -join ',') -ceq 'RESTORED' -and $receipt.stoppingSeen -eq $true -and $receipt.stoppedSeen -eq $true -and
            $st.autosaveThrown -ceq 'NONE' -and $st.faultHits -eq 2 -and $st.journalBeforeSha256 -ceq $st.journalAfterStopSha256 -and $h.journalSha256 -ceq $st.journalBeforeSha256 -and
            $st.originalReceiptSha256 -ceq $st.receiptAfterStopSha256 -and @($h.receipts)[0].sha256 -ceq $st.originalReceiptSha256 -and $st.sessionErrors -eq 0 -and
            $st.nativeErrors -eq 1 -and @($st.nativeErrorEntries).Count -eq 1 -and @($st.nativeErrorEntries)[0].StartsWith('QUANTUMCHAMBER_COLLAPSE_TICK|',[StringComparison]::Ordinal)
        }
        default {$false}
    }
    if(-not $ok){throw "M7_HOME_CRASH_STATE：$($spec.row)"}
    if(-not (Test-M7Json $h.pose $b.pose)){throw "M7_HOME_CRASH_POSE：$($spec.row)"}
    $calls=@($receipt.checkpoints)
    if($calls.Count -ne $(if($spec.family -ceq 'receipt'){1}else{0})){throw "M7_HOME_CRASH_CHECKPOINTS：$($spec.row)"}
    foreach($call in $calls){Assert-M7Checkpoint $call $setup $false}
}
# B2a 其餘鏈的 reopen：開服掃描前後、從磁碟續做的事件序列、收據與檔案、兩側門格、資源、零移動與收尾後玩家關門不被舊旅程打開。
function Assert-M7ExtraReopen($receipt,$spec,$crash,[string]$Nonce,[string]$StartupNonce) {
    Assert-M7Identity $receipt $spec 'reopen' $Nonce $StartupNonce
    if($receipt.status -cne 'PASS' -or $receipt.ending -cne 'STOP' -or $receipt.stopRequested -ne $true -or $receipt.stoppingSeen -ne $true -or $receipt.stoppedSeen -ne $true){throw "M7_HOME_REOPEN_FAILED：$($spec.row)"}
    if(-not (Test-M7Json $receipt.setup $crash.setup)){throw "M7_HOME_REOPEN_SETUP：$($spec.row)"}
    $names=@($receipt.events | ForEach-Object event)
    if(($names -join ',') -cne ((Get-M7ReopenEvents $spec) -join ',')){throw "M7_HOME_REOPEN_EVENTS：$($spec.row) $($names -join ',')"}
    if(((@(Get-M7Events $receipt 'after-door') | ForEach-Object detail) -join ',') -cne (@($spec.outcome) -join ',')){throw "M7_HOME_REOPEN_DOOR_OUTCOME：$($spec.row)"}
    $sf=$receipt.startFiles
    if($sf.journalSha256 -cne $crash.atHalt.journalSha256 -or $sf.registrySha256 -cne $crash.atHalt.registrySha256 -or -not (Test-M7Json @($sf.receipts) @($crash.atHalt.receipts))){throw "M7_HOME_REOPEN_START_FILES：$($spec.row)"}
    $e0=$receipt.early;$s=$receipt.start;$e=$receipt.end;$b=$crash.baseline
    $existing=$spec.row -cin @('receipt-existing','receipt-mismatch-stop','receipt-write-fail-stop')
    # T4B：B 無人無票列開服時不讀 B 門（NOT_LOADED）、參與者還沒登入（NONE）。
    $unloadedB=$spec.row -ceq 'restart-close-unloaded-b'
    $diskDoor=if($existing){'OPEN/NONE'}elseif($unloadedB){'NOT_LOADED'}else{$initialDoor[$spec.door]}
    $startPose=if($unloadedB){'NONE'}else{$b.pose}
    if($s.bDoor -cne $diskDoor -or $s.busy -ne ($spec.row -cne 'receipt-player-closed') -or -not (Test-M7Json $s.pose $startPose)){throw "M7_HOME_REOPEN_START：$($spec.row) bDoor=$($s.bDoor)"}
    $earlyOk=switch($spec.row){
        'restart-enable-before-entry' {$e0.stopped -eq $false -and $e0.registryEnabled -eq $false -and $e0.enableBeforeScan -eq $false -and $e0.registryEnabledAfterEnable -eq $false -and $e0.rowAfterEnable -ceq $b.row}
        'restart-ready-low-no-root' {$e0.stopped -eq $false -and $e0.aLoaded -eq $false -and $e0.registryEnabled -eq $true}
        'restart-close-unloaded-b' {$e0.stopped -eq $false -and $e0.registryEnabled -eq $true}
        'restart-ready-stop-crossed' {$e0.stopped -eq $true -and $e0.registryEnabled -eq $true}
        default {$true}
    }
    if(-not $earlyOk){throw "M7_HOME_REOPEN_EARLY：$($spec.row)"}
    $expectedDoor=if($spec.row -ceq 'receipt-player-closed'){'CLOSED/NONE'}else{'OPEN/NONE'}
    $repaired=$spec.family -ceq 'restart'
    if($e.current.present -or $e.flushed.present -or $e.pending -or $e.rollForwardPending -or $e.quarantined -or $e.journalSessions -ne 0 -or $e.bDoor -cne $expectedDoor -or $e.busy -or $e.rootTicketLease -or
        $e.entryTicketLease -ne $false -or $e.registryEnabled -ne $repaired -or -not (Test-M7Json $e.pose $b.pose)){throw "M7_HOME_REOPEN_END：$($spec.row)"}
    # T4B（spec v1.6 C）：B 無人無票列在 CLOSE 凍結之後的每一個交接事件都持有 B 收尾票、B 沒有玩家，凍結之前（before-close、after-close）沒有票；其他列 B 由測試票保持，從不取 B 收尾票。
    $ticketBad=@(if($unloadedB){@($receipt.events) | Where-Object {$_.entryTicket -ne ($_.event -cnotin @('before-close','after-close')) -or $_.bPlayers -ne 0}}else{@($receipt.events) | Where-Object {$_.entryTicket -ne $false}})
    if($ticketBad.Count){throw "M7_HOME_REOPEN_B_TICKET：$($spec.row) $(@($ticketBad | ForEach-Object {"$($_.event):$($_.entryTicket)/$($_.bPlayers)"}) -join ',')"}
    $close=$e.receipt.close
    $reason=if($spec.row -cin @('restart-ready-low-no-root','restart-close-unloaded-b')){'RESTART_CLOSED'}else{'ROOT_DISABLED'}
    if(-not $e.receipt.present -or $close.kind -cne 'CLOSE' -or $close.reason -cne $reason -or $close.doorGoal -cne 'OPEN'){throw "M7_HOME_REOPEN_RECEIPT：$($spec.row)"}
    $originOk=switch($spec.row){
        'restart-enable-before-entry' {$close.evidence -ceq "RootStop[reason=ROOT_DISABLED, observedAtGameTime=$($e0.gameTime)]" -and [long]$close.closedAt -ge [long]$e0.gameTime}
        'restart-ready-stop-crossed' {$close.evidence -ceq "RootStop[reason=ROOT_DISABLED, observedAtGameTime=$($b.stoppedAt)]" -and [long]$close.closedAt -ge [long]$e0.gameTime}
        'restart-ready-low-no-root' {$close.evidence -ceq "RestartClosed[startupInstanceUuid=$($receipt.startupInstance), observedAtGameTime=$($close.closedAt)]" -and [long]$close.closedAt -ge [long]$e0.gameTime}
        'restart-close-unloaded-b' {$close.evidence -ceq "RestartClosed[startupInstanceUuid=$($receipt.startupInstance), observedAtGameTime=$($close.closedAt)]" -and [long]$close.closedAt -ge [long]$e0.gameTime}
        'receipt-existing' {Test-M7Json $close $crash.atHalt.flushed.close}
        'receipt-mismatch-stop' {Test-M7Json $close $crash.atHalt.flushed.close}
        'receipt-write-fail-stop' {Test-M7Json $close $crash.atHalt.flushed.close}
        'receipt-player-closed' {Test-M7Json $close $crash.atHalt.receipt.close}
        default {$false}
    }
    if(-not $originOk){throw "M7_HOME_REOPEN_CLOSE_ORIGIN：$($spec.row)"}
    $dat="$($crash.setup.sid).dat"
    $filesOk=if($spec.family -ceq 'restart'){((Get-M7Names $e.receipts) -join ',') -ceq $dat}else{Test-M7Json @($e.receipts) @($crash.atHalt.receipts)}
    if(-not $filesOk){throw "M7_HOME_REOPEN_RECEIPT_FILES：$($spec.row)"}
    $calls=@($receipt.checkpoints)
    if($calls.Count -ne $(if($spec.row -ceq 'receipt-player-closed'){0}else{1})){throw "M7_HOME_REOPEN_CHECKPOINTS：$($spec.row)"}
    foreach($call in $calls){Assert-M7Checkpoint $call $crash.setup $existing}
    if(@(Get-M7Events $receipt 'before-remove' | Where-Object {$_.busy -ne $true}).Count -or @(Get-M7Events $receipt 'after-remove' | Where-Object {$_.busy -ne $false}).Count){throw "M7_HOME_REOPEN_UNLOCK：$($spec.row)"}
    if($spec.row -ceq 'restart-ready-low-no-root' -and (@(@($receipt.events) | Where-Object {$_.aLoaded -ne $false}).Count -or $e0.aLoaded -ne $false)){throw "M7_HOME_REOPEN_A_LOADED：$($spec.row)"}
    if($receipt.quiet.bDoor -cne 'CLOSED/NONE' -or $receipt.quiet.ticks -ne 40){throw "M7_HOME_REOPEN_QUIET：$($spec.row)"}
    Assert-M7Observed $receipt $spec 'reopen' $spec.reopenObserved 'M7_HOME_REOPEN_OBSERVED'
}
# T5-5 corridor 族的 crash：halt 乾淨、事件序列恰為預定、Java 斷言，以及 crash 當下 journal（記憶體三份與磁碟的 strict decode）依設計稿 7.4 的預期。
function Assert-M7CorridorCrash($receipt,$spec,[string]$Nonce,[string]$StartupNonce) {
    Assert-M7Identity $receipt $spec 'crash' $Nonce $StartupNonce
    if($receipt.status -cne 'HALT' -or $receipt.ending -cne 'HALT' -or $receipt.hit -ne 1 -or @($receipt.refused).Count){throw "M7_HOME_HALT_NOT_CLEAN：$($spec.row)"}
    $names=@($receipt.events | ForEach-Object event)
    if(($names -join ',') -cne (@($spec.crash) -join ',')){throw "M7_HOME_CRASH_EVENTS：$($spec.row) $($names -join ',')"}
    Assert-M7Observed $receipt $spec 'crash' $spec.crashObserved 'M7_HOME_CRASH_OBSERVED'
    $h=$receipt.atHalt;$f=$h.flushed;$d=$h.disk
    $common=$f.present -and $h.current.present -and $d.decoded -eq $true -and $h.busy -eq $true -and $h.reservation -eq $true -and @($f.leases).Count -ge 1 -and
        [int]$f.participants -eq $spec.players -and @($receipt.setup.participants).Count -eq $spec.players -and @($receipt.expectedLogin).Count -eq $spec.players
    $unselected=$f.selected -eq $false -and [int]$f.returned -eq 0 -and -not $h.pending.present -and $d.text -ceq $f.text
    $measured=$f.state -ceq 'MEASURED' -and $f.selected -eq $true -and -not $h.pending.present -and $d.text -ceq $f.text
    $ok=$common -and $(switch($spec.cut){
        'arming' {$unselected -and $f.state -ceq 'ARMING' -and $h.homeSourceTicket -eq $true -and $h.rootTicket -eq $false -and [int]$h.inB -eq $spec.players}
        'superposition' {$unselected -and $f.state -ceq 'SUPERPOSITION' -and $h.homeSourceTicket -eq $true -and $h.rootTicket -eq $false -and [int]$h.inB -eq 0}
        'select-pending' {$unselected -and $f.state -ceq 'SUPERPOSITION' -and $h.homeSourceTicket -eq $true -and $h.rootTicket -eq $true -and [int]$h.inB -eq 0}
        'select-unconfirmed' {$f.state -ceq 'SUPERPOSITION' -and $f.selected -eq $false -and $h.pending.present -and $h.pending.state -ceq 'MEASURED' -and $h.pending.selected -eq $true -and
            $d.state -ceq 'MEASURED' -and $d.selected -eq $true -and $d.text -ceq $h.pending.text}
        'measured' {$measured -and [int]$f.returned -eq 0 -and $f.stopReason -ceq 'NONE'}
        'partial-returned' {$measured -and [int]$f.returned -eq 1 -and $f.stopReason -ceq 'NONE'}
        'cleanup-before' {$measured -and [int]$f.returned -eq $spec.players -and $h.corridorClearedInMemory -eq $true}
        'cleanup-after' {$measured -and [int]$f.returned -eq $spec.players -and $h.corridorClearedInMemory -eq $true}
        'collapsing-partial' {$f.state -ceq 'COLLAPSING' -and $f.selected -eq $true -and [int]$f.returned -eq 1 -and -not $h.pending.present -and $d.text -ceq $f.text}
        'measured-stopped' {$measured -and [int]$f.returned -eq 0 -and $f.stopReason -ceq 'ROOT_DISABLED' -and $null -ne $receipt.baseline.stoppedAt}
        default {$false}
    })
    if(-not $ok){throw "M7_HOME_CORRIDOR_CRASH：$($spec.row) flushed=$($f.state)/$($f.selected)/$($f.returned) pending=$($h.pending.present)"}
}
# T5-5 corridor 族的 reopen：從磁碟續做的事件序列、B 由正式 B 來源票載入、參與者從未出現在 A、各列終局（設計稿 7.4）、靜止期與 Java 斷言。
function Assert-M7CorridorReopen($receipt,$spec,$crash,[string]$Nonce,[string]$StartupNonce) {
    Assert-M7Identity $receipt $spec 'reopen' $Nonce $StartupNonce
    if($receipt.status -cne 'PASS' -or $receipt.ending -cne 'STOP' -or $receipt.stopRequested -ne $true -or $receipt.stoppingSeen -ne $true -or $receipt.stoppedSeen -ne $true){throw "M7_HOME_REOPEN_FAILED：$($spec.row)"}
    if(-not (Test-M7Json $receipt.setup $crash.setup)){throw "M7_HOME_REOPEN_SETUP：$($spec.row)"}
    $names=@($receipt.events | ForEach-Object event)
    if(($names -join ',') -cne (@($spec.reopen) -join ',')){throw "M7_HOME_REOPEN_EVENTS：$($spec.row) $($names -join ',')"}
    if($receipt.startFiles.journalSha256 -cne $crash.atHalt.journalSha256){throw "M7_HOME_REOPEN_START_FILES：$($spec.row)"}
    # B 由正式 B 來源票載入；第 10 列的 close 事件當下 B 來源票已釋放、不取 B 收尾票；任何事件都不持 B 收尾票。
    $ticketBad=@(@($receipt.events) | Where-Object {$_.entryTicket -ne $false -or ($_.event -cnotin @($cpHead,$cpReturn) -and $_.homeSourceTicket -ne $false)})
    if($receipt.observed.PSObject.Properties.Name -cnotcontains 'bLoadedByFormalTicket' -or $receipt.observed.bLoadedByFormalTicket -ne $true -or $ticketBad.Count){
        throw "M7_HOME_CORRIDOR_B_TICKET：$($spec.row) $(@($ticketBad | ForEach-Object {"$($_.event):$($_.homeSourceTicket)/$($_.entryTicket)"}) -join ',')"}
    $trace=@($receipt.trace)
    if($trace.Count -lt $spec.players -or @($trace | Where-Object {$_.world -ceq 'minecraft:overworld'}).Count){throw "M7_HOME_CORRIDOR_NEVER_A：$($spec.row)"}
    $e=$receipt.end
    $common=$e.entryTicket -eq $false -and $e.rootTicket -eq $false -and $e.participantsAvailable -eq $true -and $e.reservation -eq $false -and $e.pending -eq $false -and
        [int]$e.inB -eq $spec.players -and $e.releaseComplete -eq $false
    $removed=-not $e.flushed.present -and -not $e.current.present -and $e.homeSourceTicket -eq $false -and $e.busy -eq $false
    $settled=$e.flushed.present -and $e.flushed.selected -eq $true -and @($e.flushed.leases).Count -eq 0 -and [int]$e.flushed.returned -eq $spec.players -and $e.busy -eq $true
    $ok=$common -and $(switch($spec.cut){
        {$_ -cin @('arming','superposition','select-pending','measured-stopped')} {$removed}
        'collapsing-partial' {$settled -and $e.flushed.state -ceq 'COLLAPSING' -and $e.homeSourceTicket -eq $true}
        default {$settled -and $e.flushed.state -ceq 'MEASURED' -and $e.homeSourceTicket -eq $false}
    })
    if(-not $ok){throw "M7_HOME_CORRIDOR_END：$($spec.row) present=$($e.flushed.present) ticket=$($e.homeSourceTicket) busy=$($e.busy)"}
    if($receipt.quiet.ticks -ne 40){throw "M7_HOME_REOPEN_QUIET：$($spec.row)"}
    Assert-M7Observed $receipt $spec 'reopen' $spec.reopenObserved 'M7_HOME_REOPEN_OBSERVED'
}
# T6-7a transfer 族的 crash：halt 乾淨、事件序列恰為預定、cut 當下的 checked 列、Crossed、磁碟上的 playerdata（＝reopen 的預期登入位置）與各列狀態（設計稿 9.1），以及 Java 斷言。
function Assert-M7TransferCrash($receipt,$spec,[string]$Nonce,[string]$StartupNonce) {
    Assert-M7Identity $receipt $spec 'crash' $Nonce $StartupNonce
    if($receipt.status -cne 'HALT' -or $receipt.ending -cne 'HALT' -or $receipt.hit -ne 1 -or @($receipt.refused).Count){throw "M7_HOME_HALT_NOT_CLEAN：$($spec.row)"}
    $names=@($receipt.events | ForEach-Object event)
    if(($names -join ',') -cne (@($spec.crash) -join ',')){throw "M7_HOME_CRASH_EVENTS：$($spec.row) $($names -join ',')"}
    $h=$receipt.atHalt;$f=$h.flushed;$pd=$h.playerData;$e=$receipt.expectedLogin;$bWorld=$receipt.setup.entryWorld;$a='minecraft:overworld'
    $crossed=@($f.crossed) -join ','
    $expectedCrossed=if($spec.cut -cin @('crossed-before-player-save','move-and-save')){$receipt.setup.participant}else{''}
    # Crossed、checked（current＝flushed、沒有待寫出）、沒有 stop／CLOSE／收據、仍 busy；磁碟上的 playerdata 就是預期登入位置。
    $common=$f.present -and $h.current.present -and $h.current.text -ceq $f.text -and -not $h.pending -and -not $h.rollForwardPending -and -not $h.quarantined -and
        $f.stopReason -ceq 'NONE' -and $f.close.kind -ceq 'NONE' -and @($h.receipts).Count -eq 0 -and $h.busy -eq $true -and $crossed -ceq $expectedCrossed -and
        [int]$f.participants -eq 1 -and $null -ne $e -and $pd.exists -eq $true
    $ok=$common -and $pd.world -ceq $e.world -and $pd.x -ceq $e.x -and $pd.y -ceq $e.y -and $pd.z -ceq $e.z -and $(switch($spec.cut){
        {$_ -cin @('move-before-crossed','crossed-before-player-save')} {$f.state -ceq 'PASSAGE_READY' -and [long]$f.opened -ge 0 -and $h.pose.world -ceq $a -and $e.world -ceq $bWorld -and $h.rootTicket -eq $true}
        'move-and-save' {$f.state -ceq 'PASSAGE_READY' -and [long]$f.opened -ge 0 -and $h.pose.world -ceq $a -and (Test-M7Json $e $h.pose)}
        {$_ -cin @('ready-unreadable-early','ready-unreadable-late')} {
            $f.state -ceq 'SEALED' -and $f.sealed -ceq 'AUTHORITY_UNREADABLE' -and [long]$f.opened -ge 0 -and $h.rootTicket -eq $false -and $h.bDoor -ceq 'CLOSED/NONE' -and $e.world -ceq $bWorld -and
            $(if($spec.cut -ceq 'ready-unreadable-late'){[long]$h.gameTime -ge [long]$f.expires}else{[long]$h.gameTime -lt [long]$f.expires})}
        'late-full-prepare' {$f.state -ceq 'COLLAPSING' -and [long]$f.opened -eq -1 -and $h.rootTicket -eq $false -and $h.bDoor -ceq 'OPEN/SEALED_X' -and $e.world -ceq $bWorld}
        'b-reentry-after-enable' {$f.state -ceq 'MEASURED' -and [int]$f.leases -eq 0 -and $h.registryEnabled -eq $false -and $h.queued -eq $true -and $h.bDoor -ceq 'CLOSED/NONE' -and $e.world -ceq $bWorld}
        default {$false}
    })
    if(-not $ok){throw "M7_HOME_TRANSFER_CRASH_STATE：$($spec.row) state=$($f.state) crossed=$crossed playerData=$(if($pd.exists){$pd.world}else{'ABSENT'})"}
    Assert-M7Observed $receipt $spec 'crash' $spec.crashObserved 'M7_HOME_CRASH_OBSERVED'
}
# T6-7a transfer 族的 reopen：沒有補傳（跨越事件、換世界）、從磁碟續做的事件序列、依真檔登入、HomePassage 真的推進、A 準備票（終局與停服之後，方案 #19）、收尾原因與證據、
# Crossed 與 timing、各列的見證（不重開、期限已過、opened 不早於重取、B 端再操作不復活），以及 Java 斷言。
function Assert-M7TransferReopen($receipt,$spec,$crash,[string]$Nonce,[string]$StartupNonce) {
    Assert-M7Identity $receipt $spec 'reopen' $Nonce $StartupNonce
    if($receipt.status -cne 'PASS' -or $receipt.ending -cne 'STOP' -or $receipt.stopRequested -ne $true -or $receipt.stoppingSeen -ne $true -or $receipt.stoppedSeen -ne $true){throw "M7_HOME_REOPEN_FAILED：$($spec.row)"}
    if(-not (Test-M7Json $receipt.setup $crash.setup)){throw "M7_HOME_REOPEN_SETUP：$($spec.row)"}
    $names=@($receipt.events | ForEach-Object event)
    $replay=@($names | Where-Object {$_ -cin @('move-before-crossed','crossed-before-player-save','move-and-save','crossed')})
    $worlds=@(@($receipt.trace) | ForEach-Object world | Sort-Object -Unique)
    if($replay.Count -or $worlds.Count -ne 1){throw "M7_HOME_TRANSFER_REPLAY：$($spec.row) events=$($names -join ',') worlds=$($worlds -join ',')"}
    if(($names -join ',') -cne (@($spec.reopen) -join ',')){throw "M7_HOME_REOPEN_EVENTS：$($spec.row) $($names -join ',')"}
    if($receipt.startFiles.journalSha256 -cne $crash.atHalt.journalSha256){throw "M7_HOME_REOPEN_START_FILES：$($spec.row)"}
    $loginWorld=if($spec.cut -ceq 'move-and-save'){'minecraft:overworld'}else{$crash.setup.entryWorld}
    if($receipt.loginPose.world -cne $loginWorld -or -not (Test-M7Json $receipt.loginPose $crash.expectedLogin) -or $worlds[0] -cne $loginWorld){throw "M7_HOME_TRANSFER_LOGIN：$($spec.row) login=$($receipt.loginPose.world)"}
    if([int]$receipt.passage.ticks -le 0){throw "M7_HOME_TRANSFER_PASSAGE_IDLE：$($spec.row)"}
    $e=$receipt.end;$ready=$spec.cut -ceq 'late-full-prepare';$st=$receipt.stop
    if($e.rootTicket -ne $ready -or ($ready -and [int]$e.rootRefs -le 0) -or (-not $ready -and [int]$e.rootRefs -ne 0) -or $st.after.rootTicket -ne $false -or [int]$st.after.rootRefs -ne 0 -or
        ($ready -and ($st.before.rootTicket -ne $true -or [int]$st.before.rootRefs -le 0))){throw "M7_HOME_TRANSFER_END：$($spec.row) end=$($e.rootTicket)/$($e.rootRefs) stop=$($st.before.rootTicket)/$($st.after.rootTicket)/$($st.after.rootRefs)"}
    $close=if($e.receipt.present){$e.receipt.close}else{$null}
    $closeOk=switch($spec.cut){
        'late-full-prepare' {$e.receipt.present -eq $false -and $e.flushed.present -and $e.flushed.state -ceq 'PASSAGE_READY' -and $e.flushed.close.kind -ceq 'NONE' -and $e.flushed.stopReason -ceq 'NONE'}
        {$_ -cin @('move-before-crossed','ready-unreadable-early','ready-unreadable-late')} {$null -ne $close -and $close.reason -ceq 'RESTART_CLOSED' -and $close.evidence -ceq "RestartClosed[startupInstanceUuid=$($receipt.startupInstance), observedAtGameTime=$($close.closedAt)]"}
        {$_ -cin @('crossed-before-player-save','move-and-save')} {$null -ne $close -and $close.reason -ceq 'ALL_CROSSED' -and $close.evidence -ceq 'AllCrossed[]'}
        'b-reentry-after-enable' {$null -ne $close -and $close.reason -ceq 'ROOT_DISABLED' -and $close.evidence -ceq "RootStop[reason=ROOT_DISABLED, observedAtGameTime=$($receipt.early.gameTime)]"}
        default {$false}
    }
    if(-not $closeOk -or (-not $ready -and ($e.flushed.present -or $e.current.present -or $e.pending))){throw "M7_HOME_TRANSFER_CLOSE：$($spec.row) close=$(if($close){$close.reason}else{'NONE'})"}
    $cf=$crash.atHalt.flushed
    $endCrossed=if($ready){@($e.flushed.crossed)}else{@($e.receipt.crossed)}
    # fix1：收尾的列（第 7 列也算，crash 時都是 −1）比對收據的 committedAt／opened／expires 等於 crash 當下的 checked 列；第 6 列另在 TIMING 核新的 opened／expires。
    $timingOk=if($ready){$true}else{$e.receipt.committedAt -ceq $cf.committedAt -and $e.receipt.opened -ceq $cf.opened -and $e.receipt.expires -ceq $cf.expires}
    if((@($cf.crossed) -join ',') -cne (@($receipt.start.row.crossed) -join ',') -or (@($cf.crossed) -join ',') -cne ($endCrossed -join ',') -or -not $timingOk){throw "M7_HOME_TRANSFER_CROSSED：$($spec.row)"}
    if($spec.cut -cin @('ready-unreadable-early','ready-unreadable-late') -and ($receipt.reopened -ne $false -or $e.rootTicketSeen -ne $false)){throw "M7_HOME_TRANSFER_REOPENED：$($spec.row)"}
    if($spec.cut -ceq 'ready-unreadable-late' -and ($receipt.start.expiredAtStart -ne $true -or [long]$receipt.start.gameTime -lt [long]$receipt.start.expires -or $e.entryTicketSeen -ne $true)){throw "M7_HOME_TRANSFER_EXPIRY：$($spec.row)"}
    # fix1（規格席 M-3）：第 5 列的 RESTART_VERIFY 真重啟：CLOSE 凍結（before-close）的當下已持有 B 收尾票。
    if($spec.cut -ceq 'ready-unreadable-late' -and (@($receipt.events | Where-Object {$_.event -ceq 'before-close' -and $_.entryTicket -eq $true}).Count -ne 1)){throw "M7_HOME_TRANSFER_RESTART_VERIFY：$($spec.row)"}
    if($ready){
        $r=$receipt.ready
        if([long]$r.opened -lt [long]$r.reacquiredGameTime -or [long]$r.expires -ne ([long]$r.opened+1200) -or [long]$r.committedAt -ne [long]$r.crashCommittedAt){throw "M7_HOME_TRANSFER_TIMING：$($spec.row) opened=$($r.opened) reacquired=$($r.reacquiredGameTime)"}
    }
    if($spec.cut -ceq 'b-reentry-after-enable'){
        $w=$receipt.window
        # fix1（規格席 I-1）：開服第一次艙內觀察（參與者依真檔登入在 B 艙內）是 CLOSE 凍結之前的 B 端觸發：before-close 當下 HomePassage 已推進；之後沒有 COLLAPSING、
        # 沒有 A 準備票、沒有 MEASURED→COLLAPSING 的提交嘗試。
        if($w.collapsingSeen -ne $false -or $w.rootTicketSeen -ne $false -or @($w.commitAttempts).Count -ne 0 -or $w.insideAtStart -ne $true -or [int]$w.ticksAtBeforeClose -lt 1){throw "M7_HOME_TRANSFER_REVIVED：$($spec.row)"}
    }
    if($receipt.quiet.ticks -ne 40){throw "M7_HOME_REOPEN_QUIET：$($spec.row)"}
    Assert-M7Observed $receipt $spec 'reopen' $spec.reopenObserved 'M7_HOME_REOPEN_OBSERVED'
}
# T7-4 entry 族的 crash：halt 乾淨、事件序列恰為回程終局 owner 的 13 個 cut、Java 斷言，正式 A 旅程的身分（A 的 SID、U、B 的世界），以及 halt 當下（after-remove）的狀態：
# 列已移除、收據 PARTICIPANT_CLOSED 而 Crossed 只有 P1、B latch、T7-3 規格席 D-1 (c) 的前提（P2 在 B 艙內有剩餘藥效、B 門 CLOSED、B 有電）、兩人的 playerdata、A 艙體不變。
function Assert-M7EntryCrash($receipt,$spec,[string]$Nonce,[string]$StartupNonce) {
    Assert-M7Identity $receipt $spec 'crash' $Nonce $StartupNonce
    if($receipt.status -cne 'HALT' -or $receipt.ending -cne 'HALT' -or $receipt.hit -ne 1 -or @($receipt.refused).Count){throw "M7_HOME_HALT_NOT_CLEAN：$($spec.row)"}
    $names=@($receipt.events | ForEach-Object event)
    if(($names -join ',') -cne (@($spec.crash) -join ',')){throw "M7_HOME_CRASH_EVENTS：$($spec.row) $($names -join ',')"}
    Assert-M7Observed $receipt $spec 'crash' $spec.crashObserved 'M7_HOME_CRASH_OBSERVED'
    $setup=$receipt.setup;$h=$receipt.atHalt;$people=@($setup.participants)
    if($people.Count -ne $spec.players -or -not $setup.aSid -or -not $setup.sid -or $setup.aSid -ceq $setup.sid -or -not $setup.universe -or -not $setup.entryWorld -or
        $setup.entryWorld -ceq 'minecraft:overworld'){throw "M7_HOME_ENTRY_A_TRIP：$($spec.row) aSid=$($setup.aSid) sid=$($setup.sid) entry=$($setup.entryWorld)"}
    $disk=@($h.playerData)
    $ok=$h.rowRemoved -eq $true -and $h.receipt.present -eq $true -and $h.receipt.close.kind -ceq 'CLOSE' -and $h.receipt.close.reason -ceq 'PARTICIPANT_CLOSED' -and
        (@($h.receipt.crossed) -join ',') -ceq $people[0].uuid -and ((Get-M7Names $h.receipts) -join ',') -ceq "$($setup.sid).dat" -and $h.bLatched -eq $true -and
        $h.p2InB -eq $true -and [long]$h.p2Buff -gt 100000 -and $h.bDoor -ceq 'CLOSED/NONE' -and $h.bPowered -eq $true -and $h.p1InA -eq $true -and $disk.Count -eq 2 -and
        $disk[0].world -ceq 'minecraft:overworld' -and $disk[1].world -ceq $setup.entryWorld -and $h.p2DiskInB -eq $true -and $h.aUnchangedAtHalt -eq $true -and
        $h.aSnapshotSha256 -ceq $receipt.ready.aSnapshotSha256
    if(-not $ok){throw "M7_HOME_ENTRY_CRASH_STATE：$($spec.row) reason=$($h.receipt.close.reason) bDoor=$($h.bDoor) p2InB=$($h.p2InB) latch=$($h.bLatched)"}
}
# T7-4 entry 族的 reopen：開服之前讀到的 B latch（磁碟）、enableEntryAll 早於 SERVER_STARTING 與第一次評估（D-1 (a)）、第一次評估晚於 SSM attach、JOIN 之後的窗口（至少 100 tick、
# 評估至少 3 次、B 3，D-1 (b)）、依真檔登入（P2 在 B、P1 在 A 同 XYZ）與前提、A 艙體不變、收據 exact、親手開關之後 2 tick 內以新 SID 出發，以及 Java 斷言。
function Assert-M7EntryReopen($receipt,$spec,$crash,[string]$Nonce,[string]$StartupNonce) {
    Assert-M7Identity $receipt $spec 'reopen' $Nonce $StartupNonce
    if($receipt.status -cne 'PASS' -or $receipt.ending -cne 'STOP' -or $receipt.stopRequested -ne $true -or $receipt.stoppingSeen -ne $true -or $receipt.stoppedSeen -ne $true){throw "M7_HOME_REOPEN_FAILED：$($spec.row)"}
    if(-not (Test-M7Json $receipt.setup $crash.setup)){throw "M7_HOME_REOPEN_SETUP：$($spec.row)"}
    $names=@($receipt.events | ForEach-Object event)
    if(($names -join ',') -cne (@($spec.reopen) -join ',')){throw "M7_HOME_REOPEN_EVENTS：$($spec.row) $($names -join ',')"}
    $sf=$receipt.startFiles
    if($sf.journalSha256 -cne $crash.atHalt.journalSha256 -or -not (Test-M7Json @($sf.receipts) @($crash.atHalt.receipts))){throw "M7_HOME_REOPEN_START_FILES：$($spec.row)"}
    if($sf.bLatchOnDisk -cne 'true'){throw "M7_HOME_ENTRY_LATCH：$($spec.row) $($sf.bLatchOnDisk)"}
    $o=$receipt.order
    if($null -eq $o.entryAllEnabled -or $null -eq $o.serverStarting -or $null -eq $o.firstEvaluation -or $null -eq $o.firstTickEnd -or $o.entryAllEnabled.where -cne 'initialize' -or
        [int]$o.entryAllEnabled.sequence -ge [int]$o.serverStarting.sequence -or [int]$o.entryAllEnabled.sequence -ge [int]$o.firstEvaluation.sequence -or
        [int]$o.entryAllEnabled.sequence -ge [int]$o.firstTickEnd.sequence){throw "M7_HOME_ENTRY_ENABLE_ORDER：$($spec.row)"}
    if($o.firstEvaluation.attached -ne $true -or $o.firstEvaluation.world -cne $crash.setup.entryWorld){throw "M7_HOME_ENTRY_ATTACH：$($spec.row) attached=$($o.firstEvaluation.attached) world=$($o.firstEvaluation.world)"}
    $w=$receipt.window
    if([int]$w.ticks -lt 100 -or [int]$w.evaluations -lt 3 -or [int]$w.comparator -ne 3){throw "M7_HOME_ENTRY_WINDOW：$($spec.row) ticks=$($w.ticks) evaluations=$($w.evaluations) comparator=$($w.comparator)"}
    $r=$receipt.reclose
    if(-not $r.newSid -or $r.newSid -ceq $crash.setup.sid -or [int]$r.ticks -gt 2 -or [int]$r.comparator -ne 7){throw "M7_HOME_ENTRY_RECLOSE：$($spec.row) newSid=$($r.newSid)"}
    $logins=@($receipt.loginPoses);$disk=@($crash.atHalt.playerData)
    $loginOk=$logins.Count -eq 2 -and $logins[0].world -ceq 'minecraft:overworld' -and $logins[1].world -ceq $crash.setup.entryWorld
    for($i=0;$i -lt [Math]::Min($logins.Count,$disk.Count);$i++){foreach($k in 'world','x','y','z'){if($logins[$i].$k -cne $disk[$i].$k){$loginOk=$false}}}
    if(-not $loginOk){throw "M7_HOME_ENTRY_LOGIN：$($spec.row)"}
    $s=$receipt.start
    if($s.p2InB -ne $true -or [long]$s.p2Buff -le 0 -or $s.bDoor -cne 'CLOSED/NONE' -or $s.bPowered -ne $true -or $s.bLatchInMemory -ne $true){throw "M7_HOME_ENTRY_PRECONDITION：$($spec.row) bDoor=$($s.bDoor) p2InB=$($s.p2InB)"}
    if($s.aSnapshotSha256 -cne $crash.ready.aSnapshotSha256){throw "M7_HOME_ENTRY_A_CHANGED：$($spec.row)"}
    if(-not (Test-M7Json @($receipt.end.receipts) @($crash.atHalt.receipts)) -or @($receipt.end.events).Count){throw "M7_HOME_ENTRY_RECEIPT：$($spec.row)"}
    Assert-M7Observed $receipt $spec 'reopen' $spec.reopenObserved 'M7_HOME_REOPEN_OBSERVED'
}
# M8 T13 explore 族的 crash（設計稿 6.1）：halt 乾淨、事件序列恰為預定、Java 斷言，以及 halt 當下的列（記憶體三份與磁碟的 raw 列）依各列的預期。
function Assert-M7ExploreCrash($receipt,$spec,[string]$Nonce,[string]$StartupNonce) {
    Assert-M7Identity $receipt $spec 'crash' $Nonce $StartupNonce
    if($receipt.status -cne 'HALT' -or $receipt.ending -cne 'HALT' -or $receipt.hit -ne 1 -or @($receipt.refused).Count){throw "M7_HOME_HALT_NOT_CLEAN：$($spec.row)"}
    $names=@($receipt.events | ForEach-Object event)
    if(($names -join ',') -cne (@($spec.crash) -join ',')){throw "M7_HOME_CRASH_EVENTS：$($spec.row) $($names -join ',')"}
    Assert-M7Observed $receipt $spec 'crash' $spec.crashObserved 'M7_HOME_CRASH_OBSERVED'
    $h=$receipt.atHalt;$f=$h.flushed;$p=$h.pending;$d=$h.disk
    # 第 13 列（V17 (c) 的原生替代）的列是 M7 格式（RecordVersion 2），其他列是 RecordVersion 3。
    $common=$f.present -eq $true -and [int]$f.recordVersion -eq $(if($spec.cut -ceq 'old-unselected'){2}else{3}) -and [int]$f.participants -eq $spec.players -and $h.busy -eq $true -and @($h.receipts).Count -eq 0 -and
        "$($h.journalSha256)" -cmatch '^[0-9a-fA-F]{64}$'
    $ok=$common -and $(switch($spec.cut){
        {$_ -cin @('select-moved','select-moved-saved')} {$f.state -ceq 'SUPERPOSITION' -and $f.selected -eq $false -and $p.present -eq $true -and $p.state -ceq 'MEASURED' -and
            $p.selected -eq $true -and [int]$p.ledger -eq 1 -and $d.present -eq $true -and $d.state -ceq 'MEASURED' -and $d.selected -eq $true -and [int]$d.recordVersion -eq 3 -and
            $h.quarantined -eq $false -and $h.restartRequired -eq ($spec.cut -ceq 'select-moved-saved')}
        'home-select-pending' {$f.state -ceq 'SUPERPOSITION' -and $f.selected -eq $false -and $p.present -eq $true -and $p.state -ceq 'MEASURED' -and $p.homeSelected -eq $true -and
            [int]$p.recordVersion -eq 2 -and $d.present -eq $true -and $d.state -ceq 'MEASURED' -and [int]$d.recordVersion -eq 2 -and [int]$d.travelCapabilityVersion -eq 1 -and
            $d.explore -eq $false -and $d.homeSelection -ceq 'HOME' -and $h.quarantined -eq $false -and $h.holder -ceq 'NONE' -and $h.rootTicket -eq $false}
        'selected-returning' {$f.state -ceq 'COLLAPSING' -and $f.selected -eq $true -and [int]$f.returned -eq 1 -and [int]$f.leases -ge 1 -and "$($f.destination)" -cmatch '^UNIVERSE:'}
        {$_ -cin @('selected-dormant','dead-root-selected')} {$f.state -ceq 'MEASURED' -and $f.selected -eq $true -and [int]$f.returned -eq $spec.players -and [int]$f.leases -eq 0 -and
            $f.destination -ceq 'NONE' -and $h.rootRecord -ceq $(if($spec.cut -ceq 'dead-root-selected'){'ABSENT'}else{'PRESENT'})}
        'source-after-door' {$f.state -ceq 'COLLAPSING' -and $f.destination -ceq 'SOURCE' -and $h.bDoor -ceq 'OPEN/NONE' -and
            $(if($exploreSourceAfterCheckpoint){[int]$h.sourceFaultHits -ge 1}else{[int]$h.sourceFaultHits -eq 0})}
        'after-materialize' {$f.state -ceq 'COLLAPSING' -and "$($f.destination)" -cmatch '^UNIVERSE:' -and $h.projection -ceq 'ABSENT'}
        'before-complete' {$f.state -ceq 'COLLAPSING' -and "$($f.destination)" -cmatch '^UNIVERSE:' -and $h.projection -ceq 'PENDING' -and $h.bDoor -ceq 'OPEN/SEALED_X'}
        'ready-restart' {$f.state -ceq 'PASSAGE_READY' -and [long]$f.opened -ge 0 -and @($f.crossed).Count -eq 0 -and $h.bDoor -ceq 'OPEN/PASSABLE_X'}
        'ready-unreadable' {$f.state -ceq 'SEALED' -and $f.sealed -ceq 'AUTHORITY_UNREADABLE' -and [long]$f.opened -ge 0 -and $h.bDoor -ceq 'CLOSED/NONE'}
        'unreadable-invalid' {$f.state -ceq 'SEALED' -and $f.sealed -ceq 'AUTHORITY_UNREADABLE' -and [long]$f.opened -lt 0 -and "$($f.destination)" -cmatch '^UNIVERSE:' -and
            $h.projection -ceq 'ABSENT' -and $h.bDoor -ceq 'CLOSED/NONE' -and $h.rootRecord -ceq 'PRESENT'}
        'old-unselected' {$f.state -ceq 'SUPERPOSITION' -and $f.selected -eq $false -and [int]$f.leases -ge 1 -and [int]$f.returned -eq 0 -and $p.present -eq $false -and
            $d.present -eq $true -and [int]$d.recordVersion -eq 2 -and [int]$d.travelCapabilityVersion -eq 1 -and $d.explore -eq $false -and $d.homeSelection -ceq 'UNSELECTED'}
        default {$false}
    })
    # 訊息只讀一定存在的欄位（StrictMode：不存在的列只有 present）。
    if(-not $ok){throw "M7_HOME_EXPLORE_CRASH：$($spec.row) state=$(if($f.present -eq $true){$f.state}else{'ABSENT'}) pending=$($p.present) disk=$(if($d.present -eq $true){$d.state}else{'ABSENT'}) bDoor=$($h.bDoor)"}
}
# M8 T13 explore 族的 reopen（設計稿 6.1）：從磁碟續做的事件序列、開服前 journal hash、終局種類與各列的見證（磁碟上的選擇、艙外不推進、斷電重做、RESOLVE 不重複、PENDING 重寫、
# RESTART_CLOSED 的收據與證據、曾 READY 的不重開），以及 Java 斷言。
function Assert-M7ExploreReopen($receipt,$spec,$crash,[string]$Nonce,[string]$StartupNonce) {
    Assert-M7Identity $receipt $spec 'reopen' $Nonce $StartupNonce
    if($receipt.status -cne 'PASS' -or $receipt.ending -cne 'STOP' -or $receipt.stopRequested -ne $true -or $receipt.stoppingSeen -ne $true -or $receipt.stoppedSeen -ne $true){throw "M7_HOME_REOPEN_FAILED：$($spec.row)"}
    if(-not (Test-M7Json $receipt.setup $crash.setup)){throw "M7_HOME_REOPEN_SETUP：$($spec.row)"}
    $names=@($receipt.events | ForEach-Object event)
    if(($names -join ',') -cne (@($spec.reopen) -join ',')){throw "M7_HOME_REOPEN_EVENTS：$($spec.row) $($names -join ',')"}
    if($receipt.startFiles.journalSha256 -cne $crash.atHalt.journalSha256){throw "M7_HOME_REOPEN_START_FILES：$($spec.row)"}
    $e=$receipt.end;$w=$receipt.window;$expected=$crash.atHalt.expectedDestination
    $endOk=$e.kind -ceq $spec.end -and $(switch($spec.end){
        'COLLAPSING' {$e.flushed.present -eq $true -and $e.flushed.state -ceq 'COLLAPSING' -and $e.flushed.destination -ceq $expected -and [int]$e.flushed.leases -eq 0 -and
            [int]$e.flushed.returned -eq $spec.players -and $e.busy -eq $true}
        'READY' {$e.flushed.present -eq $true -and $e.flushed.state -ceq 'PASSAGE_READY' -and $e.flushed.destination -ceq $expected -and $e.projection -ceq 'COMPLETE' -and
            $e.bDoor -ceq 'OPEN/PASSABLE_X'}
        'REMOVED' {$e.flushed.present -eq $false -and $e.pending -eq $false -and $e.busy -eq $false -and $receipt.quiet.ticks -eq 40}
        'SEALED' {$e.flushed.present -eq $true -and $e.flushed.state -ceq 'SEALED' -and $e.flushed.sealed -ceq 'ENTRY_AUTHORITY_INVALID' -and [long]$e.flushed.opened -lt 0 -and
            $e.flushed.destination -ceq $expected -and $e.busy -eq $true -and $e.projection -ceq 'ABSENT' -and $e.receipt.present -eq $false -and @($e.receipts).Count -eq 0}
        default {$false}
    })
    # 訊息與收據只讀一定存在的欄位（StrictMode：REMOVED 的 flushed 只有 present；沒有收據時 receipt 沒有 close）。
    if(-not $endOk){throw "M7_HOME_EXPLORE_END：$($spec.row) kind=$($e.kind) state=$(if($e.flushed.present -eq $true){$e.flushed.state}else{'ABSENT'})"}
    $close=if($e.receipt.present -eq $true){$e.receipt.close}else{$null}
    # T14 Step 0（T13 審查 M-3、M-4）：各列的判定拆成具名條件（比照 explore-trip 族的 $failed），失敗訊息列出不成立的條件名；只讀一定存在的欄位（StrictMode：
    # 沒有收據時 $close 是 $null，收據的欄位只在 present 之後讀）。條件與拆開之前逐項相同。
    $failed=@(switch($spec.cut){
        {$_ -cin @('ready-restart','ready-unreadable')} {
            if($e.receipt.present -ne $true){'receiptPresent'}
            elseif($close.reason -cne 'RESTART_CLOSED'){'receiptReason'}
            elseif([int]$e.receipt.recordVersion -ne 3){'receiptVersion'}
            elseif($close.evidence -cne "RestartClosed[startupInstanceUuid=$($e.startupInstance), observedAtGameTime=$($close.closedAt)]"){'restartEvidence'}
            if($e.bDoor -cne 'OPEN/NONE'){'bDoor'}
            if($e.bLatched -ne $true){'bLatched'}
            if($spec.cut -ceq 'ready-unreadable' -and $receipt.reopened -ne $false){'reopened'}
        }
        'home-select-pending' {
            if($e.flushed.homeSelected -ne $true -or [int]$e.flushed.recordVersion -ne 2){'flushedHomeSelectedRv2'}
            if($e.disk.present -ne $true){'diskPresent'}
            elseif([int]$e.disk.recordVersion -ne 2 -or $e.disk.explore -ne $false -or $e.disk.homeSelection -cne 'HOME'){'diskHomeSelectedRv2'}
            if($e.receipt.present -ne $false -or @($e.receipts).Count -ne 0){'noReceipt'}
        }
        'source-after-door' {
            if($e.receipt.present -ne $false -or @($e.receipts).Count -ne 0){'noReceipt'}
            if($w.bPoweredAtRedo -ne $false){'bPoweredAtRedo'}
            if($e.bDoor -cne 'OPEN/NONE'){'bDoor'}
            if($w.bDoorAtLoad -cne $(if($exploreSourceAfterCheckpoint){'OPEN/NONE'}else{'CLOSED/NONE'})){'bDoorAtLoad'}
        }
        {$_ -cin @('selected-dormant','dead-root-selected')} {if([int]$w.commitsWhileOutside -ne 0){'commitsWhileOutside'}}
        'unreadable-invalid' {
            if([int]$w.commitsWhileOutside -ne 0){'commitsWhileOutside'}
            if($receipt.start.entryStatus -cne 'ENTRY_AUTHORITY_INVALID'){'entryStatus'}
            if($w.rootRelease.power -cne 'OFF'){'rootReleasePower'}
        }
        'old-unselected' {
            if($e.receipt.present -ne $false -or @($e.receipts).Count -ne 0){'noReceipt'}
            if([int]$receipt.start.disk.recordVersion -ne 2 -or $receipt.start.disk.explore -ne $false){'startDiskRv2'}
        }
        'after-materialize' {
            if([int]$w.commitsWhileOutside -ne 0){'commitsWhileOutside'}
            if([int]$receipt.resolve.discoveryEntries -ne 1){'discoveryEntries'}
        }
        'before-complete' {if($receipt.start.projection -cne 'PENDING'){'startProjection'}}
    })
    if($failed.Count){throw "M7_HOME_EXPLORE_REOPEN：$($spec.row) 不成立：$($failed -join ',')"}
    Assert-M7Observed $receipt $spec 'reopen' $spec.reopenObserved 'M7_HOME_REOPEN_OBSERVED'
}
# M8 T14 explore-trip 族的 crash（設計稿 t14 第 2、4 節）：halt 乾淨、事件序列恰為預定、Java 斷言；halt 當下的列、跨越與 playerdata 的世界、收據依各列預期。
# 訊息與收據只讀一定存在的欄位（StrictMode；T13 TESTS-1、TESTS-2、TESTS-8 的教訓）。
function Assert-M7ExploreTripCrash($receipt,$spec,[string]$Nonce,[string]$StartupNonce) {
    Assert-M7Identity $receipt $spec 'crash' $Nonce $StartupNonce
    if($receipt.status -cne 'HALT' -or $receipt.ending -cne 'HALT' -or $receipt.hit -ne 1 -or @($receipt.refused).Count){throw "M7_HOME_HALT_NOT_CLEAN：$($spec.row)"}
    $names=@($receipt.events | ForEach-Object event)
    if(($names -join ',') -cne (@($spec.crash) -join ',')){throw "M7_HOME_CRASH_EVENTS：$($spec.row) $($names -join ',')"}
    Assert-M7Observed $receipt $spec 'crash' $spec.crashObserved 'M7_HOME_CRASH_OBSERVED'
    $h=$receipt.atHalt;$f=$h.flushed
    $crossedNow=$spec.cut -cnotin @('move-before-crossed')
    $ok=$(switch -Wildcard ($spec.cut){
        'move-before-crossed' {$f.present -eq $true -and $f.state -ceq 'PASSAGE_READY' -and @($f.crossed).Count -eq 0 -and $h.playerWorld -ceq 'C' -and $h.playerDataWorld -ceq 'B'}
        'crossed-before-save' {$f.present -eq $true -and @($f.crossed).Count -eq 1 -and $h.playerWorld -ceq 'C' -and $h.playerDataWorld -ceq 'B'}
        'move-and-save' {$f.present -eq $true -and @($f.crossed).Count -eq 1 -and $h.playerDataWorld -ceq 'C' -and $h.receipt.present -eq $false}
        'close-before-close' {$f.present -eq $true -and @($f.crossed).Count -eq 1 -and $f.close.kind -ceq 'NONE' -and $h.receipt.present -eq $false -and $h.bLatched -eq $false}
        'close-after-door' {$f.present -eq $true -and $f.close.kind -ceq 'CLOSE' -and $f.close.reason -ceq 'ALL_CROSSED' -and $h.receipt.present -eq $false -and $h.bDoor -ceq 'OPEN/NONE'}
        'close-after-publish' {$f.present -eq $true -and $h.receipt.present -eq $true -and [int]$h.receipt.recordVersion -eq 3 -and $h.receipt.close.reason -ceq 'ALL_CROSSED'}
        'close-after-remove' {$f.present -eq $false -and $h.receipt.present -eq $true -and $h.bLatched -eq $true}
        'continuous-trip' {$f.present -eq $false -and $h.receipt.present -eq $true -and [int]$h.receipt.recordVersion -eq 2 -and $h.receipt.close.reason -ceq 'ALL_CROSSED' -and $h.playerWorld -ceq 'A'}
        default {$false}
    })
    if(-not $ok){throw "M7_HOME_EXPLORE_TRIP_CRASH：$($spec.row) state=$(if($f.present -eq $true){$f.state}else{'ABSENT'}) receipt=$($h.receipt.present) crossedExpected=$crossedNow"}
}
# M8 T14 explore-trip 族的 reopen：從磁碟續做的事件序列、開服前 journal hash、終局 REMOVED（列不在、不 busy、靜止 40 tick）、收據的原因與版本、登入與終局所在的世界、Java 斷言。
function Assert-M7ExploreTripReopen($receipt,$spec,$crash,[string]$Nonce,[string]$StartupNonce) {
    Assert-M7Identity $receipt $spec 'reopen' $Nonce $StartupNonce
    if($receipt.status -cne 'PASS' -or $receipt.ending -cne 'STOP' -or $receipt.stopRequested -ne $true -or $receipt.stoppingSeen -ne $true -or $receipt.stoppedSeen -ne $true){throw "M7_HOME_REOPEN_FAILED：$($spec.row)"}
    if(-not (Test-M7Json $receipt.setup $crash.setup)){throw "M7_HOME_REOPEN_SETUP：$($spec.row)"}
    $names=@($receipt.events | ForEach-Object event)
    if(($names -join ',') -cne (@($spec.reopen) -join ',')){throw "M7_HOME_REOPEN_EVENTS：$($spec.row) $($names -join ',')"}
    if($receipt.startFiles.journalSha256 -cne $crash.atHalt.journalSha256){throw "M7_HOME_REOPEN_START_FILES：$($spec.row)"}
    $e=$receipt.end
    if($e.kind -cne 'REMOVED' -or $e.flushed.present -ne $false -or $e.busy -ne $false -or $receipt.quiet.ticks -ne 40){throw "M7_HOME_EXPLORE_TRIP_END：$($spec.row) kind=$($e.kind)"}
    $close=if($e.receipt.present -eq $true){$e.receipt.close}else{$null}
    $failed=@(
        if($e.receipt.present -ne $true){'receiptPresent'}
        elseif($close.reason -cne $spec.reason){'receiptReason'}
        elseif([int]$e.receipt.recordVersion -ne $(if($spec.cut -ceq 'continuous-trip'){2}else{3})){'receiptVersion'}
        $world=$(switch($spec.cut){'move-before-crossed' {'B'} 'crossed-before-save' {'B'} 'continuous-trip' {'A'} default {'C'}})
        if($receipt.loginWorld -cne $world){'loginWorld'}
        if($e.playerWorld -cne $world){'playerWorld'}
        if($spec.cut -cne 'continuous-trip' -and $e.bLatched -ne $true){'bLatched'}
    )
    if($failed.Count){throw "M7_HOME_EXPLORE_TRIP_REOPEN：$($spec.row) 不成立：$($failed -join ',')"}
    Assert-M7Observed $receipt $spec 'reopen' $spec.reopenObserved 'M7_HOME_REOPEN_OBSERVED'
}
function Assert-M7PhaseReceipt($receipt,$spec,[string]$Phase,$crash,[string]$Nonce,[string]$StartupNonce) {
    $close=$spec.family -ceq 'close'
    if($spec.family -ceq 'explore-trip'){
        if($Phase -ceq 'crash'){Assert-M7ExploreTripCrash $receipt $spec $Nonce $StartupNonce}else{Assert-M7ExploreTripReopen $receipt $spec $crash $Nonce $StartupNonce}
        return
    }
    if($spec.family -ceq 'explore'){
        if($Phase -ceq 'crash'){Assert-M7ExploreCrash $receipt $spec $Nonce $StartupNonce}else{Assert-M7ExploreReopen $receipt $spec $crash $Nonce $StartupNonce}
        return
    }
    if($spec.family -ceq 'entry'){
        if($Phase -ceq 'crash'){Assert-M7EntryCrash $receipt $spec $Nonce $StartupNonce}else{Assert-M7EntryReopen $receipt $spec $crash $Nonce $StartupNonce}
        return
    }
    if($spec.family -ceq 'corridor'){
        if($Phase -ceq 'crash'){Assert-M7CorridorCrash $receipt $spec $Nonce $StartupNonce}else{Assert-M7CorridorReopen $receipt $spec $crash $Nonce $StartupNonce}
        return
    }
    if($spec.family -ceq 'transfer'){
        if($Phase -ceq 'crash'){Assert-M7TransferCrash $receipt $spec $Nonce $StartupNonce}else{Assert-M7TransferReopen $receipt $spec $crash $Nonce $StartupNonce}
        return
    }
    if($Phase -ceq 'crash'){if($close){Assert-M7Crash $receipt $spec $Nonce $StartupNonce}else{Assert-M7ExtraCrash $receipt $spec $Nonce $StartupNonce}}
    else{if($close){Assert-M7Reopen $receipt $spec $crash $Nonce $StartupNonce}else{Assert-M7ExtraReopen $receipt $spec $crash $Nonce $StartupNonce}}
}
function Read-M7Receipt([string]$Path) { return Get-Content -LiteralPath $Path -Raw | ConvertFrom-Json -DateKind String }
# 已存 summary 的一列：phase 名稱、退出碼、JVM 身分、receipt hash 與內容逐一重驗（full 與 SelfTest 共用）。
function Assert-M7SavedRow($summary,[int]$Index,$receiptOverrides=@{}) {
    $rowEntry=@($summary.rows)[$Index];$spec=Get-M7Spec $rowEntry.row
    if($rowEntry.door -cne $spec.door -or $rowEntry.cut -cne $spec.cut -or $rowEntry.group -cne (Get-M7Group $spec)){throw "M7_HOME_SAVED_ROW：$($rowEntry.row)"}
    $phases=@($rowEntry.phases)
    if($phases.Count -ne 2 -or $phases[0].phase -cne 'crash' -or $phases[1].phase -cne 'reopen'){throw "M7_HOME_SAVED_PHASES：$($rowEntry.row)"}
    if((Get-FileHash -LiteralPath $rowEntry.preservation).Hash -cne $rowEntry.preservationSha256){throw "M7_HOME_SAVED_PRESERVATION_HASH：$($rowEntry.row)"}
    $preserve=Read-M7Receipt $rowEntry.preservation
    if($preserve.root -cne $rowEntry.root -or $preserve.strategy -cne 'NEW_OWNED_ROOT' -or $preserve.existingWorldsMoved -ne 0 -or $preserve.retainedRoot -ne $true -or $preserve.lockReleased -ne $true){throw "M7_HOME_SAVED_PRESERVATION：$($rowEntry.row)"}
    $receipts=@()
    for($p=0;$p -lt 2;$p++){
        $phase=$phases[$p];$key="$Index/$($phase.phase)"
        if((Get-FileHash -LiteralPath $phase.receipt).Hash -cne $phase.receiptSha256){throw "M7_HOME_SAVED_RECEIPT_HASH：$($rowEntry.row)/$($phase.phase)"}
        $receipt=if($receiptOverrides.ContainsKey($key)){$receiptOverrides[$key]}else{Read-M7Receipt $phase.receipt}
        if($phase.row -cne $rowEntry.row -or $phase.nonce -cne $rowEntry.nonce -or $phase.root -cne $rowEntry.root -or $phase.lockReleased -ne $true -or $receipt.pid -ne $phase.javaPid -or $receipt.root -cne $rowEntry.root){throw "M7_HOME_SAVED_IDENTITY：$($rowEntry.row)/$($phase.phase)"}
        if([Math]::Abs(([DateTimeOffset]::Parse($receipt.startTimeUtc)-[DateTimeOffset]::Parse($phase.javaStartTimeUtc)).TotalSeconds) -gt 1){throw "M7_HOME_SAVED_JVM_START：$($rowEntry.row)/$($phase.phase)"}
        $crashPhase=$phase.phase -ceq 'crash'
        $receiptName=if($crashPhase){'halt.json'}else{'final.json'}
        if([IO.Path]::GetFileName($phase.receipt) -cne $receiptName -or $phase.normalStop -eq $crashPhase -or $phase.javaExitCode -ne $(if($crashPhase){77}else{0}) -or ($crashPhase -and $phase.gradleExitCode -eq 0) -or (-not $crashPhase -and $phase.gradleExitCode -ne 0)){throw "M7_HOME_SAVED_EXIT：$($rowEntry.row)/$($phase.phase)"}
        Assert-M7PhaseReceipt $receipt $spec $phase.phase $(if($crashPhase){$null}else{$receipts[0]}) $rowEntry.nonce $phase.startupNonce
        $receipts+=,$receipt
    }
    if("$($phases[0].javaPid)@$($phases[0].javaStartTimeUtc)" -ceq "$($phases[1].javaPid)@$($phases[1].javaStartTimeUtc)" -or $phases[0].startupNonce -ceq $phases[1].startupNonce){throw "M7_HOME_SAVED_JVM_REUSED：$($rowEntry.row)"}
}
function Assert-M7SavedGlobal($summary) {
    if($summary.status -cne 'PASS' -or $summary.schema -ne 1 -or $summary.head -cne $head -or (@($summary.rowTable) -join ',') -cne ($manifest.row -join ',')){throw 'M7_HOME_SAVED_SUMMARY'}
    # T4 B2b-2（B1-M4）：帶著未提交改動跑出的 PASS 不能歸到該 HEAD。
    if($summary.treeClean -ne $true){throw 'M7_HOME_SAVED_TREE_DIRTY：summary 不是在乾淨工作樹跑出（treeClean 不是 true）'}
    $expected=@(switch -CaseSensitive ($summary.selection.mode){
        'all' {@($manifest.row)}
        'doorState' {if($summary.selection.doorState -cnotin $doors){throw 'M7_HOME_SAVED_SELECTION'};@($manifest | Where-Object {$_.family -ceq 'close' -and $_.door -ceq $summary.selection.doorState} | ForEach-Object row)}
        'family' {if($summary.selection.family -cnotin @('close','restart','receipt','corridor','transfer','entry','explore','explore-trip')){throw 'M7_HOME_SAVED_SELECTION'};@($manifest | Where-Object family -CEQ $summary.selection.family | ForEach-Object row)}
        'only' {@($manifest | Where-Object {$_.row -cin @($summary.selection.only)} | ForEach-Object row)}
        default {throw 'M7_HOME_SAVED_SELECTION'}
    })
    if($expected.Count -eq 0 -or (@($summary.selectedRows) -join ',') -cne ($expected -join ',')){throw 'M7_HOME_SAVED_SELECTION'}
    $rows=@($summary.rows)
    if($rows.Count -ne $expected.Count -or (@($rows | ForEach-Object row) -join ',') -cne ($expected -join ',') -or $summary.rowCount -ne $expected.Count -or $summary.phaseCount -ne 2*$expected.Count){throw 'M7_HOME_SAVED_ROWS'}
    $allPhases=@($rows | ForEach-Object {@($_.phases)})
    if(@($allPhases | ForEach-Object {"$($_.javaPid)@$($_.javaStartTimeUtc)"} | Sort-Object -Unique).Count -ne $allPhases.Count -or @($allPhases | ForEach-Object startupNonce | Sort-Object -Unique).Count -ne $allPhases.Count -or @($rows | ForEach-Object root | Sort-Object -Unique).Count -ne $rows.Count){throw 'M7_HOME_SAVED_OWNER_REUSED'}
}
function Assert-M7SavedSummary($summary) {
    Assert-M7SavedGlobal $summary
    for($i=0;$i -lt @($summary.rows).Count;$i++){Assert-M7SavedRow $summary $i}
}
# T4 B2b-2（B1-M4、B2a-M5）：單份 summary 只有「選擇 all、列恰為 windows.native 全部列、treeClean=true」才是 T4 完整 PASS；其他都只是分片 PASS。
# 先經 Assert-M7SavedSummary 驗過內容，這裡只判範圍。
function Test-M7Complete($summary) {
    return $summary.selection.mode -ceq 'all' -and $summary.treeClean -eq $true -and (@(@($summary.rows) | ForEach-Object row) -join ',') -ceq (@($inventory.windows.native) -join ',')
}
function Assert-M7Complete($summary) {
    if(-not (Test-M7Complete $summary)){throw "M7_HOME_NOT_COMPLETE：selection=$($summary.selection.mode) rows=$(@($summary.rows).Count)／$(@($inventory.windows.native).Count)（分片 PASS 不是 T4 完整 PASS；分片請以 -VerifyAggregate 彙總）"}
}
# 多份分片的彙總：只接受 -DoorState 與 -Family 分片；成員全部 treeClean、同一個 HEAD、各自通過單份驗證；列的聯集恰為 windows.native、沒有重疊。
# 在這些條件下合法組合只有兩種（下表）；最後仍明確比對，防止日後加了新的分片種類卻漏改這裡。
$aggregateCombinations=[ordered]@{
    doorState=@('doorState:ordinary','doorState:sealed','doorState:passable','family:restart','family:receipt','family:corridor','family:transfer','family:entry','family:explore','family:explore-trip')
    family=@('family:close','family:restart','family:receipt','family:corridor','family:transfer','family:entry','family:explore','family:explore-trip')
}
function Get-M7ShardKey($summary) {
    switch -CaseSensitive ($summary.selection.mode){
        'doorState' {return "doorState:$($summary.selection.doorState)"}
        'family' {return "family:$($summary.selection.family)"}
        default {throw "M7_HOME_AGGREGATE_SHARD：彙總只接受 -DoorState 或 -Family 分片，實際 selection=$($summary.selection.mode)"}
    }
}
function Assert-M7Aggregate($members) {
    $members=@($members)
    if($members.Count -lt 2){throw "M7_HOME_AGGREGATE_INPUT：彙總至少要兩份分片 summary，實際 $($members.Count) 份"}
    $keys=@();$rows=@()
    for($i=0;$i -lt $members.Count;$i++){
        $s=$members[$i].summary;$name=$members[$i].path
        if($s.treeClean -ne $true){throw "M7_HOME_AGGREGATE_TREE：第 $i 份（$name）不是乾淨工作樹跑出"}
        if($s.head -cne $head){throw "M7_HOME_AGGREGATE_HEAD：第 $i 份（$name）head=$($s.head)，預期 $head"}
        $keys+=Get-M7ShardKey $s
        try {Assert-M7SavedSummary $s | Out-Null} catch {throw "M7_HOME_AGGREGATE_MEMBER：第 $i 份（$name）：$($_.Exception.Message)"}
        $rows+=@(@($s.rows) | ForEach-Object row)
    }
    if(@($keys | Sort-Object -Unique -CaseSensitive).Count -ne $keys.Count){throw "M7_HOME_AGGREGATE_OVERLAP：分片重複：$($keys -join ',')"}
    $duplicated=@($rows | Group-Object -CaseSensitive | Where-Object Count -gt 1 | ForEach-Object Name)
    if($duplicated.Count){throw "M7_HOME_AGGREGATE_OVERLAP：列重疊：$($duplicated -join ',')"}
    $expected=@($inventory.windows.native)
    $missing=@($expected | Where-Object {$_ -cnotin $rows});$extra=@($rows | Where-Object {$_ -cnotin $expected})
    if($missing.Count -or $extra.Count -or $rows.Count -ne $expected.Count){throw "M7_HOME_AGGREGATE_UNION：列的聯集不等於 windows.native（缺 $($missing -join ',')；多 $($extra -join ',')）"}
    $sortedKeys=(@($keys) | Sort-Object -CaseSensitive) -join ','
    $combination=@($aggregateCombinations.Keys | Where-Object {((@($aggregateCombinations[$_]) | Sort-Object -CaseSensitive) -join ',') -ceq $sortedKeys})
    if($combination.Count -ne 1){throw "M7_HOME_AGGREGATE_COMBINATION：$sortedKeys"}
    return $combination[0]
}
function Copy-M7Json($value) { return $value | ConvertTo-Json -Depth 40 | ConvertFrom-Json -DateKind String }
# SelfTest 預算（使用者 2026-11-19 11:5x 裁示）：每一次 -VerifySummary -SelfTest 或 -VerifyAggregate -SelfTest 呼叫各自最多 1000 個負控、SelfTest 計時 120 秒。
# 開始每個負控之前核對下一個計數，做完後檢查耗時；超過就以具名錯誤停下。SelfTest 結束（含最後的原件重驗）再核一次。
$selfTestBudget=1000
$selfTestSeconds=120
function Assert-M7SelfTestBudget([int]$Count,[double]$Seconds) {
    if($Count -gt $selfTestBudget){throw "M7_HOME_SELFTEST_BUDGET：負控 $Count 個超過每次呼叫的上限 $selfTestBudget 個（不抽樣、不略過）"}
    if($Seconds -gt $selfTestSeconds){throw "M7_HOME_SELFTEST_TIME：SelfTest 耗時 $($Seconds.ToString('0.000',[Globalization.CultureInfo]::InvariantCulture)) 秒超過每次呼叫的上限 $selfTestSeconds 秒（不抽樣、不略過）"}
}
function Get-M7SelfTestSeconds { if($null -eq $script:m7SelfTestClock){return 0.0}; return $script:m7SelfTestClock.Elapsed.TotalSeconds }
# 負控必須以預期的具名錯因被拒（不是任意例外）；每個負控計一次並核預算。
function Test-M7Rejected([scriptblock]$Check,[string]$Case,[string]$Code) {
    Assert-M7SelfTestBudget ($script:m7Checks+1) 0
    $reason=''
    try {& $Check} catch {$reason=$_.Exception.Message}
    if($reason -cnotmatch ('^'+[regex]::Escape($Code)+'(：|$)')){throw "M7_HOME_SELFTEST_MISSED：$Case 預期 $Code，實際（$reason）"}
    $script:m7Checks++
    Assert-M7SelfTestBudget $script:m7Checks (Get-M7SelfTestSeconds)
}
# 預算判定本身的負控（每次呼叫一次）：多一個負控、多 0.1 秒都要以各自的具名錯誤被拒；恰在上限時不得被拒。
function Invoke-M7BudgetSelfTest {
    Test-M7Rejected {Assert-M7SelfTestBudget ($selfTestBudget+1) 0} 'budget-count' 'M7_HOME_SELFTEST_BUDGET'
    Test-M7Rejected {Assert-M7SelfTestBudget 0 ($selfTestSeconds+0.1)} 'budget-time' 'M7_HOME_SELFTEST_TIME'
    try {Assert-M7SelfTestBudget $selfTestBudget $selfTestSeconds} catch {throw "M7_HOME_SELFTEST_MISSED：budget-boundary 恰在上限（$selfTestBudget 個、$selfTestSeconds 秒）卻被拒（$($_.Exception.Message)）"}
}

# Step 0（使用者 2026-12-01「M7 T7、T8 收斂」裁示第 6 條）：phase 跨午夜時 log4j 把 latest.log 輪替成 <日期>-<序號>.log.gz，BEGIN／END 行可能落在輪替檔。
# 沿用 gate-evidence.ps1 的選取（Save-GateRuntimeLog／Read-GateRuntimeLog）：phase 啟動前快照 <root>/logs；結束後排除未變檔與前次內容
# （含 reopen 開服時把 crash 的 latest 輪替成的 archive），其餘依 archive 日期、序號、最後 latest 串接，不依時間戳逐行過濾。
# 只把 latest.log 與 <日期>-<序號>.log.gz 複製到 <phase>/runtime-logs（debug log 不複製）；manifest 與串接結果在 <phase>/runtime-log.json、runtime-full.log。
# identity.status 照 gates.ps1 的定義（兩個退出碼都是 0 才是 EXIT_ZERO）：crash phase 的預期 halt 記為 FAIL、不要求非空，改由 Assert-M7PhaseRuntimeLog 的 BEGIN 恰一行把關。
function Read-M7PhaseRuntimeLog([string]$PhaseEvidence,[string]$LogRoot,[AllowEmptyCollection()][object[]]$Before,[Collections.IDictionary]$Identity) {
    try {
        $copy=Join-Path $PhaseEvidence 'runtime-logs';New-Item -ItemType Directory -Path $copy | Out-Null
        foreach($file in @(Get-ChildItem -LiteralPath $LogRoot -File -ErrorAction SilentlyContinue)){
            if($file.Name -ceq 'latest.log' -or $file.Name -cmatch '^\d{4}-\d{2}-\d{2}-\d+\.log\.gz$'){Copy-Item -LiteralPath $file.FullName -Destination (Join-Path $copy $file.Name)}
        }
        Save-GateRuntimeLog -Evidence $PhaseEvidence -Before $Before -Identity $Identity
        return Read-GateRuntimeLog -Evidence $PhaseEvidence
    } catch {throw "M7_HOME_RUNTIME_LOG_READ：$($_.Exception.Message)"}
}
function Assert-M7PhaseRuntimeLog([string]$Runtime,[bool]$CrashPhase) {
    $begin=[regex]::Matches($Runtime,'M7_HOME_BEGIN row=').Count;$end=[regex]::Matches($Runtime,'M7_HOME_END row=').Count
    if($begin -ne 1 -or $end -ne $(if($CrashPhase){0}else{1})){throw "M7_HOME_RUNTIME_LOG_IDENTITY：BEGIN=$begin END=$end"}
}
# Step 0 的跨日正例與負控：合成 log 放在暫存目錄、結束即刪，不碰任何原件；與 runtime 走同一條 Read-M7PhaseRuntimeLog／Assert-M7PhaseRuntimeLog。
function Write-M7SyntheticLog([string]$Path,[string]$Text) {
    $bytes=[Text.UTF8Encoding]::new($false).GetBytes($Text)
    if($Path.EndsWith('.gz',[StringComparison]::Ordinal)){
        $output=[IO.File]::Create($Path);$gzip=[IO.Compression.GZipStream]::new($output,[IO.Compression.CompressionMode]::Compress)
        try {$gzip.Write($bytes,0,$bytes.Length)} finally {$gzip.Dispose();$output.Dispose()}
    } else {[IO.File]::WriteAllBytes($Path,$bytes)}
}
# 一個合成 phase：Before 是 phase 啟動前 logs/ 的檔（名稱→內容），After 是結束時的檔。After 與 Before 同名同內容的檔不重寫（未變檔），
# Before 有、After 沒有的檔刪除（被輪替走）。回傳 runtime-log.json。
function Invoke-M7SyntheticPhaseLog([string]$Base,[string]$Name,[Collections.IDictionary]$Before,[Collections.IDictionary]$After,[bool]$CrashPhase) {
    $logs=Join-Path $Base "$Name/logs";$evidence=Join-Path $Base "$Name/phase"
    New-Item -ItemType Directory -Path $logs | Out-Null;New-Item -ItemType Directory -Path $evidence | Out-Null
    foreach($key in $Before.Keys){Write-M7SyntheticLog (Join-Path $logs $key) $Before[$key]}
    $snapshot=@(Get-GateLogSnapshot $logs)
    $start=[DateTimeOffset]::UtcNow
    foreach($key in @($Before.Keys)){if(-not $After.Contains($key)){Remove-Item -LiteralPath (Join-Path $logs $key)}}
    foreach($key in $After.Keys){if(-not ($Before.Contains($key) -and $Before[$key] -ceq $After[$key])){Write-M7SyntheticLog (Join-Path $logs $key) $After[$key]}}
    $status=if($CrashPhase){'FAIL'}else{'EXIT_ZERO'}
    $runtime=Read-M7PhaseRuntimeLog $evidence $logs $snapshot ([ordered]@{start=$start.ToString('o');end=[DateTimeOffset]::UtcNow.ToString('o');runtimeLogMode='minecraft';status=$status;phase=$(if($CrashPhase){'crash'}else{'reopen'});synthetic=$true})
    Assert-M7PhaseRuntimeLog $runtime $CrashPhase
    return Get-Content -LiteralPath (Join-Path $evidence 'runtime-log.json') -Raw | ConvertFrom-Json -DateKind String
}
# 每次 SelfTest 呼叫一次：跨日正例（PASS 而且選到輪替檔）＋3 個負控（計入預算）。
function Invoke-M7RuntimeLogSelfTest {
    $base=Join-Path ([IO.Path]::GetTempPath()) ('m7-home-logtest-'+[guid]::NewGuid().ToString('N'))
    New-Item -ItemType Directory -Path $base | Out-Null
    try {
        # crash 的 latest（含 BEGIN）在 reopen 開服時輪替成 2026-11-30-1.log.gz；reopen 在午夜前寫 BEGIN，跨午夜輪替成 2026-11-30-2.log.gz，新的 latest 寫 END。
        $crash="[23:57:58] [Server thread/INFO] (quantumchamber-testmod) M7_HOME_BEGIN row=transfer-synthetic phase=crash`n[23:58:00] [Server thread/INFO] halt`n"
        $dayOne="[23:59:58] [Server thread/INFO] (quantumchamber-testmod) M7_HOME_BEGIN row=transfer-synthetic phase=reopen`n"
        $dayTwo="[00:00:02] [Server thread/INFO] (quantumchamber-testmod) M7_HOME_END row=transfer-synthetic phase=reopen`n"
        $before=[ordered]@{'latest.log'=$crash}
        try {$manifest=Invoke-M7SyntheticPhaseLog $base 'cross-day' $before ([ordered]@{'2026-11-30-1.log.gz'=$crash;'2026-11-30-2.log.gz'=$dayOne;'latest.log'=$dayTwo}) $false}
        catch {throw "M7_HOME_SELFTEST_MISSED：runtime-log-cross-day 跨日正例被拒（$($_.Exception.Message)）"}
        $selected=@(@($manifest.pieces) | Where-Object {$_.selected} | ForEach-Object {$_.name})
        $prior=@(@($manifest.pieces) | Where-Object {$_.name -ceq '2026-11-30-1.log.gz'})
        if(($selected -join ',') -cne '2026-11-30-2.log.gz,latest.log' -or $prior.Count -ne 1 -or $prior[0].selected -or $prior[0].reason -cne 'pre-run-content-rotated'){throw "M7_HOME_SELFTEST_MISSED：runtime-log-cross-day 選取不符（selected=$($selected -join ',')）"}
        # 前提：只讀 latest.log（Step 0 之前的做法）在這個情境必須失敗，正例才證明讀到了輪替檔。
        $latestOnly=$true;try{Assert-M7PhaseRuntimeLog $dayTwo $false}catch{$latestOnly=$false}
        if($latestOnly){throw 'M7_HOME_SELFTEST_FIXTURE：跨日正例只看 latest.log 也會通過'}
        # 負控：phase 開始之前的內容（crash 的 latest 在開服時輪替成的 archive）不得被採用；本 phase 自己沒有 BEGIN。
        Test-M7Rejected {Invoke-M7SyntheticPhaseLog $base 'pre-phase-archive' $before ([ordered]@{'2026-11-30-1.log.gz'=$crash;'latest.log'=$dayTwo}) $false | Out-Null} 'runtime-log-pre-phase-archive' 'M7_HOME_RUNTIME_LOG_IDENTITY'
        # 負控：phase 開始前就存在、未變的舊 archive 不得被採用。
        Test-M7Rejected {Invoke-M7SyntheticPhaseLog $base 'unchanged-archive' ([ordered]@{'2026-11-29-1.log.gz'=$dayOne}) ([ordered]@{'2026-11-29-1.log.gz'=$dayOne;'latest.log'=$dayTwo}) $false | Out-Null} 'runtime-log-unchanged-archive' 'M7_HOME_RUNTIME_LOG_IDENTITY'
        # 負控：跨日但輪替檔缺必要行（BEGIN）。
        Test-M7Rejected {Invoke-M7SyntheticPhaseLog $base 'rotated-line-missing' $before ([ordered]@{'2026-11-30-1.log.gz'=$crash;'2026-11-30-2.log.gz'="[23:59:58] [Server thread/INFO] no marker`n";'latest.log'=$dayTwo}) $false | Out-Null} 'runtime-log-rotated-line-missing' 'M7_HOME_RUNTIME_LOG_IDENTITY'
    } finally {Remove-Item -LiteralPath $base -Recurse -Force -ErrorAction SilentlyContinue}
}

# 單份 summary 的負控（-VerifySummary 與 -VerifyAggregate 的每一份成員共用）；計數累加到 $script:m7Checks。
function Invoke-M7SummarySelfTest($summary) {
    # 整份 summary 的負控：列缺少、多出、改名、phase 改名、選擇與 HEAD 不符、工作樹不乾淨。
    $global=[ordered]@{
        'row-missing'=@('M7_HOME_SAVED_ROWS',{param($s) $s.rows=@(@($s.rows) | Select-Object -SkipLast 1)})
        'row-extra'=@('M7_HOME_SAVED_ROWS',{param($s) $s.rows=@(@($s.rows)+@(@($s.rows)[0]))})
        'row-renamed'=@('M7_HOME_SAVED_ROWS',{param($s) @($s.rows)[0].row=@($s.rows)[0].row+'-renamed'})
        'row-swapped'=@('M7_HOME_SAVED_ROWS',{param($s) if(@($s.rows).Count -ge 2){$first=@($s.rows)[0].row;@($s.rows)[0].row=@($s.rows)[1].row;@($s.rows)[1].row=$first}else{@($s.rows)[0].row='close-ordinary-renamed'}})
        'phase-renamed'=@('M7_HOME_SAVED_PHASES',{param($s) @(@($s.rows)[0].phases)[0].phase='restart'})
        'selection-mismatch'=@('M7_HOME_SAVED_SELECTION',{param($s) $s.selection=[pscustomobject]@{mode='doorState';doorState=$(if(@($s.rows)[0].door -ceq 'ordinary'){'sealed'}else{'ordinary'});family='';only=@()}})
        'head-mismatch'=@('M7_HOME_SAVED_SUMMARY',{param($s) $s.head='0'*40})
        'tree-dirty'=@('M7_HOME_SAVED_TREE_DIRTY',{param($s) $s.treeClean=$false})
    }
    foreach($case in $global.Keys){$bad=Copy-M7Json $summary;& $global[$case][1] $bad;Test-M7Rejected {Assert-M7SavedSummary $bad} $case $global[$case][0]}
    # 分片冒充完整（T4 B2b-2）：把分片的選擇改成 all 會被選擇核對拒絕；分片本身不能通過完整性判定。
    if(-not (Test-M7Complete $summary)){
        $bad=Copy-M7Json $summary;$bad.selection=[pscustomobject]@{mode='all';doorState='';family='';only=@()}
        Test-M7Rejected {Assert-M7SavedSummary $bad;Assert-M7Complete $bad} 'shard-claims-complete' 'M7_HOME_SAVED_SELECTION'
        Test-M7Rejected {Assert-M7Complete $summary} 'shard-not-complete' 'M7_HOME_NOT_COMPLETE'
    }
    # 逐列：兩個 phase 的退出碼、receipt hash 與 receipt 內容（cut、事件序列、狀態）；只重驗該列，原件不改。
    $exploreTripEndSeen=$false # M8 T14：explore-trip 族的 end-kind 負控只做一次。
    $exploreEndSeen=@{} # M8 T13：explore 族的 end-kind 負控每種終局只做一次（設計稿 6.2）。
    for($i=0;$i -lt @($summary.rows).Count;$i++){
        foreach($p in 0,1){
            $bad=Copy-M7Json $summary;@(@($bad.rows)[$i].phases)[$p].javaExitCode=$(if($p -eq 0){0}else{77})
            Test-M7Rejected {Assert-M7SavedGlobal $bad;Assert-M7SavedRow $bad $i} "exit-$i-$p" 'M7_HOME_SAVED_EXIT'
            $bad=Copy-M7Json $summary;@(@($bad.rows)[$i].phases)[$p].receiptSha256='0'*64
            Test-M7Rejected {Assert-M7SavedGlobal $bad;Assert-M7SavedRow $bad $i} "hash-$i-$p" 'M7_HOME_SAVED_RECEIPT_HASH'
        }
        $crashReceipt=Read-M7Receipt @(@($summary.rows)[$i].phases)[0].receipt
        $reopenReceipt=Read-M7Receipt @(@($summary.rows)[$i].phases)[1].receipt
        $bad=Copy-M7Json $crashReceipt;$bad.cut=$(if($bad.cut -ceq 'before-close'){'after-close'}else{'before-close'})
        Test-M7Rejected {Assert-M7SavedRow $summary $i @{"$i/crash"=$bad}} "crash-cut-$i" 'M7_HOME_RECEIPT_IDENTITY'
        $bad=Copy-M7Json $crashReceipt;$bad.events=@(@($bad.events)+@([pscustomobject]@{event='extra-event';serverTick=0;gameTime=0;detail='NONE'}))
        Test-M7Rejected {Assert-M7SavedRow $summary $i @{"$i/crash"=$bad}} "crash-events-$i" 'M7_HOME_CRASH_EVENTS'
        $bad=Copy-M7Json $reopenReceipt;$bad.status='FAIL'
        Test-M7Rejected {Assert-M7SavedRow $summary $i @{"$i/reopen"=$bad}} "reopen-status-$i" 'M7_HOME_REOPEN_FAILED'
        $bad=Copy-M7Json $reopenReceipt;$bad.events=@(@($bad.events)+@([pscustomobject]@{event='before-door';serverTick=0;gameTime=0;detail='OPEN/NONE'}))
        Test-M7Rejected {Assert-M7SavedRow $summary $i @{"$i/reopen"=$bad}} "reopen-events-$i" 'M7_HOME_REOPEN_EVENTS'
        # T4B 的 B 收尾票判定（T4B 審查 M-5；T5 Step 0）：restart／receipt 族才記這兩欄，close 矩陣的 phase 表不記；corridor 族另有自己的負控（T5-5，見下）。
        $spec=Get-M7Spec @($summary.rows)[$i].row
        if($spec.family -cin @('restart','receipt')){
            # M7_HOME_REOPEN_B_TICKET：第一個收尾事件一律不持票（B 無人無票列的 before-close 也還沒有票），改成持票就要被拒。
            # reopen 沒有事件的列（receipt-player-closed）沒有可改的事件。
            if(@($reopenReceipt.events).Count){
                $bad=Copy-M7Json $reopenReceipt;$first=@($bad.events)[0];$first.entryTicket=-not [bool]$first.entryTicket
                Test-M7Rejected {Assert-M7SavedRow $summary $i @{"$i/reopen"=$bad}} "reopen-b-ticket-first-$i" 'M7_HOME_REOPEN_B_TICKET'
            }
            if($spec.row -ceq 'restart-close-unloaded-b'){
                # B 無人無票列：CLOSE 凍結之後的收尾事件必須持票、B 沒有玩家；改成沒有票或 B 有玩家都要被拒。
                foreach($variant in 'released','player'){
                    $bad=Copy-M7Json $reopenReceipt;$held=@(@($bad.events) | Where-Object {$_.event -cnotin @('before-close','after-close')})
                    if(-not $held.Count){throw "M7_HOME_SELFTEST_FIXTURE：$($spec.row) 沒有 CLOSE 凍結之後的收尾事件，B 收尾票的負控無從改起"}
                    if($variant -ceq 'released'){$held[0].entryTicket=$false}else{$held[0].bPlayers=1}
                    Test-M7Rejected {Assert-M7SavedRow $summary $i @{"$i/reopen"=$bad}} "reopen-b-ticket-$variant-$i" 'M7_HOME_REOPEN_B_TICKET'
                }
                # crash 當下（READY、B 收尾票還沒有）不得持票。
                $bad=Copy-M7Json $crashReceipt;$bad.atHalt.entryTicketLease=$true
                Test-M7Rejected {Assert-M7SavedRow $summary $i @{"$i/crash"=$bad}} "crash-entry-ticket-lease-$i" 'M7_HOME_CRASH_STATE'
            }
            # entryTicketLease：收尾之後不得仍持 B 收尾票。
            $bad=Copy-M7Json $reopenReceipt;$bad.end.entryTicketLease=$true
            Test-M7Rejected {Assert-M7SavedRow $summary $i @{"$i/reopen"=$bad}} "reopen-entry-ticket-lease-$i" 'M7_HOME_REOPEN_END'
        }
        if($spec.family -ceq 'corridor'){
            # T5-5（設計稿 7.7、N-4）：終局的 B 來源票（第 9 列持票、其他列釋放）、B 由正式 B 來源票載入、參與者從未出現在 A。
            $bad=Copy-M7Json $reopenReceipt;$bad.end.homeSourceTicket=-not [bool]$bad.end.homeSourceTicket
            Test-M7Rejected {Assert-M7SavedRow $summary $i @{"$i/reopen"=$bad}} "corridor-end-source-ticket-$i" 'M7_HOME_CORRIDOR_END'
            $bad=Copy-M7Json $reopenReceipt;$bad.observed.bLoadedByFormalTicket=$false
            Test-M7Rejected {Assert-M7SavedRow $summary $i @{"$i/reopen"=$bad}} "corridor-b-formal-ticket-$i" 'M7_HOME_CORRIDOR_B_TICKET'
            $bad=Copy-M7Json $reopenReceipt;@($bad.trace)[0].world='minecraft:overworld'
            Test-M7Rejected {Assert-M7SavedRow $summary $i @{"$i/reopen"=$bad}} "corridor-never-a-$i" 'M7_HOME_CORRIDOR_NEVER_A'
            if($spec.cut -ceq 'measured-stopped'){
                # 第 10 列的 close 事件：B 來源票已在 DORMANT 那個 tick 釋放、B 由在場玩家保持（不取 B 收尾票）；任一 close 事件改成持票都要被拒。
                foreach($flag in 'homeSourceTicket','entryTicket'){
                    $bad=Copy-M7Json $reopenReceipt;$close=@(@($bad.events) | Where-Object {$_.event -cnotin @($cpHead,$cpReturn)})
                    if(-not $close.Count){throw "M7_HOME_SELFTEST_FIXTURE：$($spec.row) 沒有 close 事件，負控無從改起"}
                    $close[0].$flag=$true
                    Test-M7Rejected {Assert-M7SavedRow $summary $i @{"$i/reopen"=$bad}} "corridor-close-$flag-$i" 'M7_HOME_CORRIDOR_B_TICKET'
                }
            }
        }
        if($spec.family -ceq 'transfer'){
            # T6-7a（T6 設計稿 9.4，族負控 P＝35）：每列 4 個——終局 A 準備票翻轉、crash 當下 Crossed 竄改、reopen 登入世界 A／B 翻轉、reopen homePassageTicks＝0。
            $bad=Copy-M7Json $reopenReceipt;$bad.end.rootTicket=-not [bool]$bad.end.rootTicket
            Test-M7Rejected {Assert-M7SavedRow $summary $i @{"$i/reopen"=$bad}} "transfer-end-root-ticket-$i" 'M7_HOME_TRANSFER_END'
            $bad=Copy-M7Json $crashReceipt;$bad.atHalt.flushed.crossed=@($(if(@($bad.atHalt.flushed.crossed).Count){}else{$bad.setup.participant}))
            Test-M7Rejected {Assert-M7SavedRow $summary $i @{"$i/crash"=$bad}} "transfer-crash-crossed-$i" 'M7_HOME_TRANSFER_CRASH_STATE'
            $bad=Copy-M7Json $reopenReceipt;$bad.loginPose.world=$(if($bad.loginPose.world -ceq 'minecraft:overworld'){$crashReceipt.setup.entryWorld}else{'minecraft:overworld'})
            Test-M7Rejected {Assert-M7SavedRow $summary $i @{"$i/reopen"=$bad}} "transfer-login-world-$i" 'M7_HOME_TRANSFER_LOGIN'
            $bad=Copy-M7Json $reopenReceipt;$bad.passage.ticks=0
            Test-M7Rejected {Assert-M7SavedRow $summary $i @{"$i/reopen"=$bad}} "transfer-passage-idle-$i" 'M7_HOME_TRANSFER_PASSAGE_IDLE'
            # 列專屬 7 個：第 2 列 halt 時已存 playerdata；第 3 列 reopen 補傳事件；第 4、5 列 reopen 出現 READY；第 5 列 expiredAtStart=false；第 6 列 opened 早於重取；第 7 列觸發後出現 COLLAPSING。
            if($spec.cut -ceq 'crossed-before-player-save'){
                $bad=Copy-M7Json $crashReceipt;$bad.atHalt.playerData.world='minecraft:overworld'
                Test-M7Rejected {Assert-M7SavedRow $summary $i @{"$i/crash"=$bad}} "transfer-player-saved-at-halt-$i" 'M7_HOME_TRANSFER_CRASH_STATE'
            }
            if($spec.cut -ceq 'move-and-save'){
                $bad=Copy-M7Json $reopenReceipt;$bad.events=@(@($bad.events)+@([pscustomobject]@{event='move-before-crossed';serverTick=0;gameTime=0;detail='PASSAGE_READY'}))
                Test-M7Rejected {Assert-M7SavedRow $summary $i @{"$i/reopen"=$bad}} "transfer-replayed-$i" 'M7_HOME_TRANSFER_REPLAY'
            }
            if($spec.cut -cin @('ready-unreadable-early','ready-unreadable-late')){
                $bad=Copy-M7Json $reopenReceipt;$bad.reopened=$true
                Test-M7Rejected {Assert-M7SavedRow $summary $i @{"$i/reopen"=$bad}} "transfer-reopened-$i" 'M7_HOME_TRANSFER_REOPENED'
            }
            if($spec.cut -ceq 'ready-unreadable-late'){
                $bad=Copy-M7Json $reopenReceipt;$bad.start.expiredAtStart=$false
                Test-M7Rejected {Assert-M7SavedRow $summary $i @{"$i/reopen"=$bad}} "transfer-expiry-$i" 'M7_HOME_TRANSFER_EXPIRY'
            }
            if($spec.cut -ceq 'late-full-prepare'){
                $bad=Copy-M7Json $reopenReceipt;$bad.ready.opened=[string]([long]$bad.ready.reacquiredGameTime-1)
                Test-M7Rejected {Assert-M7SavedRow $summary $i @{"$i/reopen"=$bad}} "transfer-opened-before-reacquire-$i" 'M7_HOME_TRANSFER_TIMING'
            }
            if($spec.cut -ceq 'b-reentry-after-enable'){
                $bad=Copy-M7Json $reopenReceipt;$bad.window.collapsingSeen=$true
                Test-M7Rejected {Assert-M7SavedRow $summary $i @{"$i/reopen"=$bad}} "transfer-revived-$i" 'M7_HOME_TRANSFER_REVIVED'
            }
        }
        if($spec.family -ceq 'entry'){
            # T7-4（族負控 P_e＝14）：crash 4 個（B 門、P2 不在 B、收尾原因、A 旅程的 SID 與回程相同）、reopen 10 個（磁碟 latch、attach、enableEntryAll 的次序、窗口評估與 tick 數、
            # 新 SID、登入世界、開服前提、A 艙體、收據）。
            $crashCases=[ordered]@{
                'entry-crash-b-door'=@('M7_HOME_ENTRY_CRASH_STATE',{param($r) $r.atHalt.bDoor='OPEN/NONE'})
                'entry-crash-p2-left-b'=@('M7_HOME_ENTRY_CRASH_STATE',{param($r) $r.atHalt.p2InB=$false})
                'entry-crash-close-reason'=@('M7_HOME_ENTRY_CRASH_STATE',{param($r) $r.atHalt.receipt.close.reason='ALL_CROSSED'})
                'entry-crash-a-trip'=@('M7_HOME_ENTRY_A_TRIP',{param($r) $r.setup.aSid=$r.setup.sid})
            }
            foreach($case in $crashCases.Keys){$bad=Copy-M7Json $crashReceipt;& $crashCases[$case][1] $bad;Test-M7Rejected {Assert-M7SavedRow $summary $i @{"$i/crash"=$bad}} "$case-$i" $crashCases[$case][0]}
            $reopenCases=[ordered]@{
                'entry-latch-not-on-disk'=@('M7_HOME_ENTRY_LATCH',{param($r) $r.startFiles.bLatchOnDisk='false'})
                'entry-evaluated-before-attach'=@('M7_HOME_ENTRY_ATTACH',{param($r) $r.order.firstEvaluation.attached=$false})
                'entry-enabled-after-evaluation'=@('M7_HOME_ENTRY_ENABLE_ORDER',{param($r) $r.order.entryAllEnabled.sequence=[int]$r.order.firstEvaluation.sequence+1})
                'entry-window-evaluations'=@('M7_HOME_ENTRY_WINDOW',{param($r) $r.window.evaluations=2})
                'entry-window-ticks'=@('M7_HOME_ENTRY_WINDOW',{param($r) $r.window.ticks=99})
                'entry-reclose-old-sid'=@('M7_HOME_ENTRY_RECLOSE',{param($r) $r.reclose.newSid=$crashReceipt.setup.sid})
                'entry-login-world'=@('M7_HOME_ENTRY_LOGIN',{param($r) @($r.loginPoses)[0].world=$crashReceipt.setup.entryWorld})
                'entry-start-door-open'=@('M7_HOME_ENTRY_PRECONDITION',{param($r) $r.start.bDoor='OPEN/NONE'})
                'entry-a-changed'=@('M7_HOME_ENTRY_A_CHANGED',{param($r) $r.start.aSnapshotSha256='0'*64})
                'entry-receipt-files'=@('M7_HOME_ENTRY_RECEIPT',{param($r) $r.end.receipts=@()})
            }
            foreach($case in $reopenCases.Keys){$bad=Copy-M7Json $reopenReceipt;& $reopenCases[$case][1] $bad;Test-M7Rejected {Assert-M7SavedRow $summary $i @{"$i/reopen"=$bad}} "$case-$i" $reopenCases[$case][0]}
        }
        if($spec.family -ceq 'explore-trip'){
            # M8 T14（設計稿 t14 第 4 節，族負控 P_t＝9）：終局只有 REMOVED 一種，第一列做 1 個；每列 1 個列專屬。變數不用 case 這個名字（T13 S12：會被 Test-M7Rejected 的同名參數遮住）。
            if(-not $exploreTripEndSeen){
                $exploreTripEndSeen=$true
                $bad=Copy-M7Json $reopenReceipt;$bad.end.kind='COLLAPSING';$override=@{"$i/reopen"=$bad}
                Test-M7Rejected {Assert-M7SavedRow $summary $i $override} "explore-trip-end-kind" 'M7_HOME_EXPLORE_TRIP_END'
            }
            $tripSpecific=[ordered]@{
                'move-before-crossed'=@('crash','M7_HOME_EXPLORE_TRIP_CRASH',{param($r) $r.atHalt.playerDataWorld='C'})
                'crossed-before-save'=@('reopen','M7_HOME_EXPLORE_TRIP_REOPEN',{param($r) $r.loginWorld='C'})
                'move-and-save'=@('reopen','M7_HOME_EXPLORE_TRIP_REOPEN',{param($r) $r.end.playerWorld='B'})
                'close-before-close'=@('crash','M7_HOME_EXPLORE_TRIP_CRASH',{param($r) $r.atHalt.bLatched=$true})
                'close-after-door'=@('crash','M7_HOME_EXPLORE_TRIP_CRASH',{param($r) $r.atHalt.bDoor='CLOSED/NONE'})
                'close-after-publish'=@('reopen','M7_HOME_EXPLORE_TRIP_REOPEN',{param($r) $r.end.receipt.close.reason='RESTART_CLOSED'})
                'close-after-remove'=@('reopen','M7_HOME_EXPLORE_TRIP_REOPEN',{param($r) $r.end.bLatched=$false})
                'continuous-trip'=@('reopen','M7_HOME_EXPLORE_TRIP_REOPEN',{param($r) $r.end.receipt.recordVersion=3})
            }
            $negative=$tripSpecific[$spec.cut];$source=if($negative[0] -ceq 'crash'){$crashReceipt}else{$reopenReceipt}
            $bad=Copy-M7Json $source;& $negative[2] $bad;$override=@{"$i/$($negative[0])"=$bad}
            Test-M7Rejected {Assert-M7SavedRow $summary $i $override} "explore-trip-$($spec.cut)-$i" $negative[1]
        }
        if($spec.family -ceq 'explore'){
            # M8 T13（設計稿 6.2，族負控 P_x＝17）：每種終局各 1 個（這份 summary 第一個該種終局的列；reopen 的 end.kind 換成別的種類，M7_HOME_EXPLORE_END），
            # 列專屬 13 個（每列 1 個，改的都是該列獨有的見證）。
            if(-not $exploreEndSeen.ContainsKey($spec.end)){
                $exploreEndSeen[$spec.end]=$true
                $bad=Copy-M7Json $reopenReceipt;$bad.end.kind=$(if($bad.end.kind -ceq 'REMOVED'){'COLLAPSING'}else{'REMOVED'})
                Test-M7Rejected {Assert-M7SavedRow $summary $i @{"$i/reopen"=$bad}} "explore-end-kind-$($spec.end)" 'M7_HOME_EXPLORE_END'
            }
            $specific=[ordered]@{
                'select-moved'=@('crash','M7_HOME_EXPLORE_CRASH',{param($r) $r.atHalt.disk.state='SUPERPOSITION'})
                'select-moved-saved'=@('crash','M7_HOME_EXPLORE_CRASH',{param($r) $r.atHalt.restartRequired=$false})
                'home-select-pending'=@('crash','M7_HOME_EXPLORE_CRASH',{param($r) $r.atHalt.disk.recordVersion=3})
                'selected-returning'=@('crash','M7_HOME_EXPLORE_CRASH',{param($r) $r.atHalt.flushed.returned=2})
                'selected-dormant'=@('reopen','M7_HOME_EXPLORE_REOPEN',{param($r) $r.window.commitsWhileOutside=1})
                'source-after-door'=@('reopen','M7_HOME_EXPLORE_REOPEN',{param($r) $r.window.bPoweredAtRedo=$true})
                'after-materialize'=@('reopen','M7_HOME_EXPLORE_REOPEN',{param($r) $r.resolve.discoveryEntries=2})
                'before-complete'=@('reopen','M7_HOME_EXPLORE_REOPEN',{param($r) $r.start.projection='COMPLETE'})
                'ready-restart'=@('reopen','M7_HOME_EXPLORE_REOPEN',{param($r) $r.end.receipt.recordVersion=2})
                'ready-unreadable'=@('reopen','M7_HOME_EXPLORE_REOPEN',{param($r) $r.reopened=$true})
                'dead-root-selected'=@('crash','M7_HOME_EXPLORE_CRASH',{param($r) $r.atHalt.rootRecord='PRESENT'})
                'unreadable-invalid'=@('crash','M7_HOME_EXPLORE_CRASH',{param($r) $r.atHalt.flushed.opened='0'})
                'old-unselected'=@('crash','M7_HOME_EXPLORE_CRASH',{param($r) $r.atHalt.disk.recordVersion=3})
            }
            # 變數不可叫 $case：Test-M7Rejected 的參數 $Case 會在 scriptblock 裡遮住它（PowerShell 變數不分大小寫、動態範圍；階段二 S12 實測），所以 override 先在這裡算好。
            $negative=$specific[$spec.cut];$source=if($negative[0] -ceq 'crash'){$crashReceipt}else{$reopenReceipt}
            $bad=Copy-M7Json $source;& $negative[2] $bad;$override=@{"$i/$($negative[0])"=$bad}
            Test-M7Rejected {Assert-M7SavedRow $summary $i $override} "explore-$($spec.cut)-$i" $negative[1]
        }
    }
    # 負控不改原件：結束再完整重驗一次。
    Assert-M7SavedSummary $summary
}
# 彙總的負控（T4 B2b-2）：缺片、重疊、不同 HEAD、treeClean=false、分片冒充完整（成員自稱 all）、only 成員、只給一份、列從一片搬到另一片（聯集不變但成員不符）。
function Invoke-M7AggregateSelfTest($members) {
    $cases=[ordered]@{
        'aggregate-missing'=@('M7_HOME_AGGREGATE_UNION',{param($m) @($m | Select-Object -SkipLast 1)})
        'aggregate-duplicate'=@('M7_HOME_AGGREGATE_OVERLAP',{param($m) @($m)+@($m[0])})
        'aggregate-head'=@('M7_HOME_AGGREGATE_HEAD',{param($m) $m[-1].summary.head='0'*40;$m})
        'aggregate-tree-dirty'=@('M7_HOME_AGGREGATE_TREE',{param($m) $m[-1].summary.treeClean=$false;$m})
        'aggregate-shard-claims-complete'=@('M7_HOME_AGGREGATE_SHARD',{param($m) $m[0].summary.selection.mode='all';$m})
        'aggregate-only-member'=@('M7_HOME_AGGREGATE_SHARD',{param($m) $m[0].summary.selection.mode='only';$m})
        'aggregate-single'=@('M7_HOME_AGGREGATE_INPUT',{param($m) @($m[0])})
        'aggregate-row-moved'=@('M7_HOME_AGGREGATE_MEMBER',{param($m) $moved=@($m[0].summary.rows)[-1];$m[0].summary.rows=@(@($m[0].summary.rows) | Select-Object -SkipLast 1);$m[1].summary.rows=@(@($m[1].summary.rows)+@($moved));$m})
    }
    foreach($case in $cases.Keys){
        $copy=@(@($members) | ForEach-Object {[pscustomobject]@{path=$_.path;summary=(Copy-M7Json $_.summary)}})
        $bad=@(& $cases[$case][1] $copy)
        Test-M7Rejected {Assert-M7Aggregate $bad | Out-Null} $case $cases[$case][0]
    }
}

$head=(git -c "safe.directory=$project" -C $project rev-parse HEAD).Trim()
if($ExpectedHead){$head=$ExpectedHead}
$script:m7Checks=0
$script:m7SelfTestClock=$null
# SelfTest 的計時從第一個負控之前開始，到最後的原件重驗之後結束；結束時再核一次預算（個數與時限），輸出行記實際的負控數與秒數。
function Complete-M7SelfTest {
    $script:m7SelfTestClock.Stop()
    Assert-M7SelfTestBudget $script:m7Checks (Get-M7SelfTestSeconds)
}
function Format-M7SelfTestSeconds { return [Math]::Round((Get-M7SelfTestSeconds),1).ToString([Globalization.CultureInfo]::InvariantCulture) }
if($VerifyAggregate.Count) {
    $members=@(foreach($path in $VerifyAggregate){[pscustomobject]@{path=$path;summary=(Read-M7Receipt $path)}})
    $combination=Assert-M7Aggregate $members
    if($SelfTest) {
        $script:m7SelfTestClock=[Diagnostics.Stopwatch]::StartNew()
        Invoke-M7BudgetSelfTest
        Invoke-M7RuntimeLogSelfTest
        Invoke-M7AggregateSelfTest $members
        foreach($member in $members){Invoke-M7SummarySelfTest $member.summary}
        # 負控不改原件：結束再完整重驗一次彙總。
        $null=Assert-M7Aggregate $members
        Complete-M7SelfTest
    }
    $rowTotal=@($members | ForEach-Object {@($_.summary.rows)}).Count
    Write-Output "M7_HOME_AGGREGATE_COMPLETE PASS combination=$combination summaries=$($members.Count) rows=$rowTotal phases=$(2*$rowTotal) negativeChecks=$($script:m7Checks) selfTestSeconds=$(Format-M7SelfTestSeconds) HEAD=$head（T4 完整 PASS：分片彙總）"
    return
}
if($VerifySummary) {
    $summary=Read-M7Receipt $VerifySummary
    Assert-M7SavedSummary $summary
    if($RequireComplete){Assert-M7Complete $summary}
    if($SelfTest) {
        $script:m7SelfTestClock=[Diagnostics.Stopwatch]::StartNew()
        Invoke-M7BudgetSelfTest
        Invoke-M7RuntimeLogSelfTest
        Invoke-M7SummarySelfTest $summary
        Complete-M7SelfTest
    }
    $scope=$(switch -CaseSensitive ($summary.selection.mode){'doorState'{"doorState:$($summary.selection.doorState)"};'family'{"family:$($summary.selection.family)"};default{$summary.selection.mode}})
    if(Test-M7Complete $summary){Write-Output "M7_HOME_VERIFIED_COMPLETE PASS rows=$(@($summary.rows).Count) phases=$($summary.phaseCount) negativeChecks=$($script:m7Checks) selfTestSeconds=$(Format-M7SelfTestSeconds) selection=$scope HEAD=$head（T4 完整 PASS）"}
    else{Write-Output "M7_HOME_VERIFIED_SHARD PASS rows=$(@($summary.rows).Count)／$(@($inventory.windows.native).Count) phases=$($summary.phaseCount) negativeChecks=$($script:m7Checks) selfTestSeconds=$(Format-M7SelfTestSeconds) selection=$scope HEAD=$head（分片 PASS，不是 T4 完整 PASS；完整請用 -VerifyAggregate 彙總）"}
    return
}

if(-not $IsWindows){throw 'M7_HOME_PLATFORM_UNSUPPORTED：owned Win32_Process 原生鏈僅支援 Windows'}
if(-not $Gradle){$fixed='C:/Users/Ben/.gradle/wrapper/dists/gradle-8.8-bin/dl7vupf4psengwqhwktix4v1/gradle-8.8/bin/gradle.bat';$Gradle=if(Test-Path -LiteralPath $fixed){$fixed}else{Join-Path $project 'gradlew.bat'}}
if(-not(Test-Path -LiteralPath $Gradle -PathType Leaf)){throw "M7_HOME_GRADLE_MISSING：$Gradle"}
$selection=Get-M7Selection
$selected=@($selection.rows | ForEach-Object {Get-M7Spec $_})
$runId=[guid]::NewGuid().ToString('N').Substring(0,12)
# 路徑預算（B1 審查 M7）：Windows MAX_PATH 是 260（含結尾 NUL，可用 259 字元）。root 之下已知最長的子路徑是 B 世界的 entity region
# \world\dimensions\quantumchamber\universe\<36 字元 UUID>\overworld\entities\r.-1.-1.mca，共 110 字元（B1 實測：全長 240＝root 130＋110）；另預留到 120 字元給 region 座標變長與其他檔名。
# 啟動前對每一個選到的列先算 root 長度，超過就以具名錯誤拒絕，不在執行中途才撞到上限。
$pathLimit=259;$pathReserve=120
foreach($spec in $selected){
    $rootLength=(Join-Path (Join-Path $project 'run') "m7-home-$runId-$($spec.row)").Length
    if($rootLength+$pathReserve -gt $pathLimit){throw "M7_HOME_PATH_BUDGET：$($spec.row) 的 root 長度 $rootLength＋預留 $pathReserve 超過 $pathLimit；請改用較短的 checkout 路徑"}
}
$context=[pscustomobject]@{Project=$project;Gradle=$Gradle;InitScript=(Join-Path $PSScriptRoot 'runtime.init.gradle');RunId=$runId;RootPrefix='m7-home';EvidencePrefix='m7-home';EvidenceOwner='';Task='runM7HomeProbe';PropertyPrefix='m7Home';NonceProperty='quantumchamber.m7home.startupNonce';IdleSeconds=$IdleSeconds;PhaseMinutes=$PhaseMinutes;GradleEncoding=[Text.Encoding]::GetEncoding($GradleCodePage);LogEncoding=[Text.Encoding]::UTF8}
if(-not $EvidenceRoot){$EvidenceRoot=Join-Path $project '.superpowers/verification'}
$EvidenceRoot=Resolve-Evidence -Context $context -Path $EvidenceRoot
$context.EvidenceOwner=Resolve-Evidence -Context $context -Path (Join-Path $project '.superpowers/verification')
$summaryPath=Join-Path $EvidenceRoot "m7-home-run-$runId.json"
if(Test-Path -LiteralPath $summaryPath){throw "M7_HOME_SUMMARY_EXISTS：$summaryPath"}
$live=@(Get-CimInstance Win32_Process -Filter "Name='java.exe'" | Where-Object {$_.CommandLine -notmatch 'org.gradle.launcher.daemon.bootstrap.GradleDaemon'})
if($live.Count){throw 'M7_HOME_OWNER_BUSY：已有非 daemon Java，禁止併行 gate／probe'}
$treeClean=@(git -c "safe.directory=$project" -C $project status --porcelain --untracked-files=no).Count -eq 0
$rows=[Collections.Generic.List[object]]::new()
$deadline=[DateTimeOffset]::UtcNow.AddMinutes($BlockMinutes)
$runStart=[DateTimeOffset]::UtcNow
$failure=$null

# 一個 phase：owned JVM、退出碼與 receipt、JVM 身分、world/session.lock、log 收集；回傳 summary 的 phase 列。
function Invoke-M7Phase($owned,$spec,[string]$Phase,$crashReceipt) {
    $phaseStart=[DateTimeOffset]::UtcNow
    # Step 0：phase 啟動前快照 <root>/logs（Read-M7PhaseRuntimeLog 據此排除前次內容）。
    $logBefore=@(Get-GateLogSnapshot (Join-Path $owned.root 'logs'))
    $state=Invoke-OwnedPhase -Context $context -Nonce $owned.nonce -Phase $Phase -Root $owned.root
    $crashPhase=$Phase -ceq 'crash'
    $finalPath=Join-Path $state.PhaseEvidence 'final.json';$haltPath=Join-Path $state.PhaseEvidence 'halt.json'
    $note=Get-PhaseFailureNote -Context $context -State $state
    if($crashPhase){
        if(Test-Path -LiteralPath $finalPath){throw "M7_HOME_CRASH_STOPPED：預期 halt 的 phase 正常停止（$note）：$($state.PhaseEvidence)"}
        if($state.Launcher.ExitCode -eq 0 -or $state.JavaProcess.ExitCode -ne 77){throw "M7_HOME_CRASH_EXIT：gradle=$($state.Launcher.ExitCode) java=$($state.JavaProcess.ExitCode)（$note）"}
        $gradleOutput=(Get-SharedText -Path (Join-Path $state.PhaseEvidence 'stdout.log') -Encoding $context.GradleEncoding)+(Get-SharedText -Path (Join-Path $state.PhaseEvidence 'stderr.log') -Encoding $context.GradleEncoding)
        if($gradleOutput -notmatch 'finished with non-zero exit value 77'){throw "M7_HOME_CRASH_GRADLE_EXIT：$($state.PhaseEvidence)"}
        if(-not(Test-Path -LiteralPath $haltPath)){throw "M7_HOME_CRASH_RECEIPT_MISSING：$($state.PhaseEvidence)"}
        $receiptPath=$haltPath;$receipt=Read-M7Receipt $haltPath
        Assert-M7PhaseReceipt $receipt $spec 'crash' $null $owned.nonce $state.StartupNonce
    } else {
        if(Test-Path -LiteralPath $haltPath){throw "M7_HOME_REOPEN_HALTED：$($state.PhaseEvidence)"}
        if($state.Launcher.ExitCode -ne 0 -or $state.JavaProcess.ExitCode -ne 0){throw "M7_HOME_REOPEN_EXIT：gradle=$($state.Launcher.ExitCode) java=$($state.JavaProcess.ExitCode)（$note）"}
        if(-not(Test-Path -LiteralPath $finalPath)){throw "M7_HOME_REOPEN_RECEIPT_MISSING：$($state.PhaseEvidence)"}
        $receiptPath=$finalPath;$receipt=Read-M7Receipt $finalPath
        Assert-M7PhaseReceipt $receipt $spec 'reopen' $crashReceipt $owned.nonce $state.StartupNonce
    }
    if($receipt.pid -ne $state.JavaId -or $receipt.root -cne $owned.root){throw 'M7_HOME_JVM_IDENTITY'}
    if([Math]::Abs(([DateTimeOffset]::Parse($receipt.startTimeUtc)-$state.JavaStart).TotalSeconds) -gt 1){throw 'M7_HOME_JVM_STARTTIME'}
    if(-not $state.JavaProcess.HasExited){throw 'M7_HOME_JVM_STILL_LIVE'}
    $lock=[IO.File]::Open((Join-Path $owned.root 'world/session.lock'),[IO.FileMode]::Open,[IO.FileAccess]::ReadWrite,[IO.FileShare]::None);$lock.Dispose()
    $logs=Copy-OwnedLogs -State $state
    foreach($key in @('classload','latest')){if(-not $logs[$key].copied){throw "M7_HOME_RUNTIME_LOG_MISSING：$key"}}
    $exitZero=$state.Launcher.ExitCode -eq 0 -and $state.JavaProcess.ExitCode -eq 0
    $runtime=Read-M7PhaseRuntimeLog $state.PhaseEvidence (Join-Path $owned.root 'logs') $logBefore ([ordered]@{start=$phaseStart.ToString('o');end=[DateTimeOffset]::UtcNow.ToString('o');runtimeLogMode='minecraft';status=$(if($exitZero){'EXIT_ZERO'}else{'FAIL'});phase=$Phase;gradleExitCode=$state.Launcher.ExitCode;javaExitCode=$state.JavaProcess.ExitCode})
    Assert-M7PhaseRuntimeLog $runtime $crashPhase
    $seconds=[Math]::Round(([DateTimeOffset]::UtcNow-$phaseStart).TotalSeconds,1)
    $row=[ordered]@{m7ProbeSchema=1;status='PASS';row=$spec.row;phase=$Phase;nonce=$owned.nonce;startupNonce=$state.StartupNonce;root=$owned.root;javaPid=$state.JavaId;javaStartTimeUtc=$state.JavaStart.ToString('o');gradleExitCode=$state.Launcher.ExitCode;javaExitCode=$state.JavaProcess.ExitCode;normalStop=(-not $crashPhase);lockReleased=$true;receipt=$receiptPath;receiptSha256=(Get-FileHash -LiteralPath $receiptPath).Hash;seconds=$seconds;auxiliaryLogs=$logs}
    $row | ConvertTo-Json -Depth 8 | Set-Content -LiteralPath (Join-Path $state.PhaseEvidence 'launcher.json') -Encoding utf8
    $state.JavaProcess.Dispose();$state.Launcher.Dispose()
    return [pscustomobject]@{Row=$row;Receipt=$receipt}
}

try {
    foreach($spec in $selected){
        if([DateTimeOffset]::UtcNow -ge $deadline){throw 'M7_HOME_BLOCK_BUDGET_EXCEEDED'}
        $rowStart=[DateTimeOffset]::UtcNow
        $owned=New-OwnedRoot -Context $context -Suffix $spec.row
        $crashResult=Invoke-M7Phase $owned $spec 'crash' $null
        Write-Output "M7_HOME_PHASE PASS row=$($spec.row) phase=crash pid=$($crashResult.Row.javaPid) seconds=$($crashResult.Row.seconds) ROOT=$($owned.root)"
        $reopenResult=Invoke-M7Phase $owned $spec 'reopen' $crashResult.Receipt
        Write-Output "M7_HOME_PHASE PASS row=$($spec.row) phase=reopen pid=$($reopenResult.Row.javaPid) seconds=$($reopenResult.Row.seconds) ROOT=$($owned.root)"
        $preservation=Join-Path $owned.root 'preservation.json'
        [ordered]@{strategy='NEW_OWNED_ROOT';existingWorldsMoved=0;existingWorldsChanged=$false;retainedRoot=$true;root=$owned.root;lockReleased=$true} | ConvertTo-Json | Set-Content -LiteralPath $preservation -Encoding utf8
        $rows.Add([ordered]@{row=$spec.row;door=$spec.door;cut=$spec.cut;group=(Get-M7Group $spec);nonce=$owned.nonce;root=$owned.root;preservation=$preservation;preservationSha256=(Get-FileHash -LiteralPath $preservation).Hash;phases=@($crashResult.Row,$reopenResult.Row);seconds=[Math]::Round(([DateTimeOffset]::UtcNow-$rowStart).TotalSeconds,1)})
        Write-Output "M7_HOME_ROW PASS row=$($spec.row) seconds=$($rows[-1].seconds)"
    }
    if((git -c "safe.directory=$project" -C $project rev-parse HEAD).Trim() -cne $head){throw 'M7_HOME_HEAD_CHANGED_DURING_PROBE'}
} catch {$failure=$_.Exception.Message}
$summary=[ordered]@{schema=1;status=$(if($failure){'FAIL'}else{'PASS'});head=$head;treeClean=$treeClean;runId=$runId;selection=[ordered]@{mode=$selection.mode;doorState=$selection.doorState;family=$selection.family;only=@($Only)};rowTable=@($manifest.row);selectedRows=@($selection.rows);rowCount=$rows.Count;phaseCount=2*$rows.Count;idleSeconds=$IdleSeconds;phaseMinutes=$PhaseMinutes;blockMinutes=$BlockMinutes;totalSeconds=[Math]::Round(([DateTimeOffset]::UtcNow-$runStart).TotalSeconds,1);rows=@($rows.ToArray());failure=$failure}
$summary | ConvertTo-Json -Depth 12 | Set-Content -LiteralPath $summaryPath -Encoding utf8
Write-Output "M7_HOME_SUMMARY=$summaryPath"
if($failure){throw $failure}
Write-Output "M7_HOME PASS rows=$($rows.Count) phases=$(2*$rows.Count) selection=$($selection.mode) seconds=$($summary.totalSeconds) HEAD=$head"
