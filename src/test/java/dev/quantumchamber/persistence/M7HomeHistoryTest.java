package dev.quantumchamber.persistence;

import static org.junit.jupiter.api.Assertions.*;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
import net.minecraft.nbt.*;
import org.junit.jupiter.api.*;
import org.junit.jupiter.api.io.TempDir;

class M7HomeHistoryTest {
    @TempDir Path save;
    @BeforeAll static void version() { net.minecraft.SharedConstants.createGameVersion(); }

    static HomeSessionRecord closed(long time) {
        var row = M7HomeJournalTest.measured(1);
        for (var raw : row.getList("Participants",10)) ((NbtCompound)raw).putBoolean("Returned",true);
        row.put("SpaceLeases", new NbtList());
        var h = row.getCompound("Home");
        h.putString("StopReason","ROOT_INVALID_STRUCTURE");
        h.putLong("StoppedAtGameTime",30);
        var active = HomeJournalCodec.decode(row);
        return active.withClose(new HomeSessionRecord.Close(HomeSessionRecord.CloseReason.ROOT_INVALID_STRUCTURE,
                time, HomeSessionRecord.DoorGoal.OPEN, new HomeSessionRecord.RootStop(HomeSessionRecord.RootReason.ROOT_INVALID_STRUCTURE, 30)));
    }

    @Test void duplicateRawKeysAndHistoryMismatchFailClosed() throws Exception {
        var store = new HomeReceiptStore(save);
        var frozen = closed(31);
        store.requireAdmissible(frozen.sessionUuid());
        store.publishOrVerify(frozen);
        assertEquals(frozen, store.lookup(frozen.sessionUuid()).orElseThrow());
        var target = save.resolve("data/quantumchamber_home_receipts").resolve(frozen.sessionUuid()+".dat");
        byte[] before = Files.readAllBytes(target);
        assertThrows(Exception.class, () -> store.publishOrVerify(closed(32)));
        assertArrayEquals(before, Files.readAllBytes(target));
        assertThrows(Exception.class, () -> store.requireAdmissible(frozen.sessionUuid()));
        Files.write(target,new byte[]{1,2,3});
        assertThrows(Exception.class, () -> store.lookup(frozen.sessionUuid()));
        assertThrows(Exception.class, () -> store.publishOrVerify(frozen));
        assertArrayEquals(new byte[]{1,2,3}, Files.readAllBytes(target));
    }

    @Test void concurrentPublicationKeepsWinner() throws Exception {
        var store = new HomeReceiptStore(save);
        var first = closed(31); var second = closed(32);
        store.requireAdmissible(first.sessionUuid());
        var start = new CountDownLatch(1);
        try (var workers = Executors.newFixedThreadPool(2)) {
            var results = new ArrayList<Future<Boolean>>();
            for (var row : List.of(first, second)) results.add(workers.submit(() -> {
                start.await();
                try { store.publishOrVerify(row); return true; } catch (java.io.IOException mismatch) { return false; }
            }));
            start.countDown();
            assertNotEquals(results.get(0).get(), results.get(1).get());
            assertEquals(results.get(0).get() ? first : second, store.lookup(first.sessionUuid()).orElseThrow());
        }
    }
    @Test void bothReadersRejectRawDuplicateAtEveryHomeDepth() throws Exception {
        var frozen=closed(31);
        var encoded=HomeJournalCodec.encode(frozen);
        var hot=M7BudgetSpikeTest.wrap(List.of(encoded));
        var store=new HomeReceiptStore(save);
        store.publishOrVerify(frozen);
        var target=save.resolve("data/quantumchamber_home_receipts").resolve(frozen.sessionUuid()+".dat");
        var receipt=HomeReceiptStore.wrapper(frozen);
        for (var value : List.of(hot,receipt)) {
            for (var key : List.of("DataVersion","SchemaVersion","HomeRevision","TravelCapabilityVersion")) {
                byte[] malformed=duplicateInt(value,key);
                if(value==hot) {
                    var p=save.resolve("data/bad-hot.dat");
                    Files.write(p,malformed);
                    assertThrows(java.io.IOException.class,() -> SessionJournalStore.read(p),key);
                } else {
                    Files.write(target,malformed);
                    assertThrows(java.io.IOException.class,() -> store.lookup(frozen.sessionUuid()),key);
                }
            }
        }
    }

    private static byte[] duplicateInt(NbtCompound wrapped,String key) throws Exception {
        var buffer=new java.io.ByteArrayOutputStream();
        try(var out=new java.io.DataOutputStream(buffer)) { out.writeByte(3); out.writeUTF(key); }
        byte[] marker=buffer.toByteArray(), raw;
        try(var input=new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(M7BudgetSpikeTest.compressed(wrapped)))) {
            raw=input.readAllBytes();
        }
        int index=-1;
        for(int i=0;i<=raw.length-marker.length;i++) if(Arrays.equals(raw,i,i+marker.length,marker,0,marker.length)) {
            assertEquals(-1,index); index=i;
        }
        assertTrue(index>=0);
        var result=new java.io.ByteArrayOutputStream();
        try(var out=new java.util.zip.GZIPOutputStream(result)) {
            out.write(raw,0,index); out.write(raw,index,marker.length+4); out.write(raw,index,raw.length-index);
        }
        return result.toByteArray();
    }

    @Test void closeMatrixRejectsMismatchedOriginOrEvidence() {
        var close=closed(31);
        var encoded=HomeJournalCodec.encode(close);
        for (String key : List.of("DoorGoal","CloseReason","ClosedAtGameTime","Evidence","StopReason","StoppedAtGameTime","State")) {
            var bad=encoded.copy(); var h=bad.getCompound("Home"); var intent=h.getCompound("CloseIntent");
            switch(key) {
                case "DoorGoal" -> intent.putString(key,"CLOSE_IF_CLEAR_ELSE_OPEN");
                case "CloseReason" -> intent.putString(key,"ALL_CROSSED");
                case "ClosedAtGameTime" -> intent.putLong(key,19);
                case "Evidence" -> intent.getCompound(key).putInt("Extra",1);
                case "StopReason" -> h.putString(key,"ROOT_DISABLED");
                case "StoppedAtGameTime" -> h.putLong(key,26);
                case "State" -> bad.putString(key,"RETURNING");
            }
            assertThrows(RuntimeException.class,() -> HomeJournalCodec.decode(bad),key);
        }
    }
    @Test void everySchemaSixActiveSidMustAgreeWithItsHistory() throws Exception {
        var frozen=closed(31);
        var store=new HomeReceiptStore(save); store.publishOrVerify(frozen);
        var original=save.resolve("data/quantumchamber_home_receipts").resolve(frozen.sessionUuid()+".dat");
        var old=M7HomeJournalTest.other();
        var sid=old.getUuid("SessionUuid");
        var receipt=original.resolveSibling(sid+".dat");
        var normalized=HomeReceiptStore.wrapper(frozen);
        var data=normalized.getCompound("data"); data.putUuid("SessionUuid",sid);
        var session=data.getCompound("Session"); session.putUuid("SessionUuid",sid);
        session.getCompound("Home").getCompound("Selection").getCompound("DoorKey").putUuid("SessionUuid",sid);
        var target=save.resolve("data/session.dat");
        for(boolean corrupt:List.of(false,true)) {
            if(corrupt) Files.write(receipt,new byte[]{1,2,3}); else NbtIo.writeCompressed(normalized,receipt);
            var immutable=Files.readAllBytes(receipt);
            for(boolean mixed:List.of(false,true)) {
                var rows=mixed?List.of(old,HomeJournalCodec.encode(frozen)):List.of(old);
                var wrapped=M7BudgetSpikeTest.wrap(rows);
                NbtIo.writeCompressed(wrapped,target);
                var input=Files.readAllBytes(target);
                assertThrows(RuntimeException.class,() -> SessionRecoveryState.load(target).requireHealthy());
                assertThrows(Exception.class,() -> SessionJournalStore.write(target,wrapped));
                assertArrayEquals(input,Files.readAllBytes(target));
                assertArrayEquals(immutable,Files.readAllBytes(receipt));
            }
        }
    }

    /**
     * T4 P1（R1、R3）：未變動、已在磁碟上的 CLOSE 列與收據不符時，原生存檔（{@code save(File,…)}，原版 {@code PersistentStateManager.save} 的入口）不得丟出例外；
     * 其他 SID 的變動照常落盤，不符的那一列照原樣寫出、收據原件不動。開服 strict 載入仍拒絕（R5，不在本輪）。
     */
    @Test void nativeSaveWritesOtherRowsWhileUnchangedRowMismatchesItsReceipt() throws Exception {
        var frozen=closed(31);
        var legacy=M7HomeJournalTest.other();
        var target=save.resolve("data/session.dat");
        SessionJournalStore.write(target,M7BudgetSpikeTest.wrap(List.of(legacy,HomeJournalCodec.encode(frozen))));
        new HomeReceiptStore(save).publishOrVerify(frozen);
        var state=SessionRecoveryState.load(target); state.requireHealthy();
        var receipt=save.resolve("data/quantumchamber_home_receipts").resolve(frozen.sessionUuid()+".dat");
        NbtIo.writeCompressed(HomeReceiptStore.wrapper(closed(32)),receipt);
        var tampered=Files.readAllBytes(receipt);
        var old=SessionRecoveryRecord.fromNbt(legacy,5);
        var next=old.withProgress(old.participants(),old.spaceLeases(),dev.quantumchamber.superposition.SessionState.RETURNING,old.restoreEntryEffectOnReturn());
        state.put(next);
        assertDoesNotThrow(() -> state.save(target.toFile(),null),"未變動的不符列不得讓原生存檔丟出例外");
        assertFalse(state.isDirty());
        assertEquals(next,state.allFlushedSessions().get(next.sessionUuid()),"其他 SID 的變動已落盤");
        assertEquals(frozen,state.allFlushedSessions().get(frozen.sessionUuid()));
        var disk=SessionRecoveryState.fromNbt(SessionJournalStore.read(target).getCompound("data")).allSessions();
        assertEquals(Map.of(next.sessionUuid(),next,frozen.sessionUuid(),frozen),disk);
        assertArrayEquals(tampered,Files.readAllBytes(receipt),"收據原件不得被覆寫或刪除");
        assertThrows(RuntimeException.class,() -> SessionRecoveryState.load(target).requireHealthy(),"開服 strict 載入仍拒絕（R5）");
    }

    /**
     * T4 P1（R1、R3）：本次有變動的列與收據不符（未結案的熱列遇到同 SID 的既有收據）時，原生存檔不得丟出例外，也不得寫出：journal 與收據的 bytes 都不變、
     * 保持 dirty、flushed 仍是上一份 durable；管理員處理（移除那份收據）之後，下一次原生存檔才寫出。
     */
    @Test void nativeSaveHoldsChangedRowThatMismatchesItsReceipt() throws Exception {
        var original=M7HomeJournalTest.measured(1);
        for(var p:original.getList("Participants",10)) ((NbtCompound)p).putBoolean("Returned",true);
        var old=HomeJournalCodec.decode(original);
        var target=save.resolve("data/session.dat");
        SessionJournalStore.write(target,M7BudgetSpikeTest.wrap(List.of(original)));
        var state=SessionRecoveryState.load(target); state.requireHealthy();
        var cleared=original.copy(); cleared.put("SpaceLeases",new NbtList());
        var next=HomeJournalCodec.decode(cleared);
        assertEquals(SessionRecoveryState.CommitResult.Status.ROLL_FORWARD_PENDING,
                state.commitHome(() -> {throw new IllegalStateException("注入：寫出前失敗");},old,next,false).status());
        new HomeReceiptStore(save).publishOrVerify(closed(31));
        var receipt=save.resolve("data/quantumchamber_home_receipts").resolve(old.sessionUuid()+".dat");
        var planted=Files.readAllBytes(receipt); var disk=Files.readAllBytes(target);
        assertDoesNotThrow(() -> state.save(target.toFile(),null),"有變動的不符列不得讓原生存檔丟出例外");
        assertArrayEquals(disk,Files.readAllBytes(target),"有變動而且與收據不符的列不得寫出");
        assertTrue(state.isDirty());
        assertEquals(old,state.allFlushedSessions().get(old.sessionUuid()));
        assertEquals(next,state.allSessions().get(old.sessionUuid()));
        assertArrayEquals(planted,Files.readAllBytes(receipt));
        Files.delete(receipt);
        assertDoesNotThrow(() -> state.save(target.toFile(),null));
        assertEquals(next,state.allFlushedSessions().get(old.sessionUuid()),"管理員處理之後才寫出");
        assertFalse(state.isDirty());
    }

    /**
     * T4 P1（R4）：checked flush（commit 的寫出、recovery 的重試）遇到本次有變動而且與收據不符的列，照舊回報失敗：提交回 ROLL_FORWARD_PENDING 並帶收據不符的原因、
     * 不寫出；直接的 checked 寫出丟出 {@code UncheckedIOException}。同一個狀態的原生存檔不丟出、也不寫出。
     */
    @Test void checkedFlushStillFailsOnChangedRowThatMismatchesItsReceipt() throws Exception {
        var original=M7HomeJournalTest.measured(1);
        for(var p:original.getList("Participants",10)) ((NbtCompound)p).putBoolean("Returned",true);
        var old=HomeJournalCodec.decode(original);
        var target=save.resolve("data/session.dat");
        SessionJournalStore.write(target,M7BudgetSpikeTest.wrap(List.of(original)));
        var state=SessionRecoveryState.load(target); state.requireHealthy();
        new HomeReceiptStore(save).publishOrVerify(closed(31));
        var disk=Files.readAllBytes(target);
        var cleared=original.copy(); cleared.put("SpaceLeases",new NbtList());
        var next=HomeJournalCodec.decode(cleared);
        var result=state.commitHome(() -> state.checkedSave(target.toFile(),null),old,next,false);
        assertEquals(SessionRecoveryState.CommitResult.Status.ROLL_FORWARD_PENDING,result.status());
        var cause=FailureText.describe(result.failure().orElseThrow());
        assertTrue(cause.contains("既有回程歷史不能與未結案熱列共存"),cause);
        assertArrayEquals(disk,Files.readAllBytes(target),"checked flush 不得寫出有變動而且與收據不符的列");
        assertEquals(old,state.allFlushedSessions().get(old.sessionUuid()));
        assertThrows(java.io.UncheckedIOException.class,() -> state.checkedSave(target.toFile(),null));
        assertArrayEquals(disk,Files.readAllBytes(target));
        assertDoesNotThrow(() -> state.save(target.toFile(),null),"同一個狀態的原生存檔不丟出");
        assertArrayEquals(disk,Files.readAllBytes(target));
        assertTrue(state.isDirty());
    }

    @Test void matchingTypedReceiptStillRequiresExactWrapperBeforeRemovingActive() throws Exception {
        var frozen=closed(31); var store=new HomeReceiptStore(save);
        var target=save.resolve("data/session.dat");
        SessionJournalStore.write(target,M7BudgetSpikeTest.wrap(List.of(HomeJournalCodec.encode(frozen))));
        var state=SessionRecoveryState.load(target); store.publishOrVerify(frozen);
        var receipt=save.resolve("data/quantumchamber_home_receipts").resolve(frozen.sessionUuid()+".dat");
        var tampered=HomeReceiptStore.wrapper(frozen);
        tampered.putInt("DataVersion",tampered.getInt("DataVersion")+1); NbtIo.writeCompressed(tampered,receipt);
        var before=Files.readAllBytes(receipt); var hot=Files.readAllBytes(target);
        assertThrows(Exception.class,() -> store.publishOrVerify(frozen));
        assertFalse(state.terminateHome(store,() -> state.save(target.toFile(),null),frozen).removed());
        assertThrows(RuntimeException.class,() -> SessionRecoveryState.load(target).requireHealthy());
        assertArrayEquals(before,Files.readAllBytes(receipt)); assertArrayEquals(hot,Files.readAllBytes(target));
    }
    /** 1.21 寫好收據、還沒移除旅程紀錄就當機，換 1.21.1 開服：接得回來，紀錄照常移除。以前整台伺服器開不起來。 */
    @Test void aReceiptWrittenByAnOlderMinecraftStillMatches() throws Exception {
        var frozen=closed(31); var store=new HomeReceiptStore(save);
        var target=save.resolve("data/session.dat");
        SessionJournalStore.write(target,M7BudgetSpikeTest.wrap(List.of(HomeJournalCodec.encode(frozen))));
        store.publishOrVerify(frozen);
        var older=HomeReceiptStore.wrapper(frozen); older.putInt("DataVersion",older.getInt("DataVersion")-2);
        NbtIo.writeCompressed(older,save.resolve("data/quantumchamber_home_receipts").resolve(frozen.sessionUuid()+".dat"));
        var state=SessionRecoveryState.load(target); state.requireHealthy();
        assertDoesNotThrow(() -> store.publishOrVerify(frozen));
        assertTrue(state.terminateHome(store,() -> state.save(target.toFile(),null),frozen).removed());
    }
    @Test void receiptRoundTripThroughShortNameOrLinkedSaveRoot() throws Exception {
        var longRoot=Files.createDirectory(save.resolve("Return Home World With Long Name"));
        Path alias;
        if(com.sun.jna.Platform.isWindows()) {
            char[] shortName=new char[32768];
            int length=com.sun.jna.platform.win32.Kernel32.INSTANCE.GetShortPathName(longRoot.toString(),shortName,shortName.length);
            assertTrue(length>0 && length<shortName.length,"GetShortPathName 必須取得完整路徑");
            alias=Path.of(new String(shortName,0,length));
            assertNotEquals(longRoot.getFileName(),alias.getFileName(),"fixture 必須使用真正不同的 8.3 短名");
        } else {
            alias=Files.createSymbolicLink(save.resolve("linked-world"),longRoot);
        }
        try {
            assertTrue(Files.isSameFile(longRoot,alias));
            requireRoundTrip(alias,longRoot);
        } finally {
            if(!com.sun.jna.Platform.isWindows()) Files.delete(alias);
        }
    }

    @Test void receiptRoundTripThroughLinkedSaveAncestor() throws Exception {
        var parent=Files.createDirectory(save.resolve("worlds"));
        var world=Files.createDirectory(parent.resolve("home"));
        var alias=save.resolve("linked-worlds");
        directoryLink(alias,parent);
        try {
            var raw=alias.resolve("home");
            assertNotEquals(world,raw);
            assertTrue(Files.isSameFile(raw,world));
            requireRoundTrip(raw,world);
        } finally { Files.delete(alias); }
    }

    @Test void linkedDataInsideSaveRefusesPublicationAndLookup() throws Exception {
        var world=Files.createDirectory(save.resolve("world"));
        var outside=Files.createDirectory(save.resolve("external"));
        var data=world.resolve("data"); directoryLink(data,outside);
        try {
            var frozen=closed(31); var store=new HomeReceiptStore(world);
            assertThrows(java.io.IOException.class,()->store.requireAdmissible(frozen.sessionUuid()));
            assertThrows(java.io.IOException.class,()->store.publishOrVerify(frozen));
            assertThrows(java.io.IOException.class,()->store.lookup(frozen.sessionUuid()));
            try(var entries=Files.list(outside)) { assertEquals(0,entries.count(),"不得在外部目標寫入任何資料"); }
        } finally { Files.delete(data); }
    }

    private static void requireRoundTrip(Path raw,Path physical) throws Exception {
        var frozen=closed(31);
        var store=new HomeReceiptStore(raw);
        store.requireAdmissible(frozen.sessionUuid());
        store.publishOrVerify(frozen);
        assertEquals(frozen,store.lookup(frozen.sessionUuid()).orElseThrow());
        assertEquals(frozen,new HomeReceiptStore(physical).lookup(frozen.sessionUuid()).orElseThrow());
    }

    private static void directoryLink(Path link,Path target) throws Exception {
        if(com.sun.jna.Platform.isWindows()) {
            var process=new ProcessBuilder("cmd.exe","/d","/c","mklink","/J",link.toString(),target.toString())
                    .redirectErrorStream(true).start();
            var output=process.getInputStream().readAllBytes();
            assertEquals(0,process.waitFor(),()->"無法建立 fixture junction："+new String(output));
            assertTrue((com.sun.jna.platform.win32.Kernel32.INSTANCE.GetFileAttributes(link.toString()) & 0x400)!=0);
        } else {
            Files.createSymbolicLink(link,target);
            assertTrue(Files.isSymbolicLink(link));
        }
    }
}
