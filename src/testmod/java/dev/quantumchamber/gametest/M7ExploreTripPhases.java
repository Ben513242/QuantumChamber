package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.M7HomeClosurePhases.FRAME;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.HALT_EXIT;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.HALT_FAILED_EXIT;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.JSON;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.LOGGER;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.doorSummary;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.gate;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.listing;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.pose;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.require;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.sha256;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.text;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.writeDurably;

import com.google.gson.JsonParser;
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
import dev.quantumchamber.chamber.ChamberControllerBlockEntity;
import dev.quantumchamber.chamber.ChamberDoorService;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.chamber.ChamberOccupantService;
import dev.quantumchamber.chamber.ChamberOriginAuthority;
import dev.quantumchamber.chamber.ChamberProtectionService;
import dev.quantumchamber.chamber.ChamberSpaceCoordinates;
import dev.quantumchamber.chamber.M7HomeFeedback;
import dev.quantumchamber.collapse.CollapseAuthorities;
import dev.quantumchamber.collapse.HomeEndpointAuthority;
import dev.quantumchamber.collapse.ProjectionLedger;
import dev.quantumchamber.collapse.ProjectionProtectionIndex;
import dev.quantumchamber.collapse.ProjectionWriter;
import dev.quantumchamber.collapse.UniverseAllocationLedger;
import dev.quantumchamber.corridor.CorridorPageManager;
import dev.quantumchamber.corridor.DoorKey;
import dev.quantumchamber.persistence.ChunkSaveCheckpoint;
import dev.quantumchamber.persistence.HomeReceiptStore;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.HomeSessionRecord.Destination;
import dev.quantumchamber.persistence.HomeSessionRecord.EntryEndpoint;
import dev.quantumchamber.persistence.HomeSessionRecord.Explore;
import dev.quantumchamber.persistence.SessionRecoveryRecord.Participant;
import dev.quantumchamber.persistence.SessionRecoveryRecord.SpaceLease;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.registry.ModEffects;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.transfer.SessionTransferService;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.GenerationSettingsSnapshot;
import dev.quantumchamber.universe.Minecraft121SettingsLifecycle;
import dev.quantumchamber.universe.UniverseId;
import dev.quantumchamber.universe.UniverseKeys;
import dev.quantumchamber.universe.UniverseLifecycleService;
import dev.quantumchamber.universe.UniverseRegistryState;
import java.io.IOException;
import java.nio.file.Files;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Stream;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.block.Blocks;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.network.packet.s2c.play.TitleS2CPacket;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.text.TranslatableTextContent;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Identifier;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraft.world.dimension.DimensionType;

/**
 * 僅 testmod（M8 T14）：Windows 原生 explore-trip 族——B→C 的三個移動存檔窗口、一般門列的 CLOSE 縫隙與 V11 的正式 A→B→C→A（M8 spec V11、V16；plan Task 14；
 * SDD {@code t14/design.md}）。8 列（{@link Row}），每列兩個 phase、各一個獨立 JVM。共用的 runner 狀態與 leaf helper 在 {@link M7ExploreRunBase}（自 T13 的
 * {@link M7ExplorePhases.Run} 機械抽出，controller 2026-12-09 決定 D2 (a)）；本檔只寫 8 列的步驟。
 * <ul>
 * <li>第 1～7 列 {@code crash}：fresh 世界蓋 A（正式 {@code attemptArm} 登記），B 是同艙 COMPLETE 投影（關門、供電），參與者 P1 在 B 艙內；以正式 journal 入口造
 *     COLLAPSING(NEW) 的一般門列（沿 T13 fixture），之後由 HomePassage 真的推進 RESOLVE（物化 C）→ PREPARE → READY（B 門 passable 膜）。P1 站在門板中線內側做基線
 *     （世界 checkpoint＋playerdata），再以原生移動走到外側，由正式跨越傳送到 C；在指定的移動存檔窗口（{@code M7HomeTransferWindowMixin}）或結案 cut
 *     （{@code M7HomeCloseWindowMixin}、{@code M7HomeReceiptWindowMixin}）寫 {@code halt.json}、{@code Runtime.halt(77)}。</li>
 * <li>第 1～7 列 {@code reopen}：新 JVM 從磁碟續做；P1 開服即依 playerdata 登入；列收尾（REMOVED）之後靜止 {@link #QUIET_TICKS} tick，正常停服寫 {@code final.json}。</li>
 * <li>第 8 列 {@code formal-continuous-trip}：全程正式操作（沿 T7-4 {@code formal-home-trip}）。A 正式入場 → 選 NEW 門 → 越膜到 B → B 親手關門出發 → 走廊點一般門（NEW）
 *     → 回 B → READY → 越膜到 C → C 親手關門出發 → 點 HOME → 回 C → READY → 越膜回 A 同 XYZ → ALL_CROSSED 收尾 → {@code after-remove} halt。reopen：P1 在 A 登入、
 *     不出發、沒有新 SID，C 的 latch 來自磁碟。</li>
 * </ul>
 * 讀碼定案的前提（T14 草稿審查第 4 節；S 階段實測確認）：{@code HomeClosure.decide} 先比 crossed 與參與者數再看開服集合，所以第 2～7 列是
 * ALL_CROSSED（1.5.0 P5 起第 1 列不再收尾：還沒有人穿過，開服時退回準備中、重新打開）；{@code UniverseLifecycleService.onStarted}
 * 在 SERVER_STARTED 的 default phase 依 catalog 開出 C，早於本 runner 的 AFTER phase，所以 P1 可直接在 C 登入（物化失敗時 {@code setupReopen} 立即失敗）；同一個 END tick 內
 * HomePassage（{@code CollapseService}）排在 HomeClosure（{@code HomeRootFence}）之前，{@code commitCrossed} 同步存下 playerdata 之後才回傳，所以結案 cut 在
 * {@code move-and-save} 之後、可能同一個 tick。
 */
final class M7ExploreTripPhases {
    static final String READY = "ready-committed", MOVE_BEFORE_CROSSED = "move-before-crossed", CROSSED_BEFORE_SAVE = "crossed-before-player-save",
            MOVE_AND_SAVE = "move-and-save", CROSSED = "crossed";
    /** crash 錄製的跨越事件（{@code crossed} 不錄：runner 的事件序列不含它；reopen 出現任何一個都是補傳）。 */
    static final List<String> MOVES = List.of(READY, MOVE_BEFORE_CROSSED, CROSSED_BEFORE_SAVE, MOVE_AND_SAVE);
    static final List<String> REPLAY_EVENTS = List.of(READY, MOVE_BEFORE_CROSSED, CROSSED_BEFORE_SAVE, MOVE_AND_SAVE, CROSSED);
    /** 第 8 列的階段事件（runner 的 {@code continuous-trip} 事件序列，之後接 13 個 cut）。 */
    static final String A_ARRIVED_B = "a-arrived-b", B_DEPARTED = "b-departed", GENERAL_SELECTED = "general-selected", ARRIVED_C = "arrived-c",
            C_DEPARTED = "c-departed", HOME_SELECTED = "home-selected", HOME_ARRIVED_EVENT = "home-arrived";
    static final List<String> CUTS = M7HomeClosurePhases.CUTS;
    /** 收據已存在時續做的事件（沿 close 矩陣的 C 組）。 */
    static final List<String> FROM_EXISTING = List.of("before-door", "after-door", "before-checkpoint", "after-checkpoint", M7HomeClosurePhases.VERIFY_EXISTING,
            "after-recheck", "before-remove", "after-remove");
    /**
     * {@code PASSAGE_TICKS}：等待 NEW 宇宙準備好（RESOLVE 物化、PREPARE 預載與寫投影，到 READY）的上限，沿 T13 explore 族原生列的 {@code PREPARE_TICKS}（第 1～7 列的 C、
     * 第 8 列的 A→B 與 B→C 共用）。{@code HOME_READY_TICKS}：HOME 列返還之後到 READY 的上限，維持原值（M7 formal-home-trip 與 transfer 族的 {@code PASSAGE_TICKS}）。
     */
    static final int HOME_READY_TICKS = 1200;
    static final int READY_TICKS = 200, STEP_TICKS = 800, PASSAGE_TICKS = 2400, CROSS_TICKS = 40, CUT_TICKS = 400, TICKING_TICKS = 400, REOPEN_TICKS = 2400,
            QUIET_TICKS = 40, OFFER_KEYS = 512;
    /** 門板中線的內側與外側（比照 transfer 族）與 P1 所在的欄（local x）。 */
    static final double INSIDE_MIDLINE = 0.7, OUTSIDE_MIDLINE = 0.3, COLUMN = 1.5;
    static final String CLOSED_DOOR = "CLOSED/NONE", OPEN_DOOR = "OPEN/NONE", PASSABLE_DOOR = "OPEN/PASSABLE_X";
    static final String ARRIVED_NEW = "message.quantumchamber.m5.arrived_new", HOME_ARRIVED = M7HomeFeedback.key(M7HomeFeedback.Reason.HOME_ARRIVED);

    /** 8 列（順序即 runner manifest 與 inventory 的順序）。列名不含數字（T4 檔的 nonce 樣式只接受小寫字母與連字號）。 */
    enum Row {
        MOVE_BEFORE_CROSSED_ROW("move-before-crossed", MOVE_BEFORE_CROSSED, MOVES.subList(0, 2), List.of(READY), "NONE", "B"),
        CROSSED_BEFORE_SAVE_ROW("crossed-before-save", CROSSED_BEFORE_SAVE, MOVES.subList(0, 3), CUTS, "ALL_CROSSED", "B"),
        MOVE_AND_SAVE_ROW("move-and-save", MOVE_AND_SAVE, MOVES, CUTS, "ALL_CROSSED", "C"),
        CLOSE_BEFORE_CLOSE("close-before-close", "before-close", join(MOVES, CUTS.subList(0, 1)), CUTS, "ALL_CROSSED", "C"),
        CLOSE_AFTER_DOOR("close-after-door", "after-door", join(MOVES, CUTS.subList(0, 4)), CUTS.subList(2, 13), "ALL_CROSSED", "C"),
        CLOSE_AFTER_PUBLISH("close-after-publish", "after-publish", join(MOVES, CUTS.subList(0, 9)), FROM_EXISTING, "ALL_CROSSED", "C"),
        CLOSE_AFTER_REMOVE("close-after-remove", "after-remove", join(MOVES, CUTS), List.of(), "ALL_CROSSED", "C"),
        CONTINUOUS_TRIP("continuous-trip", "after-remove",
                join(List.of(A_ARRIVED_B, B_DEPARTED, GENERAL_SELECTED, READY, ARRIVED_C, C_DEPARTED, HOME_SELECTED, HOME_ARRIVED_EVENT), CUTS), List.of(), "ALL_CROSSED", "A");

        final String cut, haltOn, reason, loginWorld;
        final List<String> crashEvents, reopenEvents;

        Row(String cut, String haltOn, List<String> crashEvents, List<String> reopenEvents, String reason, String loginWorld) {
            this.cut = cut; this.haltOn = haltOn; this.crashEvents = crashEvents; this.reopenEvents = reopenEvents; this.reason = reason; this.loginWorld = loginWorld;
        }

        String rowName() { return this == CONTINUOUS_TRIP ? "formal-continuous-trip" : "explore-" + cut; }

        /** 1.5.0 P5：crash 時通道已打開、磁碟上還沒有人穿過；開服時退回準備中，P1 走回艙內就重新打開，不收尾。 */
        boolean reopensToReady() { return this == MOVE_BEFORE_CROSSED_ROW; }

        /** halt 在移動存檔窗口（{@code transfer} 通道）；否則在結案 cut（{@code reached} 通道）。 */
        boolean transferCut() { return MOVES.contains(haltOn); }

        /** crash 時一般門列還在（第 1～6 列）：reopen 開服時艙仍 busy、由回程終局 owner 續做。 */
        boolean rowAtHalt() { return this != CLOSE_AFTER_REMOVE && this != CONTINUOUS_TRIP; }

        static Row of(String name) {
            for (var row : values()) if (row.rowName().equals(name)) return row;
            throw new IllegalStateException("M7_HOME_ROW_UNKNOWN：" + name);
        }
    }

    static final List<String> NAMES = Arrays.stream(Row.values()).map(Row::rowName).toList();

    private enum Step {
        SETUP, BASELINE, AWAIT_READY, DOORWAY, AWAIT_CUT,
        A_READY, A_CLOSE, A_SUPERPOSITION, A_RESOLVE, A_PASSAGE, A_CROSS, A_CROSSED, B_START, GENERAL_CORRIDOR, GENERAL_READY, GENERAL_DOORWAY, GENERAL_CROSSED,
        C_START, HOME_SUPERPOSITION, HOME_READY, HOME_DOORWAY,
        REOPEN, QUIET, DONE
    }

    @SafeVarargs
    static List<String> join(List<String>... parts) { return Stream.of(parts).flatMap(List::stream).toList(); }

    private M7ExploreTripPhases() {}

    /** 一個 phase 的 runner。只在 server thread 執行（cut 與錄製的通知由正式 owner 在 server thread 呼叫）。 */
    static final class Run extends M7ExploreRunBase {
        private static final Identifier AFTER = Identifier.of("quantumchamber:m8_explore_trip_after");
        private static final Identifier BEFORE = Identifier.of("quantumchamber:m8_explore_trip_before");
        final Row row;
        private Step step = Step.SETUP;
        /** C（B→C 的目的宇宙）；第 8 列另有 A 旅程的 SID、一般門列與 HOME 列的 SID（{@link #sid} 依序指向目前的列）。 */
        private ServerWorld c;
        private UniverseId bUniverse, cUniverse;
        private UUID aSid, generalSid, homeSid;
        private ChamberControllerBlockEntity cController;
        /** halt 時 P1 磁碟上的 playerdata（reopen 的預期登入位置），與門口中線內側的基線。 */
        private Map<String, Object> expectedLogin, doorwayBaseline, loginPoseSeen;
        private boolean backInside;
        private final List<Map<String, Object>> replays = new ArrayList<>();
        private final List<String> generalCuts = new ArrayList<>();
        private boolean cutArmed, homeCollapsingSeen, generalCollapsingSeen, homeArrivedRecorded;
        /** 第 8 列：C 出發時凍結的 context（EXISTING pool 在候選處理完之後以它重算）。 */
        private CandidatePolicySnapshot cContext;
        private int eventsBeforeQuiet = -1;
        private String worldBeforeQuiet;

        Run(M7HomeClosurePhases.Configuration config) {
            super(config);
            this.row = Row.of(config.row());
        }

        private boolean continuous() { return row == Row.CONTINUOUS_TRIP; }

        @Override public void start() {
            proof.put("producer", "M7HomeProbe");
            proof.put("m7ProbeSchema", 1);
            proof.put("row", row.rowName());
            proof.put("door", "ordinary");
            proof.put("cut", row.cut);
            proof.put("group", "EXPLORE-TRIP");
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
            M7HomeProbe.enableHomePassageAll();
            // 第 8 列：B、C 的協調器出發要開放全部入口（沿 formal-home-trip，在 mod 初始化就生效）。
            if (continuous()) M7HomeProbe.enableEntryAll();
            if (!crashPhase()) {
                // 開服之前讀 crash 的原件：journal 檔與 B（第 8 列另 C）Controller 已存 NBT 的 latch 都是 crash 當下的 bytes。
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
                    var world = config.root().resolve("world");
                    startFiles.put("journalSha256", fileSha(world.resolve("data/" + SessionRecoveryState.STATE_ID + ".dat")));
                    startFiles.put("receipts", listing(world.resolve("data/quantumchamber_home_receipts")));
                    startFiles.put("bLatchOnDisk", M5CollapseDiskEvidence.blockEntityBoolean(DimensionType.getSaveDirectory(worldKey(text(setup, "entryWorld")), world),
                            FRAME.controllerPos(), "RearmRequiresPlayerClose"));
                    startFiles.put("cLatchOnDisk", M5CollapseDiskEvidence.blockEntityBoolean(DimensionType.getSaveDirectory(worldKey(text(setup, "cWorld")), world),
                            FRAME.controllerPos(), "RearmRequiresPlayerClose"));
                } catch (Exception | Error failure) {
                    failures.add("crashReceiptUnreadable：" + failure);
                    LOGGER.error("M8 explore-trip probe：讀不到 crash 的原件", failure);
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
                if (!crashPhase()) setupReopen();
                else if (continuous()) setupContinuous();
                else setupCrash();
            });
        }

        private void tick(MinecraftServer owner) {
            if (owner != server || finished || step == Step.SETUP) return;
            guarded(() -> {
                stepTicks++;
                recordWorlds();
                switch (step) {
                    case BASELINE -> baseline();
                    case AWAIT_READY -> awaitReady();
                    case DOORWAY -> doorway();
                    case AWAIT_CUT -> require(stepTicks <= CUT_TICKS, "cutReached：" + CUT_TICKS + " 個 tick 內沒有走到 " + row.haltOn + "；row=" + journalRow() + " events="
                            + eventNames() + " pose=" + pose(p1()));
                    case A_READY -> aReady();
                    case A_CLOSE -> aClose();
                    case A_SUPERPOSITION -> aSuperposition();
                    case A_RESOLVE -> aResolve();
                    case A_PASSAGE -> aPassage();
                    case A_CROSS -> standAt(overworld, OUTSIDE_MIDLINE, Step.A_CROSSED);
                    case A_CROSSED -> aCrossed();
                    case B_START -> bStart();
                    case GENERAL_CORRIDOR -> generalCorridor();
                    case GENERAL_READY -> generalReady();
                    case GENERAL_DOORWAY -> standAt(b, OUTSIDE_MIDLINE, Step.GENERAL_CROSSED);
                    case GENERAL_CROSSED -> generalCrossed();
                    case C_START -> cStart();
                    case HOME_SUPERPOSITION -> homeSuperposition();
                    case HOME_READY -> homeReady();
                    case HOME_DOORWAY -> homeDoorway();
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
            catch (IOException failure) { LOGGER.error("M8 explore-trip probe：final receipt 寫不出來", failure); }
            LOGGER.info("M7_HOME_END row={} phase={} status={}", row.rowName(), config.phase(), proof.get("status"));
        }

        private void guarded(M7HomeClosurePhases.Checked action) {
            try { action.run(); }
            catch (Exception | Error failure) {
                failures.add(failure.toString());
                LOGGER.error("M8 explore-trip probe 失敗：row={} phase={}", row.rowName(), config.phase(), failure);
                // crash phase 的失敗不 halt（沒有乾淨的 cut）：正常停服，runner 以 M7_HOME_CRASH_STOPPED 回報。
                if (server != null) stop();
            }
        }

        private void next(Step next) { step = next; stepTicks = 0; }

        private ServerPlayerEntity p1() { return connections.isEmpty() || connections.get(0) == null ? null : connections.get(0).player(); }

        // ---- crash phase：第 1～7 列（fixture） ----

        /** A 不供電、以正式 attemptArm 登記；B 是同艙 COMPLETE 投影、關門、供電；P1 帶 QuantumState 在 B 艙內（沿 T13 setupCrash，1 位參與者）。 */
        private void setupCrash() {
            var journal = SessionRecoveryState.get(server);
            expect("freshJournal", journal.allSessions().isEmpty() && journal.allFlushedSessions().isEmpty(), () -> "journal=" + journal.allSessions().keySet());
            expect("freshCatalog", UniverseRegistryState.get(server).flushedRecords().isEmpty(), () -> "catalog 不是空的");
            expect("freshReceipts", !Files.exists(receiptsDir()), () -> "收據目錄已存在");
            overworld.getChunk(FRAME.controllerPos());
            M7HomeClosurePhases.Run.placeChamber(overworld);
            M7HomeClosureGameTests.holdChunks(overworld, FRAME);
            addParticipant();
            M5GameTestSupport.moveInside(p1(), FRAME);
            var controller = (ChamberControllerBlockEntity) overworld.getBlockEntity(FRAME.controllerPos());
            var arm = new ChamberActivationService().attemptArm(overworld, controller);
            expect("originRegistered", arm.accepted() && controller.chamberUuid() != null, () -> "arm=" + arm);
            chamber = controller.chamberUuid();
            M7HomeClosureGameTests.requireCandidateStores(server);
            bUniverse = UniverseId.of(UUID.randomUUID());
            b = M6ProfileProbePhases.fixtureSource(server, bUniverse, "normal");
            var authorities = CollapseAuthorities.get(server);
            var index = ProjectionProtectionIndex.get(server);
            var pending = authorities.writeProjection(new ProjectionLedger.Entry(chamber, bUniverse, DimensionRole.OVERWORLD, FRAME.controllerPos(),
                    FRAME.outwardFacing(), ProjectionLedger.Entry.Status.PENDING));
            index.confirmed(pending);
            M7HomeClosureGameTests.holdChunks(b, FRAME);
            var written = ProjectionWriter.write(b, FRAME, ProjectionWriter.Mode.FIRST_WRITE);
            expect("projectionWritten", written.status() == ProjectionWriter.Status.WRITTEN, () -> "write=" + written);
            bController = (ChamberControllerBlockEntity) b.getBlockEntity(FRAME.controllerPos());
            bController.setInstanceKind(ChamberInstanceKind.PROJECTION);
            index.confirmed(authorities.writeProjection(pending.entry().orElseThrow().withStatus(ProjectionLedger.Entry.Status.COMPLETE)));
            entry = new EntryEndpoint(chamber, bUniverse, b.getRegistryKey().getValue(), DimensionRole.OVERWORLD, FRAME.controllerPos(), FRAME.outwardFacing(),
                    ChamberInstanceKind.PROJECTION);
            root = new ChamberOriginAuthority(chamber, World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, FRAME.controllerPos(), FRAME.outwardFacing(),
                    ChamberInstanceKind.ORIGIN);
            expect("entryValid", HomeEndpointAuthority.inspectEntry(server, entry) == HomeEndpointAuthority.EntryStatus.VALID,
                    () -> "inspectEntry=" + HomeEndpointAuthority.inspectEntry(server, entry));
            var closed = new ChamberDoorService().applyTarget(b, FRAME, ChamberDoorService.DoorState.CLOSED);
            expect("bDoorClosed", closed.succeeded() && CLOSED_DOOR.equals(doorSummary(b)), () -> closed + " door=" + doorSummary(b));
            var power = FRAME.controllerPos().offset(FRAME.outwardFacing());
            ChamberProtectionService.get().authorizedMutation(() -> b.setBlockState(power, Blocks.REDSTONE_BLOCK.getDefaultState(), 3));
            expect("bPowered", b.isReceivingRedstonePower(FRAME.controllerPos()), () -> "B 沒有電");
            var spot = ChamberSpaceCoordinates.position(FRAME, COLUMN, 1, 3.5);
            require(p1().teleport(b, spot.x, spot.y, spot.z, Set.of(), 0, 0) && inB(p1()), "participantInB：" + names.get(0));
            p1().setVelocity(Vec3d.ZERO);
            var setup = baseSetup();
            setup.put("universe", bUniverse.value().toString());
            setup.put("entryWorld", b.getRegistryKey().getValue().toString());
            proof.put("setup", setup);
            next(Step.BASELINE);
        }

        /** A、B 的相關 chunks 就緒之後做世界 checkpoint（P1 的 playerdata 也存下）；之後以 journal 入口造 COLLAPSING(NEW) 的一般門列。 */
        private void baseline() {
            var chunks = chunkSet();
            if (!ChunkSaveCheckpoint.ready(overworld, chunks) || !ChunkSaveCheckpoint.ready(b, chunks)) {
                require(stepTicks <= READY_TICKS, "M7_HOME_CHUNKS_NOT_READY");
                return;
            }
            checkpoint();
            sid = UUID.randomUUID();
            setup().put("sid", sid.toString());
            var collapsing = fixture();
            cUniverse = destinationId();
            setup().put("cUniverse", cUniverse.value().toString());
            setup().put("cWorld", UniverseKeys.world(cUniverse, DimensionRole.OVERWORLD).getValue().toString());
            setup().put("fixtureRow", brief(collapsing));
            next(Step.AWAIT_READY);
        }

        /**
         * 以正式 journal 入口造一般門列（沿 T13 {@code M7ExplorePhases.Run#fixture}，1 位參與者、NEW）：入場 → SUPERPOSITION → 追加兩扇 NEW 門 → 選第一扇 → 返還 → 清租約 →
         * COLLAPSING（寫 Destination）。之後的 RESOLVE、PREPARE、READY 都由 HomePassage 真的推進。
         */
        private HomeSessionRecord fixture() {
            var journal = SessionRecoveryState.get(server);
            var people = List.of(new Participant(ids.get(0), ChamberSpaceCoordinates.position(FRAME, COLUMN, 1, 3.5), Vec3d.ZERO, 0, 0, new NbtCompound(), false));
            var lease = new SpaceLease(0, new BlockBox(670000, 64, 670000, 670006, 70, 670006));
            long at = overworld.getTime();
            var context = context();
            var doors = offers(context);
            var empty = new Explore(context, List.of(), new CandidateSelection.Selectable(), new Destination.None(), Optional.empty());
            var arming = new HomeSessionRecord(sid, chamber, root, entry, people, List.of(lease), SessionState.ARMING, home(-1, -1), Optional.of(empty));
            expect("provisionalClaimed", gate().claimProvisional(server, chamber, sid), () -> "先占失敗");
            committed(journal.admitHome(server, arming), "入場");
            require(gate().finishProvisional(server, chamber, sid), "M8_T14_FIXTURE：入場之後釋放暫占");
            var row0 = restore(journal, arming, arming.withState(SessionState.SUPERPOSITION), "SUPERPOSITION");
            row0 = restore(journal, row0, row0.withExplore(SessionState.SUPERPOSITION, home(-1, -1), empty.withLedger(doors)), "追加候選");
            var chosen = doors.getFirst();
            var selected = empty.withLedger(List.of(chosen))
                    .withSelection(new CandidateSelection.Selected(chosen.doorKey(), chosen.candidate().candidateId(), ids.getFirst(), at, 1));
            row0 = restore(journal, row0, row0.withExplore(SessionState.MEASURED, home(-1, -1), selected), "選一般門");
            var p = row0.participants().getFirst();
            row0 = forward(journal, row0, row0.withProgress(List.of(new Participant(p.playerUuid(), p.sourcePosition(), p.sourceVelocity(), p.yaw(), p.pitch(),
                    p.quantumStateSnapshot(), true))), "返還");
            row0 = forward(journal, row0, row0.withLeases(List.of()), "清租約");
            row0 = restore(journal, row0, row0.withExplore(SessionState.COLLAPSING, home(at, -1), selected.withDestination(Destination.of(chosen.candidate()))), "COLLAPSING");
            expectedDestination = destinationText(chosen.candidate());
            var flushed = row0;
            expect("checkedCollapsing", flushed.equals(journal.allFlushedSessions().get(sid)), () -> "row=" + journalRow());
            return row0;
        }

        /** 以當站（B）為來源凍結的 context（沿 T13 {@code offers}）。 */
        private CandidatePolicySnapshot context() {
            try {
                var saveRoot = server.getSavePath(WorldSavePath.ROOT);
                var entropy = CandidateEntropyState.loadOrCreate(saveRoot, true);
                var discovery = UniverseDiscoveryState.load(saveRoot);
                var source = new SourceFamilyRef.Catalog(entry.universeId(), DimensionRole.OVERWORLD);
                return M6CandidatePolicySelector.forProjectionDeparture(server).freeze(discovery.watermark(), entropy.entropyFingerprint(), source);
            } catch (IOException failure) { throw new IllegalStateException("M8_T14_FIXTURE：讀 entropy 或 discovery 失敗：" + failure, failure); }
        }

        /** 推導出的前兩扇 NEW 門（沿 T13 {@code offers}；至多試 {@link #OFFER_KEYS} 個 key）。 */
        private List<CandidateLedgerEntry> offers(CandidatePolicySnapshot context) {
            try {
                var saveRoot = server.getSavePath(WorldSavePath.ROOT);
                var entropy = CandidateEntropyState.loadOrCreate(saveRoot, true);
                var discovery = UniverseDiscoveryState.load(saveRoot);
                var station = UniverseRegistryState.get(server).flushedRecords().get(entry.universeId()).generation();
                var settings = new SourceGenerationSnapshot(station.rootWorldSeed(), GenerationSettingsSnapshot.fromNbt(station.targetSettingsSnapshot()));
                var resolver = new CandidateResolver(entropy, Minecraft121SettingsLifecycle.registry(), () -> Minecraft121SettingsLifecycle.acquire(server));
                var pool = discovery.eligibleSnapshot(context.discoveryWatermark(), context.sourceFamilyRef());
                var doors = new ArrayList<CandidateLedgerEntry>();
                for (int index = 2; doors.size() < 2; index++) {
                    require(index < 2 + OFFER_KEYS, "M8_T14_FIXTURE：推不出兩扇 NEW 的門（試了 " + OFFER_KEYS + " 個 key）");
                    var key = new DoorKey(sid, index, DoorKey.DoorWallSide.NEGATIVE_LATERAL);
                    var candidate = resolver.resolve(key, context, pool, () -> settings);
                    if (candidate instanceof QuantumCandidate.New) doors.add(new CandidateLedgerEntry(key, candidate));
                }
                return List.copyOf(doors);
            } catch (IOException failure) { throw new IllegalStateException("M8_T14_FIXTURE：讀 entropy 或 discovery 失敗：" + failure, failure); }
        }

        /** HomePassage 推進到 READY（B 門 passable、C 已物化且投影 COMPLETE）之後，P1 站到門口中線內側做基線（世界 checkpoint＋playerdata：最後一次存下的在 B）。 */
        private void awaitReady() {
            var journal = SessionRecoveryState.get(server);
            var flushed = homeRow(journal.allFlushedSessions().get(sid));
            c = server.getWorld(destinationKey());
            boolean ready = flushed != null && flushed.state() == SessionState.PASSAGE_READY && flushed.equals(journal.allSessions().get(sid))
                    && PASSABLE_DOOR.equals(doorSummary(b)) && inB(p1()) && eventNames().contains(READY) && c != null && ChunkSaveCheckpoint.ready(c, chunkSet());
            if (!ready) {
                require(stepTicks <= PASSAGE_TICKS, "readyReached：" + PASSAGE_TICKS + " 個 tick 內沒有 READY；row=" + journalRow() + " door=" + doorSummary(b) + " C="
                        + (c != null) + " events=" + eventNames());
                return;
            }
            expect("readyCommitted", flushed.home().passageOpenedAtGameTime() >= 0 && flushed.home().crossed().isEmpty() && flushed.home().stopReason().isEmpty()
                    && "COMPLETE".equals(projection(cUniverse)), () -> "row=" + brief(flushed) + " projection=" + projection(cUniverse));
            M5GameTestSupport.standInDoorway(p1(), FRAME, COLUMN, 1, INSIDE_MIDLINE, 0, 0, Vec3d.ZERO);
            saveDoorwayBaseline();
            next(Step.DOORWAY);
        }

        /** 基線：世界 checkpoint（A、B、C）與 saveAllPlayerData；磁碟上的 playerdata 必須就是此刻的 pose（第 1、2 列 reopen 的預期登入位置）。 */
        private void saveDoorwayBaseline() {
            var chunks = chunkSet();
            ChunkSaveCheckpoint.save(server, Map.of(overworld, chunks, b, chunks, c, chunks));
            server.getPlayerManager().saveAllPlayerData();
            var at = pose(p1());
            var data = playerData();
            expect("baselineSaved", samePose(data, at), () -> "playerdata=" + data + " pose=" + at);
            doorwayBaseline = at;
            proof.put("doorwayBaseline", Map.of("pose", at, "playerData", data, "journalSha256", fileSha(journalFile()), "gameTime", Long.toString(overworld.getTime())));
        }

        /** 中線內側那一 tick 之後走到外側；下一個 END tick 由正式跨越傳送到 C，走到 cut 點。 */
        private void doorway() {
            M5GameTestSupport.standInDoorway(p1(), FRAME, COLUMN, 1, OUTSIDE_MIDLINE, 0, 0, Vec3d.ZERO);
            cutArmed = true;
            next(Step.AWAIT_CUT);
        }

        // ---- crash phase：第 8 列（全程正式操作，沿 formal-home-trip） ----

        private void setupContinuous() {
            var journal = SessionRecoveryState.get(server);
            expect("freshJournal", journal.allSessions().isEmpty() && journal.allFlushedSessions().isEmpty(), () -> "journal=" + journal.allSessions().keySet());
            expect("freshCatalog", UniverseRegistryState.get(server).flushedRecords().isEmpty(), () -> "catalog 不是空的");
            expect("freshReceipts", !Files.exists(receiptsDir()), () -> "收據目錄已存在");
            overworld.getChunk(FRAME.controllerPos());
            M7HomeClosurePhases.Run.placeChamber(overworld);
            M7HomeClosureGameTests.holdChunks(overworld, FRAME);
            addParticipant();
            M5GameTestSupport.moveInside(p1(), FRAME);
            var controller = (ChamberControllerBlockEntity) overworld.getBlockEntity(FRAME.controllerPos());
            var arm = new ChamberActivationService().attemptArm(overworld, controller);
            expect("originRegistered", arm.accepted() && controller.chamberUuid() != null, () -> "arm=" + arm);
            chamber = controller.chamberUuid();
            root = new ChamberOriginAuthority(chamber, World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, FRAME.controllerPos(), FRAME.outwardFacing(),
                    ChamberInstanceKind.ORIGIN);
            M7HomeClosureGameTests.requireCandidateStores(server);
            proof.put("setup", baseSetup());
            next(Step.A_READY);
        }

        /** A：P1 親手開門、A 供電（開著門不出發）。 */
        private void aReady() {
            if (!ChunkSaveCheckpoint.ready(overworld, chunkSet())) { require(stepTicks <= READY_TICKS, "M7_HOME_CHUNKS_NOT_READY"); return; }
            require(M7HomePassageSupport.useDoor(overworld, FRAME, p1()) && OPEN_DOOR.equals(doorSummary(overworld)), "aDoorOpenedByHand：A 門=" + doorSummary(overworld));
            M7HomePassageSupport.power(overworld, FRAME, true);
            next(Step.A_CLOSE);
        }

        /** A：P1 親手關門，協調器出發 M5 旅程。 */
        private void aClose() {
            require(M7RearmGameTests.sessionsOf(server, chamber).isEmpty(), "aNotStartedWhileOpen：" + M7RearmGameTests.sessionsOf(server, chamber));
            require(M7HomePassageSupport.useDoor(overworld, FRAME, p1()) && CLOSED_DOOR.equals(doorSummary(overworld)), "aDoorClosedByHand：A 門=" + doorSummary(overworld));
            var rows = SessionRecoveryState.get(server).flushedRecords().values().stream().filter(record -> record.chamberUuid().equals(chamber)).toList();
            require(rows.size() == 1 && M7HomePassageSupport.comparator(overworld, FRAME) == 7, "aStartedByHandClose：rows=" + rows.size());
            aSid = rows.getFirst().sessionUuid();
            setup().put("aSid", aSid.toString());
            next(Step.A_SUPERPOSITION);
        }

        /** A 旅程的走廊：P1 以原生互動點 NEW 候選門。 */
        private void aSuperposition() {
            var record = SessionRecoveryState.get(server).flushedRecords().get(aSid);
            var pages = CorridorPageManager.forServer(server);
            if (record == null || record.state() != SessionState.SUPERPOSITION || pages.selectableDoors(aSid).size() != 358 || p1().getServerWorld() != corridor()) {
                require(stepTicks <= STEP_TICKS, "aSuperposition：" + STEP_TICKS + " 個 tick 內 A 旅程沒有就緒；record=" + (record == null ? null : record.state()));
                return;
            }
            var door = M5GameTestSupport.candidateDoor(pages, corridor(), aSid, QuantumCandidate.New.class);
            var result = M5GameTestSupport.interact(corridor(), door.cell(), p1());
            var measured = SessionRecoveryState.get(server).flushedRecords().get(aSid);
            require(result == ActionResult.SUCCESS && measured != null && measured.selectedCandidate().orElse(null) instanceof QuantumCandidate.New,
                    "aNewSelected：" + result);
            bUniverse = UniverseAllocationLedger.deriveUniverseId(((QuantumCandidate.New) measured.selectedCandidate().orElseThrow()).intent().allocationToken());
            setup().put("universe", bUniverse.value().toString());
            next(Step.A_RESOLVE);
        }

        private void aResolve() {
            boolean resolved = UniverseLifecycleService.resolveActive(server, bUniverse).isPresent() && p1().getServerWorld() == overworld;
            if (!resolved) { require(stepTicks <= PASSAGE_TICKS, "aResolved：" + PASSAGE_TICKS + " 個 tick 內沒有 RESOLVE 或沒有返還"); return; }
            M5GameTestSupport.moveInside(p1(), FRAME);
            next(Step.A_PASSAGE);
        }

        private void aPassage() {
            var record = SessionRecoveryState.get(server).flushedRecords().get(aSid);
            if (record == null || record.state() != SessionState.PASSAGE_READY || !M5GameTestSupport.doorPassable(overworld, FRAME)) {
                require(stepTicks <= PASSAGE_TICKS, "aPassageReady：" + PASSAGE_TICKS + " 個 tick 內沒有 PASSAGE_READY；door=" + doorSummary(overworld));
                return;
            }
            M5GameTestSupport.standInDoorway(p1(), FRAME, COLUMN, 1, INSIDE_MIDLINE, 0, 0, Vec3d.ZERO);
            next(Step.A_CROSS);
        }

        /** 中線外側（A、B、C 三段跨越共用）；下一個 END tick 由正式跨越傳送。 */
        private void standAt(ServerWorld from, double z, Step then) {
            require(p1().getServerWorld() == from, "standAt：P1 不在預期的世界：" + pose(p1()));
            M5GameTestSupport.standInDoorway(p1(), FRAME, COLUMN, 1, z, 0, 0, Vec3d.ZERO);
            next(then);
        }

        /** P1 到 B（M5 的列收尾），B＝U 的 COMPLETE 投影；P1 進 B 艙、B 供電（門不是開的就親手開）。 */
        private void aCrossed() {
            var target = UniverseLifecycleService.resolveActive(server, bUniverse).orElse(null);
            boolean done = target != null && p1().getServerWorld() == target && !SessionRecoveryState.get(server).flushedRecords().containsKey(aSid);
            if (!done) { require(stepTicks <= CROSS_TICKS, "aCrossed：" + CROSS_TICKS + " 個 tick 內 P1 沒有到 B 或 M5 的列沒有收尾：" + pose(p1())); return; }
            b = target;
            M7HomeClosureGameTests.holdChunks(b, FRAME);
            entry = endpoint(bUniverse, b);
            expect("projectionWritten", bController() != null && bController().instanceKind() == ChamberInstanceKind.PROJECTION, () -> "B Controller=" + bController);
            expect("entryValid", HomeEndpointAuthority.inspectEntry(server, entry) == HomeEndpointAuthority.EntryStatus.VALID,
                    () -> "inspectEntry=" + HomeEndpointAuthority.inspectEntry(server, entry));
            setup().put("entryWorld", b.getRegistryKey().getValue().toString());
            moveInsideStation(b);
            M7HomePassageSupport.power(b, FRAME, true);
            expect("bPowered", b.isReceivingRedstonePower(FRAME.controllerPos()), () -> "B 沒有電");
            expect("aTripArrivedB", inB(p1()), () -> "pose=" + pose(p1()));
            record(A_ARRIVED_B, b.getRegistryKey().getValue());
            next(Step.B_START);
        }

        /** B 開始 block ticking 之後 P1 親手關 B 門，真實協調器出發（checked ARMING、RecordVersion 3）。 */
        private void bStart() {
            if (!M7HomePassageSupport.entryTicking(b, FRAME) || !ChunkSaveCheckpoint.ready(b, chunkSet())) {
                require(stepTicks <= TICKING_TICKS, "M7_ENTRY_B_NOT_TICKING：" + TICKING_TICKS + " 個 tick 內 B 沒有開始 block ticking");
                return;
            }
            // 沿 formal-home-trip 的 bNotStartedWhileOpen：門開著（aCrossed 之後到這裡的每一個 tick）不出發。
            expect("bNotStartedWhileOpen", M7HomeCorridorGameTests.provisionalSid(chamber) == null && M7RearmGameTests.sessionsOf(server, chamber).isEmpty(),
                    () -> "provisional=" + M7HomeCorridorGameTests.provisionalSid(chamber));
            expect("bDoorClosed", M7HomePassageSupport.useDoor(b, FRAME, p1()) && CLOSED_DOOR.equals(doorSummary(b)), () -> "B 門=" + doorSummary(b));
            var departed = M7HomeCorridorGameTests.homeRow(server, chamber);
            expect("bDepartedByHand", departed != null && departed.state() == SessionState.ARMING && departed.explore().isPresent()
                    && M7HomePassageSupport.comparator(b, FRAME) == 7, () -> "row=" + brief(departed));
            generalSid = sid = departed.sessionUuid();
            setup().put("generalSid", generalSid.toString());
            record(B_DEPARTED, departed.state().name());
            next(Step.GENERAL_CORRIDOR);
        }

        /** B 出發的走廊：P1 以原生移動走到一扇 NEW 一般門前，原生互動點它（沿 T13 selected-returning）。 */
        private void generalCorridor() {
            var journal = SessionRecoveryState.get(server);
            var pages = CorridorPageManager.forServer(server);
            var flushed = homeRow(journal.allFlushedSessions().get(sid));
            boolean ready = flushed != null && flushed.state() == SessionState.SUPERPOSITION && flushed.equals(journal.allSessions().get(sid)) && pages.hasReservation(sid)
                    && pages.currentMappings(sid).epoch() >= 1 && overlayCleared(pages) && !newDoors(flushed).isEmpty()
                    && ChunkSaveCheckpoint.ready(corridor(), leaseChunks(flushed));
            if (!ready) { require(stepTicks <= STEP_TICKS, "generalCorridor：" + STEP_TICKS + " 個 tick 內走廊沒有就緒或沒有 NEW 門；row=" + journalRow()); return; }
            var door = newDoors(flushed).getFirst();
            walk(pages, p1(), approach(door));
            var result = click(p1(), doorCell(pages, door));
            var selected = homeRow(journal.allFlushedSessions().get(sid));
            expect("generalSelectedAtB", result == ActionResult.SUCCESS && selected != null && selected.state() == SessionState.MEASURED && selected.selected()
                    && !selected.homeSelected() && selected.equals(journal.allSessions().get(sid)), () -> "click=" + result + " row=" + brief(selected));
            var candidate = selected.explore().orElseThrow().candidateLedger().getFirst().candidate();
            expectedDestination = destinationText(candidate);
            cUniverse = destinationId();
            setup().put("cUniverse", cUniverse.value().toString());
            setup().put("cWorld", UniverseKeys.world(cUniverse, DimensionRole.OVERWORLD).getValue().toString());
            record(GENERAL_SELECTED, expectedDestination);
            next(Step.GENERAL_READY);
        }

        /** 返還、COLLAPSING、RESOLVE（物化 C）、PREPARE、READY（B 門 passable、比較器 15）之後，P1 站到 B 門口中線內側。 */
        private void generalReady() {
            var journal = SessionRecoveryState.get(server);
            var flushed = homeRow(journal.allFlushedSessions().get(sid));
            if (flushed != null && flushed.state() == SessionState.COLLAPSING) generalCollapsingSeen = true;
            boolean ready = flushed != null && flushed.state() == SessionState.PASSAGE_READY && flushed.equals(journal.allSessions().get(sid))
                    && PASSABLE_DOOR.equals(doorSummary(b)) && inB(p1()) && eventNames().contains(READY) && M7HomePassageSupport.comparator(b, FRAME) == 15;
            if (!ready) {
                require(stepTicks <= PASSAGE_TICKS, "generalReady：" + PASSAGE_TICKS + " 個 tick 內沒有 READY；row=" + journalRow() + " door=" + doorSummary(b));
                return;
            }
            require(generalCollapsingSeen, "generalReady：沒有觀察到 checked COLLAPSING");
            connections.get(0).drainOutbound(Object.class);
            M5GameTestSupport.standInDoorway(p1(), FRAME, COLUMN, 1, INSIDE_MIDLINE, 0, 0, Vec3d.ZERO);
            next(Step.GENERAL_DOORWAY);
        }

        /**
         * P1 到 C（同 XYZ，title {@code m5.arrived_new}）；一般門列以 ALL_CROSSED 收尾（13 個 cut 記在 {@link #generalCuts}、收據 RecordVersion 3、B latch）。之後 P1 進 C 艙、
         * C 供電（門不是開的就親手開）。
         */
        private void generalCrossed() {
            var journal = SessionRecoveryState.get(server);
            c = UniverseLifecycleService.resolveActive(server, cUniverse).orElse(null);
            boolean done = c != null && p1().getServerWorld() == c && !journal.allSessions().containsKey(sid) && !journal.allFlushedSessions().containsKey(sid)
                    && generalCuts.equals(CUTS);
            if (!done) {
                require(stepTicks <= CUT_TICKS, "arrivedC：" + CUT_TICKS + " 個 tick 內 P1 沒有到 C 或一般門列沒有收尾：pose=" + pose(p1()) + " cuts=" + generalCuts);
                return;
            }
            var titles = titles();
            var receipt = receipt(sid);
            expect("arrivedC", titles.equals(List.of(ARRIVED_NEW)) && receipt != null && receipt.explore().isPresent()
                    && receipt.home().closeIntent() instanceof HomeSessionRecord.Close close && close.reason() == HomeSessionRecord.CloseReason.ALL_CROSSED
                    && bController().rearmRequiresPlayerClose(), () -> "titles=" + titles + " receipt=" + receiptFacts(receipt));
            record(ARRIVED_C, c.getRegistryKey().getValue());
            M7HomeClosureGameTests.holdChunks(c, FRAME);
            entry = endpoint(cUniverse, c);
            cController = c.getBlockEntity(FRAME.controllerPos()) instanceof ChamberControllerBlockEntity controller ? controller : null;
            moveInsideStation(c);
            M7HomePassageSupport.power(c, FRAME, true);
            next(Step.C_START);
        }

        /** C 開始 block ticking 之後（門開著的期間不出發），P1 親手關 C 門出發：Context＝CATALOG(C)。EXISTING pool 的斷言在候選處理完之後（{@link #homeSuperposition}）。 */
        private void cStart() {
            if (!M7HomePassageSupport.entryTicking(c, FRAME) || !ChunkSaveCheckpoint.ready(c, chunkSet())) {
                require(stepTicks <= TICKING_TICKS, "M8_C_NOT_TICKING：" + TICKING_TICKS + " 個 tick 內 C 沒有開始 block ticking");
                return;
            }
            expect("cNotStartedWhileOpen", M7HomeCorridorGameTests.provisionalSid(chamber) == null && M7RearmGameTests.sessionsOf(server, chamber).isEmpty(),
                    () -> "provisional=" + M7HomeCorridorGameTests.provisionalSid(chamber));
            require(M7HomePassageSupport.useDoor(c, FRAME, p1()) && CLOSED_DOOR.equals(doorSummary(c)), "cDoorClosedByHand：C 門=" + doorSummary(c));
            var departed = M7HomeCorridorGameTests.homeRow(server, chamber);
            expect("cDepartedByHand", departed != null && departed.state() == SessionState.ARMING && departed.explore().isPresent()
                    && !departed.sessionUuid().equals(generalSid) && M7HomePassageSupport.comparator(c, FRAME) == 7, () -> "row=" + brief(departed));
            homeSid = sid = departed.sessionUuid();
            setup().put("sid", homeSid.toString());
            cContext = departed.explore().orElseThrow().candidateContext();
            expect("contextIsCatalogC", cContext.sourceFamilyRef().equals(new SourceFamilyRef.Catalog(cUniverse, DimensionRole.OVERWORLD))
                    && departed.entryEndpoint().universeId().equals(cUniverse), () -> "context=" + cContext.sourceFamilyRef());
            record(C_DEPARTED, departed.state().name());
            next(Step.HOME_SUPERPOSITION);
        }

        /**
         * C 出發的走廊：候選處理完之後（沿 GT 的 {@code superpositionReady}）核 EXISTING pool（審查 I-4：每一筆 EXISTING 都在凍結的 pool 內、而且不是 C；pool 含 B——B 的
         * discovery 在 A 旅程的 RESOLVE 時寫入，早於 C 出發時凍結的 watermark，B 又是 gameplayEligible），再走到 HOME 門前點它。選定是非同步的（審查 I-1：
         * {@code requestHomeSelect} 只借票、記下請求、回 CONSUME），所以這裡只核受理；RecordVersion 2 在選定 checked 之後核（{@link #homeReady}）。
         */
        private void homeSuperposition() {
            var journal = SessionRecoveryState.get(server);
            var pages = CorridorPageManager.forServer(server);
            var flushed = homeRow(journal.allFlushedSessions().get(sid));
            boolean ready = flushed != null && flushed.state() == SessionState.SUPERPOSITION && flushed.equals(journal.allSessions().get(sid)) && pages.hasReservation(sid)
                    && pages.currentMappings(sid).epoch() >= 1 && overlayCleared(pages) && ChunkSaveCheckpoint.ready(corridor(), leaseChunks(flushed))
                    && candidatesSettled(pages, flushed);
            if (!ready) { require(stepTicks <= STEP_TICKS, "homeSuperposition：" + STEP_TICKS + " 個 tick 內沒有就緒或候選沒有處理完；row=" + journalRow()); return; }
            try {
                var pool = UniverseDiscoveryState.load(server.getSavePath(WorldSavePath.ROOT)).eligibleSnapshot(cContext.discoveryWatermark(), cContext.sourceFamilyRef())
                        .stream().map(record -> record.universeId()).toList();
                var existing = flushed.explore().orElseThrow().candidateLedger().stream().map(CandidateLedgerEntry::candidate)
                        .filter(QuantumCandidate.Existing.class::isInstance).map(candidate -> ((QuantumCandidate.Existing) candidate).universeId()).toList();
                window.put("existingPool", pool.stream().map(id -> id.value().toString()).toList());
                window.put("existingCandidates", existing.size());
                // T14 審查 M-1：EXISTING 至少一筆，成員關係才有辨識力。pool 含 B、policy 的 discoveredWeight 大於 0、走廊候選數百筆，0 筆的機率可忽略（實測 53 筆）。
                expect("existingPoolLegal", pool.contains(bUniverse) && !pool.contains(cUniverse) && !existing.isEmpty()
                        && existing.stream().allMatch(id -> pool.contains(id) && !id.equals(cUniverse)),
                        () -> "pool=" + window.get("existingPool") + " existing=" + existing);
            } catch (IOException failure) { throw new IllegalStateException("existingPoolLegal：讀 discovery 失敗：" + failure, failure); }
            var marker = homeDoorCell(pages, flushed);
            walk(pages, p1(), 11.5);
            var result = click(p1(), marker);
            var holder = gate().homeSelectHolder(server, sid);
            expect("homeSelectRequested", result == ActionResult.CONSUME && holder.isPresent() && holder.get().equals(ids.get(0)), () -> "click=" + result + " holder=" + holder);
            next(Step.HOME_READY);
        }

        /** 候選處理完：current 各實例的候選門都已進 ledger 或延後（沿 GT 的 {@code HomeEntry#candidatesSettled}）。 */
        private boolean candidatesSettled(CorridorPageManager pages, HomeSessionRecord row0) {
            var waiting = new java.util.HashSet<DoorKey>();
            for (var view : pages.currentMappings(sid).instances()) waiting.addAll(M7HomeCorridorGameTests.HomeEntry.candidateKeys(sid, view));
            row0.explore().orElseThrow().candidateLedger().forEach(entry0 -> waiting.remove(entry0.doorKey()));
            var space = M4CandidateTestAccess.space(pages, sid);
            if (space != null) waiting.removeAll((Set<?>) M4CandidateTestAccess.get(M4CandidateTestAccess.get(space, "candidateProgress"), "deferred"));
            return waiting.isEmpty();
        }

        private void homeReady() {
            var journal = SessionRecoveryState.get(server);
            var flushed = homeRow(journal.allFlushedSessions().get(sid));
            if (flushed != null && flushed.homeSelected() && !eventNames().contains(HOME_SELECTED)) {
                // 選定 checked 之後第一次看到（審查 I-1）：列與磁碟都是 RecordVersion 2（沒有 Explore），選定者是 P1。
                var disk = diskFacts();
                expect("homeSelectedRv2", flushed.explore().isEmpty() && Objects.equals(disk.get("recordVersion"), 2)
                        && flushed.home().selection() instanceof HomeSessionRecord.Selected selected && selected.selectedBy().equals(ids.get(0)),
                        () -> "row=" + brief(flushed) + " disk=" + disk.get("recordVersion"));
                record(HOME_SELECTED, flushed.state().name());
            }
            if (flushed != null && flushed.state() == SessionState.COLLAPSING) homeCollapsingSeen = true;
            boolean ready = flushed != null && flushed.state() == SessionState.PASSAGE_READY && flushed.equals(journal.allSessions().get(sid))
                    && PASSABLE_DOOR.equals(doorSummary(c)) && inStation(c, p1()) && M7HomePassageSupport.comparator(c, FRAME) == 15;
            if (!ready) {
                require(stepTicks <= HOME_READY_TICKS, "homeReady：" + HOME_READY_TICKS + " 個 tick 內沒有 READY；row=" + journalRow() + " door=" + doorSummary(c));
                return;
            }
            require(homeCollapsingSeen, "homeReady：沒有觀察到 checked COLLAPSING");
            connections.get(0).drainOutbound(Object.class);
            M5GameTestSupport.standInDoorway(p1(), FRAME, COLUMN, 1, INSIDE_MIDLINE, 0, 0, Vec3d.ZERO);
            next(Step.HOME_DOORWAY);
        }

        /** 走到中線外側；越膜與 ALL_CROSSED 收尾可能在同一個 tick 內完成，所以先武裝 cut（到達的斷言在第一個結案 cut 內做，{@link #homeArrived}）。 */
        private void homeDoorway() {
            require(p1().getServerWorld() == c, "homeDoorway：P1 不在 C：" + pose(p1()));
            M5GameTestSupport.standInDoorway(p1(), FRAME, COLUMN, 1, OUTSIDE_MIDLINE, 0, 0, Vec3d.ZERO);
            cutArmed = true;
            next(Step.AWAIT_CUT);
        }

        /** HOME 列的第一個結案 cut（凍結 CLOSE 之前）：P1 已在 A 同 XYZ、收到 home_arrived、列記下他已跨越。 */
        private void homeArrived() {
            var flushed = homeRow(SessionRecoveryState.get(server).allFlushedSessions().get(sid));
            var titles = titles();
            expect("arrivedAtSameXyz", M7HomePassageSupport.arrivedAt(server, p1(), FRAME, COLUMN, 1, OUTSIDE_MIDLINE) && flushed != null
                    && flushed.home().crossed().equals(List.of(ids.get(0))), () -> "pose=" + pose(p1()) + " row=" + brief(flushed));
            expect("homeArrivedTitle", titles.equals(List.of(HOME_ARRIVED)), () -> "titles=" + titles);
            record(HOME_ARRIVED_EVENT, World.OVERWORLD.getValue());
            homeArrivedRecorded = true;
        }

        // ---- 通知：transfer（移動存檔窗口與 READY）、reached（結案 cut） ----

        @Override public void transfer(String name, UUID session, Object detail) {
            if (server == null || !server.isOnThread()) { failures.add("transferEventOffThread：" + name); return; }
            if (sid == null || !sid.equals(session) || !REPLAY_EVENTS.contains(name)) return;
            try {
                if (!crashPhase()) {
                    if (row.reopensToReady() && READY.equals(name) && !eventNames().contains(READY) && checkedReady()) {
                        record(READY, "PASSAGE_READY");
                        return;
                    }
                    // reopen：任何跨越事件或重開 READY 都是補傳（neverReplayed）。
                    replays.add(Map.of("event", name, "serverTick", server.getTicks()));
                    return;
                }
                if (continuous()) {
                    // 第 8 列只錄一般門列 checked READY 的那一次；HOME 列的 READY 與兩段跨越的窗口事件不錄（runner 的事件序列不含）。
                    if (READY.equals(name) && session.equals(generalSid) && !eventNames().contains(READY) && checkedReady()) record(READY, "PASSAGE_READY");
                    return;
                }
                if (READY.equals(name)) {
                    if (!eventNames().contains(READY) && checkedReady()) record(READY, "PASSAGE_READY");
                    return;
                }
                if (CROSSED.equals(name)) return;
                record(name, detail instanceof HomeSessionRecord h ? h.state().name() : M7HomeClosurePhases.describe(detail));
                if (cutArmed && row.transferCut() && name.equals(row.haltOn)) {
                    transferCutChecks();
                    cut(detail);
                }
            } catch (Exception | Error failure) {
                failures.add("transferEvent：" + name + "：" + failure);
                LOGGER.error("M8 explore-trip probe：transfer 事件處理失敗 {}", name, failure);
                if (crashPhase()) cut(detail); else stop();
            }
        }

        private boolean checkedReady() {
            var journal = SessionRecoveryState.get(server);
            var flushed = homeRow(journal.allFlushedSessions().get(sid));
            return flushed != null && flushed.state() == SessionState.PASSAGE_READY && flushed.equals(journal.allSessions().get(sid));
        }

        /** 第 1～3 列 cut 當下（設計稿 2.1～2.3）。 */
        private void transferCutChecks() {
            var journal = SessionRecoveryState.get(server);
            var flushed = homeRow(journal.allFlushedSessions().get(sid));
            boolean checked = flushed != null && flushed.equals(journal.allSessions().get(sid)) && !journal.rollForwardPending(sid);
            var data = playerData();
            var inC = p1().getServerWorld() == c;
            switch (row) {
                case MOVE_BEFORE_CROSSED_ROW -> {
                    expect("crossedNotWritten", checked && flushed.state() == SessionState.PASSAGE_READY && flushed.home().crossed().isEmpty(), () -> "row=" + brief(flushed));
                    expect("movedToC", inC, () -> "pose=" + pose(p1()));
                    expect("playerDataStillB", samePose(data, doorwayBaseline), () -> "playerdata=" + data + " baseline=" + doorwayBaseline);
                }
                case CROSSED_BEFORE_SAVE_ROW -> {
                    expect("crossedChecked", checked && flushed.state() == SessionState.PASSAGE_READY && flushed.home().crossed().equals(List.of(ids.get(0))),
                            () -> "row=" + brief(flushed));
                    expect("movedToC", inC, () -> "pose=" + pose(p1()));
                    expect("savePlayerDataNotReached", samePose(data, doorwayBaseline), () -> "playerdata=" + data + " baseline=" + doorwayBaseline);
                }
                case MOVE_AND_SAVE_ROW -> {
                    expect("crossedChecked", checked && flushed.state() == SessionState.PASSAGE_READY && flushed.home().crossed().equals(List.of(ids.get(0))),
                            () -> "row=" + brief(flushed));
                    // RETURN 在存檔失敗時也會到達（只記 WARN）：以磁碟上的 playerdata 就是此刻在 C 的 pose 排除（沿 transfer 族）。
                    var at = pose(p1());
                    expect("playerDataSavedAtCut", inC && samePose(data, at), () -> "playerdata=" + data + " pose=" + at);
                }
                default -> throw new IllegalStateException("M8_T14_TRANSFER_CUT_ROW：" + row);
            }
        }

        /** 回程終局 owner 的 13 個 cut 與收據事件。第 8 列：一般門列的記在 {@link #generalCuts}，HOME 列的照名稱錄、{@code after-remove} halt。 */
        @Override public void reached(String name, UUID session, Object detail) {
            if (server == null || !server.isOnThread()) { failures.add("eventOffThread：" + name); return; }
            try {
                if (continuous() && crashPhase() && session != null && session.equals(generalSid)) {
                    generalCuts.add(name);
                    return;
                }
                if (sid == null || !sid.equals(session)) { failures.add("foreignSession：" + name + " session=" + session); return; }
                if (continuous() && crashPhase() && cutArmed && !homeArrivedRecorded) homeArrived();
                record(name, M7HomeClosurePhases.describe(detail));
                if (!crashPhase()) return;
                if (!cutArmed || row.transferCut()) { failures.add("closeEventBeforeArm：" + name); return; }
                if (name.equals(row.haltOn)) {
                    closeCutChecks();
                    cut(detail);
                }
            } catch (RuntimeException | Error failure) {
                failures.add("eventRecord：" + name + "：" + failure);
                LOGGER.error("M8 explore-trip probe：事件記錄失敗 {}", name, failure);
                // 審查第 5 節：斷言失敗不必等 AWAIT_CUT 逾時——crash 直接以 HALT_REFUSED（78）結束，reopen 停服。
                if (crashPhase()) cut(detail); else stop();
            }
        }

        /** 第 4～8 列 cut 當下（設計稿 2.4～2.8）。 */
        private void closeCutChecks() {
            var journal = SessionRecoveryState.get(server);
            var flushed = homeRow(journal.allFlushedSessions().get(sid));
            var receipt = receipt(sid);
            var one = List.of(ids.get(0));
            boolean crossed = flushed != null ? flushed.home().crossed().equals(one) : receipt != null && receipt.home().crossed().equals(one);
            boolean published = receipt != null && receipt.explore().isPresent() && receipt.explore().orElseThrow().candidateLedger().size() == 1
                    && receipt.home().closeIntent() instanceof HomeSessionRecord.Close close && close.reason() == HomeSessionRecord.CloseReason.ALL_CROSSED;
            if (row != Row.CONTINUOUS_TRIP) expect("crossedChecked", crossed, () -> "row=" + brief(flushed) + " receipt=" + receiptFacts(receipt));
            switch (row) {
                case CLOSE_BEFORE_CLOSE -> expect("noCloseAtCut", flushed != null && flushed.home().closeIntent() instanceof HomeSessionRecord.None && receipt == null
                        && !bController().rearmRequiresPlayerClose(), () -> "row=" + brief(flushed));
                case CLOSE_AFTER_DOOR -> {
                    expect("closeCommittedAtCut", flushed != null && flushed.home().closeIntent() instanceof HomeSessionRecord.Close close
                            && close.reason() == HomeSessionRecord.CloseReason.ALL_CROSSED && receipt == null, () -> "row=" + brief(flushed));
                    expect("bDoorChangedAtCut", OPEN_DOOR.equals(doorSummary(b)), () -> "B 門=" + doorSummary(b));
                }
                case CLOSE_AFTER_PUBLISH -> expect("receiptPublishedAtCut", published && flushed != null, () -> "receipt=" + receiptFacts(receipt));
                case CLOSE_AFTER_REMOVE -> {
                    expect("removedAtCut", flushed == null && !journal.allSessions().containsKey(sid) && bController().rearmRequiresPlayerClose(), () -> "row=" + brief(flushed));
                    expect("receiptPublishedAtCut", published, () -> "receipt=" + receiptFacts(receipt));
                }
                case CONTINUOUS_TRIP -> {
                    expect("closedAllCrossed", receipt != null && receipt.home().closeIntent() instanceof HomeSessionRecord.Close close
                            && close.reason() == HomeSessionRecord.CloseReason.ALL_CROSSED && receipt.home().crossed().equals(one), () -> "receipt=" + receiptFacts(receipt));
                    expect("receiptRv2", receipt != null && receipt.explore().isEmpty() && flushed == null, () -> "receipt=" + receiptFacts(receipt));
                }
                default -> throw new IllegalStateException("M8_T14_CLOSE_CUT_ROW：" + row);
            }
        }

        // ---- crash phase：cut 與 halt ----

        private void cut(Object detail) {
            expect("cutReached", true, () -> "");
            cutHits++;
            halt(detail);
        }

        /** crash：只有乾淨的 halt（第一次 hit、沒有失敗、停服尚未開始、事件序列恰為預定）以 77 結束；否則 HALT_REFUSED、78（沿 T13）。 */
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
                halt.put("crashPointFailure", "none");
                halt.put("ending", "HALT");
                halt.put("events", events);
                halt.put("observed", observed);
                halt.put("window", window);
                halt.put("generalCuts", generalCuts);
                halt.put("detail", M7HomeClosurePhases.describe(detail));
                halt.put("atHalt", haltSnapshot());
                halt.put("expectedLogin", expectedLogin);
                halt.put("haltServerTick", server.getTicks());
                halt.put("haltTimeUtc", Instant.now().toString());
                writeDurably(config.evidence().resolve("halt.json"), JSON.toJson(halt));
            } catch (Exception | Error failure) {
                LOGGER.error("M8 explore-trip probe：halt receipt 寫不出來", failure);
                exit = HALT_FAILED_EXIT;
            }
            if (exit != HALT_EXIT) LOGGER.error("M8 explore-trip probe：不是乾淨的 halt（{}），以 {} 結束", refused, exit);
            Runtime.getRuntime().halt(exit);
        }

        /** halt 當下（runner 的 {@code atHalt} 契約：flushed、playerWorld、playerDataWorld、receipt、bLatched、bDoor、journalSha256）。 */
        private Map<String, Object> haltSnapshot() {
            var s = new LinkedHashMap<String, Object>();
            var journal = SessionRecoveryState.get(server);
            s.put("current", rowFacts(journal.allSessions().get(sid)));
            s.put("flushed", rowFacts(journal.allFlushedSessions().get(sid)));
            s.put("pending", rowFacts(journal.pendingSessions().get(sid)));
            s.put("disk", diskFacts());
            s.put("receipt", receiptFacts(receipt(sid)));
            s.put("receipts", receiptFiles());
            s.put("journalSha256", fileSha(journalFile()));
            var data = playerData();
            expectedLogin = data;
            s.put("playerData", data);
            s.put("playerDataWorld", worldCode(String.valueOf(data.get("world"))));
            s.put("playerWorld", worldCode(p1().getServerWorld().getRegistryKey().getValue().toString()));
            s.put("pose", pose(p1()));
            s.put("bLatched", bController().rearmRequiresPlayerClose());
            s.put("bDoor", doorSummary(b));
            s.put("cLatched", cController != null && cController.rearmRequiresPlayerClose());
            s.put("busy", gate().globalChamberBusy(server, chamber));
            s.put("expectedDestination", expectedDestination == null ? "NONE" : expectedDestination);
            s.put("gameTime", Long.toString(overworld.getTime()));
            return s;
        }

        // ---- reopen phase ----

        private void setupReopen() {
            require(crash != null, "M7_HOME_CRASH_RECEIPT_MISSING");
            expect("crashReceiptMatches", "HALT".equals(text(crash, "status")) && "crash".equals(text(crash, "phase")) && row.rowName().equals(text(crash, "row"))
                    && config.nonce().equals(text(crash, "nonce")) && !config.startupNonce().equals(text(crash, "startupNonce"))
                    && crash.getAsJsonArray("refused").isEmpty() && crash.get("hit").getAsInt() == 1, () -> "crash 的 status／row／nonce／hit 不符");
            var setup = crash.getAsJsonObject("setup");
            var atHalt = crash.getAsJsonObject("atHalt");
            proof.put("setup", JSON.fromJson(setup, Map.class));
            expect("journalBytesFromCrash", Objects.equals(startFiles.get("journalSha256"), text(atHalt, "journalSha256")),
                    () -> startFiles.get("journalSha256") + " vs " + text(atHalt, "journalSha256"));
            b = server.getWorld(worldKey(text(setup, "entryWorld")));
            c = server.getWorld(worldKey(text(setup, "cWorld")));
            bUniverse = UniverseId.of(UUID.fromString(text(setup, "universe")));
            cUniverse = UniverseId.of(UUID.fromString(text(setup, "cUniverse")));
            require(b != null && c != null, "M8_T14_WORLDS_AT_START：B=" + (b != null) + " C=" + (c != null));
            entry = endpoint(bUniverse, b);
            root = new ChamberOriginAuthority(chamber, World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, FRAME.controllerPos(), FRAME.outwardFacing(),
                    ChamberInstanceKind.ORIGIN);
            var journal = SessionRecoveryState.get(server);
            var flushed = homeRow(journal.allFlushedSessions().get(sid));
            var start = new LinkedHashMap<String, Object>();
            start.put("row", rowFacts(flushed));
            start.put("busy", gate().globalChamberBusy(server, chamber));
            start.put("gameTime", Long.toString(overworld.getTime()));
            proof.put("start", start);
            if (row.reopensToReady()) {
                expect("reopenedAtStartup", flushed != null && flushed.state() == SessionState.COLLAPSING && flushed.home().passageOpenedAtGameTime() == -1
                        && flushed.home().crossed().isEmpty(), () -> "row=" + brief(flushed));
            }
            if (row.rowAtHalt()) expect("busyAtStart", flushed != null && gate().globalChamberBusy(server, chamber), () -> "開服時列不在或艙不 busy：" + start);
            // P1 依 crash 前存下的 playerdata 登入（開服即登入；第 1、2 列在 B、第 3～7 列在 C、第 8 列在 A）。
            var connection = connect(0);
            connections.set(0, connection);
            loginPoseSeen = pose(connection.player());
            var expected = crash.getAsJsonObject("atHalt").getAsJsonObject("playerData");
            proof.put("loginPose", loginPoseSeen);
            proof.put("loginWorld", worldCode(String.valueOf(loginPoseSeen.get("world"))));
            expect("loginPose", Objects.equals(loginPoseSeen.get("world"), text(expected, "world")) && Objects.equals(loginPoseSeen.get("x"), text(expected, "x"))
                    && Objects.equals(loginPoseSeen.get("y"), text(expected, "y")) && Objects.equals(loginPoseSeen.get("z"), text(expected, "z")),
                    () -> "login=" + loginPoseSeen + " expected=" + expected);
            next(Step.REOPEN);
        }

        /** 等列收尾（不在記憶體、不在 flushed、沒有 pending）；之後驗終局，靜止 {@link #QUIET_TICKS} tick。 */
        private void reopenTick() {
            var journal = SessionRecoveryState.get(server);
            if (row.reopensToReady()) {
                reopenToReady(homeRow(journal.allFlushedSessions().get(sid)));
                return;
            }
            boolean gone = !journal.allSessions().containsKey(sid) && !journal.allFlushedSessions().containsKey(sid) && !journal.pendingSessions().containsKey(sid);
            if (!gone) {
                require(stepTicks <= REOPEN_TICKS, "M8_T14_END_TIMEOUT：" + REOPEN_TICKS + " 個 tick 內沒有收尾；row=" + journalRow() + " events=" + eventNames());
                return;
            }
            verifyEnd();
            eventsBeforeQuiet = events.size();
            worldBeforeQuiet = p1().getServerWorld().getRegistryKey().getValue().toString();
            next(Step.QUIET);
        }

        /** 登入位置在門口中線內側（還不算艙內）：走回艙內，等同一趟重新打開到同一個目的地。 */
        private void reopenToReady(HomeSessionRecord flushed) {
            if (!backInside) {
                // 沒有 B 來源票的話，沒有人在附近時投影艙不會載入，等待到期也取消不了，艙就一直算使用中。
                if (homeTicket() == null) {
                    require(stepTicks <= READY_TICKS, "homeSourceTicketTaken：退回準備中之後沒有取得 B 來源票");
                    return;
                }
                expect("homeSourceTicketTaken", eventNames().isEmpty(), () -> "events=" + eventNames());
                backInside = true;
                var spot = Vec3d.ofBottomCenter(ChamberGeometry.localToWorld(FRAME, 1, 1, 3));
                require(p1().teleport(b, spot.x, spot.y, spot.z, Set.of(), 0, 0) && inB(p1()), "participantBackInB");
            }
            if (!eventNames().contains(READY) || !PASSABLE_DOOR.equals(doorSummary(b))) {
                require(stepTicks <= REOPEN_TICKS, "REOPEN_READY_TIMEOUT：" + REOPEN_TICKS + " 個 tick 內沒有重新打開；row=" + journalRow() + " events=" + eventNames());
                return;
            }
            var crashOpened = Long.parseLong(text(crash.getAsJsonObject("atHalt").getAsJsonObject("flushed"), "opened"));
            var h = flushed.home();
            expect("reopenedForSixtySeconds", h.passageOpenedAtGameTime() >= crashOpened && h.passageExpiresAtGameTime() == h.passageOpenedAtGameTime() + 1200
                    && h.crossed().isEmpty() && h.closeIntent() instanceof HomeSessionRecord.None, () -> "row=" + brief(flushed));
            expect("sameDestination", flushed.explore().orElseThrow().destination().equals(new HomeSessionRecord.Destination.Universe(cUniverse)), () -> "row=" + brief(flushed));
            expect("stayedInB", p1().getServerWorld() == b, () -> "pose=" + pose(p1()));
            expect("noReceipt", receipt(sid) == null, () -> "receipt=" + receiptFacts(receipt(sid)));
            expect("neverReplayed", replays.isEmpty(), () -> "replays=" + replays);
            var steps = stepFailures();
            expect("noStepFailures", steps.isEmpty(), () -> "steps=" + steps);
            eventsBeforeQuiet = events.size();
            worldBeforeQuiet = p1().getServerWorld().getRegistryKey().getValue().toString();
            next(Step.QUIET);
        }

        private void verifyEnd() {
            var receipt = receipt(sid);
            var crashReceipt = crash.getAsJsonObject("atHalt").getAsJsonObject("receipt");
            // 收尾的列 crossed 都是 P1（審查 M-6）。
            var crossedExpected = List.of(ids.get(0));
            boolean exact = receipt != null && receipt.home().crossed().equals(crossedExpected) && receipt.home().closeIntent() instanceof HomeSessionRecord.Close close
                    && close.reason().name().equals(row.reason) && (row == Row.CONTINUOUS_TRIP ? receipt.explore().isEmpty()
                    : receipt.explore().isPresent() && receipt.explore().orElseThrow().candidateLedger().size() == 1);
            var endFacts = receiptFacts(receipt);
            // 收據已在 crash 時發佈（第 6、7 列）：<sid>.dat 的 bytes 與殘留的暫存檔都和 crash 當下相同（verify-existing 不重寫、不刪暫存檔，HomeReceiptStore；審查 M-1）。
            if (!continuous() && crashReceipt.get("present").getAsBoolean())
                exact &= Objects.equals(text(crashReceipt, "sha256"), endFacts.get("sha256")) && JSON.toJsonTree(endFacts.get("temporaries")).equals(crashReceipt.get("temporaries"));
            boolean receiptExact = exact;
            var inWorld = p1().getServerWorld();
            switch (row) {
                case CROSSED_BEFORE_SAVE_ROW -> expect("stayedInB", inWorld == b, () -> "pose=" + pose(p1()));
                case CONTINUOUS_TRIP -> expect("cLatchFromDisk", "true".equals(startFiles.get("cLatchOnDisk")), () -> "cLatchOnDisk=" + startFiles.get("cLatchOnDisk"));
                default -> expect("arrivedInC", inWorld == c && "C".equals(proof.get("loginWorld")), () -> "pose=" + pose(p1()));
            }
            if (row.rowAtHalt()) {
                var crashCrossed = JSON.toJsonTree(crash.getAsJsonObject("atHalt").getAsJsonObject("flushed").get("crossed"));
                var startCrossed = JSON.toJsonTree(((Map<?, ?>) ((Map<?, ?>) proof.get("start")).get("row")).get("crossed"));
                var endCrossed = JSON.toJsonTree(receipt == null ? List.of() : receipt.home().crossed().stream().map(UUID::toString).toList());
                expect("crossedFromDisk", crashCrossed.equals(startCrossed) && crashCrossed.equals(endCrossed), () -> "crash=" + crashCrossed + " start=" + startCrossed + " end=" + endCrossed);
            }
            if (row == Row.CLOSE_AFTER_DOOR || row == Row.CLOSE_AFTER_PUBLISH || row == Row.CLOSE_AFTER_REMOVE)
                expect("receiptExact", receiptExact, () -> "receipt=" + receiptFacts(receipt));
            if (row == Row.CLOSE_AFTER_REMOVE) expect("bLatchFromDisk", "true".equals(startFiles.get("bLatchOnDisk")), () -> "bLatchOnDisk=" + startFiles.get("bLatchOnDisk"));
            if (!continuous() && row != Row.CLOSE_AFTER_REMOVE) {
                b.getChunk(FRAME.controllerPos());
                expect("bLatchedAtEnd", bController().rearmRequiresPlayerClose(), () -> "B latch=false");
            }
            expect("neverReplayed", replays.isEmpty(), () -> "replays=" + replays);
            var steps = stepFailures();
            expect("noStepFailures", steps.isEmpty(), () -> "steps=" + steps);
            expect("removedAtEnd", !gate().globalChamberBusy(server, chamber), () -> "收尾之後艙仍 busy");
        }

        /**
         * 終局之後 {@link #QUIET_TICKS} tick：沒有新事件、P1 不換世界；第 8 列另核沒有新 SID、P1 仍在 A 原處。第 8 列這兩項只是「靜止」見證（T14 審查 M-4）：P1 登入在
         * A 門口（到達位置在中線外側、不在艙內），C 沒有人，所以不論 C 的 latch 是否生效都不會有新 SID，幾乎恆真。保留它們是為了抓「開服之後系統自行出發或傳送」這類回歸；
         * C latch 的實際狀態由 {@code cLatchFromDisk}（開服前讀 Controller 已存的 NBT）驗，latch 的效果（有人在艙內、門關、有電也不出發）由 M7 formal-home-trip 與
         * GT 的 {@code homeReentry}（B）驗。要在這一列驗 C 的效果得讓 P1 走進 C 艙並等 C 的協調器評估，runner 的終局世界契約也要改，不在本列範圍。
         */
        private void quiet() {
            if (stepTicks < QUIET_TICKS) return;
            var at = p1().getServerWorld().getRegistryKey().getValue().toString();
            expect("quietKept", events.size() == eventsBeforeQuiet && at.equals(worldBeforeQuiet) && replays.isEmpty(), () -> "events=" + eventNames() + " world=" + at);
            if (continuous()) {
                expect("originalPlayerStill", pose(p1()).equals(loginPoseSeen), () -> "login=" + loginPoseSeen + " now=" + pose(p1()));
                expect("noNewSid", M7RearmGameTests.sessionsOf(server, chamber).isEmpty() && M7HomeCorridorGameTests.homeRow(server, chamber) == null
                        && M7HomeCorridorGameTests.provisionalSid(chamber) == null, () -> "sessions=" + M7RearmGameTests.sessionsOf(server, chamber));
            }
            proof.put("quiet", Map.of("ticks", stepTicks));
            proof.put("end", endSnapshot());
            passed = failures.isEmpty();
            next(Step.DONE);
            stop();
        }

        /** runner 的 {@code end} 契約：kind、flushed、busy、playerWorld、receipt、bLatched。 */
        private Map<String, Object> endSnapshot() {
            var s = new LinkedHashMap<String, Object>();
            var journal = SessionRecoveryState.get(server);
            var flushed = homeRow(journal.allFlushedSessions().get(sid));
            boolean gone = flushed == null && !journal.allSessions().containsKey(sid) && !journal.pendingSessions().containsKey(sid);
            s.put("kind", gone ? "REMOVED" : flushed == null ? "PENDING" : flushed.state().name());
            s.put("flushed", rowFacts(flushed));
            s.put("busy", gate().globalChamberBusy(server, chamber));
            s.put("playerWorld", worldCode(p1().getServerWorld().getRegistryKey().getValue().toString()));
            s.put("receipt", receiptFacts(receipt(sid)));
            if (b.isChunkLoaded(FRAME.controllerPos().getX() >> 4, FRAME.controllerPos().getZ() >> 4) || !continuous()) {
                b.getChunk(FRAME.controllerPos());
                s.put("bLatched", bController().rearmRequiresPlayerClose());
            } else s.put("bLatched", "NOT_READ");
            s.put("journalSha256", fileSha(journalFile()));
            s.put("gameTime", Long.toString(overworld.getTime()));
            return s;
        }

        // ---- 輔助 ----

        private void addParticipant() {
            var id = UUID.randomUUID();
            ids.add(id);
            names.add("m8-" + id.toString().substring(0, 8));
            connections.add(connect(0));
            p1().addStatusEffect(new StatusEffectInstance(ModEffects.QUANTUM_STATE, 1_000_000));
        }

        private Map<String, Object> baseSetup() {
            var setup = new LinkedHashMap<String, Object>();
            setup.put("chamber", chamber.toString());
            setup.put("participants", List.of(Map.of("uuid", ids.get(0).toString(), "name", names.get(0))));
            setup.put("homeChunks", homeChunks);
            return setup;
        }

        private EntryEndpoint endpoint(UniverseId universe, ServerWorld world) {
            return new EntryEndpoint(chamber, universe, world.getRegistryKey().getValue(), DimensionRole.OVERWORLD, FRAME.controllerPos(), FRAME.outwardFacing(),
                    ChamberInstanceKind.PROJECTION);
        }

        /** 把 P1 以原生移動放進 {@code world} 的艙內；門不是開的就親手開（沿 formal-home-trip 的 A 旅程之後）。 */
        private void moveInsideStation(ServerWorld world) {
            var spot = ChamberSpaceCoordinates.position(FRAME, COLUMN, 1, 3.5);
            require(new SessionTransferService().move(p1(), world, spot, Vec3d.ZERO, 0, 0) && inStation(world, p1()), "M8_T14_MOVE_REFUSED：" + pose(p1()));
            p1().setVelocity(Vec3d.ZERO);
            try { connections.get(0).confirmTeleport(); }
            catch (IllegalStateException none) { /* 沒有待確認的原生傳送封包 */ }
            if (!OPEN_DOOR.equals(doorSummary(world)))
                require(M7HomePassageSupport.useDoor(world, FRAME, p1()) && OPEN_DOOR.equals(doorSummary(world)), "stationDoorOpenedByHand：門=" + doorSummary(world));
        }

        private static boolean inStation(ServerWorld world, ServerPlayerEntity player) {
            return player != null && player.getServerWorld() == world && ChamberOccupantService.contains(ChamberGeometry.interiorBox(FRAME), player.getBoundingBox());
        }

        private static RegistryKey<World> worldKey(String id) { return RegistryKey.of(RegistryKeys.WORLD, Identifier.of(id)); }

        /** 世界的代號：A（overworld）、B、C；其他世界照原 id。 */
        private String worldCode(String id) {
            if (World.OVERWORLD.getValue().toString().equals(id)) return "A";
            if (b != null && b.getRegistryKey().getValue().toString().equals(id)) return "B";
            if (c != null && c.getRegistryKey().getValue().toString().equals(id)) return "C";
            if (crash != null && id.equals(text(crash.getAsJsonObject("setup"), "cWorld"))) return "C";
            return id;
        }

        private HomeSessionRecord receipt(UUID session) {
            if (session == null) return null;
            try { return new HomeReceiptStore(server.getSavePath(WorldSavePath.ROOT)).lookup(session).orElse(null); }
            catch (IOException failure) { throw new IllegalStateException("receipt：讀收據失敗：" + failure, failure); }
        }

        /** 收據的摘要（runner 只讀 present、recordVersion、close；sha256 是收據檔的 bytes）。 */
        private Map<String, Object> receiptFacts(HomeSessionRecord receipt) {
            var facts = new LinkedHashMap<String, Object>();
            facts.put("present", receipt != null);
            if (receipt != null) {
                facts.put("recordVersion", receipt.explore().isPresent() ? 3 : 2);
                facts.put("state", receipt.state().name());
                facts.put("close", M7HomeClosurePhases.Run.closeFacts(receipt.home().closeIntent()));
                facts.put("crossed", receipt.home().crossed().stream().map(UUID::toString).toList());
                facts.put("ledger", receipt.explore().map(explore -> explore.candidateLedger().size()).orElse(-1));
                // 本 SID 的收據檔（<sid>.dat）的 bytes；其他檔（publish 的暫存檔）另列名字（審查 M-1：不再以「只有一個檔」判定）。
                var files = receiptFiles();
                facts.put("sha256", files.stream().filter(file -> (receipt.sessionUuid() + ".dat").equals(file.get("name"))).map(file -> String.valueOf(file.get("sha256")))
                        .findFirst().orElse("ABSENT"));
                facts.put("temporaries", files.stream().map(file -> String.valueOf(file.get("name"))).filter(name -> !name.equals(receipt.sessionUuid() + ".dat")).sorted().toList());
                facts.put("text", brief(receipt));
            }
            return facts;
        }

        /** 磁碟上 P1 的 playerdata（世界與座標，字串格式同 {@link M7HomeClosurePhases#pose}；沿 transfer 族）。 */
        private Map<String, Object> playerData() {
            var facts = new LinkedHashMap<String, Object>();
            try {
                var file = server.getSavePath(WorldSavePath.PLAYERDATA).resolve(ids.get(0) + ".dat");
                facts.put("exists", Files.exists(file));
                if (Files.exists(file)) {
                    var nbt = NbtIo.readCompressed(file, NbtSizeTracker.ofUnlimitedBytes());
                    facts.put("world", nbt.getString("Dimension"));
                    var position = nbt.getList("Pos", NbtElement.DOUBLE_TYPE);
                    facts.put("x", Double.toString(position.getDouble(0)));
                    facts.put("y", Double.toString(position.getDouble(1)));
                    facts.put("z", Double.toString(position.getDouble(2)));
                    facts.put("sha256", sha256(file));
                }
            } catch (IOException | RuntimeException failure) { facts.put("error", failure.toString()); }
            return facts;
        }

        private static boolean samePose(Map<String, Object> data, Map<String, Object> pose) {
            return pose != null && Boolean.TRUE.equals(data.get("exists")) && Objects.equals(data.get("world"), pose.get("world")) && Objects.equals(data.get("x"), pose.get("x"))
                    && Objects.equals(data.get("y"), pose.get("y")) && Objects.equals(data.get("z"), pose.get("z"));
        }

        /** P1 收到的 title（translatable key；沿 formal-home-trip）。 */
        private List<String> titles() {
            var keys = new ArrayList<String>();
            for (var packet : connections.get(0).drainOutbound(Object.class))
                if (packet instanceof TitleS2CPacket title)
                    keys.add(title.text().getContent() instanceof TranslatableTextContent translatable ? translatable.getKey() : title.text().getString());
            return keys;
        }
    }
}
