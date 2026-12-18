package dev.quantumchamber.status;

import dev.quantumchamber.chamber.ChamberControllerBlock;
import dev.quantumchamber.chamber.ChamberControllerBlockEntity;
import dev.quantumchamber.chamber.ChamberDetector;
import dev.quantumchamber.chamber.ChamberFrame;
import dev.quantumchamber.chamber.ChamberGeometry;
import dev.quantumchamber.chamber.ChamberOccupantService;
import dev.quantumchamber.chamber.ChamberRegistryState;
import dev.quantumchamber.chamber.ChamberSessions;
import dev.quantumchamber.chamber.ChamberState;
import dev.quantumchamber.chamber.ChamberStatusSignal;
import dev.quantumchamber.chamber.ChamberTier;
import dev.quantumchamber.chamber.StartRejectionNotices;
import dev.quantumchamber.chamber.WorldChamberBlockView;
import dev.quantumchamber.corridor.SessionSpaceProtection;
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
import net.minecraft.block.BlockState;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/**
 * G1 spec 4、第 7 節「讀取」：從世界讀一份 {@link ChamberStatusSnapshot}。R1a 讀原艙與走廊入口艙；平行宇宙裡的控制器在 R1b 之前一律是認不出的艙（結構照一般路徑讀）。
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
        // R1b 補投影艙；在那之前平行宇宙（與其他非原版世界）裡的控制器都是認不出的艙
        if (role.isEmpty()) return unrecognized(controller, structure);
        return origin(world, controller, role.get(), structure);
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
     * 6 {@code overlappingStandard}，只在還沒登記時算；7 快取的有沒有電；8 登記紀錄的啟用；10 {@code activationBlocked}；11 {@code rearmRequiresPlayerClose}；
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
                    if (registry.overlappingStandard(role, frame).isPresent()) blockers.add(Blocker.OVERLAP);
                }
                case MISMATCH -> blockers.add(Blocker.IDENTITY);
            }
        }
        if (structure.structure() == Structure.INCOMPLETE) blockers.add(Blocker.STRUCTURE);
        if (!entity.wasPowered()) blockers.add(Blocker.UNPOWERED);
        if (entity.activationBlocked()) blockers.add(Blocker.DOOR_FAULT);
        if (entity.rearmRequiresPlayerClose()) blockers.add(Blocker.REARM);
        if (entity.candidateRetryRequiresLow()) blockers.add(Blocker.ORIGIN_RETRY);
        // 甲：永久封存用這座控制器自己的 UUID（和協調器相同）；沒有 UUID 就沒有旅程
        var uuid = entity.chamberUuid();
        boolean sealedOnly = uuid != null && ChamberSessions.gateway().permanentlySealedOnly(server, uuid);
        var activity = StatusMapping.activity(sealedOnly, ChamberSessions.localPresence(world, pos));
        // 丙：艙內人數與藥效（findParticipants 只排除旁觀者）；本體區塊沒全部載入時是丁，不讀
        int occupants = 0;
        int withoutEffect = 0;
        if (structure.structure() != Structure.UNKNOWN) {
            var participants = new ChamberOccupantService().findParticipants(world, frame);
            occupants = participants.size();
            withoutEffect = (int) participants.stream().filter(player -> !player.hasStatusEffect(ModEffects.QUANTUM_STATE)).count();
        }
        boolean doorOpen = structure.structure() == Structure.COMPLETE && !structure.sealed();
        return new ChamberStatusSnapshot(kind, size, StatusMapping.place(role), Optional.empty(), entity.wasPowered(), enabled,
                structure.structure(), structure.faults(), StatusMapping.lamp(controller.block().get(ChamberControllerBlock.LAMP)),
                ChamberStatusSignal.forState(entity.chamberState()), Optional.empty(), activity, entity.chamberState() == ChamberState.READY,
                StartRejectionNotices.lastCategory(world, pos), blockers, occupants, withoutEffect, doorOpen);
    }
}
