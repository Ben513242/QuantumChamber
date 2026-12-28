package dev.quantumchamber.status;

import dev.quantumchamber.candidate.SourceWorldSupport;
import dev.quantumchamber.chamber.ChamberControllerBlock;
import dev.quantumchamber.chamber.ChamberControllerBlockEntity;
import dev.quantumchamber.chamber.ChamberDetector;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.chamber.ChamberOccupantService;
import dev.quantumchamber.chamber.ChamberOriginAuthority;
import dev.quantumchamber.chamber.ChamberRecord;
import dev.quantumchamber.chamber.ChamberRecordRepair;
import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.chamber.ChamberState;
import dev.quantumchamber.chamber.ChamberStatusSignal;
import dev.quantumchamber.chamber.ChamberTier;
import dev.quantumchamber.chamber.StartRejectionNotices;
import dev.quantumchamber.chamber.WorldChamberBlockView;
import dev.quantumchamber.collapse.CollapseService;
import dev.quantumchamber.collapse.HomeEndpointAuthority;
import dev.quantumchamber.collapse.ProjectionProtectionIndex;
import dev.quantumchamber.corridor.SessionSpaceProtection;
import dev.quantumchamber.exploration.UniverseCodeLookup;
import dev.quantumchamber.persistence.HomeSessionRecord.EntryEndpoint;
import dev.quantumchamber.registry.ModBlocks;
import dev.quantumchamber.registry.ModEffects;
import dev.quantumchamber.status.ChamberStatusSnapshot.Activity;
import dev.quantumchamber.status.ChamberStatusSnapshot.Blocker;
import dev.quantumchamber.status.ChamberStatusSnapshot.Fault;
import dev.quantumchamber.status.ChamberStatusSnapshot.Kind;
import dev.quantumchamber.status.ChamberStatusSnapshot.Place;
import dev.quantumchamber.status.ChamberStatusSnapshot.Structure;
import dev.quantumchamber.universe.DimensionRole;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.block.BlockState;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/**
 * G1 spec 4、第 7 節「讀取」：從世界讀一份 {@link ChamberStatusSnapshot}。R1a 讀原艙與走廊入口艙；R1b 讀平行宇宙裡的投影艙與它的「原艙」那一行，
 * 投影索引認不得的控制器是認不出的艙（結構照一般路徑讀）。
 * <p>只用 spec 2.2 的純讀來源與第 7 節新增的純讀方法（D-2）：
 * <ul>
 * <li>不載入區塊、不取票：控制器的方塊與 block entity、本體 343 格都從 {@code getChunkManager().getWorldChunk(x, z)}（只查詢、不加票、不等待）拿到的 chunk 直接讀，
 *     不經 {@code World.getBlockState}（沒命中 chunk cache 時會加暫時票）與 {@code World.getBlockEntity}（缺 block entity 時當場建一個，讀碼勘誤第 25 點）。
 *     7×7×7 本體的區塊沒有全部載入時結構是「無法確認」，不讀方塊、不讀艙內人數（D-3）。</li>
 * <li>不寫方塊、block entity、登記或存檔；不呼叫供電協調、資格預覽（{@code evaluateReadiness}，讀碼勘誤第 16 點）、開關門、{@code consume*}／{@code observe}／
 *     {@code controllerClicked}（spec 2.3）。</li>
 * </ul>
 * 讀不到時丟例外，由 {@link ChamberStatusService#report} 接住改送一行（spec 3.4）。
 * <p>testmod 經同 package 的 {@code ChamberStatusReaderFixture} 以 {@link #readerForTest} 換掉讀取（V11），比照 {@code DepartureRootCheck} 的 backend；生產程式只用 {@link #NATIVE}。
 */
final class ChamberStatusReader {
    /** 一次查看的讀取：{@code controllerPos} 是被查看的控制器（呼叫端已確認那一格是控制器、所在 chunk 已載入）。 */
    interface Reader {
        ChamberStatusSnapshot read(ServerWorld world, BlockPos controllerPos);
    }

    static final Reader NATIVE = ChamberStatusReader::readNative;
    private static Reader reader = NATIVE;

    private ChamberStatusReader() { }

    /** testmod 用：換掉之後的查看讀取；還原時傳 {@link #NATIVE}。 */
    static void readerForTest(Reader replacement) { reader = Objects.requireNonNull(replacement, "reader"); }

    static ChamberStatusSnapshot read(ServerWorld world, BlockPos controllerPos) {
        return reader.read(world, controllerPos);
    }

    // ---------------------------------------------------------------- 正式讀取

    private static ChamberStatusSnapshot readNative(ServerWorld world, BlockPos pos) {
        // spec 4.4、3.2：走廊入口艙只回一行，不讀其他狀態，也不呼叫 SessionEntranceDoorService.tryToggle
        if (SessionSpaceProtection.isProtected(world, pos)) return ChamberStatusSnapshot.corridorEntrance();
        var controller = controller(world, pos);
        var structure = structure(world, controller.frame());
        var role = DimensionRole.fromVanillaKey(world.getRegistryKey());
        if (role.isPresent()) return origin(world, controller, role.get(), structure);
        // spec 4.2 第 2 點：平行宇宙（與其他非原版世界）裡，投影索引認得的控制器是投影艙（協調器 :82 同一個判斷），其他是認不出的艙
        if (ProjectionProtectionIndex.projectionControllerAt(world.getServer(), world.getRegistryKey(), pos)) return projection(world, controller, structure);
        return unrecognized(controller, structure);
    }

    /** 被查看的控制器：方塊、block entity 與艙框，都從已載入的 chunk 讀。 */
    private record Controller(BlockState block, ChamberControllerBlockEntity entity, ChamberFrame frame) { }

    private static Controller controller(ServerWorld world, BlockPos pos) {
        var chunk = world.getChunkManager().getWorldChunk(pos.getX() >> 4, pos.getZ() >> 4);
        if (chunk == null) throw new IllegalStateException("控制器所在的區塊沒有載入：" + pos);
        var block = chunk.getBlockState(pos);
        if (!block.isOf(ModBlocks.CHAMBER_CONTROLLER)) throw new IllegalStateException("這一格不是量子艙控制器：" + pos);
        // 讀碼勘誤第 25 點：chunk 的 getBlockEntity 是 CHECK，不會在缺 block entity 時建一個（照 SuperpositionSessionManager.localPresence 的寫法）
        if (!(chunk.getBlockEntity(pos) instanceof ChamberControllerBlockEntity entity)) throw new IllegalStateException("控制器沒有 block entity：" + pos);
        return new Controller(block, entity, new ChamberFrame(pos.toImmutable(), block.get(ChamberControllerBlock.FACING)));
    }

    /** 7×7×7 本體的結構：{@code sealed} 是結構完整而且門全關。 */
    record BodyStructure(Structure structure, Set<Fault> faults, boolean sealed) { }

    private static final BodyStructure STRUCTURE_UNKNOWN = new BodyStructure(Structure.UNKNOWN, Set.of(), false);

    /**
     * D-3：本體的區塊都已載入才判斷結構（{@link ChamberDetector#validate}），否則是「無法確認」。方塊從已載入的 chunk 直接讀；先核過區塊，所以讀的時候不會遇到沒載入的。
     * 外裝甲不顯示，所以不看 11×11×11。
     */
    static BodyStructure structure(ServerWorld world, ChamberFrame frame) {
        if (!bodyLoaded(world, frame)) return STRUCTURE_UNKNOWN;
        var result = new ChamberDetector().validate(cell -> {
            var chunk = world.getChunkManager().getWorldChunk(cell.getX() >> 4, cell.getZ() >> 4);
            if (chunk == null) throw new IllegalStateException("本體的區塊在讀取中途沒有載入：" + cell);
            return WorldChamberBlockView.cellOf(chunk.getBlockState(cell));
        }, frame);
        if (result.valid()) return new BodyStructure(Structure.COMPLETE, Set.of(), result.sealed());
        return new BodyStructure(Structure.INCOMPLETE, StatusMapping.faults(result.failures()), false);
    }

    /** 7×7×7 本體涵蓋的 chunk 都已載入（只查詢、不載入；同 {@code ChamberPowerCoordinator.boundsLoaded} 的判斷）。 */
    static boolean bodyLoaded(ServerWorld world, ChamberFrame frame) {
        var bounds = ChamberGeometry.bounds(frame);
        for (int x = bounds.getMinX() >> 4; x <= bounds.getMaxX() >> 4; x++) {
            for (int z = bounds.getMinZ() >> 4; z <= bounds.getMaxZ() >> 4; z++) {
                if (world.getChunkManager().getWorldChunk(x, z) == null) return false;
            }
        }
        return true;
    }

    /** spec 4.2 第 2 點：認不出的艙只顯示供電與燈號；結構照一般路徑讀（C1 審查的裁示，不能預設完整）。 */
    private static ChamberStatusSnapshot unrecognized(Controller controller, BodyStructure structure) {
        var entity = controller.entity();
        return new ChamberStatusSnapshot(Kind.UNRECOGNIZED, Optional.empty(), Place.UNIVERSE, Optional.empty(), entity.wasPowered(), Optional.empty(),
                structure.structure(), structure.faults(), StatusMapping.lamp(controller.block().get(ChamberControllerBlock.LAMP)),
                ChamberStatusSignal.forState(entity.chamberState()), Optional.empty(), Activity.NONE, false, Optional.empty(), Set.of(), 0, 0, false);
    }

    /**
     * 原版世界裡的控制器（原艙）。乙表的來源（brief R1a 改動 2）：1 登記檔的 {@code loadError()}；3 身分（{@link StatusMapping#identity}）；5 {@code validate} 的缺項；
     * 6 {@code overlappingStandard}（扣掉已棄置的舊紀錄），只在還沒登記時算；7 快取的有沒有電；8 登記紀錄的啟用；10 {@code activationBlocked}；11 {@code rearmRequiresPlayerClose}；
     * 13 原艙的 {@code candidateRetryRequiresLow}。登記讀不到或身分不符時不顯示大小與啟用（不猜）。
     */
    private static ChamberStatusSnapshot origin(ServerWorld world, Controller controller, DimensionRole role, BodyStructure structure) {
        var server = world.getServer();
        var entity = controller.entity();
        var frame = controller.frame();
        var pos = frame.controllerPos();
        var blockers = EnumSet.noneOf(Blocker.class);
        var kind = Kind.ORIGIN;
        Optional<ChamberTier> size = Optional.empty();
        Optional<Boolean> enabled = Optional.empty();
        var registryState = ChamberRegistryState.get(server);
        if (registryState.loadError().isPresent()) {
            // 乙 1：登記讀不到，身分、大小、啟用與重疊都不判斷
            blockers.add(Blocker.REGISTRY);
        } else {
            var registry = registryState.registry();
            var existing = registry.findOrigin(world.getRegistryKey().getValue(), role, frame);
            switch (StatusMapping.identity(entity.chamberUuid(), entity.instanceKind(), existing)) {
                case REGISTERED -> {
                    var record = existing.orElseThrow();
                    size = Optional.of(record.tier());
                    enabled = Optional.of(record.enabled());
                    if (!record.enabled()) blockers.add(Blocker.DISABLED);
                }
                case UNREGISTERED -> {
                    kind = Kind.ORIGIN_UNREGISTERED;
                    // 1.3.3 S17：控制器已不在、沒有旅程的舊紀錄，供電時會讓出位置，不算重疊
                    if (registry.overlappingStandard(role, frame).filter(other -> !ChamberRecordRepair.abandoned(world, registry.records().get(other), pos)).isPresent())
                        blockers.add(Blocker.OVERLAP);
                }
                case MISMATCH -> blockers.add(Blocker.IDENTITY);
            }
        }
        // 1.8.1 S2、1.8.0 S2：和出發時同一個判斷；地形判斷不了時回 false，只少那一項
        if (SourceWorldSupport.wrongDimension(world)) blockers.add(Blocker.DIMENSION);
        if (SourceWorldSupport.blocksDeparture(server)) blockers.add(Blocker.WORLD_UNSUPPORTED);
        if (structure.structure() == Structure.INCOMPLETE) blockers.add(Blocker.STRUCTURE);
        if (!entity.wasPowered()) blockers.add(Blocker.UNPOWERED);
        if (entity.activationBlocked()) blockers.add(Blocker.DOOR_FAULT);
        if (entity.rearmRequiresPlayerClose()) blockers.add(Blocker.REARM);
        if (entity.candidateRetryRequiresLow()) blockers.add(Blocker.ORIGIN_RETRY);
        // 甲：永久封存用這座控制器自己的 UUID（和協調器相同）；沒有 UUID 就沒有旅程
        var uuid = entity.chamberUuid();
        boolean sealedOnly = uuid != null && ChamberSessions.gateway().permanentlySealedOnly(server, uuid);
        var activity = StatusMapping.activity(sealedOnly, ChamberSessions.localPresence(world, pos),
                () -> CollapseService.tripWaiting(server, world.getRegistryKey().getValue(), pos));
        var occupancy = occupancy(world, frame, structure);
        return new ChamberStatusSnapshot(kind, size, StatusMapping.place(role), Optional.empty(), entity.wasPowered(), enabled,
                structure.structure(), structure.faults(), StatusMapping.lamp(controller.block().get(ChamberControllerBlock.LAMP)),
                ChamberStatusSignal.forState(entity.chamberState()), Optional.empty(), activity, entity.chamberState() == ChamberState.READY,
                StartRejectionNotices.lastCategory(world, pos), blockers, occupancy.occupants(), occupancy.withoutEffect(), occupancy.doorOpen());
    }

    /**
     * 平行宇宙裡、投影索引認得的控制器（投影艙 B）。乙表的來源（brief R1b 改動 2）：2、4、9 由「原艙」那一行帶出（{@link StatusMapping#root}）；5 {@code validate} 的缺項；
     * 7 快取的有沒有電；10 {@code activationBlocked}；11 {@code rearmRequiresPlayerClose}；12 B 的 {@code candidateRetryRequiresLow}。投影艙沒有啟用開關，不顯示啟用。
     * <p>原艙 A 只在它的區塊都已載入時才做原艙檢查（{@code checkRoot}，它自己也先核過區塊）；沒載入時只讀登記紀錄，不載入、不取票（spec D-4）。
     * 不呼叫出發時的 {@code DepartureRootCheck}（會開等待段、取票，spec 2.3）。
     */
    private static ChamberStatusSnapshot projection(ServerWorld world, Controller controller, BodyStructure structure) {
        var server = world.getServer();
        var entity = controller.entity();
        var frame = controller.frame();
        var pos = frame.controllerPos();
        var gateway = ChamberSessions.gateway();
        // 讀碼勘誤第 8 點：entryRoot 只呼叫一次，原艙的權威由它的端點組出；端點判定照用 gateway 的公開方法（exact live world 的比對是 gateway 私有的）
        var root = HomeEndpointAuthority.entryRoot(world, entity).map(found -> rootAuthority(found.endpoint()));
        var verdict = gateway.entryStatus(world, entity);
        var rootLine = StatusMapping.root(structure.structure(), root.isPresent(), verdict,
                () -> HomeEndpointAuthority.rootChunksLoaded(server, root.orElseThrow()),
                () -> lastRecord(server, root.orElseThrow().chamberUuid()),
                () -> HomeEndpointAuthority.checkRoot(server, root.orElseThrow(), true));
        var blockers = EnumSet.noneOf(Blocker.class);
        rootLine.blocker().ifPresent(blockers::add);
        if (structure.structure() == Structure.INCOMPLETE) blockers.add(Blocker.STRUCTURE);
        if (!entity.wasPowered()) blockers.add(Blocker.UNPOWERED);
        if (entity.activationBlocked()) blockers.add(Blocker.DOOR_FAULT);
        if (entity.rearmRequiresPlayerClose()) blockers.add(Blocker.REARM);
        if (entity.candidateRetryRequiresLow()) blockers.add(Blocker.ENTRY_RETRY);
        // 甲：永久封存用原艙的 UUID（投影艙的旅程記在原艙名下）；端點讀不到就沒有可查的旅程
        boolean sealedOnly = root.isPresent() && gateway.permanentlySealedOnly(server, root.get().chamberUuid());
        var activity = StatusMapping.activity(sealedOnly, ChamberSessions.localPresence(world, pos),
                () -> CollapseService.tripWaiting(server, world.getRegistryKey().getValue(), pos));
        var occupancy = occupancy(world, frame, structure);
        return new ChamberStatusSnapshot(Kind.PROJECTION, ProjectionProtectionIndex.projectionTier(server, world.getRegistryKey(), pos), Place.UNIVERSE,
                universeCode(world), entity.wasPowered(), Optional.empty(), structure.structure(), structure.faults(),
                StatusMapping.lamp(controller.block().get(ChamberControllerBlock.LAMP)), ChamberStatusSignal.forState(entity.chamberState()),
                Optional.of(rootLine.root()), activity, entity.chamberState() == ChamberState.READY, StartRejectionNotices.lastCategory(world, pos), blockers,
                occupancy.occupants(), occupancy.withoutEffect(), occupancy.doorOpen());
    }

    /** 原艙 A 的權威：照 {@code HomeEndpointAuthority.root(endpoint)}（主世界、原艙、端點記的控制器位置與朝向；那個方法是 private）。 */
    private static ChamberOriginAuthority rootAuthority(EntryEndpoint endpoint) {
        return new ChamberOriginAuthority(endpoint.chamberUuid(), World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, endpoint.controllerPos(), endpoint.facing(),
                ChamberInstanceKind.ORIGIN);
    }

    /** 原艙 A 沒載入時的最後記錄：登記紀錄裡這個 UUID 的那一筆；登記讀不到（{@code loadError}）或沒有這筆時為空。只讀記憶體中的登記。 */
    private static Optional<ChamberRecord> lastRecord(MinecraftServer server, UUID chamber) {
        var state = ChamberRegistryState.get(server);
        if (state.loadError().isPresent()) return Optional.empty();
        return Optional.ofNullable(state.registry().records().get(chamber));
    }

    /**
     * spec 4.2 第 2 點：地方用 G2 的宇宙短代號。catalog 不健康時 {@code codeOf} 會丟例外：只這一欄退回「平行宇宙」（spec 3.4「個別欄位讀不到時只那一欄」），
     * 不讓整份報告變成讀不到（R1a 審查交給 R1b 的事）。
     */
    private static Optional<String> universeCode(ServerWorld world) {
        try {
            return UniverseCodeLookup.codeOf(world.getServer(), world.getRegistryKey());
        } catch (RuntimeException unreadable) {
            return Optional.empty();
        }
    }

    /** 丙的人數與藥效、門開著（spec 4.3 丙）。 */
    private record Occupancy(int occupants, int withoutEffect, boolean doorOpen) { }

    /** 艙內人數與沒有藥效的人數（{@code findParticipants} 只排除旁觀者）；本體區塊沒全部載入時是丁，不讀人數。門開著＝結構完整但門沒全關。 */
    private static Occupancy occupancy(ServerWorld world, ChamberFrame frame, BodyStructure structure) {
        int occupants = 0;
        int withoutEffect = 0;
        if (structure.structure() != Structure.UNKNOWN) {
            var participants = new ChamberOccupantService().findParticipants(world, frame);
            occupants = participants.size();
            withoutEffect = (int) participants.stream().filter(player -> !player.hasStatusEffect(ModEffects.QUANTUM_STATE)).count();
        }
        return new Occupancy(occupants, withoutEffect, structure.structure() == Structure.COMPLETE && !structure.sealed());
    }
}
