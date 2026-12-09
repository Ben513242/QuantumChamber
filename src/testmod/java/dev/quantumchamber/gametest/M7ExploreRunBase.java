package dev.quantumchamber.gametest;

import static dev.quantumchamber.gametest.M7HomeClosurePhases.FRAME;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.JSON;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.field;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.gate;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.listing;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.pose;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.require;
import static dev.quantumchamber.gametest.M7HomeClosurePhases.sha256;
import static dev.quantumchamber.gametest.M7ExplorePhases.*;

import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import dev.quantumchamber.candidate.CandidateLedgerEntry;
import dev.quantumchamber.candidate.QuantumCandidate;
import dev.quantumchamber.candidate.UniverseDiscoveryState;
import dev.quantumchamber.chamber.ChamberControllerBlockEntity;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberOccupantService;
import dev.quantumchamber.chamber.ChamberOriginAuthority;
import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.chamber.ChamberSpaceCoordinates;
import dev.quantumchamber.chamber.QuantumBulkheadBlock;
import dev.quantumchamber.collapse.CollapseAuthorities;
import dev.quantumchamber.collapse.HomeClosure;
import dev.quantumchamber.collapse.ProjectionLedger;
import dev.quantumchamber.collapse.UniverseAllocationLedger;
import dev.quantumchamber.corridor.CorridorGeometry;
import dev.quantumchamber.corridor.CorridorPageManager;
import dev.quantumchamber.corridor.DoorKey;
import dev.quantumchamber.persistence.ChunkSaveCheckpoint;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.HomeSessionRecord.Destination;
import dev.quantumchamber.persistence.HomeSessionRecord.EntryEndpoint;
import dev.quantumchamber.persistence.HomeSessionRecord.Home;
import dev.quantumchamber.persistence.HomeSessionRecord.None;
import dev.quantumchamber.persistence.HomeSessionRecord.Unselected;
import dev.quantumchamber.persistence.JournalSession;
import dev.quantumchamber.persistence.SessionRecoveryRecord.Participant;
import dev.quantumchamber.persistence.SessionRecoveryState;
import dev.quantumchamber.registry.ModBlocks;
import dev.quantumchamber.superposition.SuperpositionWorld;
import dev.quantumchamber.transfer.SessionTransferService;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
import dev.quantumchamber.universe.UniverseKeys;
import dev.quantumchamber.universe.UniverseRegistryState;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.ActionResult;
import net.minecraft.util.WorldSavePath;
import net.minecraft.util.hit.BlockHitResult;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;

/**
 * 僅 testmod（M8 T14，controller 2026-12-09 決定 D2 (a)）：explore 族與 explore-trip 族共用的 phase runner 狀態與 leaf helper，自 {@link M7ExplorePhases.Run}
 * 機械抽出（SDD t14/extract.py；只搬移：方法本體、斷言、等待上限與訊息字串都不變，只拿掉 private）。
 */
abstract class M7ExploreRunBase implements M7HomeProbe.Phase {
    final M7HomeClosurePhases.Configuration config;

    final Map<String, Object> proof = new LinkedHashMap<>();

    final List<String> failures = new ArrayList<>();

    final Map<String, Boolean> observed = new LinkedHashMap<>();

    final List<Map<String, Object>> events = new ArrayList<>();

    final List<Map<String, Object>> trace = new ArrayList<>();

    final Map<String, Object> startFiles = new LinkedHashMap<>();

    final Map<String, Object> window = new LinkedHashMap<>();

    final List<UUID> ids = new ArrayList<>();

    final List<String> names = new ArrayList<>();

    /** 第 i 位參與者的連線；不在線時是 null。 */
    final List<ConnectedGameTestPlayer> connections = new ArrayList<>();

    final Map<String, String> lastWorld = new LinkedHashMap<>();

    MinecraftServer server;

    ServerWorld overworld, b;

    UUID chamber, sid;

    ChamberControllerBlockEntity bController;

    EntryEndpoint entry;

    ChamberOriginAuthority root;

    List<String> homeChunks;

    int stepTicks, cutHits, startedTick = -1;

    boolean finished, passed;

    volatile boolean stoppingSeen;

    JsonObject crash;

    LogCapture logs;

    /** 這一趟被選中的候選推導出的目的地（crash 時記下，reopen 從 halt receipt 讀回）。 */
    String expectedDestination;

    boolean crashPhase() { return config.phase().equals("crash"); }

    void stop() {
        if (finished) return;
        finished = true;
        proof.put("stopRequested", true);
        server.stop(false);
    }

    static Home home(long committedAt, long openedAt) {
        return new Home(new Unselected(), committedAt, openedAt, openedAt < 0 ? -1 : openedAt + 1200, List.of(), List.of(), Optional.empty(), -1, new None(), Optional.empty());
    }

    HomeSessionRecord restore(SessionRecoveryState journal, HomeSessionRecord from, HomeSessionRecord to, String what) {
        committed(journal.commitHomeRestore(server, from, to), what);
        return to;
    }

    HomeSessionRecord forward(SessionRecoveryState journal, HomeSessionRecord from, HomeSessionRecord to, String what) {
        committed(journal.commitHomeRollForward(server, from, to), what);
        return to;
    }

    static void committed(SessionRecoveryState.CommitResult result, String what) {
        if (!result.committed()) M5GameTestSupport.logFixtureCommitFailure("M8 T13 一般門 " + what, result);
        require(result.committed(), "M8_T13_FIXTURE：" + what + " 沒有 checked：" + result.status());
    }

    void record(String name, Object detail) {
        var record = new LinkedHashMap<String, Object>();
        record.put("event", name);
        record.put("serverTick", server.getTicks());
        record.put("gameTime", overworld.getTime());
        record.put("detail", String.valueOf(detail));
        record.put("homeSourceTicket", sid != null && homeTicket() != null);
        events.add(record);
    }

    // ---- 走廊的操作（沿 corridor、transfer 族） ----

    /** flushed 列 ledger 中的 NEW 門，依離 station 1 的距離與 key 排序；門格要在 current 實例上找得到。 */
    List<DoorKey> newDoors(HomeSessionRecord row0) {
        if (row0 == null || row0.explore().isEmpty()) return List.of();
        var pages = CorridorPageManager.forServer(server);
        return row0.explore().orElseThrow().candidateLedger().stream().filter(entry0 -> entry0.candidate() instanceof QuantumCandidate.New)
                .map(CandidateLedgerEntry::doorKey).filter(key -> pages.selectableDoors(sid).contains(key))
                .sorted(Comparator.comparingLong((DoorKey key) -> Math.abs(key.logicalStationIndex() - 1)).thenComparing(DoorKey::logicalStationIndex)
                        .thenComparing(DoorKey::wallSide)).toList();
    }

    static double approach(DoorKey key) { return key.logicalStationIndex() * 8 + 3.5; }

    /** 一扇側門可選擇的門格（算法沿 {@code M5GameTestSupport.doorCell}；M8 幾何下以 {@code selectableDoor} 核對是這扇門，T13 原生第 1～4 列實測受理）。 */
    BlockPos doorCell(CorridorPageManager pages, DoorKey key) {
        var view = pages.currentMappings(sid).instances().getFirst();
        var frame = new ChamberFrame(view.localBlockOrigin().offset(view.outwardFacing().rotateYCounterclockwise(), 3).up(6), view.outwardFacing());
        var cell = CorridorGeometry.block(frame, key.wallSide() == DoorKey.DoorWallSide.NEGATIVE_LATERAL ? 0 : 6, 1,
                Math.toIntExact(key.logicalStationIndex() * 8 + 1 - view.logicalAnchorBlock()));
        require(pages.selectableDoor(corridor(), cell).equals(Optional.of(key)), "doorCell：門格不是這扇門：" + key + " cell=" + cell.toShortString());
        return cell;
    }

    /** current 實例 HOME 門 25 格的中央一格（實際讀世界的 home_marker；照抄 transfer 族）。 */
    BlockPos homeDoorCell(CorridorPageManager pages, HomeSessionRecord row0) {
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
    void walk(CorridorPageManager pages, ServerPlayerEntity player, double z) {
        var view = pages.currentMappings(sid).instances().getFirst();
        var target = pages.toPhysical(view.ref(), new CorridorPageManager.LogicalPose(3.5, 1, z, Vec3d.ZERO, 0, 0));
        var box = player.getBoundingBox().offset(target.position().subtract(player.getPos()));
        require(corridor().isSpaceEmpty(player, box), "walk：走廊終點沒有完整 collision 空間：" + target.position());
        require(new SessionTransferService().move(player, corridor(), target.position(), target.velocity(), target.yaw(), target.pitch()), "walk：原生移動失敗");
    }

    /** 真互動：以 bulkhead 的 {@code onUse} 點 {@code pos}（照抄 corridor 族）。 */
    ActionResult click(ServerPlayerEntity player, BlockPos pos) {
        var state = corridor().getBlockState(pos);
        return state.onUse(corridor(), player, new BlockHitResult(Vec3d.ofCenter(pos), Direction.WEST, pos, false));
    }

    boolean overlayCleared(CorridorPageManager pages) {
        var frame = pages.entrance(sid);
        for (int y = 1; y <= 5; y++) for (int n = 1; n <= 5; n++) for (int x : new int[]{0, 6})
            if (!corridor().getBlockState(ChamberSpaceCoordinates.block(frame, x, y, n)).isAir()) return false;
        return true;
    }

    Set<ChunkPos> leaseChunks(HomeSessionRecord row0) {
        var chunks = new LinkedHashSet<ChunkPos>();
        for (var lease : row0.spaceLeases()) {
            var box = lease.bounds();
            for (int x = box.getMinX() >> 4; x <= box.getMaxX() >> 4; x++) for (int z = box.getMinZ() >> 4; z <= box.getMaxZ() >> 4; z++) chunks.add(new ChunkPos(x, z));
        }
        return Set.copyOf(chunks);
    }

    // ---- 觀察 ----

    ConnectedGameTestPlayer connect(int index) {
        var connection = new ConnectedGameTestPlayer(overworld, new GameProfile(ids.get(index), names.get(index)));
        connection.confirmTeleport();
        connection.player().setNoGravity(true);
        return connection;
    }

    /** 世界 checkpoint（A＋B 的 homeChunks；實際是全伺服器存檔，含 level.dat 與各 PersistentState）與 saveAllPlayerData。 */
    void checkpoint() {
        var chunks = chunkSet();
        ChunkSaveCheckpoint.save(server, Map.of(overworld, chunks, b, chunks));
        server.getPlayerManager().saveAllPlayerData();
    }

    @SuppressWarnings("unchecked")
    Map<String, Object> setup() { return (Map<String, Object>) proof.get("setup"); }

    JsonObject setupJson() { return crash == null ? JSON.toJsonTree(setup()).getAsJsonObject() : crash.getAsJsonObject("setup"); }

    Map<String, Object> rowFacts(JournalSession session) {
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
    Map<String, Object> diskFacts() {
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
    static String brief(HomeSessionRecord row0) {
        if (row0 == null) return "null";
        return row0.state() + "/RV" + (row0.explore().isPresent() ? 3 : 2) + " selected=" + row0.selected() + " homeSelected=" + row0.homeSelected() + " ledger="
                + row0.explore().map(explore -> explore.candidateLedger().size()).orElse(-1) + " returned=" + returnedCount(row0) + " leases=" + row0.spaceLeases().size()
                + " sealed=" + row0.sealCause().map(Object::toString).orElse("NONE");
    }

    static int returnedCount(HomeSessionRecord row0) { return row0 == null ? -1 : (int) row0.participants().stream().filter(Participant::returned).count(); }

    static String destinationText(QuantumCandidate candidate) { return destinationText(Destination.of(candidate)); }

    static String destinationText(Destination destination) {
        return switch (destination) {
            case Destination.None ignored -> "NONE";
            case Destination.Source ignored -> "SOURCE";
            case Destination.Universe universe -> "UNIVERSE:" + universe.id().value();
        };
    }

    UniverseId destinationId() {
        require(expectedDestination != null && expectedDestination.startsWith("UNIVERSE:"), "M8_T13：這一列沒有目的宇宙：" + expectedDestination);
        return UniverseId.of(UUID.fromString(expectedDestination.substring("UNIVERSE:".length())));
    }

    RegistryKey<World> destinationKey() { return UniverseKeys.world(destinationId(), DimensionRole.OVERWORLD); }

    String projection(UniverseId id) {
        return CollapseAuthorities.get(server).projection(chamber, id).value().map(entry0 -> entry0.status().name()).orElse("ABSENT");
    }

    List<dev.quantumchamber.candidate.UniverseDiscoveryRecord> discovery(UniverseId id) {
        try { return UniverseDiscoveryState.load(server.getSavePath(WorldSavePath.ROOT)).records().stream().filter(record -> record.universeId().equals(id)).toList(); }
        catch (Exception failure) { throw new IllegalStateException("M8_T13：讀 discovery 失敗：" + failure, failure); }
    }

    /** 第 6 列：SOURCE 收尾不碰的四份權威檔（allocation、catalog、discovery、projection ledger）在 data 目錄的 SHA-256（檔名用各自的常數；catalog 是 PersistentState）。 */
    Map<String, Object> authorityFiles() {
        var facts = new LinkedHashMap<String, Object>();
        var data = server.getSavePath(WorldSavePath.ROOT).resolve("data");
        for (var name : List.of(UniverseAllocationLedger.FILE_NAME, UniverseRegistryState.STATE_ID + ".dat", UniverseDiscoveryState.FILE_NAME, ProjectionLedger.FILE_NAME))
            facts.put(name, fileSha(data.resolve(name)));
        return facts;
    }

    /** reopen：HomePassage 對本 SID 的推進丟出例外（{@code HomePassage.stepFailed} 的 WARN；沿 transfer 族）。 */
    List<String> stepFailures() {
        if (logs == null || sid == null) return List.of("LOG_CAPTURE_MISSING");
        return logs.matching(org.apache.logging.log4j.Level.WARN, "推進丟出例外", sid.toString()).stream().map(LogCapture.Entry::message).toList();
    }

    void recordWorlds() {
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

    List<Map<String, Object>> poses() {
        var out = new ArrayList<Map<String, Object>>();
        for (var connection : connections) out.add(connection == null ? Map.of("world", "OFFLINE") : pose(connection.player()));
        return out;
    }

    String posesText() { return String.valueOf(poses()); }

    boolean allInB() { return connections.size() == ids.size() && connections.stream().allMatch(connection -> connection != null && inB(connection.player())); }

    boolean inB(ServerPlayerEntity player) {
        return player != null && b != null && player.getServerWorld() == b && ChamberOccupantService.contains(ChamberGeometry.interiorBox(FRAME), player.getBoundingBox());
    }

    ChamberControllerBlockEntity bController() {
        if (bController == null) bController = (ChamberControllerBlockEntity) b.getBlockEntity(FRAME.controllerPos());
        return bController;
    }

    Optional<ChamberControllerBlockEntity> rootController() {
        return overworld.getBlockEntity(FRAME.controllerPos()) instanceof ChamberControllerBlockEntity controller ? Optional.of(controller) : Optional.empty();
    }

    static HomeSessionRecord homeRow(JournalSession session) { return session instanceof HomeSessionRecord h ? h : null; }

    String journalRow() { return sid == null ? "null" : brief(homeRow(SessionRecoveryState.get(server).allSessions().get(sid))); }

    ServerWorld corridor() { return server.getWorld(SuperpositionWorld.KEY); }

    /** SSM 的 B 來源票（{@code homeTickets}，反射讀、只讀；沿 corridor 族）。 */
    Object homeTicket() {
        try { return ((Map<?, ?>) field(gate().getClass(), gate(), "homeTickets")).get(sid); }
        catch (ReflectiveOperationException failure) { throw new IllegalStateException("M8_T13_HOME_TICKETS_UNREADABLE", failure); }
    }

    /** 原艙票 owner（{@code HomeRootTickets}）是否有本 SID 的 lease（反射讀 private 欄位，只讀；沿 transfer 族）。 */
    boolean rootLeasePresent() {
        try {
            var type = Class.forName("dev.quantumchamber.collapse.HomeRootTickets");
            var owner = ((Map<?, ?>) field(type, null, "servers")).get(server);
            return sid != null && owner != null && ((Map<?, ?>) field(type, owner, "leases")).containsKey(sid);
        } catch (ReflectiveOperationException failure) { throw new IllegalStateException("M8_T13_ROOT_TICKETS_UNREADABLE", failure); }
    }

    /** 本 instance 回程終局 owner 的開服 UUID（{@code HomeClosure} 的 context，反射讀、只讀；沿 transfer 族）。 */
    UUID startupInstance() {
        var context = ((Map<?, ?>) M4CandidateTestAccess.get(HomeClosure.class, "CONTEXTS")).get(server);
        return context == null ? null : (UUID) M4CandidateTestAccess.get(context, "instance");
    }

    boolean bAnyLoaded() {
        for (var pos : chunkSet()) if (b.getChunkManager().getWorldChunk(pos.x, pos.z) != null) return true;
        return false;
    }

    boolean bAllLoaded() {
        for (var pos : chunkSet()) if (b.getChunkManager().getWorldChunk(pos.x, pos.z) == null) return false;
        return true;
    }

    Set<ChunkPos> chunkSet() {
        var chunks = new LinkedHashSet<ChunkPos>();
        for (var item : homeChunks) {
            var parts = item.split(",");
            chunks.add(new ChunkPos(Integer.parseInt(parts[0]), Integer.parseInt(parts[1])));
        }
        return Set.copyOf(chunks);
    }

    List<String> eventNames() { return events.stream().map(event -> (String) event.get("event")).toList(); }

    List<Map<String, Object>> receiptFiles() {
        try { return listing(receiptsDir()); }
        catch (IOException failure) { return List.of(Map.of("error", failure.toString())); }
    }

    Path journalFile() { return server.getSavePath(WorldSavePath.ROOT).resolve("data").resolve(SessionRecoveryState.STATE_ID + ".dat"); }

    Path registryFile() { return server.getSavePath(WorldSavePath.ROOT).resolve("data").resolve(ChamberRegistryState.STATE_ID + ".dat"); }

    Path receiptsDir() { return server.getSavePath(WorldSavePath.ROOT).resolve("data").resolve("quantumchamber_home_receipts"); }

    static String fileSha(Path path) {
        try { return Files.exists(path) ? sha256(path) : "ABSENT"; }
        catch (IOException failure) { return "ERROR:" + failure; }
    }

    void expect(String name, boolean condition, Supplier<String> detail) {
        if (!condition) throw new AssertionError(name + "：" + detail.get());
        observed.put(name, true);
    }

    M7ExploreRunBase(M7HomeClosurePhases.Configuration config) { this.config = config; }
}
