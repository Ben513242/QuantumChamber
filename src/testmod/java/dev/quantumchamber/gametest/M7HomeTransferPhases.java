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
import dev.quantumchamber.chamber.ChamberActivationService;
import dev.quantumchamber.chamber.ChamberControllerBlockEntity;
import dev.quantumchamber.chamber.ChamberDoorService;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.chamber.ChamberLifecycleService;
import dev.quantumchamber.chamber.ChamberOccupantService;
import dev.quantumchamber.chamber.ChamberOriginAuthority;
import dev.quantumchamber.chamber.ChamberProtectionService;
import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.chamber.ChamberSessionGateway;
import dev.quantumchamber.chamber.ChamberSpaceCoordinates;
import dev.quantumchamber.chamber.QuantumBulkheadBlock;
import dev.quantumchamber.collapse.CollapseAuthorities;
import dev.quantumchamber.collapse.HomeClosure;
import dev.quantumchamber.collapse.HomeEndpointAuthority;
import dev.quantumchamber.collapse.HomeTicketFaultFixture;
import dev.quantumchamber.collapse.ProjectionLedger;
import dev.quantumchamber.collapse.ProjectionProtectionIndex;
import dev.quantumchamber.collapse.ProjectionWriter;
import dev.quantumchamber.corridor.CorridorPageManager;
import dev.quantumchamber.corridor.DoorKey;
import dev.quantumchamber.persistence.ChunkSaveCheckpoint;
import dev.quantumchamber.persistence.HomeReceiptStore;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.HomeSessionRecord.EntryEndpoint;
import dev.quantumchamber.persistence.HomeSessionRecord.Home;
import dev.quantumchamber.persistence.HomeSessionRecord.None;
import dev.quantumchamber.persistence.HomeSessionRecord.RootReason;
import dev.quantumchamber.persistence.HomeSessionRecord.Seal;
import dev.quantumchamber.persistence.HomeSessionRecord.Selected;
import dev.quantumchamber.persistence.HomeSessionRecord.Unselected;
import dev.quantumchamber.persistence.JournalSession;
import dev.quantumchamber.persistence.SessionRecoveryRecord;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.registry.ModBlocks;
import dev.quantumchamber.registry.ModEffects;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.superposition.SuperpositionWorld;
import dev.quantumchamber.transfer.SessionTransferService;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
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
import java.util.function.Supplier;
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
 * 僅 testmod（M7 T6-7a）：Windows 原生 transfer 族——HomePassage 的跨越窗口、READY 之後的 AUTHORITY_UNREADABLE 封存、HOME_CHECK_WAIT 與開服掃描之後的 B 端再操作
 * （T6 設計稿第 8、9 節；plan :361、:270 的 Q2 (b)）。7 列（{@link Row}），每列兩個 phase、各一個獨立 JVM：
 * <ul>
 * <li>{@code crash}：fresh 世界蓋 A（正式 {@code attemptArm} 登記）與 B 的 COMPLETE 投影（關門、供電）。第 1～3 列以正式 {@code startHome}→點 HOME 門→返還→COLLAPSING→PREPARE→READY
 *     入場（{@link M7HomeProbe#enableHomePassageAll}：HomePassage 真的推進），參與者在 B 門口中線內側時做基線（世界 checkpoint＋playerdata），走到外側由正式跨越在
 *     {@code mixin.M7HomeTransferWindowMixin} 的 cut 點 halt。第 4～6 列以正式 journal 入口造 DORMANT，參與者由 A 原生移動進 B 艙（真 B 觸發）→PREPARE（第 6 列延遲第一張 A 準備票的
 *     FULL）→READY（第 4、5 列之後 arm AUTHORITY_UNREADABLE），在 SEALED(AU) 或 HOME_CHECK_WAIT 的 cut 點做原生 checkpoint 後 halt（第 5 列 checkpoint 之前把世界時間設到期限之後）。
 *     第 7 列沿 {@code restart-enable-before-entry}：DORMANT、參與者在 B 艙內，持同 SID guard 以正式 {@code setEnabled(false)} 停用 A（根事件排隊、registry 落盤 disabled、stop 未落），halt。
 *     cut 寫 {@code halt.json} 後 {@code Runtime.halt(77)}。</li>
 * <li>{@code reopen}：新 JVM 開同一個世界，從磁碟續做；HomePassage 推進本 JVM 的全部 SID（同上）。各列的終局見 {@link Row} 與設計稿 9.1；正常停服（{@code final.json}），
 *     SERVER_STOPPING 之後核 A 準備票歸零（方案 #19）。</li>
 * </ul>
 * 事件錄製規則（設計稿第 8 節，沿 T5-5）：transfer 事件只錄本 SID；cut 事件在 crash phase 寫 halt receipt 後 halt，reopen 只錄。close／收據事件照名稱錄進同一個序列。
 * runner（{@code m7-home-probe.ps1}）比對事件名稱序列、crash 當下的狀態與兩個 phase 的 Java 斷言。
 */
final class M7HomeTransferPhases {
    static final String MOVE_BEFORE_CROSSED = "move-before-crossed", CROSSED_BEFORE_SAVE = "crossed-before-player-save", MOVE_AND_SAVE = "move-and-save",
            SEALED_UNREADABLE = "sealed-unreadable", CHECK_WAIT = "check-wait", ROOT_TICKET = "root-ticket-acquired", READY_COMMITTED = "ready-committed",
            CROSSED = "crossed", ENTRY_STOPPED = "entry-stopped", ROOT_EVENT = "root-event";
    /** 跨越相關的事件（reopen 出現任一個都是補傳）。 */
    static final List<String> REPLAY_EVENTS = List.of(MOVE_BEFORE_CROSSED, CROSSED_BEFORE_SAVE, MOVE_AND_SAVE, CROSSED);
    static final int READY_TICKS = 200, STEP_TICKS = 800, PASSAGE_TICKS = 1200, CUT_TICKS = 40, CHECK_WAIT_TICKS = 400, REOPEN_TICKS = 1600, NORMALIZE_TICKS = 40,
            QUIET_TICKS = 40;
    /** 門板中線的內側與外側（M5 §10.3；比照 {@code M7HomePassageSupport.INSIDE_MIDLINE／OUTSIDE_MIDLINE}）與參與者所在的欄（local x）。 */
    static final double INSIDE_MIDLINE = 0.7, OUTSIDE_MIDLINE = 0.3, COLUMN = 1.5;
    static final String PASSABLE_DOOR = "OPEN/PASSABLE_X", SEALED_MEMBRANE = "OPEN/SEALED_X", CLOSED_DOOR = "CLOSED/NONE", OPEN_DOOR = "OPEN/NONE";

    /** 7 列（順序即 runner manifest 與 inventory 的順序；列名就是 cut 名）。 */
    enum Row {
        MOVE_BEFORE_CROSSED_ROW("move-before-crossed"), CROSSED_BEFORE_PLAYER_SAVE("crossed-before-player-save"), MOVE_AND_SAVE_ROW("move-and-save"),
        READY_UNREADABLE_EARLY("ready-unreadable-early"), READY_UNREADABLE_LATE("ready-unreadable-late"), LATE_FULL_PREPARE("late-full-prepare"),
        B_REENTRY_AFTER_ENABLE("b-reentry-after-enable");

        final String rowName;

        Row(String rowName) { this.rowName = rowName; }

        /** 第 1～3 列：正式成功入場（startHome→選門→返還→COLLAPSING→PREPARE→READY）之後跨越。 */
        boolean formalEntry() { return ordinal() <= MOVE_AND_SAVE_ROW.ordinal(); }

        /** 第 4、5 列：READY 之後 AUTHORITY_UNREADABLE 封存。 */
        boolean unreadable() { return this == READY_UNREADABLE_EARLY || this == READY_UNREADABLE_LATE; }

        /** 第 4～6 列：正式 journal 入口造 DORMANT，之後真 B 觸發。 */
        boolean dormantTrigger() { return unreadable() || this == LATE_FULL_PREPARE; }

        /** crash phase 的 cut 事件（第 7 列在 probe 的 END tick 持同 SID guard halt，沒有 mixin cut 事件）。 */
        String cutEvent() {
            return switch (this) {
                case MOVE_BEFORE_CROSSED_ROW -> MOVE_BEFORE_CROSSED;
                case CROSSED_BEFORE_PLAYER_SAVE -> CROSSED_BEFORE_SAVE;
                case MOVE_AND_SAVE_ROW -> MOVE_AND_SAVE;
                case READY_UNREADABLE_EARLY, READY_UNREADABLE_LATE -> SEALED_UNREADABLE;
                case LATE_FULL_PREPARE -> CHECK_WAIT;
                case B_REENTRY_AFTER_ENABLE -> "registry-saved";
            };
        }

        /** crash phase 走到 cut 為止的事件序列。 */
        List<String> crashEvents() {
            return switch (this) {
                case MOVE_BEFORE_CROSSED_ROW -> List.of(ROOT_TICKET, READY_COMMITTED, MOVE_BEFORE_CROSSED);
                case CROSSED_BEFORE_PLAYER_SAVE -> List.of(ROOT_TICKET, READY_COMMITTED, MOVE_BEFORE_CROSSED, CROSSED_BEFORE_SAVE);
                case MOVE_AND_SAVE_ROW -> List.of(ROOT_TICKET, READY_COMMITTED, MOVE_BEFORE_CROSSED, CROSSED_BEFORE_SAVE, MOVE_AND_SAVE);
                case READY_UNREADABLE_EARLY, READY_UNREADABLE_LATE -> List.of(ROOT_TICKET, READY_COMMITTED, SEALED_UNREADABLE);
                case LATE_FULL_PREPARE -> List.of(ROOT_TICKET, CHECK_WAIT);
                case B_REENTRY_AFTER_ENABLE -> List.of();
            };
        }

        /**
         * reopen 續行到 READY、不收尾：第 6 列（準備中就 crash），與第 1 列（1.5.0 P5：通道已打開、磁碟上還沒有人穿過，開服時由 {@code RestartReopen} 退回準備中）。
         */
        boolean reopensToReady() { return this == LATE_FULL_PREPARE || this == MOVE_BEFORE_CROSSED_ROW; }

        /** reopen 的事件序列：{@link #reopensToReady} 的列續行到 READY（不收尾）；其他列由回程終局 owner 收尾（close 13 cut）。 */
        List<String> reopenEvents() {
            return reopensToReady() ? List.of(ROOT_TICKET, READY_COMMITTED) : M7HomeClosurePhases.CUTS;
        }

        /** reopen 預期的收尾原因（{@link #reopensToReady} 的列不收尾：NONE）。 */
        String closeReason() {
            return switch (this) {
                case READY_UNREADABLE_EARLY, READY_UNREADABLE_LATE -> "RESTART_CLOSED";
                case CROSSED_BEFORE_PLAYER_SAVE, MOVE_AND_SAVE_ROW -> "ALL_CROSSED";
                case MOVE_BEFORE_CROSSED_ROW, LATE_FULL_PREPARE -> "NONE";
                case B_REENTRY_AFTER_ENABLE -> "ROOT_DISABLED";
            };
        }

        /** crash 當下 checked 列的 Crossed 是否含參與者（第 2、3 列）。 */
        boolean crossedAtHalt() { return this == CROSSED_BEFORE_PLAYER_SAVE || this == MOVE_AND_SAVE_ROW; }

        /** reopen 的登入世界是 A（第 3 列）；其他列登入在 B。 */
        boolean loginInA() { return this == MOVE_AND_SAVE_ROW; }

        static Row of(String name) {
            for (var row : values()) if (row.rowName.equals(name)) return row;
            throw new IllegalStateException("M7_HOME_ROW_UNKNOWN：" + name);
        }
    }

    static final List<String> NAMES = java.util.Arrays.stream(Row.values()).map(row -> row.rowName).toList();

    private enum Step { SETUP, BASELINE, AWAIT_SUPERPOSITION, AWAIT_READY, DOORWAY, AWAIT_CUT, OUTSIDE_B, AWAIT_ARM, AWAIT_UNREADABLE, CHAIN_READY, REOPEN, QUIET, DONE }

    private M7HomeTransferPhases() {}

    /** 一個 phase 的 runner。只在 server thread 執行（cut 通知由正式 owner 在 server thread 呼叫）。 */
    static final class Run implements M7HomeProbe.Phase {
        private static final Identifier AFTER = Identifier.of("quantumchamber:m7_home_transfer_after");
        private static final Identifier BEFORE = Identifier.of("quantumchamber:m7_home_transfer_before");
        private static final Identifier EARLY = Identifier.of("quantumchamber:m7_home_transfer_early");
        private static final Identifier STOP_AFTER = Identifier.of("quantumchamber:m7_home_transfer_stop_after");
        final M7HomeClosurePhases.Configuration config;
        final Row row;
        private final Map<String, Object> proof = new LinkedHashMap<>();
        private final List<String> failures = new ArrayList<>();
        private final Map<String, Boolean> observed = new LinkedHashMap<>();
        private final List<Map<String, Object>> events = new ArrayList<>();
        private final List<Map<String, Object>> trace = new ArrayList<>();
        private final Map<String, Object> startFiles = new LinkedHashMap<>();
        private final Map<String, Object> early = new LinkedHashMap<>();
        private final Map<String, Object> stopFacts = new LinkedHashMap<>();
        private MinecraftServer server;
        private ServerWorld overworld, b;
        private UUID chamber, sid, participantId;
        private String participantName;
        private ConnectedGameTestPlayer participant;
        private ChamberControllerBlockEntity bController;
        private EntryEndpoint entry;
        private ChamberOriginAuthority root;
        private List<String> homeChunks;
        private Step step = Step.SETUP;
        private int stepTicks, cutHits, startedTick = -1, outsideTicks = -1;
        private boolean finished, passed, collapsingSeen, readySeen, reopenedSeen, rootTicketSeen, entryTicketSeen, insideAtStart, loggedIn, backInside, firstReopenTick = true;
        private volatile boolean stoppingSeen;
        private JsonObject crash;
        /**
         * reopen：{@code quantumchamber} logger 的擷取（沿 T6-6 GameTest 的見證）。HomePassage 對本 SID 的推進丟出例外（{@code stepFailed} 的 WARN），或第 4、5 列出現
         * SEALED(AUTHORITY_UNREADABLE) 的重試（INFO／WARN）都算回程被推進或嘗試重開：資料層會拒絕帶通道時間的 COLLAPSING，嘗試本身只留在 log。
         */
        private LogCapture logs;
        private Map<String, Object> expectedLogin, loginPose, endPose;
        private final Map<String, String> lastWorld = new LinkedHashMap<>();
        private int eventsBeforeQuiet;
        private String rowBeforeQuiet;

        Run(M7HomeClosurePhases.Configuration config) {
            this.config = config;
            this.row = Row.of(config.row());
        }

        private boolean crashPhase() { return config.phase().equals("crash"); }

        @Override public void start() {
            proof.put("producer", "M7HomeProbe");
            proof.put("m7ProbeSchema", 1);
            proof.put("row", row.rowName);
            proof.put("door", "ordinary");
            proof.put("cut", row.rowName);
            proof.put("group", "TRANSFER");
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
            // 設計稿 9.1：原生列以 homePassageAll 讓 HomePassage 真的推進（crash 與 reopen 都是）。
            M7HomeProbe.enableHomePassageAll();
            if (!crashPhase()) {
                // 開服之前讀 crash 留下的原件：journal 檔的 bytes 就是 crash 當下（cut 的 checkpoint 之後）的狀態。
                try {
                    crash = JsonParser.parseString(Files.readString(config.evidence().resolveSibling("crash").resolve("halt.json"))).getAsJsonObject();
                    var setup = crash.getAsJsonObject("setup");
                    chamber = UUID.fromString(text(setup, "chamber"));
                    sid = UUID.fromString(text(setup, "sid"));
                    participantId = UUID.fromString(text(setup, "participant"));
                    participantName = text(setup, "participantName");
                    startFiles.put("journalSha256", sha256(config.root().resolve("world/data/" + SessionRecoveryState.STATE_ID + ".dat")));
                } catch (Exception | Error failure) {
                    failures.add("crashReceiptUnreadable：" + failure);
                    LOGGER.error("M7 transfer probe：讀不到 crash 的原件", failure);
                }
                proof.put("startFiles", startFiles);
                if (row == Row.B_REENTRY_AFTER_ENABLE) {
                    proof.put("early", early);
                    ServerLifecycleEvents.SERVER_STARTED.addPhaseOrdering(EARLY, Event.DEFAULT_PHASE);
                    ServerLifecycleEvents.SERVER_STARTED.register(EARLY, this::early);
                }
            }
            ServerLifecycleEvents.SERVER_STARTED.addPhaseOrdering(Event.DEFAULT_PHASE, AFTER);
            ServerLifecycleEvents.SERVER_STARTED.register(AFTER, this::started);
            ServerTickEvents.END_SERVER_TICK.addPhaseOrdering(Event.DEFAULT_PHASE, AFTER);
            ServerTickEvents.END_SERVER_TICK.register(AFTER, this::tick);
            ServerLifecycleEvents.SERVER_STOPPING.addPhaseOrdering(BEFORE, Event.DEFAULT_PHASE);
            ServerLifecycleEvents.SERVER_STOPPING.register(BEFORE, this::stopping);
            ServerLifecycleEvents.SERVER_STOPPING.addPhaseOrdering(Event.DEFAULT_PHASE, STOP_AFTER);
            ServerLifecycleEvents.SERVER_STOPPING.register(STOP_AFTER, this::stoppingAfter);
            ServerLifecycleEvents.SERVER_STOPPED.addPhaseOrdering(Event.DEFAULT_PHASE, AFTER);
            ServerLifecycleEvents.SERVER_STOPPED.register(AFTER, this::stopped);
            LOGGER.info("M7_HOME_BEGIN row={} phase={} startupNonce={}", row.rowName, config.phase(), config.startupNonce());
        }

        // ---- 生命週期 ----

        /** 第 7 列 reopen：SERVER_STARTED 的預設 phase 之前（{@code HomeRootFence} 的開服掃描尚未執行）。記下磁碟載入的狀態，做首個 maintenance call（direct enable）。 */
        private void early(MinecraftServer owner) {
            try {
                require(failures.isEmpty(), "M7_HOME_PRESTART_FAILED " + failures);
                var journal = SessionRecoveryState.get(owner);
                var registry = ChamberRegistryState.get(owner).registry();
                var flushed = journal.allFlushedSessions().get(sid);
                early.put("gameTime", owner.getOverworld().getTime());
                early.put("row", flushed == null ? null : String.valueOf(flushed));
                early.put("stopped", flushed instanceof HomeSessionRecord h && h.home().stopReason().isPresent());
                var record = registry.records().get(chamber);
                early.put("registryEnabled", record != null && record.enabled());
                boolean enabled = new ChamberLifecycleService(registry).setEnabled(chamber, true);
                var after = registry.records().get(chamber);
                var rowAfter = journal.allSessions().get(sid);
                early.put("enableBeforeScan", enabled);
                early.put("registryEnabledAfterEnable", after != null && after.enabled());
                early.put("rowAfterEnable", rowAfter == null ? null : String.valueOf(rowAfter));
            } catch (Exception | Error failure) {
                failures.add("early：" + failure);
                LOGGER.error("M7 transfer probe：開服掃描前的觀察失敗", failure);
            }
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
                if (crashPhase()) setupCrash(); else setupReopen();
            });
        }

        private void tick(MinecraftServer owner) {
            if (owner != server || finished || step == Step.SETUP) return;
            guarded(() -> {
                stepTicks++;
                switch (step) {
                    case BASELINE -> baseline();
                    case AWAIT_SUPERPOSITION -> awaitSuperposition();
                    case AWAIT_READY -> awaitReady();
                    case DOORWAY -> doorway();
                    case AWAIT_CUT -> require(stepTicks <= (row == Row.LATE_FULL_PREPARE ? CHECK_WAIT_TICKS : CUT_TICKS),
                            "cutReached：沒有走到 " + row.cutEvent() + "；row=" + journalRow() + " events=" + eventNames() + " door=" + doorSummary(b));
                    case OUTSIDE_B -> outsideB();
                    case AWAIT_ARM -> awaitArm();
                    case CHAIN_READY -> chainReady();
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
            try {
                var before = new LinkedHashMap<String, Object>();
                before.put("rootTicket", rootLeasePresent());
                before.put("rootRefs", rootRefs());
                stopFacts.put("before", before);
            } catch (RuntimeException | Error failure) { failures.add("stopFactsBefore：" + failure); }
            try { if (participant != null) participant.close(); }
            catch (RuntimeException failure) { failures.add("closeParticipant：" + failure); }
        }

        /** SERVER_STOPPING 的預設 phase 之後（{@code HomeRootTickets} 的停服釋票已執行）：方案 #19，A 準備票歸零。 */
        private void stoppingAfter(MinecraftServer owner) {
            if (owner != server || crashPhase()) return;
            try {
                var after = new LinkedHashMap<String, Object>();
                boolean lease = rootLeasePresent();
                int refs = rootRefs();
                after.put("rootTicket", lease);
                after.put("rootRefs", refs);
                stopFacts.put("after", after);
                expect("rootTicketReleasedAtStop", !lease && refs == 0, () -> "停服之後 A 準備票仍在：lease=" + lease + " refs=" + refs);
                if (row.reopensToReady()) {
                    var before = (Map<?, ?>) stopFacts.get("before");
                    expect("readyTicketHeldBeforeStop", before != null && Boolean.TRUE.equals(before.get("rootTicket")) && ((Number) before.get("rootRefs")).intValue() > 0,
                            () -> "停服之前 READY 的 A 準備票不在：" + before);
                    expect("rootTicketReleased", !lease && refs == 0, () -> "停服之後 A 準備票仍在");
                }
            } catch (RuntimeException | Error failure) {
                failures.add("stopFacts：" + failure);
                LOGGER.error("M7 transfer probe：停服之後的 A 準備票核對失敗", failure);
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
            proof.put("stop", stopFacts);
            proof.put("observed", observed);
            proof.put("status", passed && failures.isEmpty() && stoppingSeen ? "PASS" : "FAIL");
            try { writeDurably(config.evidence().resolve("final.json"), JSON.toJson(proof)); }
            catch (IOException failure) { LOGGER.error("M7 transfer probe：final receipt 寫不出來", failure); }
            LOGGER.info("M7_HOME_END row={} phase={} status={}", row.rowName, config.phase(), proof.get("status"));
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
                LOGGER.error("M7 transfer probe 失敗：row={} phase={}", row.rowName, config.phase(), failure);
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
            // A：M5 collapse probe 的原艙寫法；參與者帶 QuantumState 在 A 艙內、A 不供電時以正式 attemptArm 登記（比照 close 列與 corridor 族）。
            overworld.getChunk(FRAME.controllerPos());
            M7HomeClosurePhases.Run.placeChamber(overworld);
            M7HomeClosureGameTests.holdChunks(overworld, FRAME);
            participantId = UUID.randomUUID();
            participantName = "m7-" + participantId.toString().substring(0, 8);
            participant = connect();
            var player = participant.player();
            player.addStatusEffect(new StatusEffectInstance(ModEffects.QUANTUM_STATE, 1_000_000));
            M5GameTestSupport.moveInside(player, FRAME);
            var controller = (ChamberControllerBlockEntity) overworld.getBlockEntity(FRAME.controllerPos());
            var arm = new ChamberActivationService().attemptArm(overworld, controller);
            expect("originRegistered", arm.accepted() && controller.chamberUuid() != null, () -> "arm=" + arm);
            chamber = controller.chamberUuid();
            M7HomeClosureGameTests.requireCandidateStores(server);
            // B：同 Chamber 已確認 COMPLETE 的投影，關門、以紅石塊供電（B 的物理訊號 OK）；crash phase 以測試票保持 B。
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
            var power = FRAME.controllerPos().offset(FRAME.outwardFacing());
            // 第 1～3 列比照 corridor 族同時供電 A（投影艙電路 spec 第 4 節：出發時要 A 有電；點 HOME 門的 SELECT_CHECK 也要）；第 4～7 列 A 不供電（參與者在 A 艙內等待，不會出發；
            // HomePassage 不查 A 電位）。
            ChamberProtectionService.get().authorizedMutation(() -> {
                b.setBlockState(power, Blocks.REDSTONE_BLOCK.getDefaultState(), 3);
                if (row.formalEntry()) overworld.setBlockState(power, Blocks.REDSTONE_BLOCK.getDefaultState(), 3);
                return null;
            });
            expect("bPowered", b.isReceivingRedstonePower(FRAME.controllerPos()) && (!row.formalEntry() || overworld.isReceivingRedstonePower(FRAME.controllerPos())),
                    () -> "B=" + b.isReceivingRedstonePower(FRAME.controllerPos()) + " A=" + overworld.isReceivingRedstonePower(FRAME.controllerPos()));
            var setup = new LinkedHashMap<String, Object>();
            setup.put("chamber", chamber.toString());
            setup.put("universe", universe.toString());
            setup.put("entryWorld", b.getRegistryKey().getValue().toString());
            setup.put("participant", participantId.toString());
            setup.put("participantName", participantName);
            setup.put("homeChunks", homeChunks);
            proof.put("setup", setup);
            if (row.formalEntry()) {
                // 參與者在 B 艙內（corridor 族的位置，local x 在門口欄 1.5）；之後以正式 startHome 入場。
                var spot = Vec3d.ofBottomCenter(ChamberGeometry.localToWorld(FRAME, 1, 1, 3));
                require(player.teleport(b, spot.x, spot.y, spot.z, Set.of(), 0, 0) && player.getServerWorld() == b, "participantInB");
                player.setVelocity(Vec3d.ZERO);
                expect("participantsInB", inB(player), () -> "pose=" + pose(player));
            } else {
                sid = UUID.randomUUID();
                setup.put("sid", sid.toString());
                var dormant = dormant(journal);
                setup.put("homeRow", String.valueOf(dormant));
                if (row == Row.B_REENTRY_AFTER_ENABLE) {
                    // 1.3.3 S11：B 有電而且參與者在 B 艙內時，DORMANT 會自動續行。所以先留在 A（B 艙外），到停用與 halt 的那個 tick 才進 B（chainReady）。
                    require(player.getServerWorld() == overworld && !inB(player), "M7_TRANSFER_PARTICIPANT_NOT_OUTSIDE_B");
                } else {
                    // 真 B 觸發：參與者先在 A 艙內（B 艙外），HomePassage 觀察到他在艙外之後才原生移動進 B 艙內。
                    expect("participantOutsideB", player.getServerWorld() == overworld && !inB(player), () -> "pose=" + pose(player));
                    if (row == Row.LATE_FULL_PREPARE) {
                        M7HomeProbe.blockRootFull(sid, 1);
                        expect("rootFullArmed", M7HomeProbe.rootFullBlockedLeases(sid) == 0, () -> "延遲 FULL 的登記不是空的");
                    }
                }
            }
            step = Step.BASELINE;
            stepTicks = 0;
        }

        /** 經正式 journal 入口走到已選定、全員返回、無租約的 MEASURED（HOME DORMANT；沿 {@code M7HomeChainPhases.dormant}）。 */
        private HomeSessionRecord dormant(SessionRecoveryState journal) {
            var lease = new SessionRecoveryRecord.SpaceLease(0, new BlockBox(610000, 64, 610000, 610006, 70, 610006));
            var empty = new Home(new Unselected(), -1, -1, -1, List.of(), List.of(), Optional.empty(), -1, new None(), Optional.empty());
            var out = List.of(new SessionRecoveryRecord.Participant(participantId, Vec3d.ZERO, Vec3d.ZERO, 0, 0, new NbtCompound(), false));
            var back = List.of(new SessionRecoveryRecord.Participant(participantId, Vec3d.ZERO, Vec3d.ZERO, 0, 0, new NbtCompound(), true));
            var arming = new HomeSessionRecord(sid, chamber, root, entry, out, List.of(lease), SessionState.ARMING, empty);
            expect("provisionalClaimed", gate().claimProvisional(server, chamber, sid), () -> "先占失敗");
            expect("checkedArming", journal.admitHome(server, arming).committed() && gate().finishProvisional(server, chamber, sid), () -> "ARMING 未 checked");
            var active = new HomeSessionRecord(sid, chamber, root, entry, out, List.of(lease), SessionState.SUPERPOSITION, empty);
            expect("checkedSuperposition", journal.commitHomeRestore(server, arming, active).committed(), () -> "SUPERPOSITION 未 checked");
            var selected = new Home(new Selected(new DoorKey(sid, 1, DoorKey.DoorWallSide.POSITIVE_LATERAL), participantId, overworld.getTime()), -1, -1, -1,
                    List.of(), List.of(), Optional.empty(), -1, new None(), Optional.empty());
            var measured = new HomeSessionRecord(sid, chamber, root, entry, out, List.of(lease), SessionState.MEASURED, selected);
            expect("checkedHomeSelection", journal.commitHomeRestore(server, active, measured).committed(), () -> "HOME 選擇未 checked");
            var returned = new HomeSessionRecord(sid, chamber, root, entry, back, List.of(lease), SessionState.MEASURED, selected);
            expect("checkedReturned", journal.commitHomeRollForward(server, measured, returned).committed(), () -> "返回 B 未 checked");
            var dormant = new HomeSessionRecord(sid, chamber, root, entry, back, List.of(), SessionState.MEASURED, selected);
            expect("checkedDormant", journal.commitHomeRollForward(server, returned, dormant).committed(), () -> "清除租約未 checked");
            return dormant;
        }

        /** 基線：A、B 的相關 chunks 就緒之後做世界 checkpoint 與 saveAllPlayerData；第 1～3 列接著以正式 startHome 入場，第 4～6 列等 HomePassage 觀察到艙外。 */
        private void baseline() throws Exception {
            var chunks = chunkSet();
            if (!ChunkSaveCheckpoint.ready(overworld, chunks) || !ChunkSaveCheckpoint.ready(b, chunks)) {
                require(stepTicks <= READY_TICKS, "M7_HOME_CHUNKS_NOT_READY");
                return;
            }
            if (row == Row.B_REENTRY_AFTER_ENABLE) { step = Step.CHAIN_READY; stepTicks = 0; chainReady(); return; }
            checkpoint();
            var baseline = new LinkedHashMap<String, Object>();
            baseline.put("pose", pose(participant.player()));
            baseline.put("aDoor", doorSummary(overworld));
            baseline.put("bDoor", doorSummary(b));
            baseline.put("registrySha256", fileSha(registryFile()));
            baseline.put("journalSha256", fileSha(journalFile()));
            baseline.put("registryEnabled", registryEnabled());
            baseline.put("gameTime", overworld.getTime());
            proof.put("baseline", baseline);
            expect("baselineSaved", registryEnabled() && listing(receiptsDir()).isEmpty() && !"ABSENT".equals(baseline.get("registrySha256")), () -> "baseline=" + baseline);
            if (row.formalEntry()) {
                var result = gate().startHome(b, bController, List.of(participantId));
                expect("homeStarted", result == ChamberSessionGateway.StartResult.STAGING, () -> "startHome=" + result);
                var departed = M7HomeCorridorGameTests.homeRow(server, chamber);
                require(departed != null, "M7_TRANSFER_NO_CHECKED_ROW");
                sid = departed.sessionUuid();
                setup().put("sid", sid.toString());
                LOGGER.info("M7_TRANSFER_STARTED row={} sid={}", row.rowName, sid);
                step = Step.AWAIT_SUPERPOSITION;
            } else step = Step.OUTSIDE_B;
            stepTicks = 0;
        }

        // ---- crash phase：第 1～3 列（正式入場） ----

        /** SUPERPOSITION 就緒（mapping 已發布、入口 overlay 已寫完、走廊租約與 B 的 chunks 就緒）→ 以原生移動走到 HOME 門、真互動點門（照抄 corridor 族）。 */
        private void awaitSuperposition() {
            var journal = SessionRecoveryState.get(server);
            var pages = CorridorPageManager.forServer(server);
            var flushed = homeRow(journal.allFlushedSessions().get(sid));
            boolean ready = flushed != null && flushed.state() == SessionState.SUPERPOSITION && flushed.equals(journal.allSessions().get(sid))
                    && pages.hasReservation(sid) && pages.currentMappings(sid).epoch() >= 1 && overlayCleared(pages)
                    && ChunkSaveCheckpoint.ready(corridor(), leaseChunks(flushed)) && ChunkSaveCheckpoint.ready(b, chunkSet());
            if (!ready) {
                require(stepTicks <= STEP_TICKS, "superpositionReached：" + STEP_TICKS + " 個 tick 內沒有就緒；row=" + journal.allSessions().get(sid));
                return;
            }
            var marker = homeDoorCell(pages, flushed);
            var player = participant.player();
            walkHome(pages, player, 11.5);
            var result = click(player, marker);
            expect("selectAccepted", result == ActionResult.CONSUME, () -> "click=" + result);
            step = Step.AWAIT_READY;
            stepTicks = 0;
        }

        /**
         * 選門之後：HomePassage 在下一個 tick live 提交 COLLAPSING，正式返還把參與者送回 B、清走廊，PREPARE→READY、B 門套上 passable 量子膜。READY 而且 A 準備票 FULL 時，
         * 參與者站到門口中線內側，做基線（世界 checkpoint＋playerdata：最後一次成功存下的 playerdata 在 B）。
         */
        private void awaitReady() throws Exception {
            var journal = SessionRecoveryState.get(server);
            var flushed = homeRow(journal.allFlushedSessions().get(sid));
            if (flushed != null && flushed.state() == SessionState.COLLAPSING) collapsingSeen = true;
            var player = participant.player();
            boolean ready = flushed != null && flushed.state() == SessionState.PASSAGE_READY && flushed.equals(journal.allSessions().get(sid))
                    && PASSABLE_DOOR.equals(doorSummary(b)) && inB(player) && rootLeasePresent() && eventNames().contains(READY_COMMITTED);
            if (!ready) {
                require(stepTicks <= PASSAGE_TICKS, "readyReached：" + PASSAGE_TICKS + " 個 tick 內沒有 READY；row=" + journal.allSessions().get(sid) + " door=" + doorSummary(b)
                        + " pose=" + pose(player) + " events=" + eventNames());
                return;
            }
            expect("collapsingCommitted", collapsingSeen && flushed.home().committedAtGameTime() >= 0, () -> "沒有觀察到 checked COLLAPSING：row=" + flushed);
            expect("returnedToB", flushed.participants().stream().allMatch(SessionRecoveryRecord.Participant::returned) && flushed.spaceLeases().isEmpty() && inB(player),
                    () -> "row=" + flushed + " pose=" + pose(player));
            expect("readyCommitted", flushed.home().passageOpenedAtGameTime() >= 0 && flushed.home().crossed().isEmpty() && flushed.home().stopReason().isEmpty(),
                    () -> "row=" + flushed);
            M5GameTestSupport.standInDoorway(player, FRAME, COLUMN, 1, INSIDE_MIDLINE, 0, 0, Vec3d.ZERO);
            saveTransferBaseline();
            step = Step.DOORWAY;
            stepTicks = 0;
        }

        /** 基線（I-1）：世界 checkpoint 與 saveAllPlayerData；磁碟上的 playerdata 必須就是此刻的 pose（reopen 的預期登入位置）。 */
        private void saveTransferBaseline() {
            checkpoint();
            var at = pose(participant.player());
            expectedLogin = at;
            var data = playerData();
            expect("transferBaselineSaved", samePose(data, at), () -> "playerdata=" + data + " pose=" + at);
            proof.put("transferBaseline", Map.of("pose", at, "playerData", data, "journalSha256", fileSha(journalFile()), "gameTime", Long.toString(overworld.getTime())));
        }

        /** 中線內側那一 tick 之後（HomePassage 已記下內側的 z）走到外側；下一個 END tick 由正式跨越傳送，走到 cut 點。 */
        private void doorway() {
            M5GameTestSupport.standInDoorway(participant.player(), FRAME, COLUMN, 1, OUTSIDE_MIDLINE, 0, 0, Vec3d.ZERO);
            step = Step.AWAIT_CUT;
            stepTicks = 0;
        }

        // ---- crash phase：第 4～6 列（真 B 觸發） ----

        /** DORMANT、參與者在 A 艙內：HomePassage 至少推進兩次（觀察到他不在 B 艙內）之後，原生移動進 B 艙內（真 B 觸發）。 */
        private void outsideB() {
            var journal = SessionRecoveryState.get(server);
            var flushed = homeRow(journal.allFlushedSessions().get(sid));
            if (outsideTicks < 0) outsideTicks = M7HomeProbe.homePassageTicks(sid);
            if (M7HomeProbe.homePassageTicks(sid) < outsideTicks + 2) {
                require(stepTicks <= READY_TICKS, "dormantObservedOutside：HomePassage 沒有推進：ticks=" + M7HomeProbe.homePassageTicks(sid));
                return;
            }
            expect("dormantObservedOutside", flushed != null && flushed.state() == SessionState.MEASURED && flushed.spaceLeases().isEmpty() && eventNames().isEmpty(),
                    () -> "艙外時 DORMANT 已被推進：row=" + flushed + " events=" + eventNames());
            var player = participant.player();
            var spot = ChamberSpaceCoordinates.position(FRAME, COLUMN, 1, 3.5);
            expect("participantEnteredB", new SessionTransferService().move(player, b, spot, Vec3d.ZERO, 0, 0) && inB(player), () -> "pose=" + pose(player));
            player.setVelocity(Vec3d.ZERO);
            try { participant.confirmTeleport(); }
            catch (IllegalStateException none) { /* 沒有待確認的原生傳送封包 */ }
            step = row.unreadable() ? Step.AWAIT_ARM : Step.AWAIT_CUT;
            stepTicks = 0;
        }

        /** 第 4、5 列：READY（passable、A 準備票 FULL）之後 arm AUTHORITY_UNREADABLE（設計稿 7.5；arm 表只活在這個 JVM，halt 之後 reopen 從空表開始）。 */
        private void awaitArm() {
            var journal = SessionRecoveryState.get(server);
            var flushed = homeRow(journal.allFlushedSessions().get(sid));
            if (flushed != null && flushed.state() == SessionState.COLLAPSING) collapsingSeen = true;
            boolean ready = flushed != null && flushed.state() == SessionState.PASSAGE_READY && flushed.equals(journal.allSessions().get(sid))
                    && PASSABLE_DOOR.equals(doorSummary(b)) && inB(participant.player()) && rootLeasePresent() && eventNames().contains(READY_COMMITTED);
            if (!ready) {
                require(stepTicks <= PASSAGE_TICKS, "readyReached：" + PASSAGE_TICKS + " 個 tick 內沒有 READY；row=" + journal.allSessions().get(sid) + " door=" + doorSummary(b)
                        + " events=" + eventNames());
                return;
            }
            expect("collapsingCommitted", collapsingSeen, () -> "沒有觀察到 checked COLLAPSING");
            expect("readyCommitted", flushed.home().passageOpenedAtGameTime() >= 0 && flushed.home().crossed().isEmpty() && flushed.home().stopReason().isEmpty(),
                    () -> "row=" + flushed);
            M7HomeDoorGameTests.EntryAuthorityFault.armForProbe(entry, HomeEndpointAuthority.EntryStatus.AUTHORITY_UNREADABLE);
            expect("authorityUnreadableArmed", M7HomeDoorGameTests.EntryAuthorityFault.armed(entry) == HomeEndpointAuthority.EntryStatus.AUTHORITY_UNREADABLE,
                    () -> "arm 沒有生效");
            step = Step.AWAIT_CUT;
            stepTicks = 0;
        }

        // ---- crash phase：第 7 列（沿 restart-enable-before-entry） ----

        /** 基線（A 啟用、沒有 stop 的 DORMANT，全部落盤）之後，持同 SID guard 停用 A：根事件排隊、不寫 journal、不回報成功；同一個 guard 內 checkpoint，halt。 */
        private void chainReady() throws Exception {
            var journal = SessionRecoveryState.get(server);
            // 比照 restart-enable-before-entry：參與者已返回 B，站在 B 艙內正中。和之後的停用、halt 在同一次呼叫裡，HomePassage 不會在中間推進（見 S11 的說明）。
            var player = participant.player();
            var spot = ChamberSpaceCoordinates.position(FRAME, 3.5, 1, 3.5);
            expect("participantInB", player.teleport(b, spot.x, spot.y, spot.z, Set.of(), 0, 0) && inB(player), () -> "pose=" + pose(player));
            checkpoint();
            var dormantRow = homeRow(journal.allFlushedSessions().get(sid));
            var baseline = new LinkedHashMap<String, Object>();
            baseline.put("row", String.valueOf(dormantRow));
            baseline.put("pose", pose(participant.player()));
            baseline.put("journalSha256", sha256(journalFile()));
            baseline.put("registrySha256", sha256(registryFile()));
            baseline.put("registryEnabled", registryEnabled());
            baseline.put("gameTime", overworld.getTime());
            proof.put("baseline", baseline);
            expect("baselineEnabled", registryEnabled() && dormantRow != null && dormantRow.home().stopReason().isEmpty() && dormantRow.state() == SessionState.MEASURED
                    && dormantRow.spaceLeases().isEmpty() && M7HomeProbe.homePassageTicks(sid) > 0 && eventNames().isEmpty(),
                    () -> "baseline=" + baseline + " ticks=" + M7HomeProbe.homePassageTicks(sid) + " events=" + eventNames());
            var lifecycle = new ChamberLifecycleService(ChamberRegistryState.get(server).registry());
            CorridorPageManager.forServer(server).exclusiveOperation(sid, () -> {
                guarded(() -> {
                    boolean acked = lifecycle.setEnabled(chamber, false);
                    expect("disableNotAcked", !acked, () -> "guard 內停用回報成功");
                    expect("registryDisabledInMemory", !registryEnabled(), () -> "registry 記憶體沒有停用");
                    expect("stopNotWritten", dormantRow.equals(journal.allSessions().get(sid)) && dormantRow.equals(journal.allFlushedSessions().get(sid))
                            && !journal.rollForwardPending(sid), () -> "row=" + journal.allSessions().get(sid));
                    expect("eventQueued", queued(), () -> "根事件沒有排隊");
                    checkpoint();
                    expect("journalFileUnchanged", sha256(journalFile()).equals(baseline.get("journalSha256")), () -> "journal 檔在第二次存檔時被重寫");
                    expect("registryFileRewritten", !sha256(registryFile()).equals(baseline.get("registrySha256")), () -> "registry 檔沒有寫出停用");
                    expectedLogin = pose(participant.player());
                    expect("transferBaselineSaved", samePose(playerData(), expectedLogin), () -> "playerdata=" + playerData());
                    expect("cutReached", true, () -> "");
                    cutHits++;
                    halt();
                });
                return null;
            });
        }

        // ---- transfer 事件（cut 點與錄製） ----

        @Override public void transfer(String name, UUID session, Object detail) {
            if (server == null || !server.isOnThread()) { failures.add("transferEventOffThread：" + name); return; }
            if (sid == null || !sid.equals(session)) return;
            try {
                if (name.equals(READY_COMMITTED)) {
                    // commitReady 的每一個 RETURN 都會通知；只錄 checked 列已是 PASSAGE_READY 的那一次（被拒或沒有執行不錄）。
                    var journal = SessionRecoveryState.get(server);
                    var flushed = homeRow(journal.allFlushedSessions().get(sid));
                    if (flushed == null || flushed.state() != SessionState.PASSAGE_READY || !flushed.equals(journal.allSessions().get(sid))) return;
                    if (eventNames().contains(READY_COMMITTED)) return;
                }
                var record = new LinkedHashMap<String, Object>();
                record.put("event", name);
                record.put("serverTick", server.getTicks());
                record.put("gameTime", overworld.getTime());
                record.put("detail", detail instanceof HomeSessionRecord h ? h.state().name() : M7HomeClosurePhases.describe(detail));
                record.put("rootTicket", rootLeasePresent());
                record.put("rootRefs", rootRefs());
                events.add(record);
                if (crashPhase() && name.equals(row.cutEvent())) cut(detail);
            } catch (Exception | Error failure) {
                failures.add("transferEvent：" + name + "：" + failure);
                LOGGER.error("M7 transfer probe：transfer 事件處理失敗 {}", name, failure);
                stop();
            }
        }

        /** cut：核對 cut 當下的狀態（第 4～6 列另做原生 checkpoint，第 5 列 checkpoint 之前把世界時間設到期限之後），halt。 */
        private void cut(Object detail) throws Exception {
            var journal = SessionRecoveryState.get(server);
            var flushed = homeRow(journal.allFlushedSessions().get(sid));
            boolean checked = flushed != null && flushed.equals(journal.allSessions().get(sid)) && !journal.rollForwardPending(sid) && journal.pendingSessions().isEmpty();
            var player = participant.player();
            switch (row) {
                case MOVE_BEFORE_CROSSED_ROW -> {
                    expect("crossedNotWritten", checked && flushed.state() == SessionState.PASSAGE_READY && flushed.home().crossed().isEmpty(), () -> "row=" + flushed);
                    expect("movedToA", player.getServerWorld() == overworld, () -> "pose=" + pose(player));
                    var data = playerData();
                    expect("playerDataStillB", samePose(data, expectedLogin), () -> "playerdata=" + data + " baseline=" + expectedLogin);
                }
                case CROSSED_BEFORE_PLAYER_SAVE -> {
                    expect("crossedChecked", checked && flushed.state() == SessionState.PASSAGE_READY && flushed.home().crossed().equals(List.of(participantId)), () -> "row=" + flushed);
                    expect("movedToA", player.getServerWorld() == overworld, () -> "pose=" + pose(player));
                    var data = playerData();
                    expect("savePlayerDataNotReached", samePose(data, expectedLogin), () -> "playerdata=" + data + " baseline=" + expectedLogin);
                }
                case MOVE_AND_SAVE_ROW -> {
                    expect("crossedChecked", checked && flushed.state() == SessionState.PASSAGE_READY && flushed.home().crossed().equals(List.of(participantId)), () -> "row=" + flushed);
                    // RETURN 在存檔失敗時也會到達（CollapseService.sideEffect 只記 WARN）：以磁碟上的 playerdata 就是此刻在 A 的 pose 排除。
                    var at = pose(player);
                    var data = playerData();
                    expect("playerDataSavedAtCut", player.getServerWorld() == overworld && samePose(data, at), () -> "playerdata=" + data + " pose=" + at);
                    expectedLogin = at;
                }
                case READY_UNREADABLE_EARLY, READY_UNREADABLE_LATE -> {
                    expect("sealedUnreadableChecked", checked && flushed.state() == SessionState.SEALED && flushed.home().sealedReason().equals(Optional.of(Seal.AUTHORITY_UNREADABLE))
                            && flushed.home().passageOpenedAtGameTime() >= 0 && flushed.home().crossed().isEmpty() && flushed.home().stopReason().isEmpty(), () -> "row=" + flushed);
                    if (row == Row.READY_UNREADABLE_LATE) {
                        // 設計稿 9.3：SEALED(AU) checked 之後、原生 checkpoint 之前把世界時間設到 ≥ expires（checkpoint 寫進 level.dat，reopen 在 SERVER_STARTED 斷言）。
                        long expires = flushed.home().passageExpiresAtGameTime();
                        server.getSaveProperties().getMainWorldProperties().setTime(expires + 1);
                        expect("timeSetPastExpiry", overworld.getTime() >= expires, () -> "time=" + overworld.getTime() + " expires=" + expires);
                    }
                    saveTransferBaseline();
                }
                case LATE_FULL_PREPARE -> {
                    expect("checkWaitEntered", checked && flushed.state() == SessionState.COLLAPSING && flushed.home().passageOpenedAtGameTime() == -1
                            && flushed.home().stopReason().isEmpty() && !rootLeasePresent(), () -> "row=" + flushed + " lease=" + rootLeasePresent() + " detail=" + detail);
                    expect("rootFullWasBlocked", M7HomeProbe.rootFullBlockedLeases(sid) == 1, () -> "blocked=" + M7HomeProbe.rootFullBlockedLeases(sid));
                    expect("prepareMembraneAtCut", SEALED_MEMBRANE.equals(doorSummary(b)), () -> "door=" + doorSummary(b));
                    saveTransferBaseline();
                }
                case B_REENTRY_AFTER_ENABLE -> throw new IllegalStateException("M7_TRANSFER_CUT：第 7 列沒有 mixin cut");
            }
            expect("cutReached", true, () -> "");
            cutHits++;
            halt();
        }

        /** crash：只有乾淨的 halt（第一次 hit、沒有失敗、停服尚未開始、事件序列恰為預定）以 77 結束；否則 HALT_REFUSED、78。 */
        private void halt() {
            var refused = new ArrayList<String>();
            if (cutHits != 1) refused.add("hit=" + cutHits);
            if (!failures.isEmpty()) refused.add("failures=" + failures);
            if (stoppingSeen) refused.add("stoppingSeen：停服已開始，不是 crash");
            if (!eventNames().equals(row.crashEvents())) refused.add("events=" + eventNames() + " expected=" + row.crashEvents());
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
                halt.put("atHalt", haltSnapshot());
                halt.put("expectedLogin", expectedLogin);
                halt.put("haltServerTick", server.getTicks());
                halt.put("haltTimeUtc", Instant.now().toString());
                writeDurably(config.evidence().resolve("halt.json"), JSON.toJson(halt));
            } catch (Exception | Error failure) {
                LOGGER.error("M7 transfer probe：halt receipt 寫不出來", failure);
                exit = HALT_FAILED_EXIT;
            }
            if (exit != HALT_EXIT) LOGGER.error("M7 transfer probe：不是乾淨的 halt（{}），以 {} 結束", refused, exit);
            Runtime.getRuntime().halt(exit);
        }

        private Map<String, Object> haltSnapshot() {
            var s = new LinkedHashMap<String, Object>();
            var journal = SessionRecoveryState.get(server);
            s.put("current", rowFacts(journal.allSessions().get(sid)));
            s.put("flushed", rowFacts(journal.allFlushedSessions().get(sid)));
            s.put("pending", journal.pendingSessions().containsKey(sid));
            s.put("rollForwardPending", journal.rollForwardPending(sid));
            s.put("quarantined", journal.quarantinedSessions().contains(sid));
            s.put("journalSha256", fileSha(journalFile()));
            s.put("registrySha256", fileSha(registryFile()));
            try { s.put("receipts", listing(receiptsDir())); } catch (IOException failure) { s.put("receipts", "ERROR:" + failure); }
            s.put("rootTicket", rootLeasePresent());
            s.put("rootRefs", rootRefs());
            s.put("entryTicket", entryLeasePresent());
            s.put("bDoor", doorSummary(b));
            s.put("pose", pose(participant.player()));
            s.put("inB", inB(participant.player()));
            s.put("playerData", playerData());
            s.put("busy", gate().globalChamberBusy(server, chamber));
            s.put("registryEnabled", registryEnabled());
            s.put("queued", queued());
            s.put("homePassageTicks", M7HomeProbe.homePassageTicks(sid));
            s.put("gameTime", Long.toString(overworld.getTime()));
            return s;
        }

        // ---- close／收據事件 ----

        @Override public void reached(String name, UUID session, Object detail) {
            if (server == null || !server.isOnThread()) { failures.add("eventOffThread：" + name); return; }
            try {
                var record = new LinkedHashMap<String, Object>();
                record.put("event", name);
                record.put("serverTick", server.getTicks());
                record.put("gameTime", overworld.getTime());
                record.put("detail", M7HomeClosurePhases.describe(detail));
                record.put("rootTicket", rootLeasePresent());
                record.put("rootRefs", rootRefs());
                record.put("entryTicket", entryLeasePresent());
                // fix1：事件當下 HomePassage 對本 SID 的呼叫次數（第 7 列以 before-close 的這個值證明 HomePassage 在 CLOSE 凍結之前已推進）。
                record.put("homePassageTicks", sid == null ? 0 : M7HomeProbe.homePassageTicks(sid));
                events.add(record);
                if (sid == null || !sid.equals(session)) failures.add("foreignSession：" + name + " session=" + session);
                if (crashPhase()) failures.add("closeEventInCrash：" + name);
            } catch (RuntimeException | Error failure) {
                failures.add("eventRecord：" + name + "：" + failure);
                LOGGER.error("M7 transfer probe：事件記錄失敗 {}", name, failure);
            }
        }

        // ---- reopen phase ----

        private void setupReopen() throws Exception {
            require(crash != null, "M7_HOME_CRASH_RECEIPT_MISSING");
            logs = new LogCapture("quantumchamber");
            expect("crashReceiptMatches", "HALT".equals(text(crash, "status")) && "crash".equals(text(crash, "phase")) && row.rowName.equals(text(crash, "row"))
                    && config.nonce().equals(text(crash, "nonce")) && !config.startupNonce().equals(text(crash, "startupNonce"))
                    && crash.getAsJsonArray("refused").isEmpty() && crash.get("hit").getAsInt() == 1, () -> "crash=" + crash);
            var setup = crash.getAsJsonObject("setup");
            var atHalt = crash.getAsJsonObject("atHalt");
            proof.put("setup", JSON.fromJson(setup, Map.class));
            expect("journalBytesFromCrash", Objects.equals(startFiles.get("journalSha256"), text(atHalt, "journalSha256")),
                    () -> startFiles.get("journalSha256") + " vs " + text(atHalt, "journalSha256"));
            b = server.getWorld(RegistryKey.of(RegistryKeys.WORLD, Identifier.of(text(setup, "entryWorld"))));
            expect("bMaterializedAtStart", b != null, () -> "B 世界不存在：" + text(setup, "entryWorld"));
            root = new ChamberOriginAuthority(chamber, World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, FRAME.controllerPos(), FRAME.outwardFacing(),
                    ChamberInstanceKind.ORIGIN);
            var journal = SessionRecoveryState.get(server);
            var flushed = homeRow(journal.allFlushedSessions().get(sid));
            var crashRow = text(atHalt.getAsJsonObject("flushed"), "text");
            if (row == Row.B_REENTRY_AFTER_ENABLE) {
                // 開服掃描之前：磁碟上的 journal 列沒有 stop、registry 是 disabled；首個 maintenance call（direct enable）必須 pending。開服掃描之後：stop 已 checked latch。
                expect("earlyRowFromCrash", crashRow.equals(early.get("row")) && Boolean.FALSE.equals(early.get("stopped")), () -> "early=" + early + " crash=" + crashRow);
                expect("earlyRegistryDisabled", Boolean.FALSE.equals(early.get("registryEnabled")), () -> "early=" + early);
                expect("enableBeforeScanPending", Boolean.FALSE.equals(early.get("enableBeforeScan")) && Boolean.FALSE.equals(early.get("registryEnabledAfterEnable"))
                        && crashRow.equals(early.get("rowAfterEnable")), () -> "early=" + early);
                long startTime = ((Number) early.get("gameTime")).longValue();
                expect("scanLatchedStop", flushed != null && flushed.equals(journal.allSessions().get(sid)) && !journal.rollForwardPending(sid)
                        && flushed.home().stopReason().equals(Optional.of(RootReason.ROOT_DISABLED)) && flushed.home().stoppedAtGameTime() == startTime
                        && flushed.home().closeIntent() instanceof None && flushed.state() == SessionState.MEASURED, () -> "row=" + flushed + " startTime=" + startTime);
                expect("registryStillDisabled", !registryEnabled(), () -> "registry 已啟用");
            } else if (row == Row.MOVE_BEFORE_CROSSED_ROW) {
                // 開服時已退回準備中：只有狀態與通道時間不同，補回 crash 當下的打開時間就和 crash 當下的列相同。
                var crashFlushed = atHalt.getAsJsonObject("flushed");
                expect("reopenedAtStartup", flushed != null && flushed.equals(journal.allSessions().get(sid)) && flushed.state() == SessionState.COLLAPSING
                        && flushed.home().passageOpenedAtGameTime() == -1 && flushed.home().passageExpiresAtGameTime() == -1, () -> "flushed=" + flushed);
                expect("journalRowFromCrash", flushed != null && crashRow.equals(String.valueOf(opened(flushed, Long.parseLong(text(crashFlushed, "opened")),
                        Long.parseLong(text(crashFlushed, "expires"))))), () -> "flushed=" + flushed + " crash=" + crashRow);
            } else expect("journalRowFromCrash", flushed != null && flushed.equals(journal.allSessions().get(sid)) && crashRow.equals(String.valueOf(flushed)),
                    () -> "flushed=" + flushed + " crash=" + crashRow);
            expect("busyAtStart", gate().globalChamberBusy(server, chamber), () -> "開服時艙不 busy");
            var start = new LinkedHashMap<String, Object>();
            start.put("row", rowFacts(flushed));
            start.put("gameTime", Long.toString(overworld.getTime()));
            start.put("expires", Long.toString(flushed == null ? -1 : flushed.home().passageExpiresAtGameTime()));
            start.put("bLoaded", bAnyLoaded());
            start.put("tick", startedTick);
            if (row == Row.READY_UNREADABLE_LATE) {
                boolean expired = flushed != null && flushed.home().passageExpiresAtGameTime() >= 0 && overworld.getTime() >= flushed.home().passageExpiresAtGameTime();
                start.put("expiredAtStart", expired);
                expect("expiredAtStart", expired, () -> "SERVER_STARTED 時 time=" + overworld.getTime() + " row=" + flushed);
                // RESTART_VERIFY 的真重啟：B 無人無票，由正式 B 收尾票載入（只查詢、不載入）。
                expect("bNotLoadedAtStart", !bAnyLoaded(), () -> "開服時 B 的 home chunks 已有載入");
            }
            proof.put("start", start);
            if (row != Row.READY_UNREADABLE_LATE) {
                M7HomeClosureGameTests.holdChunks(b, FRAME);
                var door = doorSummary(b);
                start.put("bDoor", door);
                if (row == Row.READY_UNREADABLE_EARLY)
                    // T6-6 startupSealedDoor：cut 在 sealCommitted 的 RETURN，同一步已套上進入 SEALED 的關門，磁碟上的 B 門沒有量子膜（帶膜改關門那一支走不到）。
                    expect("bDoorClosedOnDisk", CLOSED_DOOR.equals(door), () -> "B 門=" + door);
                if (row == Row.LATE_FULL_PREPARE) expect("bDoorMembraneOnDisk", SEALED_MEMBRANE.equals(door), () -> "B 門=" + door);
            }
            // 參與者以 crash 前存下的 playerdata 登入：第 5 列收尾之後才登入（B 無人無票）；第 6 列在開服之後的 B 門正規化之後才登入（不讓 PREPARE 閘門搶在正規化之前）。
            if (row != Row.READY_UNREADABLE_LATE && row != Row.LATE_FULL_PREPARE) login();
            if (row == Row.B_REENTRY_AFTER_ENABLE) {
                // fix1（規格席 I-1，controller 採 (a)）：參與者依真檔登入在 B 艙內、不移出。這個 SID 在開服集合內，開服之後第一次觀察到原參與者在艙內就算 B 端進入觸發
                // （EntryWatch 的 armedAtStartup）；第 1 個 END tick 的 HomePassage 早於回程終局 owner 凍結 CLOSE，這時列是「stop 已 latch、CloseIntent 仍是 NONE」。
                insideAtStart = inB(participant.player()) && M7HomeProbe.homePassageTicks(sid) == 0;
                expect("participantInsideAtStart", insideAtStart, () -> "開服登入時參與者不在 B 艙內或 HomePassage 已推進：pose=" + pose(participant.player()) + " ticks="
                        + M7HomeProbe.homePassageTicks(sid));
            }
            step = Step.REOPEN;
            stepTicks = 0;
        }

        /** {@code row} 換成 PASSAGE_READY、帶著指定的通道時間（比對用）。 */
        private static HomeSessionRecord opened(HomeSessionRecord row, long opened, long expires) {
            var h = row.home();
            return row.withHome(SessionState.PASSAGE_READY, new HomeSessionRecord.Home(h.selection(), h.committedAtGameTime(), opened, expires, h.crossed(),
                    h.recoveryRequired(), h.stopReason(), h.stoppedAtGameTime(), h.closeIntent(), h.sealedReason()));
        }

        /** SSM 的 B 來源票（反射讀、只讀；沿 {@code M7ExploreRunBase.homeTicket}）。 */
        private boolean homeSourceTicket() {
            try { return ((Map<?, ?>) M7HomeClosurePhases.field(gate().getClass(), gate(), "homeTickets")).containsKey(sid); }
            catch (ReflectiveOperationException failure) { throw new IllegalStateException("M7_TRANSFER_HOME_TICKETS_UNREADABLE", failure); }
        }

        private void login() {
            participant = connect();
            loginPose = pose(participant.player());
            loggedIn = true;
            var expected = crash.get("expectedLogin");
            proof.put("loginPose", loginPose);
            expect("loginPose", JSON.toJsonTree(loginPose).equals(expected), () -> "login=" + loginPose + " expected=" + expected);
            recordWorld();
        }

        private void reopenTick() throws Exception {
            var journal = SessionRecoveryState.get(server);
            var current = homeRow(journal.allSessions().get(sid));
            var flushed = homeRow(journal.allFlushedSessions().get(sid));
            if (rootLeasePresent()) rootTicketSeen = true;
            if (entryLeasePresent()) entryTicketSeen = true;
            if (loggedIn) recordWorld();
            boolean reopenedNow = current != null && (current.state() == SessionState.COLLAPSING || current.state() == SessionState.PASSAGE_READY)
                    || flushed != null && (flushed.state() == SessionState.COLLAPSING || flushed.state() == SessionState.PASSAGE_READY);
            switch (row) {
                case READY_UNREADABLE_EARLY, READY_UNREADABLE_LATE -> {
                    if (reopenedNow) { reopenedSeen = true; throw new AssertionError("noReopen：曾 READY 的 SEALED(AU) 在 reopen 回到 " + (current == null ? flushed : current)); }
                    // 曾開膜的不重開：連 SEALED→COLLAPSING 的嘗試都不得有（沿 T6-6 GameTest 的 OPENED_UNREADABLE_REOPENED）。
                    if (!reopenAttempts().isEmpty()) { reopenedSeen = true; throw new AssertionError("noReopen：曾 READY 的 SEALED(AU) 在 reopen 有重試的嘗試：" + reopenAttempts()); }
                }
                case B_REENTRY_AFTER_ENABLE -> {
                    // 觸發之後不得有任何續行：沒有 COLLAPSING／READY、沒有 A 準備票，也沒有 MEASURED→COLLAPSING 的提交嘗試或被拒（資料層會拒絕帶 stop 的 restore，嘗試只留 WARN）。
                    var attempts = commitAttempts();
                    if (reopenedNow || rootTicketSeen || !attempts.isEmpty()) {
                        reopenedSeen = true;
                        throw new AssertionError("noCollapsingAfterTrigger：開服第一次艙內觀察之後回程續行或嘗試續行：row=" + current + " rootTicket=" + rootTicketSeen + " attempts=" + attempts);
                    }
                    if (firstReopenTick) {
                        // 第 1 個 END tick：HomePassage 對本 SID 的呼叫次數已 ≥1（有 stop，在 HomePassage.java:211 交給回程終局 owner，不讀進入邊緣），參與者一直在艙內；之後第二次 enable
                        // （stop 已 checked，放行；之後由 ROOT_DISABLED 收尾）。
                        require(M7HomeProbe.homePassageTicks(sid) >= 1 && inB(participant.player()), "startupTriggerBeforeClose：第 1 個 tick HomePassage 沒有推進或參與者不在艙內：ticks="
                                + M7HomeProbe.homePassageTicks(sid) + " pose=" + pose(participant.player()));
                        var lifecycle = new ChamberLifecycleService(ChamberRegistryState.get(server).registry());
                        expect("repairAfterTrigger", lifecycle.setOriginEnabled(root, true) && registryEnabled(), () -> "第二次 enable 被拒：registry=" + registryEnabled());
                    }
                }
                case MOVE_BEFORE_CROSSED_ROW -> {
                    if (eventNames().stream().anyMatch(REPLAY_EVENTS::contains)) throw new AssertionError("neverReplayed：開服之後補傳：events=" + eventNames());
                    // 登入位置在門口中線內側（還不算艙內）；走回艙內，通道才重新打開。
                    if (!backInside) {
                        // 沒有 B 來源票的話，沒有人在附近時投影艙不會載入，等待到期也取消不了，艙就一直算使用中。
                        if (!homeSourceTicket()) {
                            require(stepTicks <= READY_TICKS, "homeSourceTicketTaken：退回準備中之後沒有取得 B 來源票");
                            return;
                        }
                        expect("homeSourceTicketTaken", events.isEmpty(), () -> "events=" + eventNames());
                        backInside = true;
                        var spot = Vec3d.ofBottomCenter(ChamberGeometry.localToWorld(FRAME, 1, 1, 3));
                        require(participant.player().teleport(b, spot.x, spot.y, spot.z, Set.of(), 0, 0) && inB(participant.player()), "participantBackInB");
                    }
                }
                case CROSSED_BEFORE_PLAYER_SAVE, MOVE_AND_SAVE_ROW -> {
                    if (rootTicketSeen || eventNames().stream().anyMatch(REPLAY_EVENTS::contains))
                        throw new AssertionError("neverReplayed：開服之後回程重開 READY 或補傳：events=" + eventNames() + " rootTicket=" + rootTicketSeen);
                }
                case LATE_FULL_PREPARE -> {
                    if (!loggedIn) {
                        // 方案 D10：開服之後第一次觀察到 B 載入，WAITING 的 COLLAPSING 的 B 門量子膜交還一般開門；之後參與者才登入。
                        if (!OPEN_DOOR.equals(doorSummary(b))) {
                            require(stepTicks <= NORMALIZE_TICKS, "startupDoorNormalized：開服之後 " + NORMALIZE_TICKS + " tick 內 B 門沒有由量子膜交還一般開門：door=" + doorSummary(b));
                            return;
                        }
                        expect("startupDoorNormalized", flushed != null && flushed.state() == SessionState.COLLAPSING && events.isEmpty(), () -> "row=" + flushed + " events=" + eventNames());
                        login();
                    }
                }
            }
            firstReopenTick = false;
            if (row.reopensToReady()) {
                if (flushed != null && flushed.state() == SessionState.PASSAGE_READY && flushed.equals(current) && eventNames().contains(READY_COMMITTED)
                        && PASSABLE_DOOR.equals(doorSummary(b)) && rootLeasePresent()) { verifyReady(flushed); return; }
                require(stepTicks <= REOPEN_TICKS, "M7_TRANSFER_READY_TIMEOUT：" + REOPEN_TICKS + " 個 tick 內沒有續行到 READY；row=" + current + " events=" + eventNames()
                        + " door=" + doorSummary(b));
                return;
            }
            boolean gone = current == null && flushed == null && !journal.pendingSessions().containsKey(sid);
            if (gone) {
                if (row == Row.READY_UNREADABLE_LATE && !loggedIn) login();
                verifyEnd(journal);
                return;
            }
            require(stepTicks <= REOPEN_TICKS, "M7_TRANSFER_END_TIMEOUT：" + REOPEN_TICKS + " 個 tick 內沒有收尾；row=" + current + " events=" + eventNames()
                    + " rootTicket=" + rootLeasePresent() + " entryTicket=" + entryLeasePresent());
        }

        /** {@link Row#reopensToReady} 的列：同 SID 續行、重取 A 準備票（沒有延遲）→ FULL → READY；opened 不早於重取時間、expires＝opened＋1200、沒有 StopReason。之後靜止期，正常停服。 */
        private void verifyReady(HomeSessionRecord ready) {
            var atHalt = crash.getAsJsonObject("atHalt");
            var acquired = events.stream().filter(event -> ROOT_TICKET.equals(event.get("event"))).toList();
            long reacquired = acquired.isEmpty() ? Long.MAX_VALUE : ((Number) acquired.getFirst().get("gameTime")).longValue();
            var h = ready.home();
            var facts = new LinkedHashMap<String, Object>();
            facts.put("reacquiredGameTime", Long.toString(reacquired));
            facts.put("reacquiredServerTick", acquired.isEmpty() ? -1 : acquired.getFirst().get("serverTick"));
            facts.put("committedAt", Long.toString(h.committedAtGameTime()));
            facts.put("opened", Long.toString(h.passageOpenedAtGameTime()));
            facts.put("expires", Long.toString(h.passageExpiresAtGameTime()));
            facts.put("crashCommittedAt", text(atHalt.getAsJsonObject("flushed"), "committedAt"));
            proof.put("ready", facts);
            expect("reacquiredAfterCheckWait", acquired.size() == 1 && ((Number) acquired.getFirst().get("serverTick")).intValue() > startedTick && sid.equals(ready.sessionUuid()),
                    () -> "acquired=" + acquired);
            expect("openedAfterReacquire", h.passageOpenedAtGameTime() >= reacquired && h.passageExpiresAtGameTime() == h.passageOpenedAtGameTime() + 1200,
                    () -> "ready=" + facts);
            expect("noStopReason", h.stopReason().isEmpty() && h.closeIntent() instanceof None && h.crossed().isEmpty()
                    && Long.toString(h.committedAtGameTime()).equals(text(atHalt.getAsJsonObject("flushed"), "committedAt")), () -> "row=" + ready);
            // 不收尾（設計稿 9.1：續行到 READY）：沒有收據、列仍是 checked READY、CloseIntent＝NONE。
            expect("closedBy", Boolean.FALSE.equals(receiptFacts().get("present")) && ready.state() == SessionState.PASSAGE_READY && h.closeIntent() instanceof None,
                    () -> "receipt=" + receiptFacts() + " row=" + ready);
            commonEnd(SessionRecoveryState.get(server), ready);
        }

        /** 收尾之後（列已移除）：收據的原因、Crossed 與 timing、A 準備票、各列的見證。 */
        private void verifyEnd(SessionRecoveryState journal) throws Exception {
            var atHalt = crash.getAsJsonObject("atHalt");
            var crashFlushed = atHalt.getAsJsonObject("flushed");
            var receipt = new HomeReceiptStore(server.getSavePath(WorldSavePath.ROOT)).lookup(sid).orElseThrow(() -> new AssertionError("closedBy：沒有收據"));
            var h = receipt.home();
            var close = M7HomeClosurePhases.Run.closeFacts(h.closeIntent());
            expect("closedBy", row.closeReason().equals(close.get("reason")) && closeEvidenceOk(receipt), () -> "close=" + close + " startupInstance=" + startupInstance());
            // fix1（規格席 M-1／品質席 M-3）：每一列都比對收據的 committedAt／opened／expires 等於 crash 當下的 checked 列（第 7 列是 −1：從未提交、從未開通道；spec §9.2 :282）。
            expect("timingKept", Long.toString(h.committedAtGameTime()).equals(text(crashFlushed, "committedAt"))
                    && Long.toString(h.passageOpenedAtGameTime()).equals(text(crashFlushed, "opened"))
                    && Long.toString(h.passageExpiresAtGameTime()).equals(text(crashFlushed, "expires")), () -> "receipt=" + receipt + " crash=" + crashFlushed);
            expect("rootTicketReleased", !rootLeasePresent() && rootRefs() == 0, () -> "收尾之後 A 準備票仍在：refs=" + rootRefs());
            switch (row) {
                case CROSSED_BEFORE_PLAYER_SAVE -> {
                    expect("stayedInB", participant.player().getServerWorld() == b, () -> "pose=" + pose(participant.player()));
                    expect("bDoorOpenAtEnd", OPEN_DOOR.equals(doorSummary(b)), () -> "B 門=" + doorSummary(b));
                }
                case MOVE_AND_SAVE_ROW -> expect("arrivedInA", participant.player().getServerWorld() == overworld && World.OVERWORLD.getValue().toString().equals(loginPose.get("world")),
                        () -> "login=" + loginPose + " pose=" + pose(participant.player()));
                case READY_UNREADABLE_EARLY, READY_UNREADABLE_LATE -> {
                    expect("restartVerified", receipt.state() == SessionState.SEALED && h.sealedReason().equals(Optional.of(Seal.AUTHORITY_UNREADABLE)),
                            () -> "receipt=" + receipt);
                    var attempts = reopenAttempts();
                    expect("noReopen", !reopenedSeen && !rootTicketSeen && events.stream().noneMatch(event -> event.get("event").equals(ROOT_TICKET)) && attempts.isEmpty(),
                            () -> "reopened=" + reopenedSeen + " rootTicket=" + rootTicketSeen + " attempts=" + attempts);
                    if (row == Row.READY_UNREADABLE_LATE) {
                        // fix1（規格席 M-3）：RESTART_VERIFY 的 B 收尾票在 CLOSE 凍結之前就已持有（before-close 事件當下持票），之後釋放；CLOSE 之後才取的票可能是收尾用途，不算。
                        var beforeClose = events.stream().filter(event -> "before-close".equals(event.get("event"))).toList();
                        expect("entryTicketTaken", entryTicketSeen && !entryLeasePresent() && beforeClose.size() == 1 && Boolean.TRUE.equals(beforeClose.getFirst().get("entryTicket")),
                                () -> "RESTART_VERIFY 的 B 收尾票沒有在 CLOSE 凍結之前出現或沒有釋放：before-close=" + beforeClose);
                    }
                }
                case B_REENTRY_AFTER_ENABLE -> {
                    var beforeClose = events.stream().filter(event -> "before-close".equals(event.get("event"))).toList();
                    var window = new LinkedHashMap<String, Object>();
                    window.put("insideAtStart", insideAtStart);
                    window.put("ticksAtBeforeClose", beforeClose.isEmpty() ? -1 : beforeClose.getFirst().get("homePassageTicks"));
                    window.put("beforeCloseServerTick", beforeClose.isEmpty() ? -1 : beforeClose.getFirst().get("serverTick"));
                    window.put("ticksAtEnd", M7HomeProbe.homePassageTicks(sid));
                    window.put("collapsingSeen", reopenedSeen);
                    window.put("rootTicketSeen", rootTicketSeen);
                    window.put("commitAttempts", commitAttempts());
                    proof.put("window", window);
                    // 開服第一次艙內觀察（觸發）在 CLOSE 凍結之前：回程終局 owner 記 before-close 的那一刻，HomePassage 已推進過本 SID，而參與者從登入起一直在艙內。
                    expect("startupTriggerBeforeClose", insideAtStart && beforeClose.size() == 1 && ((Number) beforeClose.getFirst().get("homePassageTicks")).intValue() >= 1,
                            () -> "window=" + window);
                    expect("noCollapsingAfterTrigger", !reopenedSeen && !rootTicketSeen && events.stream().noneMatch(event -> event.get("event").equals(ROOT_TICKET))
                            && commitAttempts().isEmpty(), () -> "window=" + window);
                }
                default -> { }
            }
            commonEnd(journal, receipt);
        }

        /** 收尾的證據：RESTART_CLOSED 帶本 instance 的開服 UUID；ALL_CROSSED；ROOT_DISABLED 帶開服掃描的 stop 時間。 */
        private boolean closeEvidenceOk(HomeSessionRecord receipt) {
            if (!(receipt.home().closeIntent() instanceof HomeSessionRecord.Close close)) return false;
            return switch (row) {
                case READY_UNREADABLE_EARLY, READY_UNREADABLE_LATE ->
                        close.evidence().equals(new HomeSessionRecord.RestartClosed(startupInstance(), close.closedAtGameTime()));
                case CROSSED_BEFORE_PLAYER_SAVE, MOVE_AND_SAVE_ROW -> close.evidence() instanceof HomeSessionRecord.AllCrossed;
                case B_REENTRY_AFTER_ENABLE -> close.evidence().equals(new HomeSessionRecord.RootStop(RootReason.ROOT_DISABLED, ((Number) early.get("gameTime")).longValue()));
                case MOVE_BEFORE_CROSSED_ROW, LATE_FULL_PREPARE -> false;
            };
        }

        /** 共同的終局：Crossed 與 crash 一致、沒有補傳、HomePassage 在本 instance 推進過，記下 end 快照，進靜止期。 */
        private void commonEnd(SessionRecoveryState journal, HomeSessionRecord last) {
            var crashCrossed = JSON.toJsonTree(crash.getAsJsonObject("atHalt").getAsJsonObject("flushed").get("crossed"));
            var startCrossed = JSON.toJsonTree(((Map<?, ?>) ((Map<?, ?>) proof.get("start")).get("row")).get("crossed"));
            var endCrossed = JSON.toJsonTree(last.home().crossed().stream().map(UUID::toString).toList());
            expect("crossedFromDisk", crashCrossed.equals(startCrossed) && crashCrossed.equals(endCrossed), () -> "crash=" + crashCrossed + " start=" + startCrossed + " end=" + endCrossed);
            var worlds = trace.stream().map(entry -> entry.get("world")).distinct().toList();
            expect("neverReplayed", eventNames().stream().noneMatch(REPLAY_EVENTS::contains) && worlds.size() == 1
                    && (row.reopensToReady() || !rootTicketSeen), () -> "events=" + eventNames() + " trace=" + trace + " rootTicket=" + rootTicketSeen);
            int ticks = M7HomeProbe.homePassageTicks(sid);
            proof.put("passage", Map.of("ticks", ticks, "advanced", M7HomeProbe.homePassageAdvanced(sid)));
            expect("homePassageTicks", ticks > 0, () -> "HomePassage 在 reopen 沒有推進這個 SID");
            var stepFailures = stepFailures();
            expect("passageStepsClean", stepFailures.isEmpty(), () -> "HomePassage 對這個 SID 的推進丟出例外：" + stepFailures);
            proof.put("end", endSnapshot(journal));
            endPose = pose(participant.player());
            eventsBeforeQuiet = events.size();
            rowBeforeQuiet = String.valueOf(journal.allSessions().get(sid));
            step = Step.QUIET;
            stepTicks = 0;
        }

        private void quiet() {
            if (stepTicks < QUIET_TICKS) return;
            var journal = SessionRecoveryState.get(server);
            expect("quietKept", JSON.toJsonTree(pose(participant.player())).equals(JSON.toJsonTree(endPose)) && events.size() == eventsBeforeQuiet
                    && rowBeforeQuiet.equals(String.valueOf(journal.allSessions().get(sid))), () -> "pose=" + pose(participant.player()) + " events=" + eventNames());
            proof.put("quiet", Map.of("ticks", QUIET_TICKS));
            passed = true;
            step = Step.DONE;
            stop();
        }

        private Map<String, Object> endSnapshot(SessionRecoveryState journal) {
            var s = new LinkedHashMap<String, Object>();
            s.put("current", rowFacts(journal.allSessions().get(sid)));
            s.put("flushed", rowFacts(journal.allFlushedSessions().get(sid)));
            s.put("pending", journal.pendingSessions().containsKey(sid));
            s.put("receipt", receiptFacts());
            s.put("rootTicket", rootLeasePresent());
            s.put("rootRefs", rootRefs());
            s.put("rootTicketSeen", rootTicketSeen);
            s.put("entryTicket", entryLeasePresent());
            s.put("entryTicketSeen", entryTicketSeen);
            s.put("bDoor", doorSummary(b));
            s.put("pose", pose(participant.player()));
            s.put("busy", gate().globalChamberBusy(server, chamber));
            s.put("registryEnabled", registryEnabled());
            s.put("gameTime", Long.toString(overworld.getTime()));
            proof.put("reopened", reopenedSeen);
            proof.put("startupInstance", String.valueOf(startupInstance()));
            return s;
        }

        private Map<String, Object> receiptFacts() {
            var facts = new LinkedHashMap<String, Object>();
            try {
                var stored = new HomeReceiptStore(server.getSavePath(WorldSavePath.ROOT)).lookup(sid);
                facts.put("present", stored.isPresent());
                stored.ifPresent(receipt -> {
                    facts.put("close", M7HomeClosurePhases.Run.closeFacts(receipt.home().closeIntent()));
                    facts.put("crossed", receipt.home().crossed().stream().map(UUID::toString).toList());
                    facts.put("committedAt", Long.toString(receipt.home().committedAtGameTime()));
                    facts.put("opened", Long.toString(receipt.home().passageOpenedAtGameTime()));
                    facts.put("expires", Long.toString(receipt.home().passageExpiresAtGameTime()));
                    facts.put("state", receipt.state().name());
                });
            } catch (IOException | RuntimeException failure) { facts.put("error", failure.toString()); }
            return facts;
        }

        // ---- fixture 與觀察 ----

        private ConnectedGameTestPlayer connect() {
            var connection = new ConnectedGameTestPlayer(overworld, new GameProfile(participantId, participantName));
            connection.confirmTeleport();
            connection.player().setNoGravity(true);
            return connection;
        }

        /** 世界 checkpoint（A＋B 的 homeChunks；實際是全伺服器存檔，含 level.dat）與 saveAllPlayerData。 */
        private void checkpoint() {
            var chunks = chunkSet();
            ChunkSaveCheckpoint.save(server, Map.of(overworld, chunks, b, chunks));
            server.getPlayerManager().saveAllPlayerData();
        }

        @SuppressWarnings("unchecked")
        private Map<String, Object> setup() { return (Map<String, Object>) proof.get("setup"); }

        /** 磁碟上這位參與者的 playerdata（世界與座標，字串格式同 {@link M7HomeClosurePhases#pose}）。 */
        private Map<String, Object> playerData() {
            var facts = new LinkedHashMap<String, Object>();
            try {
                var file = server.getSavePath(WorldSavePath.PLAYERDATA).resolve(participantId + ".dat");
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

        /** playerdata 的世界與座標等於 {@code pose}（{@link M7HomeClosurePhases#pose} 的字串）。 */
        private static boolean samePose(Map<String, Object> data, Map<String, Object> pose) {
            return pose != null && Boolean.TRUE.equals(data.get("exists")) && Objects.equals(data.get("world"), pose.get("world")) && Objects.equals(data.get("x"), pose.get("x"))
                    && Objects.equals(data.get("y"), pose.get("y")) && Objects.equals(data.get("z"), pose.get("z"));
        }

        /** 以原生移動把玩家推進到目前（唯一）實例的邏輯 z（照抄 corridor 族）。 */
        private void walkHome(CorridorPageManager pages, ServerPlayerEntity player, double z) {
            var view = pages.currentMappings(sid).instances().getFirst();
            var target = pages.toPhysical(view.ref(), new CorridorPageManager.LogicalPose(3.5, 1, z, Vec3d.ZERO, 0, 0));
            var box = player.getBoundingBox().offset(target.position().subtract(player.getPos()));
            require(corridor().isSpaceEmpty(player, box), "walkHome：走廊終點沒有完整 collision 空間：" + target.position());
            require(new SessionTransferService().move(player, corridor(), target.position(), target.velocity(), target.yaw(), target.pitch()), "walkHome：原生移動失敗");
        }

        /** 真互動：以 bulkhead 的 {@code onUse} 點 {@code pos}（照抄 corridor 族）。 */
        private ActionResult click(ServerPlayerEntity player, BlockPos pos) {
            var state = corridor().getBlockState(pos);
            return state.onUse(corridor(), player, new BlockHitResult(Vec3d.ofCenter(pos), Direction.WEST, pos, false));
        }

        /** current 實例 HOME 門 25 格的中央一格（實際讀世界的 home_marker；照抄 corridor 族）。 */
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

        private Map<String, Object> rowFacts(JournalSession session) {
            var facts = new LinkedHashMap<String, Object>();
            facts.put("present", session != null);
            if (session instanceof HomeSessionRecord h) {
                facts.put("state", h.state().name());
                facts.put("selected", h.home().selection() instanceof Selected);
                facts.put("returned", h.participants().stream().filter(SessionRecoveryRecord.Participant::returned).count());
                facts.put("participants", h.participants().size());
                facts.put("leases", h.spaceLeases().size());
                facts.put("crossed", h.home().crossed().stream().map(UUID::toString).toList());
                facts.put("committedAt", Long.toString(h.home().committedAtGameTime()));
                facts.put("opened", Long.toString(h.home().passageOpenedAtGameTime()));
                facts.put("expires", Long.toString(h.home().passageExpiresAtGameTime()));
                facts.put("stopReason", h.home().stopReason().map(Enum::name).orElse("NONE"));
                facts.put("sealed", h.home().sealedReason().map(Enum::name).orElse("NONE"));
                facts.put("close", M7HomeClosurePhases.Run.closeFacts(h.home().closeIntent()));
                facts.put("text", String.valueOf(h));
            } else if (session != null) facts.put("text", String.valueOf(session));
            return facts;
        }

        private void recordWorld() {
            var world = participant.player().getServerWorld().getRegistryKey().getValue().toString();
            var key = participantId.toString();
            if (world.equals(lastWorld.get(key))) return;
            lastWorld.put(key, world);
            var entry = new LinkedHashMap<String, Object>();
            entry.put("tick", server.getTicks());
            entry.put("player", key);
            entry.put("world", world);
            trace.add(entry);
        }

        private boolean inB(ServerPlayerEntity player) {
            return player != null && b != null && player.getServerWorld() == b && ChamberOccupantService.contains(ChamberGeometry.interiorBox(FRAME), player.getBoundingBox());
        }

        private static HomeSessionRecord homeRow(JournalSession session) { return session instanceof HomeSessionRecord h ? h : null; }

        private Object journalRow() { return sid == null ? null : SessionRecoveryState.get(server).allSessions().get(sid); }

        private ServerWorld corridor() { return server.getWorld(SuperpositionWorld.KEY); }

        private boolean registryEnabled() {
            var record = ChamberRegistryState.get(server).registry().records().get(chamber);
            return record != null && record.enabled();
        }

        /** 原艙票 owner（{@code HomeRootTickets}）是否有本 SID 的 lease（反射讀 private 欄位，只讀）。 */
        private boolean rootLeasePresent() { return sid != null && leasePresent("dev.quantumchamber.collapse.HomeRootTickets"); }

        /** B 收尾票 owner（{@code HomeEntryTickets}）是否有本 SID 的 lease（反射讀 private 欄位，只讀）。 */
        private boolean entryLeasePresent() { return sid != null && leasePresent("dev.quantumchamber.collapse.HomeEntryTickets"); }

        private boolean leasePresent(String type) {
            try {
                var owner = ((Map<?, ?>) field(Class.forName(type), null, "servers")).get(server);
                return owner != null && ((Map<?, ?>) field(Class.forName(type), owner, "leases")).containsKey(sid);
            } catch (ReflectiveOperationException failure) { throw new IllegalStateException("M7_TRANSFER_TICKETS_UNREADABLE " + type, failure); }
        }

        /** reopen：HomePassage 對本 SID 的推進丟出例外（{@code HomePassage.stepFailed} 的 WARN）。 */
        private List<String> stepFailures() {
            if (logs == null || sid == null) return List.of("LOG_CAPTURE_MISSING");
            return logs.matching(org.apache.logging.log4j.Level.WARN, "推進丟出例外", sid.toString()).stream().map(LogCapture.Entry::message).toList();
        }

        /** reopen 第 4、5 列：SEALED(AUTHORITY_UNREADABLE) 的重試（成功的 INFO、被拒的 WARN）或推進丟出例外（資料層拒絕帶通道時間的 COLLAPSING）。 */
        private List<String> reopenAttempts() {
            if (logs == null || sid == null) return List.of("LOG_CAPTURE_MISSING");
            var attempts = new ArrayList<>(stepFailures());
            for (var entry : logs.entries())
                if (entry.message().contains(sid.toString()) && (entry.message().contains("SEALED(AUTHORITY_UNREADABLE) 重試") || entry.message().contains("SEALED(AUTHORITY_UNREADABLE) 的重試")))
                    attempts.add(entry.level() + " " + entry.message());
            return attempts;
        }

        /**
         * reopen 第 7 列（fix1）：MEASURED→COLLAPSING 的提交嘗試（成功的「回程塌縮已提交（MEASURED→COLLAPSING）」INFO、被拒的「提交 MEASURED→COLLAPSING 沒有完成」WARN）
         * 或推進例外，只算帶本 SID 的。
         */
        private List<String> commitAttempts() {
            if (logs == null || sid == null) return List.of("LOG_CAPTURE_MISSING");
            var attempts = new ArrayList<String>();
            for (var entry : logs.entries())
                if (entry.message().contains(sid.toString()) && (entry.message().contains("MEASURED→COLLAPSING") || entry.message().contains("推進丟出例外")))
                    attempts.add(entry.level() + " " + entry.message());
            return attempts;
        }

        /** 本 SID 在 canonical overworld 的原艙票 refs 數（既有 public helper {@code HomeTicketFaultFixture.count}）。 */
        private int rootRefs() { return sid == null ? 0 : HomeTicketFaultFixture.count(overworld, sid); }

        private boolean queued() {
            try {
                var method = Class.forName("dev.quantumchamber.collapse.HomeRootFence").getDeclaredMethod("queued", MinecraftServer.class, UUID.class);
                method.setAccessible(true);
                return (Boolean) method.invoke(null, server, sid);
            } catch (ReflectiveOperationException failure) { throw new IllegalStateException("M7_TRANSFER_FENCE_UNREADABLE", failure); }
        }

        /** 本 instance 回程終局 owner 的開服 UUID（{@code HomeClosure} 的 context，反射讀取、只讀；沿 {@code M7HomeChainPhases.startupInstance}）。 */
        private UUID startupInstance() {
            var context = ((Map<?, ?>) M4CandidateTestAccess.get(HomeClosure.class, "CONTEXTS")).get(server);
            return context == null ? null : (UUID) M4CandidateTestAccess.get(context, "instance");
        }

        private boolean bAnyLoaded() {
            for (var pos : chunkSet()) if (b.getChunkManager().getWorldChunk(pos.x, pos.z) != null) return true;
            return false;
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
