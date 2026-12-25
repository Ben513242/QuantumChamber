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
import dev.quantumchamber.candidate.QuantumCandidate;
import dev.quantumchamber.chamber.ChamberActivationService;
import dev.quantumchamber.chamber.ChamberControllerBlockEntity;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.chamber.ChamberOccupantService;
import dev.quantumchamber.chamber.ChamberSpaceCoordinates;
import dev.quantumchamber.chamber.M7HomeFeedback;
import dev.quantumchamber.chamber.QuantumBulkheadBlock;
import dev.quantumchamber.collapse.HomeEndpointAuthority;
import dev.quantumchamber.collapse.UniverseAllocationLedger;
import dev.quantumchamber.corridor.CorridorPageManager;
import dev.quantumchamber.persistence.ChunkSaveCheckpoint;
import dev.quantumchamber.persistence.HomeReceiptStore;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.HomeSessionRecord.EntryEndpoint;
import dev.quantumchamber.persistence.JournalSession;
import dev.quantumchamber.persistence.SessionRecoveryRecord;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.registry.ModBlocks;
import dev.quantumchamber.registry.ModEffects;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.superposition.SuperpositionSessionManager;
import dev.quantumchamber.superposition.SuperpositionWorld;
import dev.quantumchamber.transfer.SessionTransferService;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
import dev.quantumchamber.universe.UniverseLifecycleService;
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
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;
import net.fabricmc.fabric.api.event.Event;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.entity.effect.StatusEffectInstance;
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
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraft.world.dimension.DimensionType;
import org.apache.logging.log4j.Level;

/**
 * 僅 testmod（M7 T7-4；T7 設計稿 10.1 第 1 列、收斂裁示第 2 條「一條正例鏈」）：Windows 原生 {@code entry} 族——唯一一列 {@code formal-home-trip}。兩個 phase、各一個獨立 JVM：
 * <ul>
 * <li>{@code crash}：fresh 世界蓋 A（正式 {@code attemptArm} 登記），兩位參與者 P1、P2 在 A 艙內。<b>正式 A 旅程</b>：P1 親手開 A 門 → A 供電 → 親手關 A 門（協調器出發）→
 *     走廊 → P1 以原生互動點 NEW 候選門 → 塌縮、RESOLVE、PREPARE（投影寫入 U）→ PASSAGE_READY → 兩人越過 A 門板中線到 U（M5 的 (b) 全員跨過收尾）——B＝U 的投影
 *     COMPLETE。之後兩人進 B 艙、B 供電，P2 親手關 B 門 → 真實協調器同步出發（checked ARMING）→ 走廊 → P1 點唯一 HOME 門 → 返還 → PREPARE → READY（B 15）→ P1 越過 B 門板中線到 A
 *     （到達 title）→ P2 在 B 艙內親手關 B 門（PARTICIPANT_CLOSED）→ 回程終局 owner 收尾，在既有 cut {@code after-remove}（{@code M7HomeCloseWindowMixin} 經
 *     {@link M7HomeProbe#reached}）寫 {@code halt.json} 並 {@code Runtime.halt(77)}。halt 之前核對 T7-3 規格席 D-1 條件 (c)：P2 在 B 艙內、藥效未到期、門 CLOSED、B 有電。</li>
 * <li>{@code reopen}：新 JVM 開同一個世界。{@link M7HomeProbe#enableEntryAll} 在 runner 的 {@code start}（mod 初始化、{@code SERVER_STARTING} 之前）生效並記下序號；
 *     開服之前以 raw MCA 讀 B Controller 已存 NBT 的 latch（{@code latchFromDiskWithoutClose}）。P2、P1 依真檔登入：P2 在 B 艙內、門 CLOSED、B 有電、藥效未到期（具名前提），
 *     P1 在 A 同 XYZ；收據 exact；A 艙體不變。B 開始 block ticking 之後至少 100 tick、B 的協調器評估至少 3 次：B 3、沒有暫占或新 SID（{@code noStartBeforeReclose}），
 *     第一次評估晚於 SSM attach（{@code evaluatedAfterAttach}）。之後 P2 親手開關一次 B 門 → 2 tick 內以新 SID 出發（{@code newSidAfterReclose}）→ 正常停服
 *     （{@code final.json}）。這一列同時是 plan :385「startup recovery、stop」的真重啟見證。</li>
 * </ul>
 */
final class M7HomeEntryPhases {
    static final String ROW = "formal-home-trip";
    static final List<String> NAMES = List.of(ROW);
    static final String CUT = "after-remove";
    static final int READY_TICKS = 200, STEP_TICKS = 800, PASSAGE_TICKS = 1200, CROSS_TICKS = 40, CUT_TICKS = 400, TICKING_TICKS = 400,
            WINDOW_MIN_TICKS = 100, WINDOW_EVALUATIONS = 3, WINDOW_BOUND = 400, RECLOSE_TICKS = 2;
    /** halt 時 P2 剩餘的藥效（tick）至少要這麼多，reopen 才確定沒有到期（給的是 1_000_000）。 */
    static final int BUFF_MARGIN = 100_000;
    /** A 艙內兩人的位置（local x、z），以及越過 A 門板中線時各自的欄（比照 M5 原生 collapse 的門口欄）。 */
    private static final double[] INSIDE_X = {2.5, 4.5};
    private static final double[] A_DOORWAY_X = {3.5, 1.5};
    private static final String CLOSED_DOOR = "CLOSED/NONE", OPEN_DOOR = "OPEN/NONE";
    private static final String HOME_ARRIVED = M7HomeFeedback.key(M7HomeFeedback.Reason.HOME_ARRIVED);

    private M7HomeEntryPhases() {}

    private enum Step {
        SETUP, A_READY, A_CLOSE, A_SUPERPOSITION, A_RESOLVE, A_PASSAGE, A_CROSS, A_CROSSED, B_START, HOME_SUPERPOSITION, HOME_READY, HOME_DOORWAY, HOME_CROSSED,
        AWAIT_CUT, REOPEN_TICKING, REOPEN_WINDOW, RECLOSE, DONE
    }

    /** 一個 phase 的 runner。只在 server thread 執行（cut 事件與協調器評估由正式程式在 server thread 呼叫）。 */
    static final class Run implements M7HomeProbe.Phase {
        private static final Identifier AFTER = Identifier.of("quantumchamber:m7_home_entry_after");
        private static final Identifier BEFORE = Identifier.of("quantumchamber:m7_home_entry_before");
        final M7HomeClosurePhases.Configuration config;
        private final Map<String, Object> proof = new LinkedHashMap<>();
        private final List<String> failures = new ArrayList<>();
        private final Map<String, Boolean> observed = new LinkedHashMap<>();
        private final List<Map<String, Object>> events = new ArrayList<>();
        private final Map<String, Object> startFiles = new LinkedHashMap<>();
        private final Map<String, Object> order = new LinkedHashMap<>();
        private final AtomicInteger sequence = new AtomicInteger();
        private final List<UUID> ids = new ArrayList<>();
        private final List<String> names = new ArrayList<>();
        private final List<ConnectedGameTestPlayer> participants = new ArrayList<>();
        private MinecraftServer server;
        private ServerWorld overworld, b;
        private ChamberControllerBlockEntity bController;
        private UUID chamber, aSid, sid, newSid;
        private UniverseId universe;
        private List<String> homeChunks;
        private LogCapture logs;
        private Step step = Step.SETUP;
        private int stepTicks, cutHits, windowStartTick = -1, windowEvaluations0 = -1, recloseTicks;
        private boolean finished, passed, cutArmed, homeCollapsingSeen, firstTickSeen;
        private volatile boolean stoppingSeen;
        private JsonObject crash;
        private String aSnapshotAtReady;

        Run(M7HomeClosurePhases.Configuration config) {
            this.config = config;
            require(ROW.equals(config.row()), "M7_HOME_ROW_UNKNOWN：" + config.row());
        }

        private boolean crashPhase() { return config.phase().equals("crash"); }

        @Override public void start() {
            // 收斂裁示與 T7-3 規格席 D-1 (a)：本 JVM 的全部 B 都開放，在 mod 初始化（SERVER_STARTING 與第一個 server tick 之前）就生效；序號記在 proof 的 order。
            M7HomeProbe.enableEntryAll();
            order.put("entryAllEnabled", mark("initialize"));
            proof.put("producer", "M7HomeProbe");
            proof.put("m7ProbeSchema", 1);
            proof.put("row", ROW);
            proof.put("door", "ordinary");
            proof.put("cut", CUT);
            proof.put("group", "ENTRY");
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
            proof.put("order", order);
            if (!crashPhase()) {
                // 開服之前讀 crash 的原件：journal 檔、收據目錄與 B Controller 的已存 NBT（latch）都是 crash 當下的 bytes，還沒有任何程式碰過。
                try {
                    crash = JsonParser.parseString(Files.readString(config.evidence().resolveSibling("crash").resolve("halt.json"))).getAsJsonObject();
                    var setup = crash.getAsJsonObject("setup");
                    var world = config.root().resolve("world");
                    startFiles.put("journalSha256", sha256(world.resolve("data/" + SessionRecoveryState.STATE_ID + ".dat")));
                    startFiles.put("receipts", listing(world.resolve("data/quantumchamber_home_receipts")));
                    var key = RegistryKey.of(RegistryKeys.WORLD, Identifier.of(text(setup, "entryWorld")));
                    startFiles.put("bLatchOnDisk", M5CollapseDiskEvidence.blockEntityBoolean(DimensionType.getSaveDirectory(key, world), FRAME.controllerPos(),
                            "RearmRequiresPlayerClose"));
                } catch (Exception | Error failure) {
                    failures.add("crashReceiptUnreadable：" + failure);
                    LOGGER.error("M7 entry probe：讀不到 crash 的原件", failure);
                }
                proof.put("startFiles", startFiles);
            }
            ServerLifecycleEvents.SERVER_STARTING.register(owner -> order.putIfAbsent("serverStarting", mark("SERVER_STARTING")));
            ServerLifecycleEvents.SERVER_STARTED.addPhaseOrdering(Event.DEFAULT_PHASE, AFTER);
            ServerLifecycleEvents.SERVER_STARTED.register(AFTER, this::started);
            ServerTickEvents.END_SERVER_TICK.addPhaseOrdering(Event.DEFAULT_PHASE, AFTER);
            ServerTickEvents.END_SERVER_TICK.register(AFTER, this::tick);
            ServerLifecycleEvents.SERVER_STOPPING.addPhaseOrdering(BEFORE, Event.DEFAULT_PHASE);
            ServerLifecycleEvents.SERVER_STOPPING.register(BEFORE, this::stopping);
            ServerLifecycleEvents.SERVER_STOPPED.addPhaseOrdering(Event.DEFAULT_PHASE, AFTER);
            ServerLifecycleEvents.SERVER_STOPPED.register(AFTER, this::stopped);
            LOGGER.info("M7_HOME_BEGIN row={} phase={} startupNonce={}", ROW, config.phase(), config.startupNonce());
        }

        /** 依發生順序的序號與當下的事實（server 是否已開、SSM 是否已 attach）。 */
        private Map<String, Object> mark(String where) {
            var entry = new LinkedHashMap<String, Object>();
            entry.put("sequence", sequence.incrementAndGet());
            entry.put("where", where);
            entry.put("timeUtc", Instant.now().toString());
            entry.put("serverTick", server == null ? -1 : server.getTicks());
            entry.put("attached", attached());
            return entry;
        }

        /** SSM 是否已 attach（{@code SuperpositionSessionManager.server}，只讀反射）。 */
        private static boolean attached() {
            try {
                return ChamberSessionsAccess.gateway() instanceof SuperpositionSessionManager manager && field(SuperpositionSessionManager.class, manager, "server") != null;
            } catch (ReflectiveOperationException | RuntimeException unreadable) { return false; }
        }

        // ---- 生命週期 ----

        private void started(MinecraftServer owner) {
            if (server != null) return;
            server = owner;
            overworld = owner.getOverworld();
            order.putIfAbsent("serverStarted", mark("SERVER_STARTED"));
            guarded(() -> {
                require(failures.isEmpty(), "M7_HOME_PRESTART_FAILED " + failures);
                require(owner.getSavePath(WorldSavePath.ROOT).toRealPath().equals(config.root().resolve("world").toRealPath()), "M7_HOME_SAVE_ROOT");
                homeChunks = M7HomeClosurePhases.homeChunks();
                logs = new LogCapture("quantumchamber");
                if (crashPhase()) setupCrash(); else setupReopen();
            });
        }

        private void tick(MinecraftServer owner) {
            if (owner != server || finished) return;
            if (!firstTickSeen) { firstTickSeen = true; order.putIfAbsent("firstTickEnd", mark("END_SERVER_TICK")); }
            if (step == Step.SETUP) return;
            guarded(() -> {
                stepTicks++;
                switch (step) {
                    case A_READY -> aReady();
                    case A_CLOSE -> aClose();
                    case A_SUPERPOSITION -> aSuperposition();
                    case A_RESOLVE -> aResolve();
                    case A_PASSAGE -> aPassage();
                    case A_CROSS -> aCross();
                    case A_CROSSED -> aCrossed();
                    case B_START -> bStart();
                    case HOME_SUPERPOSITION -> homeSuperposition();
                    case HOME_READY -> homeReady();
                    case HOME_DOORWAY -> homeDoorway();
                    case HOME_CROSSED -> homeCrossed();
                    case AWAIT_CUT -> require(stepTicks <= CUT_TICKS, "cutReached：" + CUT_TICKS + " 個 tick 內沒有走到 " + CUT + "；events=" + eventNames() + " row=" + journalRow());
                    case REOPEN_TICKING -> reopenTicking();
                    case REOPEN_WINDOW -> reopenWindow();
                    case RECLOSE -> reclose();
                    default -> { }
                }
            });
        }

        private void stopping(MinecraftServer owner) {
            if (owner != server) return;
            stoppingSeen = true;
            proof.put("stoppingSeen", true);
            for (var participant : participants) {
                try { participant.close(); }
                catch (RuntimeException failure) { failures.add("closeParticipant：" + failure); }
            }
        }

        private void stopped(MinecraftServer owner) {
            if (owner != server) return;
            proof.put("stoppedSeen", true);
            proof.put("ending", "STOP");
            proof.put("events", events);
            proof.put("observed", observed);
            proof.put("status", passed && failures.isEmpty() && stoppingSeen ? "PASS" : "FAIL");
            try { writeDurably(config.evidence().resolve("final.json"), JSON.toJson(proof)); }
            catch (IOException failure) { LOGGER.error("M7 entry probe：final receipt 寫不出來", failure); }
            if (logs != null) logs.close();
            LOGGER.info("M7_HOME_END row={} phase={} status={}", ROW, config.phase(), proof.get("status"));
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
                LOGGER.error("M7 entry probe 失敗：row={} phase={} step={}", ROW, config.phase(), step, failure);
                // crash phase 的失敗不 halt（沒有乾淨的 cut）：正常停服，runner 以 M7_HOME_CRASH_STOPPED 回報。
                if (server != null) stop();
            }
        }

        private void next(Step next) { step = next; stepTicks = 0; }

        // ---- crash phase：正式 A 旅程 ----

        private void setupCrash() {
            var journal = SessionRecoveryState.get(server);
            expect("freshJournal", journal.allSessions().isEmpty() && journal.allFlushedSessions().isEmpty(), () -> "journal=" + journal.allSessions().keySet());
            expect("freshCatalog", UniverseRegistryState.get(server).flushedRecords().isEmpty(), () -> "catalog 不是空的");
            expect("freshReceipts", !Files.exists(receiptsDir()), () -> "收據目錄已存在");
            // A：M5 collapse probe 的原艙寫法（門前清空）；兩位參與者帶 QuantumState 在 A 艙內，A 不供電時以正式 attemptArm 登記（比照 close／corridor／transfer 族）。
            overworld.getChunk(FRAME.controllerPos());
            M7HomeClosurePhases.Run.placeChamber(overworld);
            M7HomeClosureGameTests.holdChunks(overworld, FRAME);
            for (int i = 0; i < 2; i++) {
                var id = UUID.randomUUID();
                ids.add(id);
                names.add("m7-" + id.toString().substring(0, 8));
                var connection = connect(i);
                connection.player().addStatusEffect(new StatusEffectInstance(ModEffects.QUANTUM_STATE, 1_000_000));
                placeInsideA(i);
            }
            var controller = (ChamberControllerBlockEntity) overworld.getBlockEntity(FRAME.controllerPos());
            var arm = new ChamberActivationService().attemptArm(overworld, controller);
            expect("originRegistered", arm.accepted() && controller.chamberUuid() != null, () -> "arm=" + arm);
            chamber = controller.chamberUuid();
            M7HomeClosureGameTests.requireCandidateStores(server);
            expect("participantsInA", participants.stream().allMatch(connection -> insideA(connection.player())), () -> "poses=" + poses());
            var setup = new LinkedHashMap<String, Object>();
            setup.put("chamber", chamber.toString());
            var people = new ArrayList<Map<String, Object>>();
            for (int i = 0; i < ids.size(); i++) people.add(Map.of("uuid", ids.get(i).toString(), "name", names.get(i)));
            setup.put("participants", people);
            setup.put("homeChunks", homeChunks);
            proof.put("setup", setup);
            next(Step.A_READY);
        }

        /** A 的 chunks 就緒之後：P1 親手開 A 門，A 供電（門開著，不出發）。 */
        private void aReady() {
            if (!ChunkSaveCheckpoint.ready(overworld, chunkSet())) { require(stepTicks <= READY_TICKS, "M7_HOME_CHUNKS_NOT_READY"); return; }
            expect("aDoorOpenedByHand", M7HomePassageSupport.useDoor(overworld, FRAME, player(0)) && OPEN_DOOR.equals(doorSummary(overworld)), () -> "A 門=" + doorSummary(overworld));
            M7HomePassageSupport.power(overworld, FRAME, true);
            expect("aNotStartedWhileOpen", M7RearmGameTests.sessionsOf(server, chamber).isEmpty(), () -> "sessions=" + M7RearmGameTests.sessionsOf(server, chamber));
            next(Step.A_CLOSE);
        }

        /** 下一個 tick：P1 親手關 A 門 → 協調器以 A 出發（checked ARMING 的 legacy 列、比較器 7）。 */
        private void aClose() {
            expect("aNotStartedWhileOpen", M7RearmGameTests.sessionsOf(server, chamber).isEmpty(), () -> "sessions=" + M7RearmGameTests.sessionsOf(server, chamber));
            expect("aDoorClosedByHand", M7HomePassageSupport.useDoor(overworld, FRAME, player(0)) && CLOSED_DOOR.equals(doorSummary(overworld)), () -> "A 門=" + doorSummary(overworld));
            var legacy = legacy();
            expect("aStartedByHandClose", legacy != null && M7HomePassageSupport.comparator(overworld, FRAME) == 7,
                    () -> "legacy=" + legacy + " comparator=" + M7HomePassageSupport.comparator(overworld, FRAME));
            aSid = legacy.sessionUuid();
            setup().put("aSid", aSid.toString());
            LOGGER.info("M7_ENTRY_A_STARTED sid={}", aSid);
            next(Step.A_SUPERPOSITION);
        }

        /** SUPERPOSITION、358 扇側門已發布、兩人在走廊 → P1 以原生互動點一扇 NEW 候選門（checked MEASURED）。 */
        private void aSuperposition() {
            var record = SessionRecoveryState.get(server).flushedRecords().get(aSid);
            var pages = CorridorPageManager.forServer(server);
            boolean ready = record != null && record.state() == SessionState.SUPERPOSITION && pages.selectableDoors(aSid).size() == 358
                    && participants.stream().allMatch(connection -> connection.player().getServerWorld() == corridor());
            if (!ready) {
                require(stepTicks <= STEP_TICKS, "aSuperposition：" + STEP_TICKS + " 個 tick 內 A 旅程沒有就緒；record=" + (record == null ? null : record.state()) + " poses=" + poses());
                return;
            }
            var door = M5GameTestSupport.candidateDoor(pages, corridor(), aSid, QuantumCandidate.New.class);
            var result = M5GameTestSupport.interact(corridor(), door.cell(), player(0));
            var measured = SessionRecoveryState.get(server).flushedRecords().get(aSid);
            expect("newDoorSelected", result == ActionResult.SUCCESS && measured != null && measured.state() == SessionState.MEASURED
                    && measured.selectedCandidate().orElse(null) instanceof QuantumCandidate.New, () -> "選門 " + result + " record=" + (measured == null ? null : measured.state()));
            var candidate = (QuantumCandidate.New) measured.selectedCandidate().orElseThrow();
            universe = UniverseAllocationLedger.deriveUniverseId(candidate.intent().allocationToken());
            setup().put("universe", universe.toString());
            next(Step.A_RESOLVE);
        }

        /** 塌縮提交、兩人由走廊返還 A、RESOLVE 完成（U 已物化）→ 兩人回到 A 艙內（PREPARE 的閘門要參與者在艙內）。 */
        private void aResolve() {
            var resolved = !logs.matching(Level.INFO, "目的地已確定", aSid.toString()).isEmpty() && UniverseLifecycleService.resolveActive(server, universe).isPresent();
            boolean home = participants.stream().allMatch(connection -> connection.player().getServerWorld() == overworld);
            if (!resolved || !home) {
                require(stepTicks <= PASSAGE_TICKS, "aResolved：" + PASSAGE_TICKS + " 個 tick 內沒有 RESOLVE 或沒有返還：resolved=" + resolved + " poses=" + poses() + " record=" + legacyState());
                return;
            }
            for (int i = 0; i < participants.size(); i++) placeInsideA(i);
            expect("aResolved", participants.stream().allMatch(connection -> insideA(connection.player())), () -> "poses=" + poses());
            next(Step.A_PASSAGE);
        }

        /** PASSAGE_READY、A 門 passable 量子膜、A 比較器 15 → 兩人站到 A 門板中線內側。 */
        private void aPassage() {
            var record = SessionRecoveryState.get(server).flushedRecords().get(aSid);
            boolean ready = record != null && record.state() == SessionState.PASSAGE_READY && M5GameTestSupport.doorPassable(overworld, FRAME)
                    && M7HomePassageSupport.comparator(overworld, FRAME) == 15;
            if (!ready) {
                require(stepTicks <= PASSAGE_TICKS, "aPassageReady：" + PASSAGE_TICKS + " 個 tick 內沒有 PASSAGE_READY：record=" + legacyState() + " door=" + doorSummary(overworld)
                        + " comparator=" + M7HomePassageSupport.comparator(overworld, FRAME));
                return;
            }
            expect("aPassageReady", record.collapse().crossed().isEmpty(), () -> "crossed=" + record.collapse().crossed());
            for (int i = 0; i < participants.size(); i++)
                M5GameTestSupport.standInDoorway(player(i), FRAME, A_DOORWAY_X[i], 1, M7HomePassageSupport.INSIDE_MIDLINE, 0, 0, Vec3d.ZERO);
            next(Step.A_CROSS);
        }

        private void aCross() {
            for (int i = 0; i < participants.size(); i++)
                M5GameTestSupport.standInDoorway(player(i), FRAME, A_DOORWAY_X[i], 1, M7HomePassageSupport.OUTSIDE_MIDLINE, 0, 0, Vec3d.ZERO);
            next(Step.A_CROSSED);
        }

        /**
         * 兩人都在 U、M5 的列已收尾（(b) 全員跨過）→ B＝U 的投影：PROJECTION、沒有 chamber UUID、投影端點 VALID（COMPLETE）。兩人以原生移動進 B 艙內、B 供電（測試票保持 B）；
         * B 門要是開著的一般門（沒有就由 P1 親手打開）。
         */
        private void aCrossed() {
            var target = UniverseLifecycleService.resolveActive(server, universe).orElse(null);
            boolean crossed = target != null && participants.stream().allMatch(connection -> connection.player().getServerWorld() == target);
            boolean removed = !SessionRecoveryState.get(server).flushedRecords().containsKey(aSid) && !SessionRecoveryState.get(server).records().containsKey(aSid);
            if (!crossed || !removed) {
                require(stepTicks <= CROSS_TICKS, "aCrossed：" + CROSS_TICKS + " 個 tick 內沒有兩人都到 U、M5 的列收尾：poses=" + poses() + " record=" + legacyState());
                return;
            }
            b = target;
            M7HomeClosureGameTests.holdChunks(b, FRAME);
            bController = b.getBlockEntity(FRAME.controllerPos()) instanceof ChamberControllerBlockEntity controller ? controller : null;
            var entry = entryEndpoint();
            expect("bComplete", bController != null && bController.instanceKind() == ChamberInstanceKind.PROJECTION && bController.chamberUuid() == null
                    && HomeEndpointAuthority.inspectEntry(server, entry) == HomeEndpointAuthority.EntryStatus.VALID,
                    () -> "controller=" + (bController == null ? null : bController.instanceKind()) + " inspect=" + HomeEndpointAuthority.inspectEntry(server, entry));
            expect("aTripEnded", OPEN_DOOR.equals(doorSummary(overworld)) && M7RearmGameTests.sessionsOf(server, chamber).isEmpty(),
                    () -> "A 門=" + doorSummary(overworld) + " sessions=" + M7RearmGameTests.sessionsOf(server, chamber));
            setup().put("entryWorld", b.getRegistryKey().getValue().toString());
            LOGGER.info("M7_ENTRY_A_TRIP_DONE universe={} entry={}", universe, b.getRegistryKey().getValue());
            for (int i = 0; i < participants.size(); i++) {
                var player = player(i);
                var spot = Vec3d.ofBottomCenter(ChamberGeometry.localToWorld(FRAME, 1 + 2 * i, 1, 3));
                require(new SessionTransferService().move(player, b, spot, Vec3d.ZERO, 0, 0) && player.getServerWorld() == b, "M7_ENTRY_MOVE_REFUSED：" + names.get(i));
                player.setVelocity(Vec3d.ZERO);
                try { participants.get(i).confirmTeleport(); }
                catch (IllegalStateException none) { /* 沒有待確認的原生傳送封包 */ }
            }
            expect("participantsInB", participants.stream().allMatch(connection -> inB(connection.player())), () -> "poses=" + poses());
            if (!OPEN_DOOR.equals(doorSummary(b)))
                expect("bDoorOpenedByHand", M7HomePassageSupport.useDoor(b, FRAME, player(0)) && OPEN_DOOR.equals(doorSummary(b)), () -> "B 門=" + doorSummary(b));
            M7HomePassageSupport.power(b, FRAME, true);
            next(Step.B_START);
        }

        // ---- crash phase：正式回程（HOME） ----

        /** B 開始 block ticking、B 的 chunks 就緒 → P2 親手關 B 門 → 真實協調器同步出發（checked ARMING、暫占已釋放、B 7、重試記號為假）。 */
        private void bStart() {
            expect("bNotStartedWhileOpen", M7HomeCorridorGameTests.provisionalSid(chamber) == null && M7RearmGameTests.sessionsOf(server, chamber).isEmpty(),
                    () -> "provisional=" + M7HomeCorridorGameTests.provisionalSid(chamber));
            if (!M7HomePassageSupport.entryTicking(b, FRAME) || !ChunkSaveCheckpoint.ready(b, chunkSet())) {
                require(stepTicks <= TICKING_TICKS, "M7_ENTRY_B_NOT_TICKING：" + TICKING_TICKS + " 個 tick 內 B 沒有開始 block ticking");
                return;
            }
            int before = M7HomeProbe.entryEvaluations(b.getRegistryKey(), FRAME.controllerPos());
            expect("bDoorClosedByHand", M7HomePassageSupport.useDoor(b, FRAME, player(1)) && CLOSED_DOOR.equals(doorSummary(b)), () -> "B 門=" + doorSummary(b));
            var departed = M7HomeCorridorGameTests.homeRow(server, chamber);
            expect("bStartedByCoordinator", departed != null && departed.state() == SessionState.ARMING && departed.explore().isPresent()
                    && M7HomeCorridorGameTests.provisionalSid(chamber) == null && M7HomePassageSupport.comparator(b, FRAME) == 7 && !bController.candidateRetryRequiresLow()
                    && M7HomeProbe.entryEvaluations(b.getRegistryKey(), FRAME.controllerPos()) > before,
                    () -> "row=" + departed + " comparator=" + M7HomePassageSupport.comparator(b, FRAME) + " retry=" + bController.candidateRetryRequiresLow());
            sid = departed.sessionUuid();
            setup().put("sid", sid.toString());
            LOGGER.info("M7_ENTRY_HOME_STARTED sid={}", sid);
            next(Step.HOME_SUPERPOSITION);
        }

        /** checked SUPERPOSITION 就緒（mapping、入口 overlay、走廊租約與 B 的 chunks）→ P1 以原生移動走到唯一 HOME 門、真互動點門（照抄 corridor／transfer 族）。 */
        private void homeSuperposition() {
            var journal = SessionRecoveryState.get(server);
            var pages = CorridorPageManager.forServer(server);
            var flushed = homeRow(journal.allFlushedSessions().get(sid));
            boolean ready = flushed != null && flushed.state() == SessionState.SUPERPOSITION && flushed.equals(journal.allSessions().get(sid))
                    && pages.hasReservation(sid) && pages.currentMappings(sid).epoch() >= 1 && overlayCleared(pages)
                    && ChunkSaveCheckpoint.ready(corridor(), leaseChunks(flushed)) && ChunkSaveCheckpoint.ready(b, chunkSet());
            if (!ready) {
                require(stepTicks <= STEP_TICKS, "homeSuperposition：" + STEP_TICKS + " 個 tick 內沒有就緒；row=" + journal.allSessions().get(sid) + " provisional="
                        + M7HomeCorridorGameTests.provisionalSid(chamber));
                return;
            }
            expect("homeRowIdentity", flushed.entryEndpoint().equals(entryEndpoint()) && flushed.chamberUuid().equals(chamber)
                    && flushed.participants().stream().map(SessionRecoveryRecord.Participant::playerUuid).toList().equals(ids) && !bController.candidateRetryRequiresLow()
                    && bController.chamberUuid() == null && bController.instanceKind() == ChamberInstanceKind.PROJECTION, () -> "row=" + flushed);
            var marker = homeDoorCell(pages, flushed);
            walkHome(pages, player(0), 11.5);
            var result = click(player(0), marker);
            expect("homeSelectAccepted", result == ActionResult.CONSUME, () -> "click=" + result);
            next(Step.HOME_READY);
        }

        /** 選門 → COLLAPSING → 返還引擎送回 exact B → PREPARE → READY（B 15、passable 量子膜）→ 記下 A 艙體、P1 站到 B 門板中線內側。 */
        private void homeReady() {
            var journal = SessionRecoveryState.get(server);
            var flushed = homeRow(journal.allFlushedSessions().get(sid));
            if (flushed != null && flushed.state() == SessionState.COLLAPSING) homeCollapsingSeen = true;
            boolean ready = flushed != null && flushed.state() == SessionState.PASSAGE_READY && flushed.equals(journal.allSessions().get(sid))
                    && M7HomePassageSupport.doorIs(b, FRAME, dev.quantumchamber.chamber.ChamberDoorService.DoorState.passable(FRAME.outwardFacing()))
                    && participants.stream().allMatch(connection -> inB(connection.player())) && M7HomePassageSupport.comparator(b, FRAME) == 15;
            if (!ready) {
                require(stepTicks <= PASSAGE_TICKS, "homeReady：" + PASSAGE_TICKS + " 個 tick 內沒有 READY；row=" + journal.allSessions().get(sid) + " door=" + doorSummary(b)
                        + " comparator=" + M7HomePassageSupport.comparator(b, FRAME) + " poses=" + poses());
                return;
            }
            expect("homeReady", homeCollapsingSeen && flushed.home().selection() instanceof HomeSessionRecord.Selected selected && selected.selectedBy().equals(ids.get(0))
                    && flushed.participants().stream().allMatch(SessionRecoveryRecord.Participant::returned) && flushed.spaceLeases().isEmpty()
                    && flushed.home().crossed().isEmpty() && flushed.home().stopReason().isEmpty(), () -> "collapsingSeen=" + homeCollapsingSeen + " row=" + flushed);
            aSnapshotAtReady = aSnapshot();
            var ready0 = new LinkedHashMap<String, Object>();
            ready0.put("aDoor", doorSummary(overworld));
            ready0.put("aSnapshotSha256", aSnapshotAtReady);
            ready0.put("bComparator", M7HomePassageSupport.comparator(b, FRAME));
            ready0.put("gameTime", Long.toString(overworld.getTime()));
            proof.put("ready", ready0);
            participants.get(0).drainOutbound(Object.class);
            M5GameTestSupport.standInDoorway(player(0), FRAME, M7HomePassageSupport.column(0), 1, M7HomePassageSupport.INSIDE_MIDLINE, 0, 0, Vec3d.ZERO);
            next(Step.HOME_DOORWAY);
        }

        private void homeDoorway() {
            M5GameTestSupport.standInDoorway(player(0), FRAME, M7HomePassageSupport.column(0), 1, M7HomePassageSupport.OUTSIDE_MIDLINE, 0, 0, Vec3d.ZERO);
            next(Step.HOME_CROSSED);
        }

        /** P1 越過中線到 A 的同 XYZ（到達 title、Crossed 記下他）→ P2 在 B 艙內親手關 B 門（PARTICIPANT_CLOSED）；回程終局 owner 走到 after-remove 時 halt。 */
        private void homeCrossed() {
            var row = homeRow(SessionRecoveryState.get(server).allFlushedSessions().get(sid));
            boolean arrived = M7HomePassageSupport.arrivedAt(server, player(0), FRAME, M7HomePassageSupport.column(0), 1, M7HomePassageSupport.OUTSIDE_MIDLINE)
                    && row != null && row.home().crossed().equals(List.of(ids.get(0)));
            if (!arrived) {
                require(stepTicks <= CROSS_TICKS, "homeCrossed：" + CROSS_TICKS + " 個 tick 內 P1 沒有到 A：pose=" + pose(player(0)) + " row=" + row);
                return;
            }
            var titles = titles(participants.get(0));
            expect("titleSent", titles.equals(List.of(HOME_ARRIVED)), () -> "titles=" + titles);
            expect("p2StillInB", inB(player(1)) && buff(player(1)) > BUFF_MARGIN, () -> "P2=" + pose(player(1)) + " buff=" + buff(player(1)));
            cutArmed = true;
            next(Step.AWAIT_CUT);
            // 收尾可能在這一次呼叫裡就完成（凍結 CLOSE → 改門 → checkpoint → 收據 → 移除）：after-remove 在呼叫之內 halt。
            M7HomePassageSupport.useDoor(b, FRAME, player(1));
        }

        /** 正式回程終局 owner 的 cut 事件（{@link M7HomeProbe#reached}）。不丟出例外到正式程式。 */
        @Override public void reached(String name, UUID session, Object detail) {
            if (server == null || !server.isOnThread()) { failures.add("eventOffThread：" + name); return; }
            try {
                if (sid == null || !sid.equals(session)) { failures.add("foreignSession：" + name + " session=" + session); return; }
                var record = new LinkedHashMap<String, Object>();
                record.put("event", name);
                record.put("serverTick", server.getTicks());
                record.put("gameTime", overworld.getTime());
                record.put("detail", M7HomeClosurePhases.describe(detail));
                events.add(record);
                if (crashPhase() && !cutArmed) failures.add("eventBeforeArm：" + name);
                if (crashPhase() && cutArmed && name.equals(CUT)) {
                    cutHits++;
                    halt();
                }
            } catch (RuntimeException | Error failure) {
                failures.add("eventRecord：" + name + "：" + failure);
                LOGGER.error("M7 entry probe：事件記錄失敗 {}", name, failure);
            }
        }

        /**
         * crash：只有乾淨的 halt 以 77 結束——第一次 hit、沒有失敗、停服尚未開始、事件序列恰為回程終局 owner 的 13 個 cut，以及 halt 當下的前提（T7-3 規格席 D-1 (c)）：列已 checked
         * 移除、收據 PARTICIPANT_CLOSED 而 Crossed 只有 P1、B latch、P2 在 B 艙內有剩餘藥效、B 門 CLOSED、B 有電，P1 在 A；兩人的 playerdata 在磁碟上（reopen 的預期登入位置）。
         * 不符時 HALT_REFUSED、78。
         */
        private void halt() {
            var refused = new ArrayList<String>();
            Map<String, Object> atHalt = new LinkedHashMap<>();
            try { atHalt = haltSnapshot(); } catch (Exception | Error failure) { refused.add("atHalt=" + failure); }
            if (cutHits != 1) refused.add("hit=" + cutHits);
            if (!failures.isEmpty()) refused.add("failures=" + failures);
            if (stoppingSeen) refused.add("stoppingSeen：停服已開始，不是 crash");
            if (!eventNames().equals(M7HomeClosurePhases.CUTS)) refused.add("events=" + eventNames() + " expected=" + M7HomeClosurePhases.CUTS);
            for (var name : List.of("rowRemoved", "receiptParticipantClosed", "bLatched", "p2InB", "p2BuffActive", "bDoorClosed", "bPowered", "p1InA", "p1DiskInA", "p2DiskInB",
                    "aUnchangedAtHalt"))
                if (Boolean.TRUE.equals(atHalt.get(name))) observed.put(name, true); else refused.add(name + "=" + atHalt.get(name));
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
                halt.put("atHalt", atHalt);
                halt.put("haltServerTick", server.getTicks());
                halt.put("haltTimeUtc", Instant.now().toString());
                writeDurably(config.evidence().resolve("halt.json"), JSON.toJson(halt));
            } catch (Exception | Error failure) {
                LOGGER.error("M7 entry probe：halt receipt 寫不出來", failure);
                exit = HALT_FAILED_EXIT;
            }
            if (exit != HALT_EXIT) LOGGER.error("M7 entry probe：不是乾淨的 halt（{}），以 {} 結束", refused, exit);
            Runtime.getRuntime().halt(exit);
        }

        private Map<String, Object> haltSnapshot() throws IOException {
            var s = new LinkedHashMap<String, Object>();
            var journal = SessionRecoveryState.get(server);
            s.put("rowRemoved", !journal.allSessions().containsKey(sid) && !journal.allFlushedSessions().containsKey(sid) && !journal.pendingSessions().containsKey(sid)
                    && M7RearmGameTests.sessionsOf(server, chamber).isEmpty());
            var receipt = new HomeReceiptStore(server.getSavePath(WorldSavePath.ROOT)).lookup(sid).orElse(null);
            s.put("receipt", receiptFacts(receipt));
            s.put("receiptParticipantClosed", receipt != null && receipt.home().closeIntent() instanceof HomeSessionRecord.Close close
                    && close.reason() == HomeSessionRecord.CloseReason.PARTICIPANT_CLOSED && receipt.home().crossed().equals(List.of(ids.get(0))));
            s.put("receipts", listing(receiptsDir()));
            s.put("journalSha256", sha256(journalFile()));
            s.put("bLatched", bController.rearmRequiresPlayerClose());
            s.put("p2InB", inB(player(1)));
            s.put("p2Buff", buff(player(1)));
            s.put("p2BuffActive", buff(player(1)) > BUFF_MARGIN);
            s.put("bDoor", doorSummary(b));
            s.put("bDoorClosed", CLOSED_DOOR.equals(doorSummary(b)));
            s.put("bPowered", b.isReceivingRedstonePower(FRAME.controllerPos()));
            s.put("p1InA", M7HomePassageSupport.arrivedAt(server, player(0), FRAME, M7HomePassageSupport.column(0), 1, M7HomePassageSupport.OUTSIDE_MIDLINE));
            var poses = new ArrayList<Map<String, Object>>();
            var disks = new ArrayList<Map<String, Object>>();
            for (int i = 0; i < participants.size(); i++) { poses.add(pose(player(i))); disks.add(playerData(ids.get(i))); }
            s.put("poses", poses);
            s.put("playerData", disks);
            s.put("p1DiskInA", World.OVERWORLD.getValue().toString().equals(disks.get(0).get("world")) && samePose(disks.get(0), poses.get(0)));
            s.put("p2DiskInB", b.getRegistryKey().getValue().toString().equals(disks.get(1).get("world")) && insideBAt(disks.get(1)));
            s.put("aSnapshotSha256", aSnapshot());
            s.put("aUnchangedAtHalt", aSnapshotAtReady != null && aSnapshotAtReady.equals(s.get("aSnapshotSha256")));
            s.put("aDoor", doorSummary(overworld));
            s.put("bComparator", M7HomePassageSupport.comparator(b, FRAME));
            s.put("gameTime", Long.toString(overworld.getTime()));
            return s;
        }

        // ---- reopen phase ----

        /**
         * 開服：crash 原件、journal 沒有這座艙的列、收據 exact、B latch 來自磁碟。P2、P1 依真檔登入；前提（P2 在 B 艙內、藥效未到期、門 CLOSED、B 有電）以具名斷言先核；
         * P1 在 A 同 XYZ、A 艙體與 READY 時相同。之後等 B 開始 block ticking。
         */
        private void setupReopen() throws Exception {
            require(crash != null, "M7_HOME_CRASH_RECEIPT_MISSING");
            expect("crashReceiptMatches", "HALT".equals(text(crash, "status")) && "crash".equals(text(crash, "phase")) && ROW.equals(text(crash, "row"))
                    && config.nonce().equals(text(crash, "nonce")) && !config.startupNonce().equals(text(crash, "startupNonce"))
                    && crash.getAsJsonArray("refused").isEmpty() && crash.get("hit").getAsInt() == 1, () -> "crash=" + crash);
            var setup = crash.getAsJsonObject("setup");
            var atHalt = crash.getAsJsonObject("atHalt");
            proof.put("setup", JSON.fromJson(setup, Map.class));
            chamber = UUID.fromString(text(setup, "chamber"));
            sid = UUID.fromString(text(setup, "sid"));
            for (var element : setup.getAsJsonArray("participants")) {
                ids.add(UUID.fromString(text(element.getAsJsonObject(), "uuid")));
                names.add(text(element.getAsJsonObject(), "name"));
            }
            expect("journalBytesFromCrash", Objects.equals(startFiles.get("journalSha256"), text(atHalt, "journalSha256")),
                    () -> startFiles.get("journalSha256") + " vs " + text(atHalt, "journalSha256"));
            expect("receiptsFromCrash", JSON.toJsonTree(startFiles.get("receipts")).equals(atHalt.get("receipts")), () -> startFiles.get("receipts") + " vs " + atHalt.get("receipts"));
            expect("latchFromDiskWithoutClose", "true".equals(startFiles.get("bLatchOnDisk")) && M7RearmGameTests.sessionsOf(server, chamber).isEmpty(),
                    () -> "latch=" + startFiles.get("bLatchOnDisk") + " sessions=" + M7RearmGameTests.sessionsOf(server, chamber));
            b = server.getWorld(RegistryKey.of(RegistryKeys.WORLD, Identifier.of(text(setup, "entryWorld"))));
            expect("bMaterializedAtStart", b != null, () -> "B 世界不存在：" + text(setup, "entryWorld"));
            M7HomeClosureGameTests.holdChunks(b, FRAME);
            bController = b.getBlockEntity(FRAME.controllerPos()) instanceof ChamberControllerBlockEntity controller ? controller : null;
            var receipt = new HomeReceiptStore(server.getSavePath(WorldSavePath.ROOT)).lookup(sid).orElse(null);
            expect("receiptExact", receipt != null && JSON.toJsonTree(receiptFacts(receipt)).equals(atHalt.get("receipt")), () -> "receipt=" + receiptFacts(receipt));
            for (int i = 0; i < ids.size(); i++) connect(i);
            var logins = new ArrayList<Map<String, Object>>();
            for (int i = 0; i < ids.size(); i++) logins.add(pose(player(i)));
            proof.put("loginPoses", logins);
            var expected = atHalt.getAsJsonArray("playerData");
            for (int i = 0; i < ids.size(); i++) {
                int index = i;
                @SuppressWarnings("unchecked") var data = (Map<String, Object>) JSON.fromJson(expected.get(i), Map.class);
                expect("loginFromDisk" + (i + 1), samePose(data, logins.get(index)), () -> "login=" + logins.get(index) + " disk=" + data);
            }
            var start = new LinkedHashMap<String, Object>();
            start.put("p2InB", inB(player(1)));
            start.put("p2Buff", buff(player(1)));
            start.put("bDoor", bController == null ? "NONE" : doorSummary(b));
            start.put("bPowered", b.isReceivingRedstonePower(FRAME.controllerPos()));
            start.put("bLatchInMemory", bController != null && bController.rearmRequiresPlayerClose());
            start.put("aSnapshotSha256", aSnapshot());
            start.put("gameTime", Long.toString(overworld.getTime()));
            proof.put("start", start);
            expect("reopenPrecondition", Boolean.TRUE.equals(start.get("p2InB")) && buff(player(1)) > 0 && CLOSED_DOOR.equals(start.get("bDoor"))
                    && Boolean.TRUE.equals(start.get("bPowered")) && Boolean.TRUE.equals(start.get("bLatchInMemory")),
                    () -> "M7_ENTRY_REOPEN_PRECONDITION：P2 在 B 艙內、藥效未到期、門 CLOSED、B 有電、B latch：" + start);
            expect("p1InASameXyz", M7HomePassageSupport.arrivedAt(server, player(0), FRAME, M7HomePassageSupport.column(0), 1, M7HomePassageSupport.OUTSIDE_MIDLINE),
                    () -> "P1=" + pose(player(0)));
            var ready = crash.getAsJsonObject("ready");
            expect("aUnchanged", text(ready, "aSnapshotSha256").equals(start.get("aSnapshotSha256")), () -> "ready=" + text(ready, "aSnapshotSha256") + " now=" + start.get("aSnapshotSha256"));
            noNewSid();
            next(Step.REOPEN_TICKING);
        }

        /** B 開始 block ticking（排程刷新才會執行）之前，每 tick 照樣核沒有新 SID。 */
        private void reopenTicking() {
            noNewSid();
            if (!M7HomePassageSupport.entryTicking(b, FRAME)) {
                require(stepTicks <= TICKING_TICKS, "M7_ENTRY_ENV_B_NOT_TICKING：" + TICKING_TICKS + " 個 tick 內 B 沒有開始 block ticking");
                return;
            }
            windowStartTick = server.getTicks();
            windowEvaluations0 = M7HomeProbe.entryEvaluations(b.getRegistryKey(), FRAME.controllerPos());
            next(Step.REOPEN_WINDOW);
        }

        /** 至少 100 tick、B 的協調器評估至少 3 次：每 tick 沒有暫占、沒有這座艙的列，P2 仍在 B 艙內；結束時 B 3、第一次評估晚於 SSM attach、enableEntryAll 早於它。 */
        private void reopenWindow() {
            noNewSid();
            require(inB(player(1)), "M7_ENTRY_P2_LEFT_B：" + pose(player(1)));
            int evaluations = M7HomeProbe.entryEvaluations(b.getRegistryKey(), FRAME.controllerPos()) - windowEvaluations0;
            int ticks = server.getTicks() - windowStartTick;
            if (ticks < WINDOW_MIN_TICKS || evaluations < WINDOW_EVALUATIONS) {
                require(ticks <= WINDOW_BOUND, "M7_ENTRY_WINDOW：" + WINDOW_BOUND + " 個 tick 內 B 的協調器評估不足 " + WINDOW_EVALUATIONS + " 次：" + evaluations);
                return;
            }
            var window = new LinkedHashMap<String, Object>();
            window.put("ticks", ticks);
            window.put("evaluations", evaluations);
            window.put("comparator", M7HomePassageSupport.comparator(b, FRAME));
            window.put("totalEvaluations", M7HomeProbe.entryEvaluations(b.getRegistryKey(), FRAME.controllerPos()));
            proof.put("window", window);
            expect("noStartBeforeReclose", M7HomePassageSupport.comparator(b, FRAME) == 3, () -> "B_NOT_IDLE_AFTER_REOPEN：window=" + window);
            expect("entryEvaluated", ((Number) window.get("totalEvaluations")).intValue() > 0, () -> "window=" + window);
            @SuppressWarnings("unchecked") var first = (Map<String, Object>) order.get("firstEvaluation");
            @SuppressWarnings("unchecked") var enabled = (Map<String, Object>) order.get("entryAllEnabled");
            @SuppressWarnings("unchecked") var starting = (Map<String, Object>) order.get("serverStarting");
            expect("evaluatedAfterAttach", first != null && Boolean.TRUE.equals(first.get("attached")), () -> "first=" + first);
            expect("entryAllBeforeFirstEvaluation", first != null && enabled != null && starting != null && seq(enabled) < seq(starting) && seq(enabled) < seq(first),
                    () -> "enabled=" + enabled + " starting=" + starting + " first=" + first);
            // P2 親手開、關一次 B 門 → 解鎖、以新 SID 出發。
            expect("p2DoorOpenedByHand", M7HomePassageSupport.useDoor(b, FRAME, player(1)) && OPEN_DOOR.equals(doorSummary(b)), () -> "B 門=" + doorSummary(b));
            noNewSid();
            expect("p2DoorClosedByHand", M7HomePassageSupport.useDoor(b, FRAME, player(1)) && CLOSED_DOOR.equals(doorSummary(b)), () -> "B 門=" + doorSummary(b));
            recloseTicks = 0;
            next(Step.RECLOSE);
            reclose();
        }

        /** 親手關門之後 2 tick 內：以新 SID 出發（checked ARMING、B 7、latch 解除），之後正常停服。 */
        private void reclose() {
            var departed = M7HomeCorridorGameTests.homeRow(server, chamber);
            newSid = departed == null ? null : departed.sessionUuid();
            if (newSid == null || M7HomePassageSupport.comparator(b, FRAME) != 7) {
                require(++recloseTicks <= RECLOSE_TICKS, "M7_ENTRY_RECLOSE_NOT_STARTED：親手開關一次之後 " + RECLOSE_TICKS + " tick 內沒有以新 SID 出發：newSid=" + newSid
                        + " comparator=" + M7HomePassageSupport.comparator(b, FRAME));
                return;
            }
            expect("newSidAfterReclose", !newSid.equals(sid) && !bController.rearmRequiresPlayerClose(), () -> "newSid=" + newSid + " latch=" + bController.rearmRequiresPlayerClose());
            var reclose = new LinkedHashMap<String, Object>();
            reclose.put("newSid", newSid.toString());
            reclose.put("ticks", recloseTicks);
            reclose.put("comparator", M7HomePassageSupport.comparator(b, FRAME));
            proof.put("reclose", reclose);
            proof.put("end", Map.of("events", eventNames(), "receipts", listingOrError()));
            passed = true;
            next(Step.DONE);
            stop();
        }

        /** 沒有暫占、journal 沒有這座艙的列；否則以 NEW_SID_WITHOUT_RECLOSE 失敗。 */
        private void noNewSid() {
            if (M7HomeCorridorGameTests.provisionalSid(chamber) != null || !M7RearmGameTests.sessionsOf(server, chamber).isEmpty())
                throw new IllegalStateException("NEW_SID_WITHOUT_RECLOSE：沒有玩家親手重新關門不得開新 SID：provisional=" + M7HomeCorridorGameTests.provisionalSid(chamber)
                        + " sessions=" + M7RearmGameTests.sessionsOf(server, chamber));
        }

        /** {@code mixin.M7EntryCoordinatorMixin} 經 {@link M7HomeProbe#entryEvaluated} 轉來：記下第一次評估的序號與當下 SSM 是否已 attach。不丟出例外。 */
        @Override public void entryEvaluated(RegistryKey<World> world, BlockPos pos) {
            try {
                if (!order.containsKey("firstEvaluation")) {
                    var first = mark("refreshEntry");
                    first.put("world", world.getValue().toString());
                    first.put("pos", pos.toShortString());
                    order.put("firstEvaluation", first);
                }
            } catch (RuntimeException failure) { failures.add("entryEvaluated：" + failure); }
        }

        // ---- fixture ----

        private ConnectedGameTestPlayer connect(int index) {
            var connection = new ConnectedGameTestPlayer(server.getOverworld(), new GameProfile(ids.get(index), names.get(index)));
            connection.confirmTeleport();
            connection.player().setNoGravity(true);
            participants.add(connection);
            return connection;
        }

        private ServerPlayerEntity player(int index) { return participants.get(index).player(); }

        /** 第 {@code index} 位在 A 艙內的位置（同一個世界的 teleport）。 */
        private void placeInsideA(int index) {
            var player = player(index);
            var spot = ChamberSpaceCoordinates.position(FRAME, INSIDE_X[index], 1, 3.5);
            player.teleport(overworld, spot.x, spot.y, spot.z, Set.of(), 0, 0);
            player.setVelocity(Vec3d.ZERO);
        }

        private boolean insideA(ServerPlayerEntity player) {
            return player != null && player.getServerWorld() == overworld && ChamberOccupantService.contains(ChamberGeometry.interiorBox(FRAME), player.getBoundingBox());
        }

        private boolean inB(ServerPlayerEntity player) {
            return player != null && b != null && player.getServerWorld() == b && ChamberOccupantService.contains(ChamberGeometry.interiorBox(FRAME), player.getBoundingBox());
        }

        /** 磁碟上 playerdata 的位置在 B 艙內（以 P2 目前的 bounding box 平移到該位置判斷）。 */
        private boolean insideBAt(Map<String, Object> data) {
            if (!Boolean.TRUE.equals(data.get("exists"))) return false;
            var player = player(1);
            var at = new Vec3d(Double.parseDouble((String) data.get("x")), Double.parseDouble((String) data.get("y")), Double.parseDouble((String) data.get("z")));
            Box box = player.getBoundingBox().offset(at.subtract(player.getPos()));
            return ChamberOccupantService.contains(ChamberGeometry.interiorBox(FRAME), box);
        }

        private static int buff(ServerPlayerEntity player) {
            var effect = player.getStatusEffect(ModEffects.QUANTUM_STATE);
            return effect == null ? -1 : effect.getDuration();
        }

        /** 讀掉 {@code connection} 收到的封包，回傳 title 的翻譯 key（依送出順序）。 */
        private static List<String> titles(ConnectedGameTestPlayer connection) {
            var keys = new ArrayList<String>();
            for (var packet : connection.drainOutbound(Object.class))
                if (packet instanceof TitleS2CPacket title)
                    keys.add(title.text().getContent() instanceof TranslatableTextContent translatable ? translatable.getKey() : title.text().getString());
            return keys;
        }

        /** 這座艙唯一的 legacy（M4／M5）列（flushed）；沒有時為 null。 */
        private SessionRecoveryRecord legacy() {
            var rows = SessionRecoveryState.get(server).flushedRecords().values().stream().filter(record -> record.chamberUuid().equals(chamber)).toList();
            return rows.size() == 1 ? rows.getFirst() : null;
        }

        private String legacyState() {
            var record = aSid == null ? null : SessionRecoveryState.get(server).records().get(aSid);
            return record == null ? "NONE" : record.state().name();
        }

        private EntryEndpoint entryEndpoint() {
            return new EntryEndpoint(chamber, universe, b.getRegistryKey().getValue(), DimensionRole.OVERWORLD, FRAME.controllerPos(), FRAME.outwardFacing(),
                    ChamberInstanceKind.PROJECTION);
        }

        /**
         * A 的艙體（7×7×7，不外擴：外圍是自然地形）方塊狀態與 Controller 以外的 block entity NBT 的 SHA-256。
         * 1.7.0 的艙門多了 {@code chosen_marker}：false 視同沒有這個屬性，升級檢查才能和舊版算的摘要比對；true 照樣算進去。
         */
        private String aSnapshot() {
            var bounds = ChamberGeometry.bounds(FRAME);
            var snapshot = new TreeMap<String, String>();
            for (var pos : BlockPos.iterate(bounds.getMinX(), bounds.getMinY(), bounds.getMinZ(), bounds.getMaxX(), bounds.getMaxY(), bounds.getMaxZ())) {
                var key = pos.toShortString();
                snapshot.put(key, String.valueOf(overworld.getBlockState(pos)).replace("chosen_marker=false,", ""));
                var entity = overworld.getBlockEntity(pos);
                if (entity != null && !pos.equals(FRAME.controllerPos())) snapshot.put(key + "#nbt", String.valueOf(entity.createNbt(overworld.getRegistryManager())));
            }
            try {
                return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256").digest(snapshot.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
            } catch (java.security.NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
        }

        /** 收據的事實（close 的原因、門目標、Crossed 與 session 本體），crash 與 reopen 以 JSON 逐項比對。 */
        private static Map<String, Object> receiptFacts(HomeSessionRecord receipt) {
            var facts = new LinkedHashMap<String, Object>();
            facts.put("present", receipt != null);
            if (receipt != null) {
                facts.put("close", M7HomeClosurePhases.Run.closeFacts(receipt.home().closeIntent()));
                facts.put("crossed", receipt.home().crossed().stream().map(UUID::toString).toList());
                facts.put("text", String.valueOf(receipt));
            }
            return facts;
        }

        /** 磁碟上這位參與者的 playerdata（世界與座標，字串格式同 {@link M7HomeClosurePhases#pose}）。 */
        private Map<String, Object> playerData(UUID id) {
            var facts = new LinkedHashMap<String, Object>();
            try {
                var file = server.getSavePath(WorldSavePath.PLAYERDATA).resolve(id + ".dat");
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

        /** 以原生移動把玩家推進到目前（唯一）實例的邏輯 z（照抄 corridor／transfer 族）。 */
        private void walkHome(CorridorPageManager pages, ServerPlayerEntity player, double z) {
            var view = pages.currentMappings(sid).instances().getFirst();
            var target = pages.toPhysical(view.ref(), new CorridorPageManager.LogicalPose(3.5, 1, z, Vec3d.ZERO, 0, 0));
            var box = player.getBoundingBox().offset(target.position().subtract(player.getPos()));
            require(corridor().isSpaceEmpty(player, box), "walkHome：走廊終點沒有完整 collision 空間：" + target.position());
            require(new SessionTransferService().move(player, corridor(), target.position(), target.velocity(), target.yaw(), target.pitch()), "walkHome：原生移動失敗");
        }

        /** 真互動：以 bulkhead 的 {@code onUse} 點 {@code pos}（照抄 corridor／transfer 族）。 */
        private ActionResult click(ServerPlayerEntity player, BlockPos pos) {
            var state = corridor().getBlockState(pos);
            return state.onUse(corridor(), player, new BlockHitResult(Vec3d.ofCenter(pos), Direction.WEST, pos, false));
        }

        /** current 實例 HOME 門 25 格的中央一格（實際讀世界的 home_marker；照抄 corridor／transfer 族），並核恰一扇。 */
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
            expect("uniqueHomeDoor", sorted.size() == 25, () -> "current 實例恰一扇 25 格 HOME 門：" + sorted.size());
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

        private Set<ChunkPos> chunkSet() {
            var chunks = new LinkedHashSet<ChunkPos>();
            for (var item : homeChunks) {
                var parts = item.split(",");
                chunks.add(new ChunkPos(Integer.parseInt(parts[0]), Integer.parseInt(parts[1])));
            }
            return Set.copyOf(chunks);
        }

        @SuppressWarnings("unchecked")
        private Map<String, Object> setup() { return (Map<String, Object>) proof.get("setup"); }

        private List<Map<String, Object>> poses() {
            var result = new ArrayList<Map<String, Object>>();
            for (int i = 0; i < participants.size(); i++) result.add(pose(player(i)));
            return result;
        }

        private static HomeSessionRecord homeRow(JournalSession session) { return session instanceof HomeSessionRecord h ? h : null; }

        private Object journalRow() { return sid == null ? null : SessionRecoveryState.get(server).allSessions().get(sid); }

        private ServerWorld corridor() { return server.getWorld(SuperpositionWorld.KEY); }

        private List<String> eventNames() { return events.stream().map(event -> (String) event.get("event")).toList(); }

        private Object listingOrError() {
            try { return listing(receiptsDir()); } catch (IOException failure) { return "ERROR:" + failure; }
        }

        private Path journalFile() { return server.getSavePath(WorldSavePath.ROOT).resolve("data").resolve(SessionRecoveryState.STATE_ID + ".dat"); }

        private Path receiptsDir() { return server.getSavePath(WorldSavePath.ROOT).resolve("data").resolve("quantumchamber_home_receipts"); }

        private static int seq(Map<String, Object> mark) { return ((Number) mark.get("sequence")).intValue(); }

        private void expect(String name, boolean condition, Supplier<String> detail) {
            if (!condition) throw new AssertionError(name + "：" + detail.get());
            observed.put(name, true);
        }
    }

    /** 讀 session gateway（{@code ChamberSessions.gateway()}）；包一層讓 mark 在 gateway 尚未安裝時也不丟出。 */
    private static final class ChamberSessionsAccess {
        static Object gateway() { return dev.quantumchamber.chamber.ChamberSessions.gateway(); }
    }
}
