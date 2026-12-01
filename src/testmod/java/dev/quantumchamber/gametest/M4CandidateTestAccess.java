package dev.quantumchamber.gametest;

import dev.quantumchamber.corridor.CorridorPageManager;
import dev.quantumchamber.universe.UniverseLifecycleService;
import dev.quantumchamber.universe.minecraft121.Minecraft121DynamicDimensionBackend;
import java.lang.reflect.InvocationTargetException;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.server.MinecraftServer;

/** 僅 testmod 的 fault／readback access；不添加 production 測試 API。 */
final class M4CandidateTestAccess {
    private M4CandidateTestAccess() {}
    static dev.quantumchamber.persistence.SessionRecoveryRecord candidateAware(
            dev.quantumchamber.persistence.SessionRecoveryRecord record,MinecraftServer server) {
        try {
            var root=server.getSavePath(net.minecraft.util.WorldSavePath.ROOT);
            boolean initialized=dev.quantumchamber.persistence.SessionRecoveryState.get(server).candidateInitialized();
            var discovery=initialized ? dev.quantumchamber.candidate.UniverseDiscoveryState.load(root)
                    : dev.quantumchamber.candidate.UniverseDiscoveryState.loadOrCreate(root);
            boolean evidence=initialized || !discovery.records().isEmpty();
            var entropy=dev.quantumchamber.candidate.CandidateEntropyState.loadOrCreate(root,evidence);
            var source=net.minecraft.registry.RegistryKey.of(net.minecraft.registry.RegistryKeys.WORLD,record.origin().worldKey());
            var policy=new dev.quantumchamber.candidate.CandidatePolicySnapshot(net.minecraft.util.Identifier.of("quantumchamber:m4_v1"),
                    1,1,5,20,75,discovery.watermark(),16384,entropy.entropyFingerprint(),
                    new dev.quantumchamber.candidate.SourceFamilyRef.Vanilla(source,record.origin().role()));
            return dev.quantumchamber.persistence.SessionRecoveryRecord.candidateAware(record.sessionUuid(),record.chamberUuid(),record.origin(),
                    record.participants(),record.spaceLeases(),record.state(),record.restoreEntryEffectOnReturn(),record.semantics(),policy);
        } catch(java.io.IOException failure) { throw new IllegalStateException(failure); }
    }
    /** 僅測試：以正式 codec 可接受的 candidate-aware 形狀建立另一個 session，觸發整份 journal 的「其他 session」寫入。 */
    static dev.quantumchamber.persistence.SessionRecoveryRecord syntheticSession(MinecraftServer server,UUID player,int slot) {
        var chamber=UUID.randomUUID();
        var origin=new dev.quantumchamber.chamber.ChamberOriginAuthority(chamber,net.minecraft.world.World.OVERWORLD.getValue(),
                dev.quantumchamber.universe.DimensionRole.OVERWORLD,new net.minecraft.util.math.BlockPos(1000+16*slot,80,1000),
                net.minecraft.util.math.Direction.NORTH,dev.quantumchamber.chamber.ChamberInstanceKind.ORIGIN);
        var person=new dev.quantumchamber.persistence.SessionRecoveryRecord.Participant(player,net.minecraft.util.math.Vec3d.ZERO,
                net.minecraft.util.math.Vec3d.ZERO,0,0,new net.minecraft.nbt.NbtCompound(),false);
        var lease=new dev.quantumchamber.persistence.SessionRecoveryRecord.SpaceLease(slot,new net.minecraft.util.math.BlockBox(1000,80,1000,1006,86,1006));
        return candidateAware(new dev.quantumchamber.persistence.SessionRecoveryRecord(UUID.randomUUID(),chamber,origin,List.of(person),List.of(lease),
                dev.quantumchamber.superposition.SessionState.ARMING,false,dev.quantumchamber.persistence.SessionSemantics.LATERAL_BUFF_MAINTAINED),server);
    }
    /** 僅測試：checked 可寫的 DORMANT receipt（MEASURED+SELECTED、全員 returned、無 lease）；真實 retained recovery 另由跨 JVM probe 證明。 */
    static dev.quantumchamber.persistence.SessionRecoveryRecord dormantReceipt(MinecraftServer server,UUID player,int slot) {
        var base=syntheticSession(server,player,slot);
        var key=new dev.quantumchamber.corridor.DoorKey(base.sessionUuid(),1,dev.quantumchamber.corridor.DoorKey.DoorWallSide.NEGATIVE_LATERAL);
        var bytes=new byte[32]; bytes[0]=(byte)slot; bytes[31]=7;
        var candidate=new dev.quantumchamber.candidate.QuantumCandidate.Source(new dev.quantumchamber.candidate.CandidateId(new dev.quantumchamber.candidate.CandidateBytes(bytes)));
        var source=base.participants().getFirst();
        var returned=new dev.quantumchamber.persistence.SessionRecoveryRecord.Participant(player,source.sourcePosition(),source.sourceVelocity(),
                source.yaw(),source.pitch(),source.quantumStateSnapshot(),true);
        return new dev.quantumchamber.persistence.SessionRecoveryRecord(base.sessionUuid(),base.chamberUuid(),base.origin(),List.of(returned),List.of(),
                dev.quantumchamber.superposition.SessionState.MEASURED,false,base.semantics(),base.candidateContext(),
                List.of(new dev.quantumchamber.candidate.CandidateLedgerEntry(key,candidate)),
                java.util.Optional.of(new dev.quantumchamber.candidate.CandidateSelection.Selected(key,candidate.candidateId(),player,0,1)));
    }
    /** 直接 strict decode 正式 journal 檔，不經 in-memory flushed snapshot。 */
    static Map<UUID,dev.quantumchamber.persistence.SessionRecoveryRecord> diskRecords(MinecraftServer server) {
        try {
            var path=server.getSavePath(net.minecraft.util.WorldSavePath.ROOT).resolve("data/quantumchamber_sessions.dat");
            var digest=java.security.MessageDigest.getInstance("SHA-256");
            try (var input=new java.security.DigestInputStream(java.nio.file.Files.newInputStream(path),digest)) {
                input.transferTo(java.io.OutputStream.nullOutputStream());
            }
            var before=java.util.HexFormat.of().formatHex(digest.digest());
            var nbt=dev.quantumchamber.persistence.SessionJournalStore.read(path).getCompound("data");
            var decoded=decodeRecords(server,nbt);
            int schema=nbt.getInt("SchemaVersion");
            try (var input=new java.security.DigestInputStream(java.nio.file.Files.newInputStream(path),digest)) {
                input.transferTo(java.io.OutputStream.nullOutputStream());
            }
            var after=java.util.HexFormat.of().formatHex(digest.digest());
            if (!before.equals(after)) throw new IllegalStateException("M4_DISK_CHANGED：strict read 改動原檔");
            org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info(
                    "M4_DISK_READ schema={} exactOwner={} exactValidator={} before={} after={} path={}",
                    schema,schema==5,schema==5,before,after,path.toAbsolutePath().normalize());
            return decoded.flushedRecords();
        } catch (java.io.IOException | java.security.NoSuchAlgorithmException failure) {
            throw new IllegalStateException("M4_DISK_DECODE：strict 磁碟讀回失敗",failure);
        }
    }
    /** 同 server 的正式 validator；不能以安裝 state 的 map 冒充磁碟解碼。 */
    private static dev.quantumchamber.persistence.SessionRecoveryState decodeRecords(MinecraftServer server,net.minecraft.nbt.NbtCompound nbt) {
        try {
            if (!nbt.contains("SchemaVersion",net.minecraft.nbt.NbtElement.INT_TYPE))
                throw new IllegalStateException("M4_DISK_SCHEMA：缺少 int SchemaVersion");
            int schema=nbt.getInt("SchemaVersion");
            if (schema<1 || schema>5) throw new IllegalStateException("M4_DISK_SCHEMA：不支援 schema="+schema);
            dev.quantumchamber.persistence.SessionRecoveryState decoded;
            boolean exactOwner=false,exactValidator=false;
            if (schema<5) {
                // 歷史 fault 案例可在 current unhealthy 時讀舊磁碟；不得要求安裝 state 健康。
                decoded=dev.quantumchamber.persistence.SessionRecoveryState.fromNbt(nbt);
            } else {
                if (!server.isOnThread()) throw new IllegalStateException("M4_DISK_OWNER：必須在 server thread");
                var installed=dev.quantumchamber.persistence.SessionRecoveryState.get(server);
                installed.requireHealthy();
                exactOwner=get(installed,"owner")==server;
                if (!exactOwner) throw new IllegalStateException("M4_DISK_OWNER：安裝 state 不屬於此 server");
                var type=dev.quantumchamber.persistence.SessionRecoveryState.class;
                var field=type.getDeclaredField("intentValidator");field.setAccessible(true);
                var validator=field.get(installed);
                exactValidator=validator!=null && field.getType().isInstance(validator)
                        && field.getType().getName().equals(type.getName()+"$M6IntentValidator");
                if (!exactValidator) throw new IllegalStateException("M4_DISK_VALIDATOR：缺少 exact 正式 validator");
                var reader=type.getDeclaredMethod("fromNbt",net.minecraft.nbt.NbtCompound.class,field.getType());
                reader.setAccessible(true);
                decoded=(dev.quantumchamber.persistence.SessionRecoveryState)reader.invoke(null,nbt,validator);
                if (decoded==installed) throw new IllegalStateException("M4_DISK_DECODE：不可回記憶體 state");
            }
            decoded.requireHealthy();
            return decoded;
        } catch(InvocationTargetException failure) {throw new IllegalStateException("M4_DISK_DECODE：正式 reader 呼叫失敗",failure.getCause());}
        catch(ReflectiveOperationException failure) {throw new IllegalStateException("M4_DISK_DECODE：無法取得正式 reader",failure);}
    }
    /**
     * 測試 probe 把整份 journal 寫進正式檔（模擬「已寫入正式檔」，T5 Step 0）：走正式 schema5 寫入路徑（{@code SessionJournalStore.prepareSchemaFive}
     * 的 exact 讀回預檢＋{@code writePrepared} 的原子寫入，皆以反射呼叫 package 可見的方法），strict 解碼改用本 server 安裝 state 的正式 validator
     * （{@link #decodeRecords}，與 {@link #diskRecords} 相同）。兩參數的 {@code SessionJournalStore.write} 固定以拒絕 M6 intent 的 validator 解碼，
     * 同一 server 先跑的案例留下 M6 NEW 候選時就會丟出（T4 完整回歸第 16 案）。不放寬任何驗證；寫入或解碼失敗原樣丟出。
     */
    static void writeJournalServerBound(MinecraftServer server,java.nio.file.Path path,net.minecraft.nbt.NbtCompound wrapped) throws java.io.IOException {
        var store=dev.quantumchamber.persistence.SessionJournalStore.class;
        // schema 5 之前沒有 M6 intent，照原本的兩參數寫入（schema5 預檢不接受舊 schema）。
        if(wrapped.getCompound("data").getInt("SchemaVersion")<5) { dev.quantumchamber.persistence.SessionJournalStore.write(path,wrapped); return; }
        try {
            var readerType=Class.forName(store.getName()+"$StrictReader");
            var reader=java.lang.reflect.Proxy.newProxyInstance(readerType.getClassLoader(),new Class<?>[]{readerType},(self,method,args) -> switch(method.getName()) {
                case "accept" -> { decodeRecords(server,(net.minecraft.nbt.NbtCompound)args[0]); yield null; }
                case "hashCode" -> System.identityHashCode(self);
                case "equals" -> self==args[0];
                case "toString" -> "M4_SERVER_BOUND_STRICT_READER";
                default -> throw new UnsupportedOperationException(method.getName());
            });
            var prepare=store.getDeclaredMethod("prepareSchemaFive",net.minecraft.nbt.NbtCompound.class,readerType);
            prepare.setAccessible(true);
            var prepared=prepare.invoke(null,wrapped,reader);
            var write=store.getDeclaredMethod("writePrepared",java.nio.file.Path.class,prepared.getClass());
            write.setAccessible(true);
            write.invoke(null,path,prepared);
        } catch(InvocationTargetException failure) {
            if(failure.getCause() instanceof java.io.IOException io) throw io;
            if(failure.getCause() instanceof RuntimeException runtime) throw runtime;
            if(failure.getCause() instanceof Error error) throw error;
            throw new IllegalStateException("M4_JOURNAL_WRITE：正式寫入路徑丟出",failure.getCause());
        } catch(ReflectiveOperationException failure) { throw new IllegalStateException("M4_JOURNAL_WRITE：無法取得正式寫入路徑",failure); }
    }
    record ReceiptRecords(net.minecraft.nbt.NbtCompound nbt,Map<UUID,dev.quantumchamber.persistence.SessionRecoveryRecord> records) {}
    /** 當次 nonce 直下裸 receipt；同一 compressed snapshot 做首欄判別、有界解碼與未壓縮 EOF 核對。 */
    static ReceiptRecords receiptRecords(MinecraftServer server,java.nio.file.Path path) {
        try {
            if(!server.isOnThread()) throw new IllegalStateException("M4_RECEIPT_OWNER：必須在 server thread");
            var world=server.getSavePath(net.minecraft.util.WorldSavePath.ROOT).toAbsolutePath().normalize();
            var root=world.getParent();
            var nonce=System.getProperty("quantumchamber.m4recovery.nonce","");
            var supplied=System.getProperty("quantumchamber.m4recovery.root","");
            if(!nonce.matches("[a-z0-9]+(?:-[a-z0-9]+)*") || nonce.equals("disabled")
                    || !world.getFileName().toString().equals("world") || !root.getFileName().toString().equals("m4-recovery-"+nonce)
                    || !root.getParent().getFileName().toString().equals("run")
                    || !root.equals(java.nio.file.Path.of(supplied)) || !root.equals(java.nio.file.Path.of("").toAbsolutePath().normalize())
                    || !path.isAbsolute() || !path.equals(path.normalize())
                    || !(path.equals(root.resolve("selected-receipt.dat")) || path.equals(root.resolve("fault-receipt.dat"))))
                throw new IllegalStateException("M4_RECEIPT_ROOT：不是當次 exact nonce receipt");
            for(var cursor=path;cursor!=null;cursor=cursor.getParent()) {
                var attrs=java.nio.file.Files.readAttributes(cursor,java.nio.file.attribute.BasicFileAttributes.class,java.nio.file.LinkOption.NOFOLLOW_LINKS);
                if(attrs.isSymbolicLink() || attrs.isOther() || (cursor.equals(path) ? !attrs.isRegularFile() : !attrs.isDirectory()))
                    throw new IllegalStateException("M4_RECEIPT_ROOT：拒絕連結或非一般路徑");
            }
            byte[] snapshot;
            try(var input=java.nio.file.Files.newInputStream(path,java.nio.file.StandardOpenOption.READ,java.nio.file.LinkOption.NOFOLLOW_LINKS)) {snapshot=input.readAllBytes();}
            int schema;
            try(var input=new java.io.DataInputStream(new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(snapshot)))) {
                if(input.readUnsignedByte()!=10 || input.readUnsignedShort()!=0 || input.readUnsignedByte()!=3
                        || input.readUnsignedShort()!=13 || !java.util.Arrays.equals(input.readNBytes(13),"SchemaVersion".getBytes(java.nio.charset.StandardCharsets.US_ASCII)))
                    throw new java.io.IOException("M4_RECEIPT_SCHEMA：首欄不是 int SchemaVersion");
                schema=input.readInt();
                if(schema<1 || schema>5) throw new java.io.IOException("M4_RECEIPT_SCHEMA：版本不支援");
            }
            net.minecraft.nbt.NbtCompound nbt;
            try(var input=new java.io.DataInputStream(new java.util.zip.GZIPInputStream(new java.io.ByteArrayInputStream(snapshot)))) {
                var tracker=schema==5 ? net.minecraft.nbt.NbtSizeTracker.of(16L*1024*1024) : net.minecraft.nbt.NbtSizeTracker.ofUnlimitedBytes();
                nbt=net.minecraft.nbt.NbtIo.readCompound(input,tracker);
                // GZIPInputStream 與正式 reader 同等：核未壓縮 EOF，不宣稱可拒絕任意壓縮尾端垃圾。
                if(input.read()!=-1) throw new java.io.IOException("M4_RECEIPT_TRAILING：root END 後有資料");
            }
            if(!nbt.contains("SchemaVersion",3) || nbt.getInt("SchemaVersion")!=schema) throw new java.io.IOException("M4_RECEIPT_SCHEMA：前後版本不符");
            var decoded=decodeRecords(server,nbt);
            if(!java.util.Arrays.equals(snapshot,java.nio.file.Files.readAllBytes(path))) throw new java.io.IOException("M4_RECEIPT_CHANGED：原件改變");
            return new ReceiptRecords(nbt,decoded.flushedRecords());
        } catch(java.io.IOException failure) {throw new IllegalStateException("M4_RECEIPT_READ：裸 receipt 無法驗證",failure);}
    }
    /** 僅在保存 DORMANT 測試證據後移除 testmod 自建 receipt；production 仍禁止一般 remove 消耗 MEASURED。 */
    @SuppressWarnings("unchecked")
    static void removeMeasuredForTeardown(MinecraftServer server,UUID sid) {
        var journal=dev.quantumchamber.persistence.SessionRecoveryState.get(server);
        for(String field : List.of("records","authorityHistory","checkedAuthority")) {
            java.lang.reflect.Field handle;
            try { handle=journal.getClass().getDeclaredField(field); }
            catch(NoSuchFieldException absent) { if(field.equals("checkedAuthority")) continue; throw new IllegalStateException(absent); }
            try { handle.setAccessible(true); ((Map<UUID,?>)handle.get(journal)).remove(sid); }
            catch(ReflectiveOperationException failure) { throw new IllegalStateException(failure); }
        }
        journal.markDirty(); teardownFlush(server,journal,"testmod DORMANT teardown");
        if(journal.flushedRecords().containsKey(sid) || journal.records().containsKey(sid)) throw new IllegalStateException("testmod DORMANT teardown 未確認");
    }
    static Object get(Object target, String name) {
        try {
            var type = target instanceof Class<?> clazz ? clazz : target.getClass();
            var field = type.getDeclaredField(name); field.setAccessible(true);
            return field.get(target instanceof Class<?> ? null : target);
        } catch (ReflectiveOperationException failure) { throw new IllegalStateException(failure); }
    }
    static void set(Object target, String name, Object value) {
        try { var field = target.getClass().getDeclaredField(name); field.setAccessible(true); field.set(target, value); }
        catch (ReflectiveOperationException failure) { throw new IllegalStateException(failure); }
    }
    static Object space(CorridorPageManager pages, UUID session) { return ((Map<?, ?>) get(pages, "spaces")).get(session); }
    /** 僅在保存Task7觀察證據後清理fixture；不是MEASURED安全返還的實作或驗證。 */
    @SuppressWarnings("unchecked")
    static void resetMeasuredForTeardown(MinecraftServer server,CorridorPageManager pages,UUID sid) {
        var journal=dev.quantumchamber.persistence.SessionRecoveryState.get(server);
        var record=journal.flushedRecords().get(sid);
        if(record.state()!=dev.quantumchamber.superposition.SessionState.MEASURED) return;
        var reset=new dev.quantumchamber.persistence.SessionRecoveryRecord(record.sessionUuid(),record.chamberUuid(),record.origin(),
                record.participants(),record.spaceLeases(),dev.quantumchamber.superposition.SessionState.SUPERPOSITION,false,record.semantics(),
                record.candidateContext(),record.candidateLedger(),java.util.Optional.of(new dev.quantumchamber.candidate.CandidateSelection.Selectable()));
        ((Map<UUID,dev.quantumchamber.persistence.SessionRecoveryRecord>)get(journal,"records")).put(sid,reset);
        ((Map<UUID,dev.quantumchamber.persistence.SessionRecoveryRecord>)get(journal,"authorityHistory")).put(sid,reset);
        journal.markDirty(); teardownFlush(server,journal,"testmod MEASURED reset teardown"); set(space(pages,sid),"authority",reset);
        var runtime=((Map<?,?>)get(dev.quantumchamber.chamber.ChamberSessions.gateway(),"sessions")).get(record.chamberUuid());
        set(runtime,"state",dev.quantumchamber.superposition.SessionState.SUPERPOSITION);
    }
    private static java.lang.reflect.Field managerField(Class<?> type, String name) throws ReflectiveOperationException {
        var fields=java.util.Arrays.stream(net.minecraft.world.PersistentStateManager.class.getDeclaredFields()).filter(field ->
                field.getType()==type && java.lang.reflect.Modifier.isPrivate(field.getModifiers()) && java.lang.reflect.Modifier.isFinal(field.getModifiers())
                && !java.lang.reflect.Modifier.isStatic(field.getModifiers()) && (name==null || field.getName().equals(name))).toList();
        if(fields.size()!=1) throw new IllegalStateException("LEGACY_NATIVE_FIELD_SHAPE");
        var field=fields.get(0);field.setAccessible(true);return field;
    }
    private static void coldBoundary(MinecraftServer server,CorridorPageManager pages,Object sessions,
            dev.quantumchamber.persistence.SessionRecoveryState before,java.nio.file.Path path) {
        before.requireHealthy();
        if(!Boolean.getBoolean("quantumchamber.gametest.legacyOnly") || !server.isOnThread() || before.isDirty()
                || !before.records().isEmpty() || !before.flushedRecords().isEmpty() || !before.uncheckedSessions().isEmpty()
                || !((Map<?,?>)get(pages,"spaces")).isEmpty() || !((Map<?,?>)get(sessions,"sessions")).isEmpty()
                || !((java.util.Set<?>)get(before,"quarantined")).isEmpty() || !((java.util.Set<?>)get(before,"rollForwardPending")).isEmpty()
                || get(before,"pending")!=null || Boolean.TRUE.equals(get(before,"legacyWriteUnconfirmed")) || Boolean.TRUE.equals(get(before,"schemaFiveEvidence"))
                || get(before,"owner")!=server || !path.equals(get(before,"checkedPath")) || get(pages,"journal")!=before
                || get(sessions,"journal")!=before || get(get(sessions,"recovery"),"journal")!=before)
            throw new IllegalStateException("LEGACY_COLD_BOUNDARY_UNPROVEN");
    }
    private static Object matchingBinding(java.util.List<?> entries,MinecraftServer server,net.minecraft.world.PersistentStateManager manager,
            dev.quantumchamber.persistence.SessionRecoveryState before) {
        Object found=null;
        for(Object entry:entries) {
            var s=((java.lang.ref.WeakReference<?>)get(entry,"server")).get(); var m=((java.lang.ref.WeakReference<?>)get(entry,"manager")).get();
            if(s!=server && m!=manager)continue;
            if(found!=null || s!=server || m!=manager || ((java.lang.ref.WeakReference<?>)get(entry,"state")).get()!=before
                    || !"INSTALLED".equals(get(entry,"phase").toString())) throw new IllegalStateException("LEGACY_BINDING_NOT_EXACT");
            found=entry;
        }
        if(found==null || get(before,"installation")!=found)throw new IllegalStateException("LEGACY_BINDING_MISSING");
        return found;
    }
    /** 只有 legacyOnly fresh、完整已確認的空權威才能模擬冷載；不採外部替換物件作正式權威。 */
    static dev.quantumchamber.persistence.SessionRecoveryState reloadEmptySchemaThree(MinecraftServer server,CorridorPageManager pages)
            throws java.io.IOException {
        var before=dev.quantumchamber.persistence.SessionRecoveryState.get(server); var sessions=dev.quantumchamber.chamber.ChamberSessions.gateway();
        var manager=server.getOverworld().getPersistentStateManager(); String id=dev.quantumchamber.persistence.SessionRecoveryState.STATE_ID;
        var path=server.getSavePath(net.minecraft.util.WorldSavePath.ROOT).resolve("data").resolve(id+".dat").toAbsolutePath().normalize();
        coldBoundary(server,pages,sessions,before,path);
        var view=(dev.quantumchamber.persistence.SessionRecoveryState.JournalSlotView)(Object)manager;
        if(view.quantumchamber$inspectJournalSlot(before)!=dev.quantumchamber.persistence.SessionRecoveryState.JournalSlot.SAME)
            throw new IllegalStateException("LEGACY_SLOT_NOT_SAME");
        boolean absent=Boolean.TRUE.equals(get(before,"checkedAbsent")); var checked=(net.minecraft.nbt.NbtCompound)get(before,"checkedWrapped");
        if(absent) {
            if(checked!=null)throw new IllegalStateException("LEGACY_ABSENT_PROVENANCE");
            try {java.nio.file.Files.readAttributes(path,java.nio.file.attribute.BasicFileAttributes.class,java.nio.file.LinkOption.NOFOLLOW_LINKS);
                throw new IllegalStateException("LEGACY_EXPECTED_ABSENT");} catch(java.nio.file.NoSuchFileException expected) { /* 已證不存在。 */ }
        } else if(checked==null || !checked.equals(dev.quantumchamber.persistence.SessionJournalStore.read(path))) throw new IllegalStateException("LEGACY_CHECKED_WRAPPER_MISMATCH");
        Object fence; Map<?,?> nativeStates;
        try {
            var fenceField=managerField(Object.class,"quantumchamber$journalSlotFence"); fence=fenceField.get(manager);
            var second=new net.minecraft.world.PersistentStateManager(path.getParent().toFile(),net.minecraft.datafixer.Schemas.getFixer(),server.getRegistryManager());
            if(fence==manager || fence==fenceField.get(second))throw new IllegalStateException("LEGACY_FENCE_NOT_PRIVATE_PER_MANAGER");
            nativeStates=(Map<?,?>)managerField(Map.class,null).get(manager);
        } catch(ReflectiveOperationException badShape){throw new IllegalStateException("LEGACY_NATIVE_FIELD_UNAVAILABLE",badShape);}
        var entries=(java.util.List<?>)get(dev.quantumchamber.persistence.SessionRecoveryState.class,"INSTALLATIONS");
        Object binding;
        synchronized(fence){synchronized(entries){binding=matchingBinding(entries,server,manager,before);
            if(nativeStates.get(id)!=before)throw new IllegalStateException("LEGACY_NATIVE_SLOT_MISMATCH");}}
        var data=new net.minecraft.nbt.NbtCompound();data.putInt("SchemaVersion",3);data.put("Records",new net.minecraft.nbt.NbtList());
        var wrapped=new net.minecraft.nbt.NbtCompound();wrapped.put("data",data);net.minecraft.nbt.NbtHelper.putDataVersion(wrapped);
        net.minecraft.nbt.NbtIo.writeCompressed(wrapped,path);
        var actual=net.minecraft.nbt.NbtIo.readCompressed(path,net.minecraft.nbt.NbtSizeTracker.of(4096));
        if(!actual.equals(wrapped))throw new IllegalStateException("空schema3 fixture讀回不符");
        coldBoundary(server,pages,sessions,before,path);
        synchronized(fence){synchronized(entries){
            if(matchingBinding(entries,server,manager,before)!=binding || nativeStates.get(id)!=before)throw new IllegalStateException("LEGACY_COLD_RECHECK");
            if(!nativeStates.remove(id,before) || !entries.remove(binding))throw new IllegalStateException("LEGACY_COLD_REMOVE");
        }}
        var loaded=dev.quantumchamber.persistence.SessionRecoveryState.get(server); loaded.requireHealthy();
        if(loaded==before || !loaded.candidateInitialized() || loaded.m5Evidence()
                || !loaded.records().isEmpty() || !loaded.flushedRecords().isEmpty() || get(loaded,"owner")!=server
                || !path.equals(get(loaded,"checkedPath")) || !wrapped.equals(get(loaded,"checkedWrapped"))
                || !wrapped.equals(dev.quantumchamber.persistence.SessionJournalStore.read(path))
                || view.quantumchamber$inspectJournalSlot(loaded)!=dev.quantumchamber.persistence.SessionRecoveryState.JournalSlot.SAME
                || dev.quantumchamber.persistence.SessionRecoveryState.get(server)!=loaded)throw new IllegalStateException("LEGACY_COLD_REAL_GET_FAILED");
        set(pages,"journal",loaded);set(sessions,"journal",loaded);set(get(sessions,"recovery"),"journal",loaded);
        if(get(pages,"journal")!=loaded || get(sessions,"journal")!=loaded || get(get(sessions,"recovery"),"journal")!=loaded)
            throw new IllegalStateException("LEGACY_CONSUMER_REBIND");
        org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod").info("M4_JOURNAL_SLOT_COLD mode=peek-only slot=SAME consumers=3 distinctFence=true");
        return loaded;
    }
    static void tickets(CorridorPageManager pages, UUID session, boolean acquire) {
        var space = space(pages, session);
        try {
            var method = CorridorPageManager.class.getDeclaredMethod(acquire ? "acquireTickets" : "removeAllTickets", space.getClass());
            method.setAccessible(true); method.invoke(pages, space);
        } catch (InvocationTargetException failure) { throw new IllegalStateException(failure.getCause()); }
        catch (ReflectiveOperationException failure) { throw new IllegalStateException(failure); }
    }
    static List<?> runtime(MinecraftServer server) {
        var owner = ((Map<?, ?>) get(UniverseLifecycleService.class, "CONTEXTS")).get(server);
        return ((Minecraft121DynamicDimensionBackend) get(owner, "backend")).runtimeSnapshot(server);
    }

    // ---- F3a：M5 塌縮狀態的 fixture 與收尾。record 只經正式 journal API 建立與移除（F2a 裁定 (c)）；runtime 與來源 ticket 經 F3d 的
    // 正式 API（SuperpositionSessionManager.releaseAfterTerminal）釋放。 ----

    /** 僅測試：指定 Controller 位置、朝北的 OVERWORLD ORIGIN 權威。該位置沒有 Controller 時來源身分驗證必定失敗，recovery 不會移動任何人。 */
    static dev.quantumchamber.chamber.ChamberOriginAuthority origin(UUID chamber,net.minecraft.util.math.BlockPos controllerPos) {
        return origin(chamber,net.minecraft.world.World.OVERWORLD,controllerPos);
    }
    /** 僅測試（F3d）：同上，但指定原版世界（Nether／End 的 M4 時期收據，spec §11.3）；role 由 world 推得。 */
    static dev.quantumchamber.chamber.ChamberOriginAuthority origin(UUID chamber,net.minecraft.registry.RegistryKey<net.minecraft.world.World> world,
            net.minecraft.util.math.BlockPos controllerPos) {
        return new dev.quantumchamber.chamber.ChamberOriginAuthority(chamber,world.getValue(),
                dev.quantumchamber.universe.DimensionRole.fromVanillaKey(world).orElseThrow(),controllerPos,net.minecraft.util.math.Direction.NORTH,
                dev.quantumchamber.chamber.ChamberInstanceKind.ORIGIN);
    }
    /**
     * 僅測試（F3d）：把 session 標成「開服 attach 當下就在 journal」，模擬重啟之後的第一次觀察。{@code passage} 為真時標成開服時就是
     * PASSAGE_READY（spec §12），否則標成 DORMANT 的「開服之後第一次觀察到原參與者在艙內」（spec §7.1）。只在 CollapseService 第一次看到
     * 這個 session 之前呼叫（同一個 tick 的 test callback 裡）。
     */
    @SuppressWarnings("unchecked")
    static void markStartup(MinecraftServer server,UUID sid,boolean passage) {
        var service=((Map<MinecraftServer,?>)get(dev.quantumchamber.collapse.CollapseService.class,"INSTANCES")).get(server);
        if(service==null) throw new IllegalStateException("沒有此 server 的 CollapseService");
        ((java.util.Set<UUID>)get(service,passage ? "startupPassages" : "startupSessions")).add(sid);
    }
    /**
     * 僅測試：M5 fixture 的起點，candidate-aware 的 MEASURED＋SELECTED（選中 NEW 或 SOURCE）。參與者（值為是否已返還）與 lease 由呼叫端決定：
     * 全員已返還、沒有 lease 即 DORMANT。塌縮狀態只能由這份收據先 put＋flush，再經 commitRestore 進入。
     */
    static dev.quantumchamber.persistence.SessionRecoveryRecord measuredReceipt(MinecraftServer server,
            dev.quantumchamber.chamber.ChamberOriginAuthority origin,Map<UUID,Boolean> people,
            List<dev.quantumchamber.persistence.SessionRecoveryRecord.SpaceLease> leases,boolean newCandidate) {
        var sid=UUID.randomUUID();
        var cohort=people.entrySet().stream().map(entry -> new dev.quantumchamber.persistence.SessionRecoveryRecord.Participant(entry.getKey(),
                net.minecraft.util.math.Vec3d.ofCenter(origin.controllerPos()),net.minecraft.util.math.Vec3d.ZERO,0,0,
                new net.minecraft.nbt.NbtCompound(),entry.getValue())).toList();
        var frozen=candidateAware(new dev.quantumchamber.persistence.SessionRecoveryRecord(sid,origin.chamberUuid(),origin,cohort,
                List.of(new dev.quantumchamber.persistence.SessionRecoveryRecord.SpaceLease(0,new net.minecraft.util.math.BlockBox(0,0,0,6,6,6))),
                dev.quantumchamber.superposition.SessionState.ARMING,false,dev.quantumchamber.persistence.SessionSemantics.LATERAL_BUFF_MAINTAINED),server);
        var key=new dev.quantumchamber.corridor.DoorKey(sid,1,dev.quantumchamber.corridor.DoorKey.DoorWallSide.NEGATIVE_LATERAL);
        var id=new dev.quantumchamber.candidate.CandidateId(randomBytes());
        dev.quantumchamber.candidate.QuantumCandidate candidate=newCandidate
                ? new dev.quantumchamber.candidate.QuantumCandidate.New(id,new dev.quantumchamber.candidate.NewUniverseIntent(randomBytes(),
                        dev.quantumchamber.universe.GeneratorProfile.VANILLA_OVERWORLD_SHARED_SEED_V1,1,randomBytes()))
                : new dev.quantumchamber.candidate.QuantumCandidate.Source(id);
        return new dev.quantumchamber.persistence.SessionRecoveryRecord(sid,origin.chamberUuid(),origin,cohort,leases,
                dev.quantumchamber.superposition.SessionState.MEASURED,false,frozen.semantics(),frozen.candidateContext(),
                List.of(new dev.quantumchamber.candidate.CandidateLedgerEntry(key,candidate)),
                java.util.Optional.of(new dev.quantumchamber.candidate.CandidateSelection.Selected(key,id,cohort.getFirst().playerUuid(),0,1)));
    }
    private static dev.quantumchamber.candidate.CandidateBytes randomBytes() {
        var bytes=new byte[32]; java.util.concurrent.ThreadLocalRandom.current().nextBytes(bytes);
        return new dev.quantumchamber.candidate.CandidateBytes(bytes);
    }
    /** 僅測試：MEASURED 收據提交 COLLAPSING 的值（spec §7.2：SOURCE、EXISTING 的 UniverseId、NEW 的推導值）；參與者與 lease 原樣。 */
    static dev.quantumchamber.persistence.SessionRecoveryRecord collapsing(dev.quantumchamber.persistence.SessionRecoveryRecord measured,long gameTime) {
        dev.quantumchamber.collapse.CollapseDestination destination=switch(measured.selectedCandidate().orElseThrow()) {
            case dev.quantumchamber.candidate.QuantumCandidate.Source ignored -> new dev.quantumchamber.collapse.CollapseDestination.Source();
            case dev.quantumchamber.candidate.QuantumCandidate.Existing existing -> new dev.quantumchamber.collapse.CollapseDestination.Universe(existing.universeId());
            case dev.quantumchamber.candidate.QuantumCandidate.New created -> new dev.quantumchamber.collapse.CollapseDestination.Universe(
                    dev.quantumchamber.collapse.UniverseAllocationLedger.deriveUniverseId(created.intent().allocationToken()));
        };
        return measured.withCollapse(dev.quantumchamber.superposition.SessionState.COLLAPSING,
                dev.quantumchamber.persistence.CollapseFields.committed(gameTime,destination));
    }
    /**
     * 僅測試：以正式 API 把 M5 fixture 收尾到 checked 終局，不留 M5 record。SEALED（非 TRANSFER_RECOVERY_REQUIRED）先經 commitRestore 重試回
     * COLLAPSING；尚未全員返還或仍有 lease 的 COLLAPSING 以一次 roll-forward 寫成全員返還、lease 清空；之後 COLLAPSING 依目的地以
     * SOURCE_FAST_PATH 或 PREPARE_DOOR_CLOSED 終局，PASSAGE_READY 以 PASSAGE_ENDED 終局。只用於沒有走廊 space 的 fixture，或 space 已清除之後。
     * 任一步寫出沒有確認時經 {@link #teardownWriteFailed}（記 cause 鏈、收斂一次 pending）丟出。
     */
    static void terminateCollapseFixture(MinecraftServer server,UUID sid) {
        var journal=dev.quantumchamber.persistence.SessionRecoveryState.get(server);
        var record=journal.flushedRecords().get(sid);
        if(record==null) throw new IllegalStateException("M5 fixture 已不在 journal：session="+sid);
        if(record.state()==dev.quantumchamber.superposition.SessionState.SEALED) {
            var retry=record.withCollapse(dev.quantumchamber.superposition.SessionState.COLLAPSING,record.collapse().retry());
            var result=journal.commitRestore(server,record,retry);
            if(!result.committed()) throw teardownWriteFailed(server,"M5 fixture 收尾：SEALED→COLLAPSING 未確認："+result,result.failure());
            record=retry;
        }
        if(record.state()==dev.quantumchamber.superposition.SessionState.COLLAPSING && (!record.spaceLeases().isEmpty()
                || record.participants().stream().anyMatch(person -> !person.returned()))) {
            var people=record.participants().stream().map(person -> new dev.quantumchamber.persistence.SessionRecoveryRecord.Participant(person.playerUuid(),
                    person.sourcePosition(),person.sourceVelocity(),person.yaw(),person.pitch(),person.quantumStateSnapshot(),true)).toList();
            var settled=record.withProgress(people,List.of(),record.state(),record.restoreEntryEffectOnReturn());
            var result=journal.commitRollForward(server,record,settled);
            if(!result.committed()) throw teardownWriteFailed(server,"M5 fixture 收尾：返還與清 lease 未確認："+result,result.failure());
            record=settled;
        }
        var origin=switch(record.state()) {
            case PASSAGE_READY -> dev.quantumchamber.persistence.SessionRecoveryState.TerminalOrigin.PASSAGE_ENDED;
            case COLLAPSING -> record.collapse().destination() instanceof dev.quantumchamber.collapse.CollapseDestination.Source
                    ? dev.quantumchamber.persistence.SessionRecoveryState.TerminalOrigin.SOURCE_FAST_PATH
                    : dev.quantumchamber.persistence.SessionRecoveryState.TerminalOrigin.PREPARE_DOOR_CLOSED;
            default -> throw new IllegalStateException("M5 fixture 收尾不支援："+record.state());
        };
        var result=journal.terminate(server,record,origin);
        if(!result.removed() || journal.flushedRecords().containsKey(sid) || journal.records().containsKey(sid))
            throw teardownWriteFailed(server,"M5 fixture 終局未確認："+result,result.failure());
    }
    private static final org.slf4j.Logger TEARDOWN_LOG=org.slf4j.LoggerFactory.getLogger("quantumchamber-testmod");
    /**
     * 測試收尾的寫出沒有確認（T7-4 fix；controller 決定，不是使用者裁示）：記一則帶完整 cause 鏈的 ERROR（與 {@code M5GameTestSupport.fixtureFlush} 同一個開頭
     * {@code TESTMOD_FIXTURE_WRITE_FAILED}，stack 含每一層 cause），再收斂一次 journal 留下的 pending（{@link #convergeTeardownPending}），回傳要丟出的失敗：
     * 訊息是原訊息加上結果的 cause 鏈（GameTest XML 只記 message），cause 是原 failure。不重試收尾寫入、不吞失敗。
     */
    private static IllegalStateException teardownWriteFailed(MinecraftServer server,String message,java.util.Optional<? extends RuntimeException> cause) {
        var chain=cause.map(M5GameTestSupport::causeChain).orElse("（沒有附 failure）");
        try { TEARDOWN_LOG.error("TESTMOD_FIXTURE_WRITE_FAILED fixture={} cause={}",message,chain,cause.orElse(null)); }
        catch(RuntimeException logging) { cause.ifPresent(original -> { if(logging!=original) original.addSuppressed(logging); }); }
        var failure=new IllegalStateException(message+"；cause="+chain,cause.orElse(null));
        convergeTeardownPending(server,failure);
        return failure;
    }
    /** 收尾的 checked flush：丟出時同 {@link #teardownWriteFailed}（記 cause 鏈、收斂一次 pending），再丟出帶 cause 鏈的失敗。 */
    private static void teardownFlush(MinecraftServer server,dev.quantumchamber.persistence.SessionRecoveryState journal,String fixture) {
        try { journal.flush(server); }
        catch(RuntimeException failure) { throw teardownWriteFailed(server,fixture+"：收尾寫出未確認",java.util.Optional.of(failure)); }
    }
    /**
     * 測試收尾的 journal 收斂（T7-4 fix；比照 {@code M7HomePassageSupport.healLedger}，controller 決定，不是使用者裁示）：收尾寫出沒有確認、journal 仍留著未確認的寫出
     * （pending）時，經既有的 checked flush（{@code SessionRecoveryState.flush}：先核對磁碟仍是上一份權威才解除 pending，再寫出）收斂一次，讓失敗的案不把 pending 留給
     * 之後的案（T7-4 B 段本機完整回歸：一案收尾 RESTORED 之後，同段其餘 15 案的 HOME 入場都被 pending 擋下）。只試一次；收斂成功或失敗都記 log，失敗附在
     * {@code failure} 的 suppressed，呼叫端照樣丟出原失敗。只是測試隔離，不是 production 行為。
     */
    private static void convergeTeardownPending(MinecraftServer server,RuntimeException failure) {
        try {
            var journal=dev.quantumchamber.persistence.SessionRecoveryState.get(server);
            if(get(journal,"pending")==null) return;
            journal.flush(server);
            TEARDOWN_LOG.info("TESTMOD_TEARDOWN_JOURNAL_CONVERGED pending={}",get(journal,"pending")==null ? "cleared" : "kept");
        } catch(RuntimeException | Error converge) {
            failure.addSuppressed(converge);
            try { TEARDOWN_LOG.error("TESTMOD_TEARDOWN_JOURNAL_NOT_CONVERGED cause={}",M5GameTestSupport.causeChain(converge),converge); }
            catch(RuntimeException logging) { failure.addSuppressed(logging); }
        }
    }
    /** 僅測試：以反射呼叫 SuperpositionSessionManager 開服接手時對每筆 flushed record 執行的那一段（attachRecord）。 */
    static void attachRecord(dev.quantumchamber.persistence.SessionRecoveryRecord record) {
        call(dev.quantumchamber.chamber.ChamberSessions.gateway(),"attachRecord",record);
    }
    /** 僅測試：以反射呼叫 CorridorPageManager 開服時依 durable record 重建 space 的那一段（restoreSpace）。 */
    static void restoreSpace(CorridorPageManager pages,dev.quantumchamber.persistence.SessionRecoveryRecord record) {
        call(pages,"restoreSpace",record);
    }
    /** 僅測試：移除 restoreSpace 為沒有 lease 的 fixture 建立的 space（RED 時 HEAD 會建立）；有 lease 的 space 不在此處理。 */
    @SuppressWarnings("unchecked")
    static boolean removeSpaceForTeardown(CorridorPageManager pages,UUID sid) {
        var space=space(pages,sid);
        if(space==null) return false;
        if(!((Map<?,?>)get(space,"leases")).isEmpty()) throw new IllegalStateException("只移除沒有 lease 的 fixture space");
        ((Map<UUID,?>)get(pages,"spaces")).remove(sid);
        return true;
    }
    static boolean sourceTicketHeld(UUID sid) { return ((Map<?,?>)get(dev.quantumchamber.chamber.ChamberSessions.gateway(),"tickets")).containsKey(sid); }
    static Object runtimeState(UUID chamber) {
        var runtime=((Map<?,?>)get(dev.quantumchamber.chamber.ChamberSessions.gateway(),"sessions")).get(chamber);
        return runtime==null ? null : get(runtime,"state");
    }
    /** 僅測試（只讀）：SuperpositionSessionManager 是否還有這個 session 的 runtime。 */
    static boolean runtimeHeld(UUID sid) {
        return ((Map<?,?>)get(dev.quantumchamber.chamber.ChamberSessions.gateway(),"sessions")).values().stream()
                .anyMatch(runtime -> ((dev.quantumchamber.persistence.SessionRecoveryRecord)get(runtime,"initial")).sessionUuid().equals(sid));
    }
    static boolean disconnectPending(UUID player) {
        return ((java.util.Set<?>)get(get(dev.quantumchamber.chamber.ChamberSessions.gateway(),"recovery"),"disconnected")).contains(player);
    }
    /** 正式 API（spec §5 的終局之後）：釋放 runtime 與來源 ticket。只是型別轉換的捷徑，前置檢查在 production。 */
    static void releaseAfterTerminal(MinecraftServer server,UUID sid) {
        ((dev.quantumchamber.superposition.SuperpositionSessionManager)dev.quantumchamber.chamber.ChamberSessions.gateway()).releaseAfterTerminal(server,sid);
    }
    /**
     * 只在 RED 取證時使用：HEAD 會讓 COLLAPSING 走進 MEASURED-only 分支丟例外。以反射把 journal（current、history、checked authority）與 runtime
     * 退回原本的 MEASURED 並 flush，讓既有的 MEASURED 收尾（{@link #resetMeasuredForTeardown}）接手，避免下一個 END_SERVER_TICK 讓 GameTest server crash。
     */
    @SuppressWarnings("unchecked")
    static void revertCollapseForTeardown(MinecraftServer server,CorridorPageManager pages,UUID sid,dev.quantumchamber.persistence.SessionRecoveryRecord measured) {
        var journal=dev.quantumchamber.persistence.SessionRecoveryState.get(server);
        for(String field : List.of("records","authorityHistory","checkedAuthority"))
            ((Map<UUID,dev.quantumchamber.persistence.SessionRecoveryRecord>)get(journal,field)).put(sid,measured);
        ((java.util.Set<UUID>)get(journal,"rollForwardPending")).remove(sid);
        journal.markDirty(); teardownFlush(server,journal,"RED 回退 teardown");
        if(!measured.equals(journal.flushedRecords().get(sid))) throw new IllegalStateException("RED 回退未確認");
        set(space(pages,sid),"authority",measured);
        var runtime=((Map<?,?>)get(dev.quantumchamber.chamber.ChamberSessions.gateway(),"sessions")).get(measured.chamberUuid());
        if(runtime!=null) set(runtime,"state",dev.quantumchamber.superposition.SessionState.MEASURED);
    }
    /** 依名稱與參數個數找到宣告的方法（含 private 與 private record 的 accessor）並呼叫；被呼叫端的例外原樣拋出。 */
    private static Object call(Object target,String name,Object... args) {
        try {
            var method=java.util.Arrays.stream(target.getClass().getDeclaredMethods())
                    .filter(candidate -> candidate.getName().equals(name) && candidate.getParameterCount()==args.length).findFirst()
                    .orElseThrow(() -> new NoSuchMethodException(target.getClass().getName()+"."+name));
            method.setAccessible(true); return method.invoke(target,args);
        } catch(InvocationTargetException failure) {
            if(failure.getCause() instanceof RuntimeException runtime) throw runtime;
            throw new IllegalStateException(failure.getCause());
        } catch(ReflectiveOperationException failure) { throw new IllegalStateException(failure); }
    }
}
