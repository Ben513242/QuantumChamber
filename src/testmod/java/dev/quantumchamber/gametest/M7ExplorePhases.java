package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.M7HomeClosurePhases.FRAME;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.HALT_EXIT;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.HALT_FAILED_EXIT;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.JSON;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.LOGGER;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.doorSummary;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.field;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.gate;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.listing;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.pose;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.require;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.sha256;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.text;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.writeDurably;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.authlib.GameProfile;
import dev.quantumchamber.candidate.CandidateEntropyState;
import dev.quantumchamber.candidate.CandidateLedgerEntry;
import dev.quantumchamber.candidate.CandidatePolicySnapshot;
import dev.quantumchamber.candidate.CandidateResolver;
import dev.quantumchamber.candidate.CandidateSelection;
import dev.quantumchamber.candidate.M6CandidatePolicySelector;
import dev.quantumchamber.candidate.QuantumCandidate;
import dev.quantumchamber.candidate.SourceFamilyRef;
import dev.quantumchamber.candidate.SourceGenerationSnapshot;
import dev.quantumchamber.candidate.UniverseDiscoveryState;
import dev.quantumchamber.chamber.ChamberActivationService;
import dev.quantumchamber.chamber.ChamberControllerBlock;
import dev.quantumchamber.chamber.ChamberControllerBlockEntity;
import dev.quantumchamber.chamber.ChamberDoorService;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.chamber.ChamberLifecycleService;
import dev.quantumchamber.chamber.ChamberOccupantService;
import dev.quantumchamber.chamber.ChamberOriginAuthority;
import dev.quantumchamber.chamber.ChamberPowerState;
import dev.quantumchamber.chamber.ChamberProtectionService;
import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.chamber.ChamberSessionGateway;
import dev.quantumchamber.chamber.ChamberSpaceCoordinates;
import dev.quantumchamber.chamber.QuantumBulkheadBlock;
import dev.quantumchamber.collapse.CollapseAuthorities;
import dev.quantumchamber.collapse.HomeClosure;
import dev.quantumchamber.collapse.HomeEndpointAuthority;
import dev.quantumchamber.collapse.ProjectionLedger;
import dev.quantumchamber.collapse.ProjectionProtectionIndex;
import dev.quantumchamber.collapse.ProjectionWriter;
import dev.quantumchamber.collapse.UniverseAllocationLedger;
import dev.quantumchamber.corridor.CorridorGeometry;
import dev.quantumchamber.corridor.CorridorPageManager;
import dev.quantumchamber.corridor.DoorKey;
import dev.quantumchamber.persistence.ChunkSaveCheckpoint;
import dev.quantumchamber.persistence.HomeReceiptStore;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.HomeSessionRecord.Destination;
import dev.quantumchamber.persistence.HomeSessionRecord.EntryEndpoint;
import dev.quantumchamber.persistence.HomeSessionRecord.Explore;
import dev.quantumchamber.persistence.HomeSessionRecord.ExploreSeal;
import dev.quantumchamber.persistence.HomeSessionRecord.Home;
import dev.quantumchamber.persistence.HomeSessionRecord.None;
import dev.quantumchamber.persistence.HomeSessionRecord.Unselected;
import dev.quantumchamber.persistence.JournalSession;
import dev.quantumchamber.persistence.SessionRecoveryRecord.Participant;
import dev.quantumchamber.persistence.SessionRecoveryRecord.SpaceLease;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.registry.ModBlocks;
import dev.quantumchamber.registry.ModEffects;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.superposition.SuperpositionWorld;
import dev.quantumchamber.transfer.SessionTransferService;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.GenerationSettingsSnapshot;
import dev.quantumchamber.universe.Minecraft121SettingsLifecycle;
import dev.quantumchamber.universe.UniverseId;
import dev.quantumchamber.universe.UniverseKeys;
import dev.quantumchamber.universe.UniverseRegistryState;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.Blocks;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Identifier;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/**
 * 僅 testmod（M8 T13）：Windows 原生 explore 族——從投影艙出發的一般門旅程的跨 JVM 狀態窗口（M8 spec V16 的狀態窗口；plan Task 13；SDD {@code t13/design.md}）。
 * 13 列（{@link Row}），每列兩個 phase、各一個獨立 JVM：
 * <ul>
 * <li>{@code crash}：fresh 世界蓋 A（正式 {@code attemptArm} 登記）與 B 的 COMPLETE 投影（關門、供電）。第 1～4 列以正式 {@code startHome} 出發、在走廊點門；
 *     第 5～12 列以正式 journal 入口造 RecordVersion 3 的一般門列（沿 {@code M7ExploreFixture.collapsing}，不經 {@code HomeEntry}）。HomePassage 由
 *     {@link M7HomeProbe#enableHomePassageAll} 真的推進。第 1～3 列在 {@code mixin.M7HomeCorridorWindowMixin} 的讀回通知裡丟受控例外，重現「正式檔已替換、讀回失敗」
 *     （第 1、2 列是一般門的選擇，第 3 列是 HOME 選擇邊）；第 6、7、8 列用 M5 的 crash 窗口（{@link M5TestHooks#CRASH_POINT}；第 6 列的主案在窗口裡武裝
 *     {@link M7NativeSaveFault}，讓移除的寫出失敗、checkpoint 照常落盤）；第 10 列是 {@code mixin.M7HomeTransferWindowMixin} 的 {@code sealed-unreadable}；
 *     其餘在 probe 自己的 END tick 停下（第 12 列造到 COLLAPSING 之後直接 roll-forward 成 SEALED(AUTHORITY_UNREADABLE)，從沒開過通道）。cut 寫 {@code halt.json} 後
 *     {@code Runtime.halt(77)}。</li>
 * <li>{@code reopen}：新 JVM 開同一個世界，從磁碟續做；HomePassage 同上（第 6 列延後到 B 斷電之後才開放這個 SID）。第 12 列在 SERVER_STARTED 讓當站的投影紀錄在記憶體裡錯配
 *     （檔案不動，沿 {@code M7ExploreFixture.mismatchStation}），驗 M8 spec D-33 的真重啟：重試不要求權威 VALID、持續失效改封永久。各列的終局見 {@link Row#end}；
 *     要收尾的列靜止 40 tick，正常停服（{@code final.json}）。</li>
 * </ul>
 * runner（{@code m7-home-probe.ps1} 的 {@code Assert-M7ExploreCrash}／{@code Assert-M7ExploreReopen}）比對事件名稱序列、halt 當下的狀態、終局與兩個 phase 的 Java 斷言名稱。
 */
final class M7ExplorePhases {
    static final String READBACK = "journal-readback", READBACK_FAULT = "journal-readback-fault", NATIVE_SAVE = "native-save-exact-attempt",
            DISCOVERY = "discovery-appended", CHECKPOINT = "destination-checkpoint", READY = "ready-committed", SEALED_UNREADABLE = "sealed-unreadable",
            SOURCE_REMOVE_FAULT = "source-remove-fault";
    /**
     * 第 6 列的 cut（SDD t13/design.md 2.6）：{@code true} 是主案「checkpoint 之後、移除之前」（在 checkpoint 窗口武裝 {@link M7NativeSaveFault}，checkpoint 照常把已開的門落盤，
     * 接著移除的 checked 寫出被導向而失敗，本 tick 結束時 halt）；{@code false} 是備案「改門之後、checkpoint 之前」（在窗口裡直接 halt，磁碟上的門仍是關的）。
     * T13 實測主案第一次就通過（crash／reopen 都 PASS），所以是 {@code true}；日後改成備案時，runner 的 {@code $exploreSourceAfterCheckpoint} 要一起改（check.py 核兩者相同）。
     */
    static final boolean SOURCE_CUT_AFTER_CHECKPOINT = true;
    static final int READY_TICKS = 200, STEP_TICKS = 800, PREPARE_TICKS = 2400, REOPEN_TICKS = 2400, OUTSIDE_TICKS = 40, QUIET_TICKS = 40, SECOND_LOGIN_DELAY = 40,
            ROOT_OFF_TICKS = 400;
    static final String CLOSED_DOOR = "CLOSED/NONE", OPEN_DOOR = "OPEN/NONE", PASSABLE_DOOR = "OPEN/PASSABLE_X", SEALED_MEMBRANE = "OPEN/SEALED_X";
    /** 讀回故障丟出的例外字句（{@link Run#corridor}）。 */
    static final String READBACK_FAULT_TEXT = "M8_T13 受控：journal 讀回失敗（atomic move 已完成）";
    /** 一般門列的候選要推導幾個 key 才找得到兩扇指定種類的門（SOURCE 是 5%，沿 T12 Step 0 的 TESTS-2）。 */
    static final int OFFER_KEYS = 512;

    /** 一列怎麼開始：正式出發，或以 journal 入口造到的狀態。 */
    enum Start { CORRIDOR, DORMANT, COLLAPSING, READY }

    /** reopen 的終局種類（runner 的 {@code end.kind}）。SEALED 是永久封存（第 12 列）：列不移除、不收尾，看到就停服。 */
    enum End { COLLAPSING, READY, REMOVED, SEALED }

    /** 13 列（順序即 runner manifest 與 inventory 的順序；{@code cut} 是列名去掉 {@code explore-}）。第 13 列是 V17 (c) 的原生替代（D5(ii)）。 */
    enum Row {
        SELECT_MOVED("select-moved", 2, Start.CORRIDOR, QuantumCandidate.New.class, true, List.of(READBACK_FAULT), List.of(), End.COLLAPSING),
        SELECT_MOVED_SAVED("select-moved-saved", 2, Start.CORRIDOR, QuantumCandidate.New.class, true, List.of(READBACK_FAULT, NATIVE_SAVE), List.of(), End.COLLAPSING),
        HOME_SELECT_PENDING("home-select-pending", 2, Start.CORRIDOR, QuantumCandidate.New.class, true, List.of(READBACK_FAULT), List.of(), End.COLLAPSING),
        SELECTED_RETURNING("selected-returning", 2, Start.CORRIDOR, QuantumCandidate.New.class, true, List.of(), List.of(), End.COLLAPSING),
        SELECTED_DORMANT("selected-dormant", 1, Start.DORMANT, QuantumCandidate.New.class, false, List.of(), List.of(), End.COLLAPSING),
        SOURCE_AFTER_DOOR("source-after-door", 1, Start.COLLAPSING, QuantumCandidate.Source.class, true,
                SOURCE_CUT_AFTER_CHECKPOINT ? List.of(CHECKPOINT, SOURCE_REMOVE_FAULT) : List.of(CHECKPOINT), List.of(CHECKPOINT), End.REMOVED),
        AFTER_MATERIALIZE("after-materialize", 1, Start.COLLAPSING, QuantumCandidate.New.class, false, List.of(DISCOVERY), List.of(READY), End.READY),
        BEFORE_COMPLETE("before-complete", 1, Start.COLLAPSING, QuantumCandidate.New.class, true, List.of(CHECKPOINT), List.of(READY), End.READY),
        READY_RESTART("ready-restart", 1, Start.READY, QuantumCandidate.New.class, true, List.of(), M7HomeClosurePhases.CUTS, End.REMOVED),
        READY_UNREADABLE("ready-unreadable", 1, Start.READY, QuantumCandidate.New.class, true, List.of(SEALED_UNREADABLE), M7HomeClosurePhases.CUTS, End.REMOVED),
        DEAD_ROOT_SELECTED("dead-root-selected", 1, Start.DORMANT, QuantumCandidate.New.class, false, List.of(), List.of(READY), End.READY),
        UNREADABLE_INVALID("unreadable-invalid", 1, Start.COLLAPSING, QuantumCandidate.New.class, false, List.of(), List.of(), End.SEALED),
        OLD_UNSELECTED("old-unselected", 1, Start.CORRIDOR, QuantumCandidate.New.class, true, List.of(), List.of(), End.REMOVED);

        final String cut;
        final int players;
        final Start start;
        final Class<? extends QuantumCandidate> kind;
        /** crash 時參與者在 B 艙內（否則在 A 艙內，也就是 B 艙外）。 */
        final boolean inB;
        final List<String> crashEvents, reopenEvents;
        final End end;

        Row(String cut, int players, Start start, Class<? extends QuantumCandidate> kind, boolean inB, List<String> crashEvents, List<String> reopenEvents, End end) {
            this.cut = cut; this.players = players; this.start = start; this.kind = kind; this.inB = inB;
            this.crashEvents = crashEvents; this.reopenEvents = reopenEvents; this.end = end;
        }

        String rowName() { return "explore-" + cut; }

        /**
         * reopen：開服即登入。正式出發的四列（都是帶租約的選定列）等正式 B 來源票把 B 載入之後才登入，第 4 列的乙再晚 {@link #SECOND_LOGIN_DELAY} tick（沿 corridor 族）；
         * 第 6 列全程不登入。
         */
        boolean earlyLogin() { return start != Start.CORRIDOR && this != SOURCE_AFTER_DOOR; }

        static Row of(String name) {
            for (var row : values()) if (row.rowName().equals(name)) return row;
            throw new IllegalStateException("M7_HOME_ROW_UNKNOWN：" + name);
        }
    }

    static final List<String> NAMES = java.util.Arrays.stream(Row.values()).map(Row::rowName).toList();

    private enum Step { SETUP, BASELINE, AWAIT_ROOT_OFF, AWAIT_CORRIDOR, AWAIT_M7_RELEASED, AWAIT_HOME_FAULT, AWAIT_RETURNING, AWAIT_PASSABLE, AWAIT_SOURCE_FAULT, AWAIT_CUT, REOPEN, QUIET,
        DONE }

    private M7ExplorePhases() {}

    /** 一個 phase 的 runner。只在 server thread 執行（cut 與錄製的通知由正式 owner 在 server thread 呼叫）。 */
    static final class Run implements M7HomeProbe.Phase {
        private static final Identifier AFTER = Identifier.of("quantumchamber:m7_home_explore_after");
        private static final Identifier BEFORE = Identifier.of("quantumchamber:m7_home_explore_before");
        final M7HomeClosurePhases.Configuration config;
        final Row row;
        private final Map<String, Object> proof = new LinkedHashMap<>();
        private final List<String> failures = new ArrayList<>();
        private final Map<String, Boolean> observed = new LinkedHashMap<>();
        private final List<Map<String, Object>> events = new ArrayList<>();
        private final List<Map<String, Object>> trace = new ArrayList<>();
        private final Map<String, Object> startFiles = new LinkedHashMap<>();
        private final Map<String, Object> window = new LinkedHashMap<>();
        private final List<UUID> ids = new ArrayList<>();
        private final List<String> names = new ArrayList<>();
        /** 第 i 位參與者的連線；不在線時是 null。 */
        private final List<ConnectedGameTestPlayer> connections = new ArrayList<>();
        private final Map<String, String> lastWorld = new LinkedHashMap<>();
        private MinecraftServer server;
        private ServerWorld overworld, b;
        private UUID chamber, sid;
        private ChamberControllerBlockEntity bController;
        private EntryEndpoint entry;
        private ChamberOriginAuthority root;
        private List<String> homeChunks;
        private Step step = Step.SETUP;
        private int stepTicks, cutHits, readbackFaults, readbacks, checkpoints, outsideFrom = -1, secondLoginTick = -1, startedTick = -1, ticketTick = -1;
        private boolean finished, passed, readbackArmed, reopenedSeen, enabledLate, bFullSeen;
        private volatile boolean stoppingSeen;
        private JsonObject crash;
        private LogCapture logs;
        /** 第 1、2 列 P1 點的門與 P2 點的門；第 3 列 P2 在占住期間與 pending 期間點的一般門（P1 占住期間點 {@code second}）。 */
        private DoorKey first, second;
        /** 第 13 列：正式出發的租約、參與者（返還位置）與走廊裡的位置；取消收尾之後，以它們造 M7 格式的未選定列。 */
        private List<SpaceLease> m7Leases;
        private Participant m7Source;
        private Vec3d m7Spot;
        /** 第 6 列主案：checkpoint 窗口武裝的 journal 寫出故障，與武裝當下的 journal 檔 SHA-256（之後移除的寫出被導向，正式檔不動）。 */
        private M7NativeSaveFault.Handle sourceFault;
        private String journalAtArm;
        /** 第 6 列主案（T13 審查 M-5）：武裝期間每一次 journal flush 是不是本 SID 的移除、當下的故障命中數；武裝當下的原生存檔 ERROR 數與故障命中數。 */
        private final List<Map<String, Object>> faultFlushes = new ArrayList<>();
        private Consumer<SessionRecoveryState> flushProbe;
        private int nativeErrorsAtArm = -1, hitsAtArm = -1;
        /** 這一趟被選中的候選推導出的目的地（crash 時記下，reopen 從 halt receipt 讀回）。 */
        private String expectedDestination;
        private M5TestHooks.CrashPoint crashPoint;
        private Map<String, Object> diskAtFault;
        private int eventsBeforeQuiet;
        private String doorBeforeQuiet;

        Run(M7HomeClosurePhases.Configuration config) {
            this.config = config;
            this.row = Row.of(config.row());
        }

        private boolean crashPhase() { return config.phase().equals("crash"); }

        @Override public void start() {
            proof.put("producer", "M7HomeProbe");
            proof.put("m7ProbeSchema", 1);
            proof.put("row", row.rowName());
            proof.put("door", "ordinary");
            proof.put("cut", row.cut);
            proof.put("group", "EXPLORE");
            proof.put("phase", config.phase());
            proof.put("rowTable", M7HomeClosurePhases.rows());
            proof.put("nonce", config.nonce());
            proof.put("startupNonce", config.startupNonce());
            proof.put("pid", ProcessHandle.current().pid());
            proof.put("startTimeUtc", ProcessHandle.current().info().startInstant().orElseThrow().toString());
            proof.put("root", config.root().toString());
            proof.put("runtimeScope", "testmod-present");
            proof.put("loadedModIds", FabricLoader.getInstance().getAllMods().stream().map(mod -> mod.getMetadata().getId()).sorted().toList());
            proof.put("failures", failures);
            // 設計稿 1.3：HomePassage 真的推進本 JVM 的全部 SID；第 6 列的 reopen 要先讓 B 斷電，才以 enableHomePassage(sid) 開放（設計稿 2.6）。
            if (crashPhase() || row != Row.SOURCE_AFTER_DOOR) M7HomeProbe.enableHomePassageAll();
            if (!crashPhase()) {
                // 開服之前讀 crash 留下的原件：journal 檔的 bytes 就是 halt 當下的狀態。
                try {
                    crash = JsonParser.parseString(Files.readString(config.evidence().resolveSibling("crash").resolve("halt.json"))).getAsJsonObject();
                    var setup = crash.getAsJsonObject("setup");
                    chamber = UUID.fromString(text(setup, "chamber"));
                    sid = UUID.fromString(text(setup, "sid"));
                    for (var person : setup.getAsJsonArray("participants")) {
                        ids.add(UUID.fromString(text(person.getAsJsonObject(), "uuid")));
                        names.add(text(person.getAsJsonObject(), "name"));
                        connections.add(null);
                    }
                    expectedDestination = text(crash.getAsJsonObject("atHalt"), "expectedDestination");
                    startFiles.put("journalSha256", fileSha(config.root().resolve("world/data/" + SessionRecoveryState.STATE_ID + ".dat")));
                } catch (Exception | Error failure) {
                    failures.add("crashReceiptUnreadable：" + failure);
                    LOGGER.error("M7 explore probe：讀不到 crash 的原件", failure);
                }
                proof.put("startFiles", startFiles);
            }
            ServerLifecycleEvents.SERVER_STARTED.addPhaseOrdering(Event.DEFAULT_PHASE, AFTER);
            ServerLifecycleEvents.SERVER_STARTED.register(AFTER, this::started);
            ServerTickEvents.END_SERVER_TICK.addPhaseOrdering(Event.DEFAULT_PHASE, AFTER);
            ServerTickEvents.END_SERVER_TICK.register(AFTER, this::tick);
            ServerLifecycleEvents.SERVER_STOPPING.addPhaseOrdering(BEFORE, Event.DEFAULT_PHASE);
            ServerLifecycleEvents.SERVER_STOPPING.register(BEFORE, this::stopping);
            ServerLifecycleEvents.SERVER_STOPPED.addPhaseOrdering(Event.DEFAULT_PHASE, AFTER);
            ServerLifecycleEvents.SERVER_STOPPED.register(AFTER, this::stopped);
            LOGGER.info("M7_HOME_BEGIN row={} phase={} startupNonce={}", row.rowName(), config.phase(), config.startupNonce());
        }

        // ---- 生命週期 ----

        private void started(MinecraftServer owner) {
            if (server != null) return;
            server = owner;
            overworld = owner.getOverworld();
            guarded(() -> {
                require(failures.isEmpty(), "M7_HOME_PRESTART_FAILED " + failures);
                require(owner.getSavePath(WorldSavePath.ROOT).toRealPath().equals(config.root().resolve("world").toRealPath()), "M7_HOME_SAVE_ROOT");
                homeChunks = M7HomeClosurePhases.homeChunks();
                startedTick = owner.getTicks();
                logs = new LogCapture("quantumchamber");
                if (crashPhase()) setupCrash(); else setupReopen();
            });
        }

        private void tick(MinecraftServer owner) {
            if (owner != server || finished || step == Step.SETUP) return;
            guarded(() -> {
                stepTicks++;
                recordWorlds();
                switch (step) {
                    case BASELINE -> baseline();
                    case AWAIT_ROOT_OFF -> awaitRootOff();
                    case AWAIT_CORRIDOR -> awaitCorridor();
                    case AWAIT_HOME_FAULT -> awaitHomeFault();
                    case AWAIT_RETURNING -> awaitReturning();
                    case AWAIT_PASSABLE -> awaitPassable();
                    case AWAIT_SOURCE_FAULT -> awaitSourceFault();
                    case AWAIT_M7_RELEASED -> awaitM7Released();
                    case AWAIT_CUT -> require(stepTicks <= PREPARE_TICKS, "cutReached：" + PREPARE_TICKS + " 個 tick 內沒有走到 cut；row=" + journalRow() + " events=" + eventNames()
                            + " bDoor=" + doorSummary(b));
                    case REOPEN -> reopenTick();
                    case QUIET -> quiet();
                    default -> { }
                }
            });
        }

        private void stopping(MinecraftServer owner) {
            if (owner != server) return;
            stoppingSeen = true;
            proof.put("stoppingSeen", true);
            if (crashPoint != null) M5TestHooks.CRASH_POINT.remove(crashPoint);
            if (sourceFault != null) sourceFault.close();
            if (flushProbe != null) M5TestHooks.FLUSH_PROBE.remove(flushProbe);
            for (var connection : connections) {
                try { if (connection != null) connection.close(); }
                catch (RuntimeException failure) { failures.add("closeParticipant：" + failure); }
            }
        }

        private void stopped(MinecraftServer owner) {
            if (owner != server) return;
            if (logs != null) {
                try { logs.close(); }
                catch (RuntimeException failure) { failures.add("closeLogCapture：" + failure); }
            }
            proof.put("stoppedSeen", true);
            proof.put("ending", "STOP");
            proof.put("events", events);
            proof.put("trace", trace);
            proof.put("window", window);
            proof.put("observed", observed);
            proof.put("status", passed && failures.isEmpty() && stoppingSeen ? "PASS" : "FAIL");
            try { writeDurably(config.evidence().resolve("final.json"), JSON.toJson(proof)); }
            catch (IOException failure) { LOGGER.error("M7 explore probe：final receipt 寫不出來", failure); }
            LOGGER.info("M7_HOME_END row={} phase={} status={}", row.rowName(), config.phase(), proof.get("status"));
        }

        private void stop() {
            if (finished) return;
            finished = true;
            proof.put("stopRequested", true);
            server.stop(false);
        }

        private void guarded(M7HomeClosurePhases.Checked action) {
            try { action.run(); }
            catch (Exception | Error failure) {
                failures.add(failure.toString());
                LOGGER.error("M7 explore probe 失敗：row={} phase={}", row.rowName(), config.phase(), failure);
                // crash phase 的失敗不 halt（沒有乾淨的 cut）：正常停服，runner 以 M7_HOME_CRASH_STOPPED 回報。
                if (server != null) stop();
            }
        }

        // ---- crash phase：fixture ----

        private void setupCrash() throws Exception {
            var journal = SessionRecoveryState.get(server);
            expect("freshJournal", journal.allSessions().isEmpty() && journal.allFlushedSessions().isEmpty(), () -> "journal=" + journal.allSessions().keySet());
            expect("freshCatalog", UniverseRegistryState.get(server).flushedRecords().isEmpty(), () -> "catalog 不是空的");
            expect("freshReceipts", !Files.exists(receiptsDir()), () -> "收據目錄已存在");
            // A：M5 collapse probe 的原艙寫法；參與者帶 QuantumState 在 A 艙內、A 不供電時以正式 attemptArm 登記（沿 transfer 族）。
            overworld.getChunk(FRAME.controllerPos());
            M7HomeClosurePhases.Run.placeChamber(overworld);
            M7HomeClosureGameTests.holdChunks(overworld, FRAME);
            for (int i = 0; i < row.players; i++) {
                var id = UUID.randomUUID();
                ids.add(id);
                names.add("m8-" + id.toString().substring(0, 8));
                connections.add(connect(i));
                var player = connections.get(i).player();
                player.addStatusEffect(new StatusEffectInstance(ModEffects.QUANTUM_STATE, 1_000_000));
                M5GameTestSupport.moveInside(player, FRAME);
            }
            var controller = (ChamberControllerBlockEntity) overworld.getBlockEntity(FRAME.controllerPos());
            var arm = new ChamberActivationService().attemptArm(overworld, controller);
            expect("originRegistered", arm.accepted() && controller.chamberUuid() != null, () -> "arm=" + arm);
            chamber = controller.chamberUuid();
            M7HomeClosureGameTests.requireCandidateStores(server);
            // B：同 Chamber 已確認 COMPLETE 的投影，關門、以紅石塊供電；crash phase 以測試票保持 B。
            var universe = UniverseId.of(UUID.randomUUID());
            b = M6ProfileProbePhases.fixtureSource(server, universe, "normal");
            var authorities = CollapseAuthorities.get(server);
            var index = ProjectionProtectionIndex.get(server);
            var pending = authorities.writeProjection(new ProjectionLedger.Entry(chamber, universe, DimensionRole.OVERWORLD, FRAME.controllerPos(),
                    FRAME.outwardFacing(), ProjectionLedger.Entry.Status.PENDING));
            index.confirmed(pending);
            M7HomeClosureGameTests.holdChunks(b, FRAME);
            var written = ProjectionWriter.write(b, FRAME, ProjectionWriter.Mode.FIRST_WRITE);
            expect("projectionWritten", written.status() == ProjectionWriter.Status.WRITTEN, () -> "write=" + written);
            bController = (ChamberControllerBlockEntity) b.getBlockEntity(FRAME.controllerPos());
            bController.setInstanceKind(ChamberInstanceKind.PROJECTION);
            index.confirmed(authorities.writeProjection(pending.entry().orElseThrow().withStatus(ProjectionLedger.Entry.Status.COMPLETE)));
            entry = new EntryEndpoint(chamber, universe, b.getRegistryKey().getValue(), DimensionRole.OVERWORLD, FRAME.controllerPos(), FRAME.outwardFacing(),
                    ChamberInstanceKind.PROJECTION);
            root = new ChamberOriginAuthority(chamber, World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, FRAME.controllerPos(), FRAME.outwardFacing(),
                    ChamberInstanceKind.ORIGIN);
            expect("entryValid", HomeEndpointAuthority.inspectEntry(server, entry) == HomeEndpointAuthority.EntryStatus.VALID,
                    () -> "inspectEntry=" + HomeEndpointAuthority.inspectEntry(server, entry));
            var closed = new ChamberDoorService().applyTarget(b, FRAME, ChamberDoorService.DoorState.CLOSED);
            expect("bDoorClosed", closed.succeeded() && CLOSED_DOOR.equals(doorSummary(b)), () -> closed + " door=" + doorSummary(b));
            // 第 1～4 列另供電 A（第 3 列點 HOME 門要借 A 的 SELECT_CHECK 票；沿 corridor 族）；其他列 A 不供電（一般門旅程不看 A）。
            var power = FRAME.controllerPos().offset(FRAME.outwardFacing());
            boolean corridor = row.start == Start.CORRIDOR;
            ChamberProtectionService.get().authorizedMutation(() -> {
                b.setBlockState(power, Blocks.REDSTONE_BLOCK.getDefaultState(), 3);
                if (corridor) overworld.setBlockState(power, Blocks.REDSTONE_BLOCK.getDefaultState(), 3);
                return null;
            });
            expect("bPowered", b.isReceivingRedstonePower(FRAME.controllerPos()) && (!corridor || overworld.isReceivingRedstonePower(FRAME.controllerPos())),
                    () -> "B=" + b.isReceivingRedstonePower(FRAME.controllerPos()) + " A=" + overworld.isReceivingRedstonePower(FRAME.controllerPos()));
            if (row.inB) for (int i = 0; i < row.players; i++) {
                var player = connections.get(i).player();
                var spot = Vec3d.ofBottomCenter(ChamberGeometry.localToWorld(FRAME, 1 + i, 1, 3));
                require(player.teleport(b, spot.x, spot.y, spot.z, Set.of(), 0, 0) && inB(player), "participantInB：" + names.get(i));
                player.setVelocity(Vec3d.ZERO);
            }
            var setup = new LinkedHashMap<String, Object>();
            setup.put("chamber", chamber.toString());
            setup.put("universe", universe.value().toString());
            setup.put("entryWorld", b.getRegistryKey().getValue().toString());
            var people = new ArrayList<Map<String, Object>>();
            for (int i = 0; i < row.players; i++) people.add(Map.of("uuid", ids.get(i).toString(), "name", names.get(i)));
            setup.put("participants", people);
            setup.put("homeChunks", homeChunks);
            proof.put("setup", setup);
            step = Step.BASELINE;
        }

        /** 基線：A、B 的相關 chunks 就緒之後做世界 checkpoint 與 saveAllPlayerData；之後依列正式出發，或以 journal 入口造列。 */
        private void baseline() throws Exception {
            var chunks = chunkSet();
            if (!ChunkSaveCheckpoint.ready(overworld, chunks) || !ChunkSaveCheckpoint.ready(b, chunks)) {
                require(stepTicks <= READY_TICKS, "M7_HOME_CHUNKS_NOT_READY");
                return;
            }
            checkpoint();
            var baseline = new LinkedHashMap<String, Object>();
            baseline.put("poses", poses());
            baseline.put("aDoor", doorSummary(overworld));
            baseline.put("bDoor", doorSummary(b));
            baseline.put("registrySha256", fileSha(registryFile()));
            baseline.put("journalSha256", fileSha(journalFile()));
            baseline.put("gameTime", Long.toString(overworld.getTime()));
            proof.put("baseline", baseline);
            expect("baselineSaved", SessionRecoveryState.get(server).allSessions().isEmpty() && listing(receiptsDir()).isEmpty() && !"ABSENT".equals(baseline.get("registrySha256")),
                    () -> "baseline=" + baseline);
            if (row.start == Start.CORRIDOR) {
                var result = gate().startHome(b, bController, List.copyOf(ids));
                expect("homeStarted", result == ChamberSessionGateway.StartResult.STAGING, () -> "startHome=" + result);
                var departed = M7HomeCorridorGameTests.homeRow(server, chamber);
                require(departed != null, "M8_T13_NO_CHECKED_ROW");
                sid = departed.sessionUuid();
                setup().put("sid", sid.toString());
                step = Step.AWAIT_CORRIDOR;
                stepTicks = 0;
                return;
            }
            if (row == Row.DEAD_ROOT_SELECTED) {
                step = Step.AWAIT_ROOT_OFF;
                stepTicks = 0;
                return;
            }
            buildFixture();
        }

        /**
         * 第 11 列（prep D9）：等 A 的 registry 是 OFF（{@code attemptArm} 登記時是 POWERED，A 不供電、沒有旅程時由供電協調器改判）之後，以正式維護入口的同一個呼叫拆除 A
         * （{@link #dismantleRoot}），再造列。旅程開始之後 [R3] 會拒絕拆除（{@code ChamberRegistry.removeOrigin} 先問 {@code permitsRemoval}），所以拆除排在造列之前。
         */
        private void awaitRootOff() throws Exception {
            var record = ChamberRegistryState.get(server).registry().records().get(chamber);
            if (record == null || record.powerState() != ChamberPowerState.OFF) {
                require(stepTicks <= ROOT_OFF_TICKS, "rootOff：" + ROOT_OFF_TICKS + " 個 tick 內 A 的 registry 沒有改判 OFF（正式拆除入口要求 OFF）：" + record);
                return;
            }
            dismantleRoot();
            buildFixture();
        }

        /** 以正式 journal 入口造列，依列走到 cut（第 5、11、12 列直接 halt；其他列交給 crash 窗口或等 passable）。 */
        private void buildFixture() throws Exception {
            sid = UUID.randomUUID();
            setup().put("sid", sid.toString());
            var fixture = fixture();
            setup().put("fixtureRow", brief(fixture));
            expectedDestination = destinationText(fixture.explore().orElseThrow().candidateLedger().getFirst().candidate());
            if (!row.inB) expect("participantOutsideB", connections.stream().noneMatch(connection -> inB(connection.player())), this::posesText);
            switch (row) {
                case SELECTED_DORMANT -> {
                    checkpoint();
                    cut(null);
                }
                case DEAD_ROOT_SELECTED -> {
                    checkpoint();
                    @SuppressWarnings("unchecked")
                    var baseline = (Map<String, Object>) proof.get("baseline");
                    expect("rootRemovedSaved", !fileSha(registryFile()).equals(baseline.get("registrySha256")) && !ChamberRegistryState.get(server).registry().records().containsKey(chamber)
                            && HomeEndpointAuthority.checkRoot(server, root, true) == HomeEndpointAuthority.RootStatus.DESTROYED, () -> "registry 沒有落盤或 A 仍在");
                    cut(null);
                }
                case SOURCE_AFTER_DOOR -> {
                    expect("sourceDestination", fixture.explore().orElseThrow().destination() instanceof Destination.Source, () -> "row=" + brief(fixture));
                    arm(M5TestHooks.CrashWindow.DESTINATION_CHECKPOINT, detail -> detail instanceof M5TestHooks.ChunkCheckpoint checkpoint
                            && checkpoint.relevant().containsKey(b) && settledSource());
                }
                case AFTER_MATERIALIZE -> arm(M5TestHooks.CrashWindow.DISCOVERY_APPENDED, detail -> detail instanceof CollapseAuthorities.Lookup<?> lookup
                        && lookup.status() == CollapseAuthorities.Lookup.Status.APPENDED && collapsingNow());
                case BEFORE_COMPLETE -> arm(M5TestHooks.CrashWindow.DESTINATION_CHECKPOINT, detail -> detail instanceof M5TestHooks.ChunkCheckpoint checkpoint
                        && checkpoint.relevant().keySet().stream().anyMatch(world -> world.getRegistryKey().equals(destinationKey())));
                case READY_RESTART, READY_UNREADABLE -> { step = Step.AWAIT_PASSABLE; stepTicks = 0; }
                case UNREADABLE_INVALID -> {
                    // 設計稿 2.12（SPEC-03）：同一個 tick 由 COLLAPSING roll-forward 成 SEALED(AUTHORITY_UNREADABLE)（沿 M7ExploreFixture.sealed；HomePassage 的封存也是 roll-forward），
                    // HomePassage 在兩次寫入之間沒有機會推進，所以從沒 RESOLVE、沒開過通道。本 instance 不會重試（不在開服集合）。
                    var journal = SessionRecoveryState.get(server);
                    var sealed = forward(journal, fixture, fixture.withExplore(SessionState.SEALED, fixture.home(),
                            fixture.explore().orElseThrow().withSealedReason(Optional.of(ExploreSeal.AUTHORITY_UNREADABLE))), "封存 AUTHORITY_UNREADABLE");
                    var id = destinationId();
                    expect("sealedUnreadableNeverOpened", sealed.equals(journal.allFlushedSessions().get(sid)) && sealed.equals(journal.allSessions().get(sid))
                            && sealed.explore().orElseThrow().sealedReason().equals(Optional.of(ExploreSeal.AUTHORITY_UNREADABLE)) && sealed.home().sealedReason().isEmpty()
                            && sealed.home().passageOpenedAtGameTime() < 0 && "ABSENT".equals(projection(id)) && !UniverseRegistryState.get(server).flushedRecords().containsKey(id),
                            () -> "row=" + journalRow() + " projection=" + projection(id));
                    checkpoint();
                    cut(null);
                }
            }
        }

        /**
         * 以正式 journal 入口造這一列（沿 {@code M7ExploreFixture.collapsing}；HomeEntry 要 TestContext，所以在這裡另寫）：入場 → SUPERPOSITION → 追加兩扇 {@link Row#kind}
         * 的候選 → 選第一扇（ledger 縮成一筆）→ 逐位返還 → 清租約（DORMANT）→ COLLAPSING（寫 Destination）→ PASSAGE_READY（opened＝現在）。依 {@link Row#start} 停在該狀態。
         */
        private HomeSessionRecord fixture() {
            var journal = SessionRecoveryState.get(server);
            var people = new ArrayList<Participant>();
            for (int i = 0; i < row.players; i++)
                people.add(new Participant(ids.get(i), Vec3d.ofBottomCenter(ChamberGeometry.localToWorld(FRAME, 1 + i, 1, 3)), Vec3d.ZERO, 0, 0, new NbtCompound(), false));
            var lease = new SpaceLease(0, new BlockBox(670000, 64, 670000, 670006, 70, 670006));
            long at = overworld.getTime();
            var doors = offers();
            var context = doors.context();
            var empty = new Explore(context, List.of(), new CandidateSelection.Selectable(), new Destination.None(), Optional.empty());
            var arming = new HomeSessionRecord(sid, chamber, root, entry, people, List.of(lease), SessionState.ARMING, home(-1, -1), Optional.of(empty));
            expect("provisionalClaimed", gate().claimProvisional(server, chamber, sid), () -> "先占失敗");
            committed(journal.admitHome(server, arming), "入場");
            require(gate().finishProvisional(server, chamber, sid), "M8_T13_FIXTURE：入場之後釋放暫占");
            var row0 = restore(journal, arming, arming.withState(SessionState.SUPERPOSITION), "SUPERPOSITION");
            row0 = restore(journal, row0, row0.withExplore(SessionState.SUPERPOSITION, home(-1, -1), empty.withLedger(doors.doors())), "追加候選");
            var chosen = doors.doors().getFirst();
            var selected = empty.withLedger(List.of(chosen))
                    .withSelection(new CandidateSelection.Selected(chosen.doorKey(), chosen.candidate().candidateId(), ids.getFirst(), at, 1));
            row0 = restore(journal, row0, row0.withExplore(SessionState.MEASURED, home(-1, -1), selected), "選一般門");
            for (int i = 0; i < row.players; i++) {
                var progress = new ArrayList<>(row0.participants());
                var p = progress.get(i);
                progress.set(i, new Participant(p.playerUuid(), p.sourcePosition(), p.sourceVelocity(), p.yaw(), p.pitch(), p.quantumStateSnapshot(), true));
                row0 = forward(journal, row0, row0.withProgress(progress), "返還第 " + (i + 1) + " 位");
            }
            row0 = forward(journal, row0, row0.withLeases(List.of()), "清租約");
            if (row.start == Start.DORMANT) {
                expect("checkedDormant", row0.equals(journal.allFlushedSessions().get(sid)) && row0.state() == SessionState.MEASURED, () -> "row=" + journalRow());
                return row0;
            }
            row0 = restore(journal, row0, row0.withExplore(SessionState.COLLAPSING, home(at, -1), selected.withDestination(Destination.of(chosen.candidate()))), "COLLAPSING");
            if (row.start == Start.COLLAPSING) {
                expect("checkedCollapsing", row0.equals(journal.allFlushedSessions().get(sid)), () -> "row=" + journalRow());
                return row0;
            }
            row0 = restore(journal, row0, row0.withHome(SessionState.PASSAGE_READY, home(at, at)), "開通道");
            expect("checkedReady", row0.equals(journal.allFlushedSessions().get(sid)) && row0.home().crossed().isEmpty(), () -> "row=" + journalRow());
            return row0;
        }

        private record Offers(CandidatePolicySnapshot context, List<CandidateLedgerEntry> doors) {}

        /** 以當站為來源凍結的 context，以及推導出的前兩扇 {@link Row#kind} 的候選門（沿 {@code M7ExploreFixture.offers}；至多試 {@link #OFFER_KEYS} 個 key）。 */
        private Offers offers() {
            try {
                var saveRoot = server.getSavePath(WorldSavePath.ROOT);
                var entropy = CandidateEntropyState.loadOrCreate(saveRoot, true);
                var discovery = UniverseDiscoveryState.load(saveRoot);
                var source = new SourceFamilyRef.Catalog(entry.universeId(), DimensionRole.OVERWORLD);
                var context = M6CandidatePolicySelector.forProjectionDeparture(server).freeze(discovery.watermark(), entropy.entropyFingerprint(), source);
                var station = UniverseRegistryState.get(server).flushedRecords().get(entry.universeId()).generation();
                var settings = new SourceGenerationSnapshot(station.rootWorldSeed(), GenerationSettingsSnapshot.fromNbt(station.targetSettingsSnapshot()));
                var resolver = new CandidateResolver(entropy, Minecraft121SettingsLifecycle.registry(), () -> Minecraft121SettingsLifecycle.acquire(server));
                var pool = discovery.eligibleSnapshot(context.discoveryWatermark(), source);
                var doors = new ArrayList<CandidateLedgerEntry>();
                for (int index = 2; doors.size() < 2; index++) {
                    require(index < 2 + OFFER_KEYS, "M8_T13_FIXTURE：推不出兩扇 " + row.kind.getSimpleName() + " 的門（試了 " + OFFER_KEYS + " 個 key）");
                    var key = new DoorKey(sid, index, DoorKey.DoorWallSide.NEGATIVE_LATERAL);
                    var candidate = resolver.resolve(key, context, pool, () -> settings);
                    if (row.kind.isInstance(candidate)) doors.add(new CandidateLedgerEntry(key, candidate));
                }
                return new Offers(context, List.copyOf(doors));
            } catch (IOException failure) { throw new IllegalStateException("M8_T13_FIXTURE：讀 entropy 或 discovery 失敗：" + failure, failure); }
        }

        private static Home home(long committedAt, long openedAt) {
            return new Home(new Unselected(), committedAt, openedAt, openedAt < 0 ? -1 : openedAt + 1200, List.of(), List.of(), Optional.empty(), -1, new None(), Optional.empty());
        }

        private HomeSessionRecord restore(SessionRecoveryState journal, HomeSessionRecord from, HomeSessionRecord to, String what) {
            committed(journal.commitHomeRestore(server, from, to), what);
            return to;
        }

        private HomeSessionRecord forward(SessionRecoveryState journal, HomeSessionRecord from, HomeSessionRecord to, String what) {
            committed(journal.commitHomeRollForward(server, from, to), what);
            return to;
        }

        private static void committed(SessionRecoveryState.CommitResult result, String what) {
            if (!result.committed()) M5GameTestSupport.logFixtureCommitFailure("M8 T13 一般門 " + what, result);
            require(result.committed(), "M8_T13_FIXTURE：" + what + " 沒有 checked：" + result.status());
        }

        /**
         * 第 11 列（prep D9）：以正式維護入口的同一個呼叫拆除 A（{@code ChamberMaintenanceInteraction} 的創造模式拆除：{@code dismantleOrigin}＋{@code authorizedMutation}＋
         * {@code removeBlock}），不用反射。registry 的移除會標髒，下一次存檔落盤。旅程期間 [R3] 拒絕拆除，所以在造列之前做；重啟之後看到的仍是「registry 沒有 A、journal 有已選一般門的列」。
         */
        private void dismantleRoot() {
            var registry = ChamberRegistryState.get(server).registry();
            var pos = FRAME.controllerPos();
            boolean removed = new ChamberLifecycleService(registry).dismantleOrigin(root,
                    () -> ChamberProtectionService.get().authorizedMutation(overworld, pos, () -> overworld.removeBlock(pos, false)));
            expect("rootDismantled", removed && !registry.records().containsKey(chamber) && overworld.getBlockState(pos).isAir(),
                    () -> "removed=" + removed + " record=" + registry.records().get(chamber) + " block=" + overworld.getBlockState(pos));
        }

        // ---- crash phase：第 1～4 列（正式出發） ----

        /** SUPERPOSITION 就緒、候選已發佈 → 走廊基線 → 依列走到門前並點門。 */
        private void awaitCorridor() throws Exception {
            var journal = SessionRecoveryState.get(server);
            var pages = CorridorPageManager.forServer(server);
            var flushed = homeRow(journal.allFlushedSessions().get(sid));
            boolean ready = flushed != null && flushed.state() == SessionState.SUPERPOSITION && flushed.equals(journal.allSessions().get(sid))
                    && pages.hasReservation(sid) && pages.currentMappings(sid).epoch() >= 1 && overlayCleared(pages) && !pages.selectableDoors(sid).isEmpty()
                    && newDoors(flushed).size() >= 2 && ChunkSaveCheckpoint.ready(corridor(), leaseChunks(flushed)) && ChunkSaveCheckpoint.ready(b, chunkSet());
            if (!ready) {
                require(stepTicks <= STEP_TICKS, "corridorReady：" + STEP_TICKS + " 個 tick 內沒有就緒或沒有兩扇 NEW 門；row=" + journalRow());
                return;
            }
            // 走廊基線（沿 corridor 族 N-2）：走廊租約與 B 的世界 checkpoint，不存 playerdata；journal 已 checked，checkpoint 不改 journal。
            var before = fileSha(journalFile());
            ChunkSaveCheckpoint.save(server, Map.of(corridor(), leaseChunks(flushed), b, chunkSet()));
            expect("corridorReady", before.equals(fileSha(journalFile())) && flushed.equals(journal.allFlushedSessions().get(sid)), () -> "journal 變了：row=" + journalRow());
            var disk = M7HomeCorridorGameTests.diskRow(server, sid);
            expect("recordVersionThree", flushed.explore().isPresent() && !flushed.selected() && disk != null && disk.getInt("RecordVersion") == 3
                    && !flushed.explore().orElseThrow().candidateLedger().isEmpty(), () -> "row=" + brief(flushed) + " disk=" + disk);
            if (row == Row.OLD_UNSELECTED) {
                m7Cancel(journal, flushed);
                return;
            }
            var doors = newDoors(flushed);
            first = doors.get(0);
            second = doors.get(1);
            var p1 = connections.get(0).player();
            var p2 = connections.get(1).player();
            if (row == Row.HOME_SELECT_PENDING) walk(pages, p1, 11.5); else walk(pages, p1, approach(first));
            walk(pages, p2, approach(row == Row.HOME_SELECT_PENDING || row == Row.SELECTED_RETURNING ? first : second));
            for (var connection : connections) M5GameTestSupport.overlayKeys(connection);
            switch (row) {
                case SELECT_MOVED, SELECT_MOVED_SAVED -> moved(pages, journal, flushed);
                case HOME_SELECT_PENDING -> homePending(pages, journal);
                case SELECTED_RETURNING -> {
                    var result = click(p1, doorCell(pages, first));
                    var selected = homeRow(journal.allFlushedSessions().get(sid));
                    expect("generalSelected", result == ActionResult.SUCCESS && selected != null && selected.state() == SessionState.MEASURED && selected.selected()
                            && !selected.homeSelected() && selected.equals(journal.allSessions().get(sid)), () -> "click=" + result + " row=" + brief(selected));
                    expectedDestination = destinationText(selected.explore().orElseThrow().candidateLedger().getFirst().candidate());
                    // 選門提交的這個 tick 讓乙斷線（選定列斷線不轉 RETURNING；原版斷線時存下乙在走廊的 playerdata；沿 corridor 族 partial-returned）。
                    connections.get(1).disconnect();
                    connections.set(1, null);
                    expect("secondDisconnected", server.getPlayerManager().getPlayer(ids.get(1)) == null, () -> "乙還在線");
                    step = Step.AWAIT_RETURNING;
                    stepTicks = 0;
                }
                default -> throw new IllegalStateException("M8_T13_CORRIDOR_ROW：" + row);
            }
        }

        /** 第 1、2 列：P1 點 NEW 門時讀回故障（正式檔已是這次嘗試）→ pending 期間 P2 點另一扇被拒 →（第 2 列）原生存檔判出 EXACT_ATTEMPT、之後 checked 提交都失敗 → halt。 */
        private void moved(CorridorPageManager pages, SessionRecoveryState journal, HomeSessionRecord before) throws Exception {
            var p1 = connections.get(0);
            var p2 = connections.get(1);
            readbackArmed = true;
            var first0 = click(p1.player(), doorCell(pages, first));
            require(readbackFaults == 1 && !readbackArmed, "readbackFaulted：P1 點門沒有走到讀回故障：faults=" + readbackFaults + " click=" + first0);
            expect("readbackFaulted", diskAtFault != null, () -> "沒有記下讀回故障當下的磁碟列");
            var flushed = homeRow(journal.allFlushedSessions().get(sid));
            var pending = homeRow(journal.pendingSessions().get(sid));
            expect("selectNotConfirmed", first0 == ActionResult.FAIL && before.equals(flushed) && flushed.equals(journal.allSessions().get(sid))
                    && !journal.quarantinedSessions().contains(sid), () -> "click=" + first0 + " flushed=" + brief(flushed) + " current=" + brief(homeRow(journal.allSessions().get(sid))));
            expect("pendingIsAttempt", pending != null && pending.state() == SessionState.MEASURED && pending.selected() && !pending.homeSelected()
                    && pending.explore().orElseThrow().candidateLedger().size() == 1 && pending.explore().orElseThrow().candidateLedger().getFirst().doorKey().equals(first)
                    && pending.explore().orElseThrow().candidateSelection() instanceof CandidateSelection.Selected chosen && chosen.selectedBy().equals(ids.get(0)),
                    () -> "pending=" + brief(pending));
            expect("diskIsAttempt", "MEASURED".equals(diskAtFault.get("state")) && Boolean.TRUE.equals(diskAtFault.get("selected"))
                    && Objects.equals(diskAtFault.get("recordVersion"), 3), () -> "disk=" + diskAtFault);
            var told1 = M5GameTestSupport.overlayKeys(p1);
            expect("firstToldSelectFailed", told1.equals(List.of("message.quantumchamber.m8.select_failed")), () -> "P1 hud=" + told1);
            expectedDestination = destinationText(pending.explore().orElseThrow().candidateLedger().getFirst().candidate());
            window.put("expectedReopenRow", String.valueOf(pending));
            otherRejected(pages, journal, before, pending, second);
            if (row == Row.SELECT_MOVED_SAVED) {
                // 下一次原生存檔（等同 /save-all）：reconcilePending 讀到磁碟就是這次嘗試 → JOURNAL_PENDING_EXACT_ATTEMPT_RESTART_REQUIRED，pendingRestartRequired 為真，本 instance 停寫。
                int errors = nativeErrors().size();
                require(server.save(false, true, true), "M8_T13：原生存檔沒有執行");
                var after = nativeErrors();
                record(NATIVE_SAVE, after.size() - errors);
                expect("nativeSaveExactAttempt", after.size() == errors + 1 && chain(after.getLast().thrown()).contains("JOURNAL_PENDING_EXACT_ATTEMPT_RESTART_REQUIRED"),
                        () -> "errors=" + after.stream().map(LogCapture.Entry::message).toList());
                expect("restartRequired", restartRequired(), () -> "pendingRestartRequired 不是真");
                // 之後的 checked 提交都失敗：P2 再點一次被拒、不寫出；再存一次檔也不寫（同一類的 ERROR 去重，不再多記）。
                var journalAfterSave = fileSha(journalFile());
                var again = click(p2.player(), doorCell(pages, second));
                var told3 = M5GameTestSupport.overlayKeys(p2);
                require(server.save(false, true, true), "M8_T13：原生存檔沒有執行");
                expect("laterCommitFails", again == ActionResult.FAIL && told3.equals(List.of("message.quantumchamber.m8.select_failed"))
                        && journalAfterSave.equals(fileSha(journalFile())) && restartRequired() && nativeErrors().size() == after.size(),
                        () -> "click=" + again + " hud=" + told3 + " errors=" + nativeErrors().size());
            }
            cut(null);
        }

        /**
         * pending 期間另一位參與者點一般門：被拒（REJECTED，spec 7.4 情況二第 2 點；HOME 門與一般門都包含在內）、不寫出、pending 不變。WARN 的去重鍵含狀態
         * （SSM.warnHome），所以與點門者那一次的 RESTORED 各記一則（prep D10：走的若是「列不可選、靜默 FAIL」就停下回報，不放寬）。
         */
        private void otherRejected(CorridorPageManager pages, SessionRecoveryState journal, HomeSessionRecord before, HomeSessionRecord pending, DoorKey door) throws Exception {
            var p2 = connections.get(1);
            M5GameTestSupport.overlayKeys(p2);
            var journalBefore = fileSha(journalFile());
            int readbacksBefore = readbacks;
            var result = click(p2.player(), doorCell(pages, door));
            var told = M5GameTestSupport.overlayKeys(p2);
            var rejected = logs.matching(org.apache.logging.log4j.Level.WARN, "一般門選門的寫出未確認（REJECTED）", sid.toString());
            window.put("otherClick", Map.of("result", String.valueOf(result), "hud", told, "rejectedWarnings", rejected.size()));
            expect("otherRejected", result == ActionResult.FAIL && told.equals(List.of("message.quantumchamber.m8.select_failed")) && rejected.size() == 1
                    && journalBefore.equals(fileSha(journalFile())) && readbacks == readbacksBefore && pending.equals(homeRow(journal.pendingSessions().get(sid)))
                    && before.equals(homeRow(journal.allFlushedSessions().get(sid))), () -> "click=" + result + " hud=" + told + " warnings=" + rejected.size());
        }

        /**
         * 第 3 列（prep D2：V16 的「HOME 選擇邊未確認」）：P1 點 HOME 門受理（A 的 SELECT_CHECK 票已借、還沒 FULL，HOME 占住）；占住期間 P2 點一般門看到已有人在選、P1 點一般門看到
         * 檢查中，journal 都沒寫。武裝讀回故障，等票 FULL 之後 SSM 寫出 HOME 選擇邊（{@link #awaitHomeFault}）。
         */
        private void homePending(CorridorPageManager pages, SessionRecoveryState journal) throws Exception {
            var p1 = connections.get(0);
            var p2 = connections.get(1);
            var before = homeRow(journal.allFlushedSessions().get(sid));
            var journalBefore = fileSha(journalFile());
            var accepted = click(p1.player(), homeDoorCell(pages, before));
            expect("homeSelectAccepted", accepted == ActionResult.CONSUME && rootLeasePresent() && gate().homeSelectHolder(server, sid).equals(Optional.of(ids.get(0))),
                    () -> "click=" + accepted + " root=" + rootLeasePresent() + " holder=" + gate().homeSelectHolder(server, sid));
            var other = click(p2.player(), doorCell(pages, first));
            var told2 = M5GameTestSupport.overlayKeys(p2);
            expect("otherToldHomeSelecting", other == ActionResult.FAIL && told2.equals(List.of("message.quantumchamber.m8.home_selecting")), () -> "click=" + other + " hud=" + told2);
            M5GameTestSupport.overlayKeys(p1);
            var self = click(p1.player(), doorCell(pages, second));
            var told1 = M5GameTestSupport.overlayKeys(p1);
            expect("holderToldChecking", self == ActionResult.FAIL && told1.equals(List.of("message.quantumchamber.m7.checking_root")), () -> "click=" + self + " hud=" + told1);
            var flushed = homeRow(journal.allFlushedSessions().get(sid));
            expect("journalUnchangedByClicks", journalBefore.equals(fileSha(journalFile())) && before.equals(flushed) && flushed.equals(journal.allSessions().get(sid))
                    && journal.pendingSessions().isEmpty() && !flushed.selected(), () -> "row=" + brief(flushed) + " pending=" + journal.pendingSessions().keySet());
            window.put("beforeHomeEdge", String.valueOf(before));
            readbackArmed = true;
            step = Step.AWAIT_HOME_FAULT;
            stepTicks = 0;
        }

        /**
         * 第 3 列：SELECT_CHECK 票 FULL 的那個 SSM tick 寫出 HOME 選擇邊（RecordVersion 3→2、拿掉 Explore），原子替換之後讀回故障（{@link #corridor}），pending 保留、提交回報
         * RESTORED，P1 收到 m7.select_failed、占住結束。本 END tick 核對 halt 當下的狀態，pending 期間 P2 點一般門被拒，halt。
         */
        private void awaitHomeFault() throws Exception {
            if (readbackFaults == 0) {
                require(stepTicks <= READY_TICKS, "readbackFaulted：" + READY_TICKS + " 個 tick 內 HOME 選擇邊沒有寫出；holder=" + gate().homeSelectHolder(server, sid)
                        + " root=" + rootLeasePresent() + " row=" + journalRow());
                return;
            }
            var journal = SessionRecoveryState.get(server);
            var pages = CorridorPageManager.forServer(server);
            expect("readbackFaulted", readbackFaults == 1 && !readbackArmed && diskAtFault != null, () -> "faults=" + readbackFaults);
            var flushed = homeRow(journal.allFlushedSessions().get(sid));
            var pending = homeRow(journal.pendingSessions().get(sid));
            // flushed 仍是未選定的 SUPERPOSITION（RecordVersion 3）：候選追加照常 checked（走路時 ledger 會變長），所以不和點門時記下的列逐字比對（階段二 S3 實測）。
            expect("selectNotConfirmed", flushed != null && flushed.state() == SessionState.SUPERPOSITION && flushed.explore().isPresent() && !flushed.selected()
                    && flushed.equals(journal.allSessions().get(sid)) && !journal.quarantinedSessions().contains(sid),
                    () -> "flushed=" + brief(flushed) + " current=" + brief(homeRow(journal.allSessions().get(sid))));
            expect("pendingIsHomeEdge", pending != null && pending.state() == SessionState.MEASURED && pending.homeSelected() && pending.explore().isEmpty()
                    && pending.home().selection() instanceof HomeSessionRecord.Selected chosen && chosen.selectedBy().equals(ids.get(0)), () -> "pending=" + brief(pending));
            expect("diskIsHomeEdge", "MEASURED".equals(diskAtFault.get("state")) && Objects.equals(diskAtFault.get("recordVersion"), 2)
                    && Objects.equals(diskAtFault.get("travelCapabilityVersion"), 1) && Boolean.FALSE.equals(diskAtFault.get("explore")) && "HOME".equals(diskAtFault.get("homeSelection")),
                    () -> "disk=" + diskAtFault);
            // P1 的 HUD：選門失敗恰一則；之前可能還有 SSM 第一次看到票未 FULL 時的「正在檢查原艙…」。
            var told1 = M5GameTestSupport.overlayKeys(connections.get(0));
            expect("firstToldSelectFailed", told1.stream().filter("message.quantumchamber.m7.select_failed"::equals).count() == 1
                    && told1.stream().allMatch(key -> key.equals("message.quantumchamber.m7.select_failed") || key.equals("message.quantumchamber.m7.checking_root")),
                    () -> "P1 hud=" + told1);
            expect("occupancyReleased", gate().homeSelectHolder(server, sid).isEmpty() && !rootLeasePresent(),
                    () -> "holder=" + gate().homeSelectHolder(server, sid) + " root=" + rootLeasePresent());
            window.put("expectedReopenRow", String.valueOf(pending));
            otherRejected(pages, journal, flushed, pending, first);
            cut(null);
        }

        /**
         * 第 13 列（D5(ii)，V17 (c) 的原生替代；SDD t13/d5ii-design.md）：journal 的提交邊不允許未選定的列拿掉 Explore（RecordVersion 3→2），所以先記下正式出發的租約與參與者，
         * 以正式取消（{@code returnToOrigin}）收掉這一趟，再於同一座艙以正式 journal 入口造 M7 格式（8 參數建構子）的未選定 SUPERPOSITION（{@link #awaitM7Released}）。
         */
        private void m7Cancel(SessionRecoveryState journal, HomeSessionRecord flushed) {
            m7Leases = List.copyOf(flushed.spaceLeases());
            m7Source = flushed.participants().getFirst();
            m7Spot = connections.get(0).player().getPos();
            window.put("departedSid", sid.toString());
            boolean done = gate().returnToOrigin(b, bController);
            var returning = homeRow(journal.allFlushedSessions().get(sid));
            expect("cancelAccepted", !done && returning != null && returning.state() == SessionState.RETURNING && !m7Leases.isEmpty(), () -> "done=" + done + " row=" + brief(returning));
            step = Step.AWAIT_M7_RELEASED;
            stepTicks = 0;
        }

        /** 第 13 列：取消收尾（列移除、艙不再 busy、參與者回到 B）之後造 M7 列，參與者回到走廊原位，存 playerdata 與走廊、B 的 checkpoint，halt。 */
        private void awaitM7Released() throws Exception {
            var journal = SessionRecoveryState.get(server);
            var player = connections.get(0).player();
            if (journal.allSessions().containsKey(sid) || gate().globalChamberBusy(server, chamber) || !inB(player)) {
                require(stepTicks <= STEP_TICKS, "m7Released：" + STEP_TICKS + " 個 tick 內取消沒有收尾；row=" + journalRow() + " pose=" + pose(player));
                return;
            }
            sid = UUID.randomUUID();
            setup().put("sid", sid.toString());
            var people = List.of(new Participant(m7Source.playerUuid(), m7Source.sourcePosition(), m7Source.sourceVelocity(), m7Source.yaw(), m7Source.pitch(),
                    m7Source.quantumStateSnapshot(), false));
            var arming = new HomeSessionRecord(sid, chamber, root, entry, people, m7Leases, SessionState.ARMING, home(-1, -1));
            expect("provisionalClaimed", gate().claimProvisional(server, chamber, sid), () -> "先占失敗");
            committed(journal.admitHome(server, arming), "M7 入場");
            require(gate().finishProvisional(server, chamber, sid), "M8_T13_FIXTURE：M7 入場之後釋放暫占");
            var m7 = restore(journal, arming, arming.withState(SessionState.SUPERPOSITION), "M7 SUPERPOSITION");
            require(new SessionTransferService().move(player, corridor(), m7Spot, Vec3d.ZERO, 0, 0), "M8_T13_FIXTURE：參與者回到走廊");
            player.setVelocity(Vec3d.ZERO);
            try { connections.get(0).confirmTeleport(); }
            catch (IllegalStateException none) { /* 沒有待確認的原生傳送封包 */ }
            var disk = diskFacts();
            expect("m7FormatRow", m7.equals(journal.allFlushedSessions().get(sid)) && m7.explore().isEmpty() && !m7.selected() && Objects.equals(disk.get("recordVersion"), 2)
                    && Objects.equals(disk.get("travelCapabilityVersion"), 1) && Boolean.FALSE.equals(disk.get("explore")) && "UNSELECTED".equals(disk.get("homeSelection")),
                    () -> "row=" + brief(m7) + " disk=" + disk);
            server.getPlayerManager().saveAllPlayerData();
            ChunkSaveCheckpoint.save(server, Map.of(corridor(), leaseChunks(m7), b, chunkSet()));
            cut(null);
        }

        /** 第 4 列：HomePassage live 提交 COLLAPSING、返還引擎送 P1 回 B（兩件事誰先不固定）；P2 仍在走廊（離線）、租約仍在時 halt。 */
        private void awaitReturning() throws Exception {
            var journal = SessionRecoveryState.get(server);
            var flushed = homeRow(journal.allFlushedSessions().get(sid));
            var p1 = connections.get(0).player();
            boolean ready = flushed != null && flushed.state() == SessionState.COLLAPSING && flushed.equals(journal.allSessions().get(sid)) && returnedCount(flushed) == 1
                    && !flushed.spaceLeases().isEmpty() && inB(p1);
            if (!ready) {
                require(stepTicks <= STEP_TICKS, "firstReturnedInB：" + STEP_TICKS + " 個 tick 內沒有走到 COLLAPSING＋一人返還；row=" + journalRow() + " pose=" + pose(p1));
                return;
            }
            expect("committedLive", destinationText(flushed.explore().orElseThrow().destination()).equals(expectedDestination), () -> "row=" + brief(flushed));
            expect("firstReturnedInB", flushed.participants().stream().anyMatch(person -> person.playerUuid().equals(ids.get(0)) && person.returned()), () -> "row=" + brief(flushed));
            cut(null);
        }

        // ---- crash phase：第 9、10 列（READY 的 fixture） ----

        /** HomePassage 套上 passable 膜之後：第 9 列存檔、halt；第 10 列 arm 當站權威讀不到，等 HomePassage 封存（cut 在 {@link #transfer}）。 */
        private void awaitPassable() throws Exception {
            var journal = SessionRecoveryState.get(server);
            var flushed = homeRow(journal.allFlushedSessions().get(sid));
            if (flushed == null || flushed.state() != SessionState.PASSAGE_READY || !PASSABLE_DOOR.equals(doorSummary(b))) {
                require(stepTicks <= READY_TICKS, "passableApplied：" + READY_TICKS + " 個 tick 內 B 門沒有套上 passable 膜；row=" + journalRow() + " door=" + doorSummary(b));
                return;
            }
            if (row == Row.READY_RESTART) {
                checkpoint();
                expect("passableSaved", PASSABLE_DOOR.equals(doorSummary(b)) && flushed.equals(journal.allFlushedSessions().get(sid)), () -> "door=" + doorSummary(b));
                expect("noCrossed", flushed.home().crossed().isEmpty() && inB(connections.get(0).player()), () -> "row=" + brief(flushed));
                cut(null);
                return;
            }
            M7HomeDoorGameTests.EntryAuthorityFault.armForProbe(entry, HomeEndpointAuthority.EntryStatus.AUTHORITY_UNREADABLE);
            expect("authorityUnreadableArmed", M7HomeDoorGameTests.EntryAuthorityFault.armed(entry) == HomeEndpointAuthority.EntryStatus.AUTHORITY_UNREADABLE,
                    () -> "arm 沒有生效");
            step = Step.AWAIT_CUT;
            stepTicks = 0;
        }

        /**
         * 第 6 列主案（SDD t13/design.md 2.6）：checkpoint 窗口武裝故障之後的 END tick。移除的寫出被導向過（hits≥1），journal 檔與武裝當下相同、列仍是 COLLAPSING SOURCE、B 門是
         * 一般開門，就解除故障、halt：磁碟上是「門已開、checkpoint 已做、列還在」。T12 的移除失敗回 RESTORED 或 QUARANTINED、記退避；T13 實測 END tick 時 journal 檔與武裝當下相同、
         * 列仍在（同一個 tick 內是否重試沒有另外量測：重試也會被同一個故障導向，不影響 halt 當下的磁碟）。T14 Step 0（T13 審查 M-5）：先試以 StackWalker 認呼叫者，
         * 不可行——flush 探針只在 {@code SessionRecoveryState.flush} 開頭，checkpoint 的原生存檔（{@code SessionRecoveryState.save(File,…)}）不經過它，呼叫鏈判定恆為假；
         * 改用備案：武裝期間每一次 journal flush 記下是不是本 SID 的移除與當下的故障命中數，halt 前核「全部是移除、故障命中的增量恰等於移除 flush 的次數、原生存檔的 ERROR
         * 數與武裝當下相同」（{@code removeWriteFaulted}）：checkpoint 本身的寫出若撞到故障，命中數會多於移除 flush 的次數，ERROR 數也會變。
         */
        private void awaitSourceFault() {
            if (sourceFault.hits() == 0) {
                require(stepTicks <= READY_TICKS, "removeFaulted：" + READY_TICKS + " 個 tick 內移除的寫出沒有被導向；row=" + journalRow() + " door=" + doorSummary(b));
                return;
            }
            var journal = SessionRecoveryState.get(server);
            var flushed = homeRow(journal.allFlushedSessions().get(sid));
            record(SOURCE_REMOVE_FAULT, sourceFault.hits());
            window.put("sourceFaultHits", sourceFault.hits());
            expect("removeFaulted", flushed != null && flushed.state() == SessionState.COLLAPSING && flushed.explore().orElseThrow().destination() instanceof Destination.Source
                    && journalAtArm.equals(fileSha(journalFile())) && OPEN_DOOR.equals(doorSummary(b)),
                    () -> "row=" + brief(flushed) + " journal " + journalAtArm + "→" + fileSha(journalFile()) + " door=" + doorSummary(b));
            M5TestHooks.FLUSH_PROBE.remove(flushProbe);
            window.put("faultFlushes", List.copyOf(faultFlushes));
            expect("removeWriteFaulted", !faultFlushes.isEmpty() && faultFlushes.stream().allMatch(flush -> Boolean.TRUE.equals(flush.get("removal")))
                    && sourceFault.hits() - hitsAtArm == faultFlushes.size() && nativeErrors().size() == nativeErrorsAtArm,
                    () -> "flushes=" + faultFlushes + " hits " + hitsAtArm + "→" + sourceFault.hits() + " nativeErrors " + nativeErrorsAtArm + "→" + nativeErrors().size());
            sourceFault.close();
            cut(null);
        }

        // ---- crash phase：cut 與 halt ----

        /** M5 的 crash 窗口（第 6、7、8 列）：條件成立的第一次以 WINDOW 式在 hook 內取證、halt（沿 M5 collapse probe）。 */
        private void arm(M5TestHooks.CrashWindow at, java.util.function.Predicate<Object> condition) {
            crashPoint = new M5TestHooks.CrashPoint(at, condition, (detail, hit) -> onWindow(at, detail));
            M5TestHooks.CRASH_POINT.install(crashPoint, null);
            step = Step.AWAIT_CUT;
            stepTicks = 0;
        }

        private void onWindow(M5TestHooks.CrashWindow at, Object detail) {
            if (!server.isOnThread() || cutHits > 0 || sourceFault != null) return;
            try {
                record(at == M5TestHooks.CrashWindow.DISCOVERY_APPENDED ? DISCOVERY : CHECKPOINT, M7HomeClosurePhases.describe(detail));
                var flushed = homeRow(SessionRecoveryState.get(server).allFlushedSessions().get(sid));
                switch (row) {
                    case SOURCE_AFTER_DOOR -> {
                        expect("doorChangedAtCut", OPEN_DOOR.equals(doorSummary(b)), () -> "B 門=" + doorSummary(b));
                        expect("notRemovedAtCut", flushed != null && flushed.state() == SessionState.COLLAPSING, () -> "row=" + brief(flushed));
                        expect("noLatchNoReceipt", !bController.rearmRequiresPlayerClose() && receiptFiles().isEmpty(), () -> "latch=" + bController.rearmRequiresPlayerClose());
                        if (SOURCE_CUT_AFTER_CHECKPOINT) {
                            // 主案：這一次 checkpoint 照常執行（journal 已 checked、不 dirty，原生存檔的 journal 那一段直接 return，不會碰到故障），接著移除的 checked 寫出被導向
                            // 而失敗（possiblyMoved，正式檔不動）；本 tick 的 END 確認之後 halt（awaitSourceFault）。
                            journalAtArm = fileSha(journalFile());
                            sourceFault = M7NativeSaveFault.arm(journalFile());
                            expect("removeFaultArmed", sourceFault.hits() == 0, () -> "hits=" + sourceFault.hits());
                            nativeErrorsAtArm = nativeErrors().size();
                            hitsAtArm = sourceFault.hits();
                            // 探針在 production 的 flush 開頭被呼叫：任何例外都只記下，絕不丟回 production（審查 M-2）。
                            flushProbe = state -> {
                                var flush = new LinkedHashMap<String, Object>();
                                try {
                                    flush.put("removal", state.allFlushedSessions().containsKey(sid) && !state.allSessions().containsKey(sid));
                                    flush.put("hitsBefore", sourceFault.hits());
                                    flush.put("serverTick", server.getTicks());
                                } catch (RuntimeException | Error failure) { flush.put("probeError", failure.toString()); }
                                faultFlushes.add(flush);
                            };
                            M5TestHooks.FLUSH_PROBE.install(flushProbe, null);
                            step = Step.AWAIT_SOURCE_FAULT;
                            stepTicks = 0;
                            return;
                        }
                    }
                    case AFTER_MATERIALIZE -> {
                        var id = destinationId();
                        var found = discovery(id);
                        expect("discoveryAppendedAtCut", found.size() == 1 && found.getFirst().firstObserver().equals(Optional.of(ids.getFirst())), () -> "discovery=" + found);
                        expect("catalogActiveAtCut", UniverseRegistryState.get(server).flushedRecords().containsKey(id), () -> "catalog 沒有 C");
                        expect("worldMaterializedAtCut", server.getWorld(destinationKey()) != null, () -> "C 沒有物化");
                        expect("noProjectionAtCut", "ABSENT".equals(projection(id)), () -> "projection=" + projection(id));
                    }
                    case BEFORE_COMPLETE -> {
                        expect("projectionPendingAtCut", "PENDING".equals(projection(destinationId())), () -> "projection=" + projection(destinationId()));
                        expect("membraneAtCut", SEALED_MEMBRANE.equals(doorSummary(b)), () -> "B 門=" + doorSummary(b));
                        expect("notReadyAtCut", flushed != null && flushed.state() == SessionState.COLLAPSING && flushed.home().passageOpenedAtGameTime() == -1, () -> "row=" + brief(flushed));
                    }
                    default -> throw new IllegalStateException("M8_T13_WINDOW_ROW：" + row);
                }
            } catch (Exception | Error failure) {
                failures.add("window：" + failure);
                LOGGER.error("M7 explore probe：crash 窗口的取證失敗", failure);
            }
            cut(detail);
        }

        /** cut：核 {@code cutReached}、取 halt 當下的狀態，halt。 */
        private void cut(Object detail) {
            expect("cutReached", true, () -> "");
            cutHits++;
            halt(detail);
        }

        /** crash：只有乾淨的 halt（第一次 hit、沒有失敗、停服尚未開始、事件序列恰為預定）以 77 結束；否則 HALT_REFUSED、78（沿 transfer 族）。 */
        private void halt(Object detail) {
            var refused = new ArrayList<String>();
            if (cutHits != 1) refused.add("hit=" + cutHits);
            if (!failures.isEmpty()) refused.add("failures=" + failures);
            if (stoppingSeen) refused.add("stoppingSeen：停服已開始，不是 crash");
            if (!eventNames().equals(row.crashEvents)) refused.add("events=" + eventNames() + " expected=" + row.crashEvents);
            int exit = refused.isEmpty() ? HALT_EXIT : HALT_FAILED_EXIT;
            try {
                var halt = new LinkedHashMap<String, Object>(proof);
                halt.put("status", refused.isEmpty() ? "HALT" : "HALT_REFUSED");
                halt.put("refused", refused);
                halt.put("hit", cutHits);
                halt.put("crashPointFailure", crashPoint == null || crashPoint.failure() == null ? "none" : crashPoint.failure().toString());
                halt.put("ending", "HALT");
                halt.put("events", events);
                halt.put("observed", observed);
                halt.put("window", window);
                halt.put("detail", M7HomeClosurePhases.describe(detail));
                halt.put("atHalt", haltSnapshot());
                halt.put("expectedLogin", poses());
                halt.put("haltServerTick", server.getTicks());
                halt.put("haltTimeUtc", Instant.now().toString());
                writeDurably(config.evidence().resolve("halt.json"), JSON.toJson(halt));
            } catch (Exception | Error failure) {
                LOGGER.error("M7 explore probe：halt receipt 寫不出來", failure);
                exit = HALT_FAILED_EXIT;
            }
            if (exit != HALT_EXIT) LOGGER.error("M7 explore probe：不是乾淨的 halt（{}），以 {} 結束", refused, exit);
            Runtime.getRuntime().halt(exit);
        }

        private Map<String, Object> haltSnapshot() {
            var s = new LinkedHashMap<String, Object>();
            var journal = SessionRecoveryState.get(server);
            var flushed = homeRow(journal.allFlushedSessions().get(sid));
            s.put("current", rowFacts(journal.allSessions().get(sid)));
            s.put("flushed", rowFacts(flushed));
            s.put("pending", rowFacts(journal.pendingSessions().get(sid)));
            s.put("disk", diskFacts());
            s.put("rollForwardPending", journal.rollForwardPending(sid));
            s.put("quarantined", journal.quarantinedSessions().contains(sid));
            s.put("restartRequired", restartRequired());
            s.put("journalSha256", fileSha(journalFile()));
            s.put("registrySha256", fileSha(registryFile()));
            s.put("authorities", authorityFiles());
            s.put("receipts", receiptFiles());
            s.put("rootTicket", rootLeasePresent());
            s.put("holder", gate().homeSelectHolder(server, sid).map(UUID::toString).orElse("NONE"));
            s.put("rootRecord", ChamberRegistryState.get(server).registry().records().containsKey(chamber) ? "PRESENT" : "ABSENT");
            s.put("bDoor", doorSummary(b));
            s.put("busy", gate().globalChamberBusy(server, chamber));
            s.put("projection", expectedDestination != null && expectedDestination.startsWith("UNIVERSE:") ? projection(destinationId()) : "NONE");
            s.put("expectedDestination", expectedDestination == null ? "NONE" : expectedDestination);
            s.put("expectedReopenRow", window.containsKey("expectedReopenRow") ? window.get("expectedReopenRow") : String.valueOf(flushed));
            s.put("sourceFaultHits", sourceFault == null ? 0 : sourceFault.hits());
            s.put("gameTime", Long.toString(overworld.getTime()));
            return s;
        }

        // ---- 通知：讀回、HomePassage、終局 owner ----

        /**
         * {@code journal-readback}（{@code mixin.M7HomeCorridorWindowMixin}，每次 journal 存檔的讀回之前）：不錄。只在第 1～3 列已武裝、pending 是本 SID 選定的 MEASURED
         * （第 1、2 列是一般門、第 3 列是 HOME）時記下磁碟上的列，丟出受控例外（設計稿 1.1：mixin 不吞例外，{@code SessionRecoveryState.save} 的 READBACK 階段把它當讀回失敗，pending 保留）。
         */
        @Override public void corridor(String name, UUID session, Object detail) {
            if (server == null || !server.isOnThread() || !READBACK.equals(name)) return;
            readbacks++;
            if (!crashPhase() || !readbackArmed || sid == null) return;
            var pending = homeRow(SessionRecoveryState.get(server).pendingSessions().get(sid));
            // 第 1、2 列等一般門的選擇（RecordVersion 3、Explore SELECTED），第 3 列等 HOME 選擇邊（RecordVersion 2、沒有 Explore）；其他寫出（候選追加、autosave）照常。
            boolean homeEdge = row == Row.HOME_SELECT_PENDING;
            if (pending == null || pending.state() != SessionState.MEASURED || !pending.selected() || pending.homeSelected() != homeEdge) return;
            readbackArmed = false;
            readbackFaults++;
            diskAtFault = diskFacts();
            record(READBACK_FAULT, String.valueOf(detail));
            throw new IllegalStateException(READBACK_FAULT_TEXT);
        }

        /** HomePassage 的錄製事件與 cut（{@code mixin.M7HomeTransferWindowMixin}）：只收本 SID 的 {@code ready-committed}（checked 已是 PASSAGE_READY 的那一次）與 {@code sealed-unreadable}。 */
        @Override public void transfer(String name, UUID session, Object detail) {
            if (server == null || !server.isOnThread()) { failures.add("transferEventOffThread：" + name); return; }
            if (sid == null || !sid.equals(session)) return;
            try {
                if (READY.equals(name)) {
                    var journal = SessionRecoveryState.get(server);
                    var flushed = homeRow(journal.allFlushedSessions().get(sid));
                    if (flushed == null || flushed.state() != SessionState.PASSAGE_READY || !flushed.equals(journal.allSessions().get(sid)) || eventNames().contains(READY)) return;
                    record(READY, flushed.state().name());
                    return;
                }
                if (!SEALED_UNREADABLE.equals(name)) return;
                record(SEALED_UNREADABLE, detail instanceof HomeSessionRecord h ? h.state().name() : String.valueOf(detail));
                if (!crashPhase() || row != Row.READY_UNREADABLE) return;
                var journal = SessionRecoveryState.get(server);
                var flushed = homeRow(journal.allFlushedSessions().get(sid));
                expect("sealedUnreadableChecked", flushed != null && flushed.state() == SessionState.SEALED && flushed.equals(journal.allSessions().get(sid))
                        && flushed.explore().orElseThrow().sealedReason().equals(Optional.of(ExploreSeal.AUTHORITY_UNREADABLE)) && flushed.home().sealedReason().isEmpty()
                        && flushed.home().passageOpenedAtGameTime() >= 0, () -> "row=" + brief(flushed));
                expect("bDoorClosedAtCut", CLOSED_DOOR.equals(doorSummary(b)), () -> "B 門=" + doorSummary(b));
                checkpoint();
                cut(detail);
            } catch (Exception | Error failure) {
                failures.add("transferEvent：" + name + "：" + failure);
                LOGGER.error("M7 explore probe：transfer 事件處理失敗 {}", name, failure);
                if (crashPhase()) cut(detail); else stop();
            }
        }

        /** 回程終局 owner 的 13 個 cut 與收據事件：照名稱錄（只在 reopen；crash 出現就是失敗）。 */
        @Override public void reached(String name, UUID session, Object detail) {
            if (server == null || !server.isOnThread()) { failures.add("eventOffThread：" + name); return; }
            try {
                record(name, M7HomeClosurePhases.describe(detail));
                if (sid == null || !sid.equals(session)) failures.add("foreignSession：" + name + " session=" + session);
                if (crashPhase()) failures.add("closeEventInCrash：" + name);
            } catch (RuntimeException | Error failure) {
                failures.add("eventRecord：" + name + "：" + failure);
                LOGGER.error("M7 explore probe：事件記錄失敗 {}", name, failure);
            }
        }

        private void record(String name, Object detail) {
            var record = new LinkedHashMap<String, Object>();
            record.put("event", name);
            record.put("serverTick", server.getTicks());
            record.put("gameTime", overworld.getTime());
            record.put("detail", String.valueOf(detail));
            record.put("homeSourceTicket", sid != null && homeTicket() != null);
            events.add(record);
        }

        // ---- reopen phase ----

        private void setupReopen() throws Exception {
            require(crash != null, "M7_HOME_CRASH_RECEIPT_MISSING");
            expect("crashReceiptMatches", "HALT".equals(text(crash, "status")) && "crash".equals(text(crash, "phase")) && row.rowName().equals(text(crash, "row"))
                    && config.nonce().equals(text(crash, "nonce")) && !config.startupNonce().equals(text(crash, "startupNonce"))
                    && crash.getAsJsonArray("refused").isEmpty() && crash.get("hit").getAsInt() == 1, () -> "status=" + text(crash, "status") + " phase="
                    + text(crash, "phase") + " row=" + text(crash, "row") + " hit=" + crash.get("hit") + " refused=" + crash.getAsJsonArray("refused").size());
            var setup = crash.getAsJsonObject("setup");
            var atHalt = crash.getAsJsonObject("atHalt");
            proof.put("setup", JSON.fromJson(setup, Map.class));
            expect("journalBytesFromCrash", Objects.equals(startFiles.get("journalSha256"), text(atHalt, "journalSha256")),
                    () -> startFiles.get("journalSha256") + " vs " + text(atHalt, "journalSha256"));
            b = server.getWorld(RegistryKey.of(RegistryKeys.WORLD, Identifier.of(text(setup, "entryWorld"))));
            expect("bMaterializedAtStart", b != null, () -> "B 世界不存在：" + text(setup, "entryWorld"));
            entry = new EntryEndpoint(chamber, UniverseId.of(UUID.fromString(text(setup, "universe"))), b.getRegistryKey().getValue(), DimensionRole.OVERWORLD,
                    FRAME.controllerPos(), FRAME.outwardFacing(), ChamberInstanceKind.PROJECTION);
            root = new ChamberOriginAuthority(chamber, World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, FRAME.controllerPos(), FRAME.outwardFacing(),
                    ChamberInstanceKind.ORIGIN);
            var journal = SessionRecoveryState.get(server);
            var flushed = homeRow(journal.allFlushedSessions().get(sid));
            var expected = text(atHalt, "expectedReopenRow");
            expect("journalRowFromCrash", flushed != null && flushed.equals(journal.allSessions().get(sid)) && expected.equals(String.valueOf(flushed)),
                    () -> "flushed=" + brief(flushed) + " expected（前 300 字，共 " + expected.length() + " 字）=" + expected.substring(0, Math.min(300, expected.length())));
            expect("busyAtStart", gate().globalChamberBusy(server, chamber), () -> "開服時艙不 busy");
            var start = new LinkedHashMap<String, Object>();
            start.put("row", rowFacts(flushed));
            start.put("bLoaded", bAnyLoaded());
            start.put("homeSourceTicket", homeTicket() != null);
            start.put("holder", gate().homeSelectHolder(server, sid).map(UUID::toString).orElse("NONE"));
            start.put("projection", expectedDestination.startsWith("UNIVERSE:") ? projection(destinationId()) : "NONE");
            start.put("rootRecord", ChamberRegistryState.get(server).registry().records().containsKey(chamber) ? "PRESENT" : "ABSENT");
            start.put("gameTime", Long.toString(overworld.getTime()));
            proof.put("start", start);
            switch (row) {
                case SELECT_MOVED, SELECT_MOVED_SAVED -> expect("selectionFromDisk", flushed.state() == SessionState.MEASURED && flushed.selected() && !flushed.homeSelected()
                        && flushed.explore().orElseThrow().candidateLedger().size() == 1 && flushed.explore().orElseThrow().candidateSelection() instanceof CandidateSelection.Selected s
                        && s.selectedBy().equals(ids.get(0)), () -> "row=" + brief(flushed));
                case HOME_SELECT_PENDING -> {
                    // strict 載入磁碟上的 HOME 選擇邊：RecordVersion 2、沒有 Explore、選 HOME 的人是 P1，租約還在（返還之前）。
                    var disk = diskFacts();
                    start.put("disk", disk);
                    expect("homeSelectionFromDisk", flushed.state() == SessionState.MEASURED && flushed.homeSelected() && flushed.explore().isEmpty()
                            && flushed.home().selection() instanceof HomeSessionRecord.Selected s && s.selectedBy().equals(ids.get(0)) && !flushed.spaceLeases().isEmpty()
                            && Objects.equals(disk.get("recordVersion"), 2) && Boolean.FALSE.equals(disk.get("explore")), () -> "row=" + brief(flushed) + " disk=" + disk);
                }
                case SELECTED_DORMANT -> expect("noTicketAtStart", homeTicket() == null && flushed.state() == SessionState.MEASURED, () -> "start=" + start);
                case SOURCE_AFTER_DOOR -> expect("bNotLoadedAtStart", !bAnyLoaded(), () -> "開服時 B 的 home chunks 已有載入：" + homeChunks);
                case BEFORE_COMPLETE -> expect("pendingFromDisk", "PENDING".equals(start.get("projection")), () -> "start=" + start);
                case DEAD_ROOT_SELECTED -> expect("rootAbsentAtStart", "ABSENT".equals(start.get("rootRecord"))
                        && HomeEndpointAuthority.checkRoot(server, root, true) == HomeEndpointAuthority.RootStatus.DESTROYED, () -> "start=" + start);
                case OLD_UNSELECTED -> {
                    // D5(ii)：strict 載入 M7 格式（RecordVersion 2、沒有 Explore）的未選定 SUPERPOSITION；開服接手之後由 attach 轉 RETURNING（RETURN_TICKET_AND_SPACE）。
                    var disk = diskFacts();
                    start.put("disk", disk);
                    expect("m7RowFromDisk", flushed.state() == SessionState.SUPERPOSITION && flushed.explore().isEmpty() && !flushed.selected() && !flushed.spaceLeases().isEmpty()
                            && Objects.equals(disk.get("recordVersion"), 2) && Boolean.FALSE.equals(disk.get("explore")), () -> "row=" + brief(flushed) + " disk=" + disk);
                }
                case UNREADABLE_INVALID -> {
                    // 設計稿 2.12：開服集合裡的 SEALED(AUTHORITY_UNREADABLE)、從沒開過通道；當站的投影紀錄在記憶體裡錯配（檔案不動），之後的重試看到的是持續失效。
                    var status = mismatchStation();
                    start.put("entryStatus", status.name());
                    expect("mismatchedAtStart", status == HomeEndpointAuthority.EntryStatus.ENTRY_AUTHORITY_INVALID && flushed.state() == SessionState.SEALED
                            && flushed.explore().orElseThrow().sealedReason().equals(Optional.of(ExploreSeal.AUTHORITY_UNREADABLE)) && flushed.home().passageOpenedAtGameTime() < 0,
                            () -> "status=" + status + " row=" + brief(flushed));
                }
                default -> { }
            }
            if (row == Row.SOURCE_AFTER_DOOR) crashPoint = recordCheckpoints();
            if (row.earlyLogin()) for (int i = 0; i < ids.size(); i++) login(i);
            step = Step.REOPEN;
            stepTicks = 0;
        }

        /** 第 6 列 reopen：只記錄 B 的 checkpoint 次數（重做恰一次，不是每 tick 一次）。 */
        private M5TestHooks.CrashPoint recordCheckpoints() {
            var point = new M5TestHooks.CrashPoint(M5TestHooks.CrashWindow.DESTINATION_CHECKPOINT, detail -> detail instanceof M5TestHooks.ChunkCheckpoint checkpoint
                    && b != null && checkpoint.relevant().containsKey(b), (detail, hit) -> {
                        checkpoints = hit;
                        record(CHECKPOINT, M7HomeClosurePhases.describe(detail));
                    });
            M5TestHooks.CRASH_POINT.install(point, null);
            return point;
        }

        @SuppressWarnings("unchecked")
        private void login(int index) {
            var connection = connect(index);
            connections.set(index, connection);
            var pose = pose(connection.player());
            var expected = crash.getAsJsonArray("expectedLogin").get(index);
            // fixture 列在 halt 之前存過 playerdata（checkpoint），登入位置就是 halt 時的 pose；正式出發的列由 production 入場時存檔（corridor 族 N-2），之後走動過，只記下。
            if (row.start != Start.CORRIDOR)
                expect("participantLoginPose", JSON.toJsonTree(pose).equals(expected), () -> names.get(index) + " login=" + pose + " expected=" + expected);
            ((List<Object>) proof.computeIfAbsent("loginPoses", key -> new ArrayList<Object>())).add(pose);
        }

        private void reopenTick() throws Exception {
            var journal = SessionRecoveryState.get(server);
            var current = homeRow(journal.allSessions().get(sid));
            var flushed = homeRow(journal.allFlushedSessions().get(sid));
            if (current != null && current.state() != SessionState.SEALED && row == Row.READY_UNREADABLE) reopenedSeen = true;
            switch (row) {
                case SELECT_MOVED, SELECT_MOVED_SAVED, HOME_SELECT_PENDING, SELECTED_RETURNING -> {
                    // corridor 族：帶租約的選定列由正式 B 來源票載入 B 之後才登入；第 4 列的乙再晚 40 tick。第 3 列是選了 HOME 的 M7 列，終局同樣是開服集合的 DORMANT 第一次觀察就提交 COLLAPSING。
                    var ticket = homeTicket();
                    if (connections.get(0) == null && ticket != null && bAllLoaded() && b.getPlayers().isEmpty()) {
                        expect("attachKeptSelection", flushed != null && flushed.selected() && journal.allSessions().get(sid) instanceof HomeSessionRecord h && h.state() != SessionState.RETURNING
                                && CorridorPageManager.forServer(server).hasReservation(sid), () -> "row=" + brief(flushed));
                        login(0);
                        if (row != Row.SELECTED_RETURNING) login(1); else secondLoginTick = server.getTicks() + SECOND_LOGIN_DELAY;
                    }
                    if (row == Row.SELECTED_RETURNING && connections.get(1) == null && secondLoginTick > 0 && server.getTicks() >= secondLoginTick) {
                        expect("firstStayedInB", inB(connections.get(0).player()), () -> "甲不在 B：" + pose(connections.get(0).player()));
                        login(1);
                    }
                    if (flushed != null && flushed.state() == SessionState.COLLAPSING && flushed.spaceLeases().isEmpty() && returnedCount(flushed) == ids.size() && allInB()) {
                        verifyEnd(journal, flushed);
                        return;
                    }
                }
                case SELECTED_DORMANT, AFTER_MATERIALIZE, DEAD_ROOT_SELECTED, UNREADABLE_INVALID -> {
                    if (outsideFrom < 0) outsideFrom = M7HomeProbe.homePassageTicks(sid);
                    if (!window.containsKey("enteredAtTick")) {
                        // 在艙外的期間不得往前推進：DORMANT 的列不提交 COLLAPSING；第 7 列（已是 COLLAPSING）只會 RESOLVE，不進 PREPARE、不開通道；第 12 列維持 SEALED
                        // （沒開過通道的重試要原參與者進入 B 艙觸發）。
                        var ahead = row == Row.AFTER_MATERIALIZE ? SessionState.PASSAGE_READY : SessionState.COLLAPSING;
                        boolean moved = row == Row.UNREADABLE_INVALID ? flushed == null || flushed.state() != SessionState.SEALED : flushed != null && flushed.state() == ahead;
                        if (moved) window.put("commitsWhileOutside", 1);
                        if (stepTicks < OUTSIDE_TICKS) return;
                        window.putIfAbsent("commitsWhileOutside", 0);
                        expect("noCommitWhileOutside", Integer.valueOf(0).equals(window.get("commitsWhileOutside")) && M7HomeProbe.homePassageTicks(sid) > outsideFrom
                                && connections.stream().noneMatch(connection -> inB(connection.player())), () -> "window=" + window + " row=" + brief(flushed));
                        if (row == Row.DEAD_ROOT_SELECTED) expect("noStopLatched", flushed != null && flushed.home().stopReason().isEmpty()
                                && flushed.home().closeIntent() instanceof None, () -> "row=" + brief(flushed));
                        if (row == Row.AFTER_MATERIALIZE) resolveFacts("beforeEntry");
                        var player = connections.get(0).player();
                        var spot = ChamberSpaceCoordinates.position(FRAME, 1.5, 1, 3.5);
                        expect("enteredB", new SessionTransferService().move(player, b, spot, Vec3d.ZERO, 0, 0) && inB(player), () -> "pose=" + pose(player));
                        player.setVelocity(Vec3d.ZERO);
                        try { connections.get(0).confirmTeleport(); }
                        catch (IllegalStateException none) { /* 沒有待確認的原生傳送封包 */ }
                        window.put("enteredAtTick", server.getTicks());
                        return;
                    }
                    if (row == Row.SELECTED_DORMANT && flushed != null && flushed.state() == SessionState.COLLAPSING) { verifyEnd(journal, flushed); return; }
                    if ((row == Row.AFTER_MATERIALIZE || row == Row.DEAD_ROOT_SELECTED) && readyNow(flushed)) { verifyEnd(journal, flushed); return; }
                    if (row == Row.UNREADABLE_INVALID) {
                        // 重試（SEALED→COLLAPSING）→ RESOLVE → 準備的權威核對 → 永久封存；SSM 釋放 runtime 與當站來源票之後才是終局（解除 A 要在這之後，沿 V15 releaseRoot）。
                        if (flushed != null && flushed.state() == SessionState.COLLAPSING) window.putIfAbsent("retriedAtTick", server.getTicks());
                        if (flushed != null && flushed.state() == SessionState.SEALED && flushed.equals(current)
                                && flushed.explore().orElseThrow().sealedReason().equals(Optional.of(ExploreSeal.ENTRY_AUTHORITY_INVALID))
                                && M7HomeCorridorGameTests.ownerType(chamber) == null && homeTicket() == null) { verifyEnd(journal, flushed); return; }
                    }
                }
                case SOURCE_AFTER_DOOR -> {
                    if (!enabledLate) {
                        // B 由正式 B 來源票（TICKET_ONLY）載入之後拿掉紅石塊，B 斷電、沒有人，才開放 HomePassage（設計稿 2.6）。票與 B 的載入次序沿 corridor 族的 bTicketFormal。
                        var ticket = homeTicket();
                        if (ticket != null && ticketTick < 0) {
                            ticketTick = server.getTicks();
                            var world = (ServerWorld) field(ticket.getClass(), ticket, "world");
                            var chunk = (ChunkPos) field(ticket.getClass(), ticket, "chunk");
                            expect("bTicketFormal", world == b && chunk.equals(new ChunkPos(FRAME.controllerPos())) && ticketTick > startedTick,
                                    () -> "ticket world=" + world.getRegistryKey().getValue() + " chunk=" + chunk + " tick=" + ticketTick + " started=" + startedTick);
                        }
                        if (!bFullSeen && bAllLoaded()) {
                            // TESTS-10：B 第一次全部載入時正式票已經取到（取票 tick 不晚於這一 tick），B 沒有玩家；開服時 B 沒有載入（bNotLoadedAtStart），所以載入只能來自這張票。
                            bFullSeen = true;
                            window.put("bFullTick", server.getTicks());
                            expect("bLoadedByFormalTicket", ticket != null && ticketTick >= 0 && ticketTick <= server.getTicks() && b.getPlayers().isEmpty(),
                                    () -> "B 全部載入時 ticket=" + ticket + " 取票 tick=" + ticketTick + " 現在=" + server.getTicks() + " B 玩家數=" + b.getPlayers().size());
                        }
                        if (ticket == null || !bFullSeen) return;
                        // 開服時磁碟上的 B 門：主案是 checkpoint 已存下的一般開門，備案是基線的關門（設計稿 2.6）。
                        window.put("bDoorAtLoad", doorSummary(b));
                        if (SOURCE_CUT_AFTER_CHECKPOINT) expect("bDoorOpenAtStart", OPEN_DOOR.equals(window.get("bDoorAtLoad")), () -> "B 門=" + window.get("bDoorAtLoad"));
                        else expect("bDoorClosedAtStart", CLOSED_DOOR.equals(window.get("bDoorAtLoad")), () -> "B 門=" + window.get("bDoorAtLoad"));
                        var power = FRAME.controllerPos().offset(FRAME.outwardFacing());
                        ChamberProtectionService.get().authorizedMutation(() -> b.setBlockState(power, Blocks.AIR.getDefaultState(), 3));
                        window.put("bPoweredAtRedo", b.isReceivingRedstonePower(FRAME.controllerPos()));
                        expect("bUnpoweredBeforeRedo", Boolean.FALSE.equals(window.get("bPoweredAtRedo")), () -> "B 仍有電");
                        M7HomeProbe.enableHomePassage(sid);
                        enabledLate = true;
                        return;
                    }
                    // 主案：重做期間門一直是一般開門（門已開就不再改）。
                    if (!OPEN_DOOR.equals(doorSummary(b))) window.put("doorChangedDuringRedo", doorSummary(b));
                    // TESTS-3：列移除之後，SSM 的 HomeResume 要到下一個 SSM tick 才清，等艙解除占用才斷言終局。
                    if (current == null && flushed == null && !journal.pendingSessions().containsKey(sid) && !gate().globalChamberBusy(server, chamber)) { verifyEnd(journal, null); return; }
                }
                case BEFORE_COMPLETE -> { if (readyNow(flushed)) { verifyEnd(journal, flushed); return; } }
                case OLD_UNSELECTED -> {
                    // 返還期間列（記憶體）一直是 M7 格式；B 由正式 B 來源票載入之後參與者才登入（沿 corridor 族），返還到 exact B，列移除。
                    if (current != null && current.state() == SessionState.RETURNING) window.putIfAbsent("returningAtTick", server.getTicks());
                    // T14 Step 0（T13 審查 M-6）：磁碟上的列（不經 decoder）第一次是 RecordVersion 2 的 RETURNING 的 tick；之後與第一次登入的 tick 比較。
                    if (!window.containsKey("returningOnDiskAtTick")) {
                        var disk = M7HomeCorridorGameTests.diskRow(server, sid);
                        if (disk != null && "RETURNING".equals(disk.getString("State")) && disk.getInt("RecordVersion") == 2)
                            window.put("returningOnDiskAtTick", server.getTicks());
                    }
                    if (current != null && current.explore().isPresent()) window.putIfAbsent("upgraded", brief(current));
                    if (connections.get(0) == null && homeTicket() != null && bAllLoaded()) {
                        window.put("loginAtTick", server.getTicks());
                        login(0);
                    }
                    if (connections.get(0) != null && current == null && flushed == null && !journal.pendingSessions().containsKey(sid) && !gate().globalChamberBusy(server, chamber)
                            && allInB()) { verifyEnd(journal, null); return; }
                }
                case READY_RESTART, READY_UNREADABLE -> {
                    if (current == null && flushed == null && !journal.pendingSessions().containsKey(sid) && !gate().globalChamberBusy(server, chamber)) {
                        verifyEnd(journal, null);
                        return;
                    }
                }
            }
            require(stepTicks <= REOPEN_TICKS, "M8_T13_REOPEN_TIMEOUT：" + REOPEN_TICKS + " 個 tick 內沒有走到終局；row=" + brief(current) + " events=" + eventNames()
                    + " door=" + doorSummary(b) + " poses=" + posesText());
        }

        /** 終局：各列的具名斷言與 end 的事實。REMOVED 的列接著靜止 40 tick；其他列直接停服（之後的推進不等）。 */
        private void verifyEnd(SessionRecoveryState journal, HomeSessionRecord last) throws Exception {
            var end = endSnapshot(journal);
            proof.put("end", end);
            proof.put("reopened", reopenedSeen);
            expect("noStepFailures", stepFailures().isEmpty(), () -> "推進丟出例外：" + stepFailures());
            // reopen 這個 JVM 從沒借過 A 的票（第 3 列 crash 時借過 SELECT_CHECK 票，不在這個 JVM；它的 HOME COLLAPSING 在提交的那個 tick 就停服，A 準備票要下一個 tick 才取），
            // A 的 Controller 也沒有鎖成要玩家重新關門（沿 M7ExploreFixture.requireRootUntouched）。T14 Step 0（T13 審查 M-7）：這是時序假設——第 3 列在提交 HOME COLLAPSING
            // 的那個 tick 就停服，所以 A 準備票來不及取；production 若改成同一個 tick 就取票，這裡會假失敗，不會假通過。
            expect("rootUntouched", !rootLeasePresent() && M7HomeProbe.rootAcquires(chamber) == 0
                    && !rootController().map(ChamberControllerBlockEntity::rearmRequiresPlayerClose).orElse(false), () -> "acquires=" + M7HomeProbe.rootAcquires(chamber));
            if (row.start == Start.CORRIDOR) expect("neverInA", trace.stream().noneMatch(entry0 -> "minecraft:overworld".equals(entry0.get("world"))) && allInB(),
                    () -> "trace=" + trace);
            switch (row) {
                case SELECT_MOVED, SELECT_MOVED_SAVED -> {
                    expect("returnedToB", allInB() && returnedCount(last) == ids.size(), () -> "row=" + brief(last));
                    expect("leasesCleared", last.spaceLeases().isEmpty(), () -> "row=" + brief(last));
                    expect("committedFromDisk", destinationText(last.explore().orElseThrow().destination()).equals(expectedDestination), () -> "row=" + brief(last));
                }
                case HOME_SELECT_PENDING -> {
                    expect("returnedToB", allInB() && returnedCount(last) == ids.size(), () -> "row=" + brief(last));
                    expect("leasesCleared", last.spaceLeases().isEmpty(), () -> "row=" + brief(last));
                    // 照 M7 續行：同一列提交 HOME 的 COLLAPSING，列與磁碟上的原始 NBT 都仍是 RecordVersion 2、沒有 Explore。
                    var disk = diskFacts();
                    expect("m7RowContinued", last.homeSelected() && last.explore().isEmpty() && last.home().committedAtGameTime() >= 0
                            && Objects.equals(disk.get("recordVersion"), 2) && Boolean.FALSE.equals(disk.get("explore")), () -> "row=" + brief(last) + " disk=" + disk);
                }
                case SELECTED_RETURNING -> {
                    expect("secondReturned", inB(connections.get(1).player()), () -> "乙沒有回到 B");
                    expect("leasesCleared", last.spaceLeases().isEmpty(), () -> "row=" + brief(last));
                    expect("destinationKept", destinationText(last.explore().orElseThrow().destination()).equals(expectedDestination), () -> "row=" + brief(last));
                }
                case SELECTED_DORMANT -> expect("committedOnEntry", destinationText(last.explore().orElseThrow().destination()).equals(expectedDestination)
                        && last.home().committedAtGameTime() >= 0, () -> "row=" + brief(last));
                case SOURCE_AFTER_DOOR -> {
                    expect("participantOffline", connections.stream().allMatch(Objects::isNull) && server.getPlayerManager().getPlayer(ids.getFirst()) == null, () -> "參與者登入過");
                    expect("redoCheckpointOnce", checkpoints == 1, () -> "B checkpoint 次數=" + checkpoints);
                    expect("removedAtEnd", !gate().globalChamberBusy(server, chamber), () -> "艙仍 busy");
                    expect("bDoorOpenAtEnd", OPEN_DOOR.equals(doorSummary(b)), () -> "B 門=" + doorSummary(b));
                    if (SOURCE_CUT_AFTER_CHECKPOINT) expect("doorKeptOpenDuringRedo", !window.containsKey("doorChangedDuringRedo"), () -> "重做期間 B 門=" + window.get("doorChangedDuringRedo"));
                    expect("noLatchNoReceipt", !bController().rearmRequiresPlayerClose() && receiptFiles().isEmpty(), () -> "latch 或收據");
                    expect("authoritiesUnchanged", authorityFiles().equals(JSON.fromJson(crash.getAsJsonObject("atHalt").get("authorities"), Map.class)),
                            () -> "authorities=" + authorityFiles());
                }
                case AFTER_MATERIALIZE -> {
                    resolveFacts("end");
                    expect("resolveIdempotent", discovery(destinationId()).size() == 1 && UniverseRegistryState.get(server).flushedRecords().keySet()
                            .equals(Set.of(entry.universeId(), destinationId())) && destinationText(last.explore().orElseThrow().destination()).equals(expectedDestination),
                            () -> "resolve=" + proof.get("resolve"));
                    readyChecks(last);
                }
                case BEFORE_COMPLETE -> {
                    var firstWrites = logs.matching(org.apache.logging.log4j.Level.INFO, "一般門旅程準備完成", sid.toString(), "投影=FIRST_WRITE");
                    expect("firstWriteAgain", firstWrites.size() == 1, () -> "準備完成的 INFO=" + firstWrites.size());
                    readyChecks(last);
                }
                case DEAD_ROOT_SELECTED -> {
                    expect("committedOnEntry", destinationText(last.explore().orElseThrow().destination()).equals(expectedDestination), () -> "row=" + brief(last));
                    readyChecks(last);
                }
                case OLD_UNSELECTED -> {
                    expect("convertedToReturning", window.containsKey("returningAtTick") && window.get("returningOnDiskAtTick") instanceof Integer onDisk
                            && window.get("loginAtTick") instanceof Integer login && onDisk <= login, () -> "登入之前磁碟上沒有 RETURNING（RecordVersion 2）：window=" + window);
                    expect("returnedToB", allInB(), () -> "poses=" + posesText());
                    expect("m7RowNeverUpgraded", !window.containsKey("upgraded"), () -> "列被寫成 RecordVersion 3：" + window.get("upgraded"));
                    expect("removedAtEnd", !gate().globalChamberBusy(server, chamber), () -> "艙仍 busy");
                }
                case UNREADABLE_INVALID -> {
                    // M8 spec D-33（設計稿 2.12）：重試不要求權威 VALID，本 instance 恰一次；持續失效由準備改封成永久的 ENTRY_AUTHORITY_INVALID，管理員 ERROR 恰一則；C 沒有這座艙的投影紀錄。
                    var retried = logs.matching(org.apache.logging.log4j.Level.INFO, "SEALED(AUTHORITY_UNREADABLE) 重試（本 server instance 唯一一次）", sid.toString());
                    expect("retriedOnce", retried.size() == 1 && window.containsKey("enteredAtTick"), () -> "重試的 INFO=" + retried.size() + " window=" + window);
                    expect("resealedPermanent", last.state() == SessionState.SEALED && last.equals(journal.allSessions().get(sid))
                            && last.explore().orElseThrow().sealedReason().equals(Optional.of(ExploreSeal.ENTRY_AUTHORITY_INVALID)) && last.home().sealedReason().isEmpty()
                            && last.home().passageOpenedAtGameTime() < 0, () -> "row=" + brief(last));
                    var errors = logs.matching(org.apache.logging.log4j.Level.ERROR, sid.toString());
                    expect("adminErrorOnce", errors.size() == 1 && errors.getFirst().message().contains("SEALED(ENTRY_AUTHORITY_INVALID)") && errors.getFirst().message().contains("解除佔地"),
                            () -> "ERROR=" + errors.stream().map(LogCapture.Entry::message).toList());
                    expect("noDestinationProgress", "ABSENT".equals(projection(destinationId())) && destinationText(last.explore().orElseThrow().destination()).equals(expectedDestination),
                            () -> "projection=" + projection(destinationId()) + " row=" + brief(last));
                    rootRelease(last);
                }
                case READY_RESTART, READY_UNREADABLE -> {
                    var receipt = new HomeReceiptStore(server.getSavePath(WorldSavePath.ROOT)).lookup(sid);
                    expect("restartClosed", receipt.isPresent() && receipt.get().home().closeIntent() instanceof HomeSessionRecord.Close close
                            && close.reason() == HomeSessionRecord.CloseReason.RESTART_CLOSED && close.evidence() instanceof HomeSessionRecord.RestartClosed evidence
                            && evidence.startupInstanceUuid().equals(startupInstance()), () -> "receipt=" + receipt);
                    expect("receiptIsExplore", receipt.get().explore().filter(explore -> explore.candidateLedger().size() == 1
                            && destinationText(explore.destination()).equals(expectedDestination)).isPresent(), () -> "receipt=" + receipt);
                    expect("removedAtEnd", !gate().globalChamberBusy(server, chamber), () -> "艙仍 busy");
                    expect("bDoorOpenAtEnd", OPEN_DOOR.equals(doorSummary(b)), () -> "B 門=" + doorSummary(b));
                    // spec 5.4：UNIVERSE 一般門列的每種 CLOSE 在改當站門之前上鎖（M7 v1.6 A 事件 4；V21「每種 CLOSE」），開服的 RESTART_CLOSED 也是。
                    expect("bLatchedAtEnd", bController().rearmRequiresPlayerClose(), () -> "B 的 latch 是假");
                    expect("stayedInB", trace.stream().allMatch(entry0 -> text(setupJson(), "entryWorld").equals(entry0.get("world"))), () -> "trace=" + trace);
                    if (row == Row.READY_UNREADABLE) expect("noReopen", !reopenedSeen && reopenAttempts().isEmpty(), () -> "attempts=" + reopenAttempts());
                }
            }
            passed = true;
            if (row.end == End.REMOVED) {
                step = Step.QUIET;
                stepTicks = 0;
                eventsBeforeQuiet = events.size();
                doorBeforeQuiet = doorSummary(b);
                return;
            }
            stop();
        }

        /**
         * 第 12 列 reopen 的 SERVER_STARTED（沿 {@code M7ExploreFixture.mismatchStation}，HomeEntry 要 TestContext，所以在這裡另寫）：把記憶體裡已確認的投影 ledger 中這座艙在當站的紀錄
         * 換成朝向相反，檔案不動（一般門列自己寫投影 ledger，它不是 PersistentState，autosave 不會寫）。回傳換過之後的 {@code inspectEntry}。
         */
        @SuppressWarnings("unchecked")
        private HomeEndpointAuthority.EntryStatus mismatchStation() {
            var authorities = CollapseAuthorities.get(server);
            var slot = M4CandidateTestAccess.get(authorities, "projection");
            var original = M4CandidateTestAccess.get(slot, "current");
            require(original == M4CandidateTestAccess.get(slot, "confirmed") && !authorities.unconfirmed(CollapseAuthorities.Authority.PROJECTION_LEDGER),
                    "M8_T13_FIXTURE：開服時投影 ledger 已確認");
            var nbt = ((Function<Object, NbtCompound>) M4CandidateTestAccess.get(slot, "encode")).apply(original);
            int changed = 0;
            for (var element : nbt.getList("Entries", NbtElement.COMPOUND_TYPE)) {
                var entry0 = (NbtCompound) element;
                if (!entry0.getUuid("ChamberUuid").equals(chamber) || !entry0.getUuid("UniverseId").equals(entry.universeId().value())) continue;
                entry0.putString("OutwardFacing", FRAME.outwardFacing().getOpposite().name());
                changed++;
            }
            require(changed == 1, "M8_T13_FIXTURE：當站的投影紀錄要恰一筆：" + changed);
            var mismatched = ((Function<NbtCompound, Object>) M4CandidateTestAccess.get(slot, "decode")).apply(nbt);
            for (var name : List.of("current", "confirmed")) M4CandidateTestAccess.set(slot, name, mismatched);
            return HomeEndpointAuthority.inspectEntry(server, entry);
        }

        /**
         * 第 12 列：永久封存的最小解除路徑（M7 v1.6 D；沿 V15 的 {@code M7ExploreSealGameTests.releaseRoot}，不真的拆）。解除之前 A 受保護；只剩永久封存時，管理員停用 A、A 沒有供電，
         * A 就是 OFF、可以改動。封存的列不變，艙仍被占用。end 的事實在這之前已記下。
         */
        private void rootRelease(HomeSessionRecord last) {
            var pos = FRAME.controllerPos();
            overworld.getChunk(pos);
            var protection = ChamberProtectionService.get();
            ChamberControllerBlock.refreshState(overworld, pos);
            var release = new LinkedHashMap<String, Object>();
            release.put("protectedBefore", !protection.mayMutate(overworld, pos));
            release.put("permanentlySealedOnly", gate().permanentlySealedOnly(server, chamber));
            var registry = ChamberRegistryState.get(server).registry();
            release.put("disabled", new ChamberLifecycleService(registry).setEnabled(chamber, false));
            release.put("aPowered", overworld.isReceivingRedstonePower(pos));
            ChamberControllerBlock.refreshState(overworld, pos);
            var record = registry.records().get(chamber);
            release.put("power", record == null ? "ABSENT" : record.powerState().name());
            release.put("mayMutateAfter", protection.mayMutate(overworld, pos));
            window.put("rootRelease", release);
            var journal = SessionRecoveryState.get(server);
            expect("rootReleasable", Boolean.TRUE.equals(release.get("protectedBefore")) && Boolean.TRUE.equals(release.get("permanentlySealedOnly"))
                    && Boolean.TRUE.equals(release.get("disabled")) && Boolean.FALSE.equals(release.get("aPowered")) && "OFF".equals(release.get("power"))
                    && Boolean.TRUE.equals(release.get("mayMutateAfter")) && last.equals(homeRow(journal.allFlushedSessions().get(sid))) && gate().globalChamberBusy(server, chamber),
                    () -> "release=" + release + " row=" + journalRow());
        }

        private void readyChecks(HomeSessionRecord last) {
            expect("readyCommitted", last.state() == SessionState.PASSAGE_READY && eventNames().contains(READY) && last.home().passageOpenedAtGameTime() >= 0, () -> "row=" + brief(last));
            expect("projectionComplete", "COMPLETE".equals(projection(destinationId())), () -> "projection=" + projection(destinationId()));
            expect("bDoorPassable", PASSABLE_DOOR.equals(doorSummary(b)), () -> "B 門=" + doorSummary(b));
        }

        /** 靜止期：列不回來、沒有新事件、B 門不變。 */
        private void quiet() {
            var journal = SessionRecoveryState.get(server);
            require(!journal.allSessions().containsKey(sid) && events.size() == eventsBeforeQuiet && Objects.equals(doorBeforeQuiet, doorSummary(b)),
                    "quietKept：靜止期內列回來、有新事件或 B 門改變：door=" + doorSummary(b) + " events=" + eventNames());
            if (stepTicks < QUIET_TICKS) return;
            expect("quietKept", true, () -> "");
            proof.put("quiet", Map.of("ticks", stepTicks, "bDoor", doorSummary(b)));
            stop();
        }

        private Map<String, Object> endSnapshot(SessionRecoveryState journal) {
            var e = new LinkedHashMap<String, Object>();
            var flushed = homeRow(journal.allFlushedSessions().get(sid));
            e.put("kind", flushed == null ? "REMOVED" : flushed.state() == SessionState.PASSAGE_READY ? "READY" : flushed.state().name());
            e.put("flushed", rowFacts(flushed));
            e.put("pending", journal.pendingSessions().containsKey(sid));
            e.put("busy", gate().globalChamberBusy(server, chamber));
            e.put("bDoor", doorSummary(b));
            e.put("receipts", receiptFiles());
            e.put("rootTicket", rootLeasePresent());
            e.put("rootAcquires", M7HomeProbe.rootAcquires(chamber));
            e.put("homeSourceTicket", homeTicket() != null);
            e.put("projection", expectedDestination.startsWith("UNIVERSE:") ? projection(destinationId()) : "NONE");
            e.put("poses", poses());
            try {
                var receipt = new HomeReceiptStore(server.getSavePath(WorldSavePath.ROOT)).lookup(sid);
                var facts = new LinkedHashMap<String, Object>();
                facts.put("present", receipt.isPresent());
                receipt.ifPresent(r -> {
                    facts.put("close", M7HomeClosurePhases.Run.closeFacts(r.home().closeIntent()));
                    facts.put("recordVersion", r.explore().isPresent() ? 3 : 2);
                });
                e.put("receipt", facts);
            } catch (IOException | RuntimeException failure) { e.put("receipt", Map.of("present", false, "error", failure.toString())); }
            e.put("startupInstance", String.valueOf(startupInstance()));
            e.put("disk", diskFacts());
            e.put("bLatched", bController().rearmRequiresPlayerClose());
            return e;
        }

        private void resolveFacts(String when) {
            var id = destinationId();
            var facts = new LinkedHashMap<String, Object>();
            facts.put("discoveryEntries", discovery(id).size());
            facts.put("catalog", UniverseRegistryState.get(server).flushedRecords().keySet().stream().map(UniverseId::toString).sorted().toList());
            facts.put("worldLoaded", server.getWorld(destinationKey()) != null);
            @SuppressWarnings("unchecked")
            var resolve = (Map<String, Object>) proof.computeIfAbsent("resolve", key -> new LinkedHashMap<String, Object>());
            resolve.put(when, facts);
            if ("end".equals(when)) resolve.put("discoveryEntries", facts.get("discoveryEntries"));
        }

        // ---- 走廊的操作（沿 corridor、transfer 族） ----

        /** flushed 列 ledger 中的 NEW 門，依離 station 1 的距離與 key 排序；門格要在 current 實例上找得到。 */
        private List<DoorKey> newDoors(HomeSessionRecord row0) {
            if (row0 == null || row0.explore().isEmpty()) return List.of();
            var pages = CorridorPageManager.forServer(server);
            return row0.explore().orElseThrow().candidateLedger().stream().filter(entry0 -> entry0.candidate() instanceof QuantumCandidate.New)
                    .map(CandidateLedgerEntry::doorKey).filter(key -> pages.selectableDoors(sid).contains(key))
                    .sorted(Comparator.comparingLong((DoorKey key) -> Math.abs(key.logicalStationIndex() - 1)).thenComparing(DoorKey::logicalStationIndex)
                            .thenComparing(DoorKey::wallSide)).toList();
        }

        private static double approach(DoorKey key) { return key.logicalStationIndex() * 8 + 3.5; }

        /** 一扇側門可選擇的門格（算法沿 {@code M5GameTestSupport.doorCell}；M8 幾何下以 {@code selectableDoor} 核對是這扇門，T13 原生第 1～4 列實測受理）。 */
        private BlockPos doorCell(CorridorPageManager pages, DoorKey key) {
            var view = pages.currentMappings(sid).instances().getFirst();
            var frame = new ChamberFrame(view.localBlockOrigin().offset(view.outwardFacing().rotateYCounterclockwise(), 3).up(6), view.outwardFacing());
            var cell = CorridorGeometry.block(frame, key.wallSide() == DoorKey.DoorWallSide.NEGATIVE_LATERAL ? 0 : 6, 1,
                    Math.toIntExact(key.logicalStationIndex() * 8 + 1 - view.logicalAnchorBlock()));
            require(pages.selectableDoor(corridor(), cell).equals(Optional.of(key)), "doorCell：門格不是這扇門：" + key + " cell=" + cell.toShortString());
            return cell;
        }

        /** current 實例 HOME 門 25 格的中央一格（實際讀世界的 home_marker；照抄 transfer 族）。 */
        private BlockPos homeDoorCell(CorridorPageManager pages, HomeSessionRecord row0) {
            var current = pages.currentMappings(sid).instances();
            var cells = new LinkedHashSet<BlockPos>();
            for (var lease : row0.spaceLeases()) {
                var box = lease.bounds();
                for (var pos : BlockPos.iterate(box.getMinX(), box.getMinY(), box.getMinZ(), box.getMaxX(), box.getMaxY(), box.getMaxZ())) {
                    var state = corridor().getBlockState(pos);
                    if (state.isOf(ModBlocks.QUANTUM_BULKHEAD) && state.get(QuantumBulkheadBlock.HOME_MARKER)) cells.add(pos.toImmutable());
                }
            }
            var sorted = cells.stream().filter(pos -> current.stream().anyMatch(view -> view.bounds().contains(pos)))
                    .sorted(Comparator.comparingInt(BlockPos::getY).thenComparingInt(BlockPos::getX).thenComparingInt(BlockPos::getZ)).toList();
            require(sorted.size() == 25, "homeDoorCell：current 實例恰一扇 25 格 HOME 門：" + sorted.size());
            return sorted.get(12);
        }

        /** 以原生移動把玩家推進到目前（唯一）實例的邏輯 z（照抄 corridor 族）。 */
        private void walk(CorridorPageManager pages, ServerPlayerEntity player, double z) {
            var view = pages.currentMappings(sid).instances().getFirst();
            var target = pages.toPhysical(view.ref(), new CorridorPageManager.LogicalPose(3.5, 1, z, Vec3d.ZERO, 0, 0));
            var box = player.getBoundingBox().offset(target.position().subtract(player.getPos()));
            require(corridor().isSpaceEmpty(player, box), "walk：走廊終點沒有完整 collision 空間：" + target.position());
            require(new SessionTransferService().move(player, corridor(), target.position(), target.velocity(), target.yaw(), target.pitch()), "walk：原生移動失敗");
        }

        /** 真互動：以 bulkhead 的 {@code onUse} 點 {@code pos}（照抄 corridor 族）。 */
        private ActionResult click(ServerPlayerEntity player, BlockPos pos) {
            var state = corridor().getBlockState(pos);
            return state.onUse(corridor(), player, new BlockHitResult(Vec3d.ofCenter(pos), Direction.WEST, pos, false));
        }

        private boolean overlayCleared(CorridorPageManager pages) {
            var frame = pages.entrance(sid);
            for (int y = 1; y <= 5; y++) for (int n = 1; n <= 5; n++) for (int x : new int[]{0, 6})
                if (!corridor().getBlockState(ChamberSpaceCoordinates.block(frame, x, y, n)).isAir()) return false;
            return true;
        }

        private Set<ChunkPos> leaseChunks(HomeSessionRecord row0) {
            var chunks = new LinkedHashSet<ChunkPos>();
            for (var lease : row0.spaceLeases()) {
                var box = lease.bounds();
                for (int x = box.getMinX() >> 4; x <= box.getMaxX() >> 4; x++) for (int z = box.getMinZ() >> 4; z <= box.getMaxZ() >> 4; z++) chunks.add(new ChunkPos(x, z));
            }
            return Set.copyOf(chunks);
        }

        // ---- 觀察 ----

        private ConnectedGameTestPlayer connect(int index) {
            var connection = new ConnectedGameTestPlayer(overworld, new GameProfile(ids.get(index), names.get(index)));
            connection.confirmTeleport();
            connection.player().setNoGravity(true);
            return connection;
        }

        /** 世界 checkpoint（A＋B 的 homeChunks；實際是全伺服器存檔，含 level.dat 與各 PersistentState）與 saveAllPlayerData。 */
        private void checkpoint() {
            var chunks = chunkSet();
            ChunkSaveCheckpoint.save(server, Map.of(overworld, chunks, b, chunks));
            server.getPlayerManager().saveAllPlayerData();
        }

        @SuppressWarnings("unchecked")
        private Map<String, Object> setup() { return (Map<String, Object>) proof.get("setup"); }

        private JsonObject setupJson() { return crash == null ? JSON.toJsonTree(setup()).getAsJsonObject() : crash.getAsJsonObject("setup"); }

        private Map<String, Object> rowFacts(JournalSession session) {
            var facts = new LinkedHashMap<String, Object>();
            facts.put("present", session != null);
            if (session instanceof HomeSessionRecord h) {
                facts.put("state", h.state().name());
                facts.put("recordVersion", h.explore().isPresent() ? 3 : 2);
                facts.put("selected", h.selected());
                facts.put("homeSelected", h.homeSelected());
                facts.put("ledger", h.explore().map(explore -> explore.candidateLedger().size()).orElse(-1));
                facts.put("destination", h.explore().map(explore -> destinationText(explore.destination())).orElse("NONE"));
                facts.put("returned", returnedCount(h));
                facts.put("participants", h.participants().size());
                facts.put("leases", h.spaceLeases().size());
                facts.put("crossed", h.home().crossed().stream().map(UUID::toString).toList());
                facts.put("opened", Long.toString(h.home().passageOpenedAtGameTime()));
                facts.put("stopReason", h.home().stopReason().map(Enum::name).orElse("NONE"));
                facts.put("sealed", h.sealCause().map(HomeSessionRecord.SealCause::name).orElse("NONE"));
                facts.put("close", M7HomeClosurePhases.Run.closeFacts(h.home().closeIntent()));
                facts.put("text", brief(h));
            } else if (session != null) facts.put("text", session.getClass().getSimpleName());
            return facts;
        }

        /** 磁碟上的 raw 列（{@code M7HomeCorridorGameTests.diskRow}：直接讀 journal 檔，不經 decoder）。 */
        private Map<String, Object> diskFacts() {
            var facts = new LinkedHashMap<String, Object>();
            NbtCompound disk = sid == null ? null : M7HomeCorridorGameTests.diskRow(server, sid);
            facts.put("present", disk != null);
            if (disk != null) {
                facts.put("recordVersion", disk.getInt("RecordVersion"));
                facts.put("travelCapabilityVersion", disk.getInt("TravelCapabilityVersion"));
                facts.put("state", disk.getString("State"));
                facts.put("explore", disk.contains("Explore"));
                facts.put("selected", disk.contains("Explore") && "SELECTED".equals(disk.getCompound("Explore").getCompound("CandidateSelection").getString("Kind")));
                facts.put("homeSelection", disk.getCompound("Home").getCompound("Selection").getString("Kind"));
                facts.put("nbtLength", disk.toString().length());
            }
            return facts;
        }

        /** 斷言訊息用的列摘要（列的 toString 含整份候選 ledger，動輒 100 KB）。 */
        private static String brief(HomeSessionRecord row0) {
            if (row0 == null) return "null";
            return row0.state() + "/RV" + (row0.explore().isPresent() ? 3 : 2) + " selected=" + row0.selected() + " homeSelected=" + row0.homeSelected() + " ledger="
                    + row0.explore().map(explore -> explore.candidateLedger().size()).orElse(-1) + " returned=" + returnedCount(row0) + " leases=" + row0.spaceLeases().size()
                    + " sealed=" + row0.sealCause().map(Object::toString).orElse("NONE");
        }

        private static int returnedCount(HomeSessionRecord row0) { return row0 == null ? -1 : (int) row0.participants().stream().filter(Participant::returned).count(); }

        private static String destinationText(QuantumCandidate candidate) { return destinationText(Destination.of(candidate)); }

        private static String destinationText(Destination destination) {
            return switch (destination) {
                case Destination.None ignored -> "NONE";
                case Destination.Source ignored -> "SOURCE";
                case Destination.Universe universe -> "UNIVERSE:" + universe.id().value();
            };
        }

        private UniverseId destinationId() {
            require(expectedDestination != null && expectedDestination.startsWith("UNIVERSE:"), "M8_T13：這一列沒有目的宇宙：" + expectedDestination);
            return UniverseId.of(UUID.fromString(expectedDestination.substring("UNIVERSE:".length())));
        }

        private RegistryKey<World> destinationKey() { return UniverseKeys.world(destinationId(), DimensionRole.OVERWORLD); }

        private String projection(UniverseId id) {
            return CollapseAuthorities.get(server).projection(chamber, id).value().map(entry0 -> entry0.status().name()).orElse("ABSENT");
        }

        private List<dev.quantumchamber.candidate.UniverseDiscoveryRecord> discovery(UniverseId id) {
            try { return UniverseDiscoveryState.load(server.getSavePath(WorldSavePath.ROOT)).records().stream().filter(record -> record.universeId().equals(id)).toList(); }
            catch (Exception failure) { throw new IllegalStateException("M8_T13：讀 discovery 失敗：" + failure, failure); }
        }

        /** 第 6 列：SOURCE 收尾不碰的四份權威檔（allocation、catalog、discovery、projection ledger）在 data 目錄的 SHA-256（檔名用各自的常數；catalog 是 PersistentState）。 */
        private Map<String, Object> authorityFiles() {
            var facts = new LinkedHashMap<String, Object>();
            var data = server.getSavePath(WorldSavePath.ROOT).resolve("data");
            for (var name : List.of(UniverseAllocationLedger.FILE_NAME, UniverseRegistryState.STATE_ID + ".dat", UniverseDiscoveryState.FILE_NAME, ProjectionLedger.FILE_NAME))
                facts.put(name, fileSha(data.resolve(name)));
            return facts;
        }

        /** 這一列 C 的事件是否已讀回 PASSAGE_READY、B 門已套上 passable 膜。 */
        private boolean readyNow(HomeSessionRecord flushed) {
            return flushed != null && flushed.state() == SessionState.PASSAGE_READY && eventNames().contains(READY) && PASSABLE_DOOR.equals(doorSummary(b));
        }

        /** 第 6 列 crash：flushed 是本 SID 的 COLLAPSING SOURCE。 */
        private boolean settledSource() {
            var flushed = homeRow(SessionRecoveryState.get(server).allFlushedSessions().get(sid));
            return flushed != null && flushed.state() == SessionState.COLLAPSING && flushed.explore().orElseThrow().destination() instanceof Destination.Source;
        }

        /** 第 7 列 crash：flushed 仍是本 SID 的 COLLAPSING（RESOLVE 不改列）。 */
        private boolean collapsingNow() {
            var flushed = homeRow(SessionRecoveryState.get(server).allFlushedSessions().get(sid));
            return flushed != null && flushed.state() == SessionState.COLLAPSING;
        }

        private boolean restartRequired() {
            var value = M4CandidateTestAccess.get(SessionRecoveryState.get(server), "pendingRestartRequired");
            return Boolean.TRUE.equals(value);
        }

        /** 原生存檔的 journal 寫出失敗 ERROR（{@code SessionRecoveryState.reportNativeSaveFailure}；同一類只記一次）。 */
        private List<LogCapture.Entry> nativeErrors() {
            return logs.matching(org.apache.logging.log4j.Level.ERROR, "原生存檔（autosave、/save-all 或停服）的 journal 寫出失敗");
        }

        private static String chain(Throwable failure) {
            var text = new StringBuilder();
            for (var cause = failure; cause != null; cause = cause.getCause()) text.append(cause).append(" | ");
            return text.toString();
        }

        /** reopen：HomePassage 對本 SID 的推進丟出例外（{@code HomePassage.stepFailed} 的 WARN；沿 transfer 族）。 */
        private List<String> stepFailures() {
            if (logs == null || sid == null) return List.of("LOG_CAPTURE_MISSING");
            return logs.matching(org.apache.logging.log4j.Level.WARN, "推進丟出例外", sid.toString()).stream().map(LogCapture.Entry::message).toList();
        }

        /** reopen 第 10 列：SEALED(AUTHORITY_UNREADABLE) 的重試（成功的 INFO、被拒的 WARN）；沿 transfer 族 {@code reopenAttempts}。 */
        private List<String> reopenAttempts() {
            var attempts = new ArrayList<>(stepFailures());
            for (var entry0 : logs.entries())
                if (entry0.message().contains(sid.toString()) && (entry0.message().contains("SEALED(AUTHORITY_UNREADABLE) 重試") || entry0.message().contains("SEALED(AUTHORITY_UNREADABLE) 的重試")))
                    attempts.add(entry0.level() + " " + entry0.message());
            return attempts;
        }

        private void recordWorlds() {
            for (int i = 0; i < connections.size(); i++) {
                var connection = connections.get(i);
                if (connection == null) continue;
                var world = connection.player().getServerWorld().getRegistryKey().getValue().toString();
                var key = ids.get(i).toString();
                if (world.equals(lastWorld.get(key))) continue;
                lastWorld.put(key, world);
                var entry0 = new LinkedHashMap<String, Object>();
                entry0.put("tick", server.getTicks());
                entry0.put("player", key);
                entry0.put("world", world);
                trace.add(entry0);
            }
        }

        private List<Map<String, Object>> poses() {
            var out = new ArrayList<Map<String, Object>>();
            for (var connection : connections) out.add(connection == null ? Map.of("world", "OFFLINE") : pose(connection.player()));
            return out;
        }

        private String posesText() { return String.valueOf(poses()); }

        private boolean allInB() { return connections.size() == ids.size() && connections.stream().allMatch(connection -> connection != null && inB(connection.player())); }

        private boolean inB(ServerPlayerEntity player) {
            return player != null && b != null && player.getServerWorld() == b && ChamberOccupantService.contains(ChamberGeometry.interiorBox(FRAME), player.getBoundingBox());
        }

        private ChamberControllerBlockEntity bController() {
            if (bController == null) bController = (ChamberControllerBlockEntity) b.getBlockEntity(FRAME.controllerPos());
            return bController;
        }

        private Optional<ChamberControllerBlockEntity> rootController() {
            return overworld.getBlockEntity(FRAME.controllerPos()) instanceof ChamberControllerBlockEntity controller ? Optional.of(controller) : Optional.empty();
        }

        private static HomeSessionRecord homeRow(JournalSession session) { return session instanceof HomeSessionRecord h ? h : null; }

        private String journalRow() { return sid == null ? "null" : brief(homeRow(SessionRecoveryState.get(server).allSessions().get(sid))); }

        private ServerWorld corridor() { return server.getWorld(SuperpositionWorld.KEY); }

        /** SSM 的 B 來源票（{@code homeTickets}，反射讀、只讀；沿 corridor 族）。 */
        private Object homeTicket() {
            try { return ((Map<?, ?>) field(gate().getClass(), gate(), "homeTickets")).get(sid); }
            catch (ReflectiveOperationException failure) { throw new IllegalStateException("M8_T13_HOME_TICKETS_UNREADABLE", failure); }
        }

        /** 原艙票 owner（{@code HomeRootTickets}）是否有本 SID 的 lease（反射讀 private 欄位，只讀；沿 transfer 族）。 */
        private boolean rootLeasePresent() {
            try {
                var type = Class.forName("dev.quantumchamber.collapse.HomeRootTickets");
                var owner = ((Map<?, ?>) field(type, null, "servers")).get(server);
                return sid != null && owner != null && ((Map<?, ?>) field(type, owner, "leases")).containsKey(sid);
            } catch (ReflectiveOperationException failure) { throw new IllegalStateException("M8_T13_ROOT_TICKETS_UNREADABLE", failure); }
        }

        /** 本 instance 回程終局 owner 的開服 UUID（{@code HomeClosure} 的 context，反射讀、只讀；沿 transfer 族）。 */
        private UUID startupInstance() {
            var context = ((Map<?, ?>) M4CandidateTestAccess.get(HomeClosure.class, "CONTEXTS")).get(server);
            return context == null ? null : (UUID) M4CandidateTestAccess.get(context, "instance");
        }

        private boolean bAnyLoaded() {
            for (var pos : chunkSet()) if (b.getChunkManager().getWorldChunk(pos.x, pos.z) != null) return true;
            return false;
        }

        private boolean bAllLoaded() {
            for (var pos : chunkSet()) if (b.getChunkManager().getWorldChunk(pos.x, pos.z) == null) return false;
            return true;
        }

        private Set<ChunkPos> chunkSet() {
            var chunks = new LinkedHashSet<ChunkPos>();
            for (var item : homeChunks) {
                var parts = item.split(",");
                chunks.add(new ChunkPos(Integer.parseInt(parts[0]), Integer.parseInt(parts[1])));
            }
            return Set.copyOf(chunks);
        }

        private List<String> eventNames() { return events.stream().map(event -> (String) event.get("event")).toList(); }

        private List<Map<String, Object>> receiptFiles() {
            try { return listing(receiptsDir()); }
            catch (IOException failure) { return List.of(Map.of("error", failure.toString())); }
        }

        private Path journalFile() { return server.getSavePath(WorldSavePath.ROOT).resolve("data").resolve(SessionRecoveryState.STATE_ID + ".dat"); }

        private Path registryFile() { return server.getSavePath(WorldSavePath.ROOT).resolve("data").resolve(ChamberRegistryState.STATE_ID + ".dat"); }

        private Path receiptsDir() { return server.getSavePath(WorldSavePath.ROOT).resolve("data").resolve("quantumchamber_home_receipts"); }

        private static String fileSha(Path path) {
            try { return Files.exists(path) ? sha256(path) : "ABSENT"; }
            catch (IOException failure) { return "ERROR:" + failure; }
        }

        private void expect(String name, boolean condition, Supplier<String> detail) {
            if (!condition) throw new AssertionError(name + "：" + detail.get());
            observed.put(name, true);
        }
    }
}
