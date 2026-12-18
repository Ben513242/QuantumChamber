package dev.quantumchamber.collapse;

import dev.quantumchamber.chamber.*;
import dev.quantumchamber.persistence.HomeSessionRecord.EntryEndpoint;
import dev.quantumchamber.registry.ModBlocks;
import dev.quantumchamber.universe.*;
import java.util.Optional;
import java.util.function.Supplier;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;

/** 以當下的投影、宇宙與原艙登記核對回程兩端。查詢不建立世界或區塊。 */
public final class HomeEndpointAuthority {
    public enum EntryStatus { VALID, UNKNOWN, ENTRY_AUTHORITY_INVALID, AUTHORITY_CORRUPT, AUTHORITY_UNREADABLE }
    public enum RootStatus { READY, UNKNOWN, LOW, DISABLED, INVALID_STRUCTURE, DESTROYED, IDENTITY_MISMATCH }
    /** 原艙 A 的 registry 紀錄對新出發的意義（M8 spec 第 6 節、D-26）：只有 DEAD 是 Dead Chamber。 */
    enum RootRecord { REGISTERED, DEAD, UNVERIFIED }

    private HomeEndpointAuthority() {}

    public static Optional<EntryEndpoint> resolveEntry(ServerWorld world, ChamberControllerBlockEntity controller) {
        return entryRoot(world,controller).filter(EntryRoot::registered).map(EntryRoot::endpoint);
    }

    /**
     * Dead Chamber（M8 spec 第 6 節、D-26）：投影本身已核實，但原艙 A 已拆除。讀不到 registry、身分不符或投影未核實時都回 false，不把它們說成拆除。
     * 只讀 registry，不載入 A。
     */
    public static boolean deadChamber(ServerWorld world, ChamberControllerBlockEntity controller) {
        return entryRoot(world,controller).filter(EntryRoot::dead).isPresent();
    }

    /**
     * {@link #entryRoot} 的結果：已核實的投影端點，以及原艙 A 在 registry 的紀錄是已登記（{@code registered}）或已拆除（{@code dead}）；兩者都不是時是讀不到或身分不符。
     */
    public record EntryRoot(EntryEndpoint endpoint, boolean registered, boolean dead) { }

    /**
     * M9（spec 5.3、plan [P-6]）：一次核對投影端點（{@link #existingEntry}）與原艙 A 的 registry 紀錄，供同一次供電協調的核實（{@link #resolveEntry}）與 Dead Chamber
     * （{@link #deadChamber}）判定共用。投影未核實時為空。只讀 registry，不載入 A。
     */
    public static Optional<EntryRoot> entryRoot(ServerWorld world, ChamberControllerBlockEntity controller) {
        return existingEntry(world,controller).map(endpoint -> {
            var record=rootRecord(() -> ChamberRegistryState.get(world.getServer()),root(endpoint));
            return new EntryRoot(endpoint,record==RootRecord.REGISTERED,record==RootRecord.DEAD);
        });
    }

    private static ChamberOriginAuthority root(EntryEndpoint endpoint) {
        return new ChamberOriginAuthority(endpoint.chamberUuid(),World.OVERWORLD.getValue(),DimensionRole.OVERWORLD,
                endpoint.controllerPos(),endpoint.facing(),ChamberInstanceKind.ORIGIN);
    }

    /** 既有旅程的 B 可在 A 消失後獨立驗證，供終局處理最後一扇門。 */
    static Optional<EntryEndpoint> existingEntry(ServerWorld world, ChamberControllerBlockEntity controller) {
        var server = world.getServer();
        if (!server.isOnThread() || server.getWorld(world.getRegistryKey()) != world || controller.getWorld() != world
                || controller.isRemoved() || controller.instanceKind() != ChamberInstanceKind.PROJECTION) return Optional.empty();
        try {
            var chunk = world.getChunkManager().getWorldChunk(controller.getPos().getX() >> 4, controller.getPos().getZ() >> 4);
            if (chunk == null || chunk.getBlockEntity(controller.getPos()) != controller) return Optional.empty();
            var site = ProjectionProtectionIndex.get(server).uniqueSite(world.getRegistryKey(),controller.getPos());
            if (site.isEmpty()) return Optional.empty();
            var row = site.get();
            var endpoint = new EntryEndpoint(row.chamberUuid(),row.universeId(),world.getRegistryKey().getValue(),
                    row.role(),row.controllerPos(),row.outwardFacing(),ChamberInstanceKind.PROJECTION);
            return inspectEntry(server,endpoint) == EntryStatus.VALID ? Optional.of(endpoint) : Optional.empty();
        } catch (RuntimeException unreadable) { return Optional.empty(); }
    }

    public static EntryStatus inspectEntry(MinecraftServer server, EntryEndpoint endpoint) {
        if (!server.isOnThread()) throw new IllegalStateException("必須在 server thread 核對投影");
        try {
            var index = ProjectionProtectionIndex.get(server);
            var degradation = index.degradation();
            if (degradation.isPresent()) return degradation.get() == SealedReason.AUTHORITY_CORRUPT
                    ? EntryStatus.AUTHORITY_CORRUPT : EntryStatus.AUTHORITY_UNREADABLE;
            var authority = CollapseAuthorities.get(server);
            if (authority.unconfirmed(CollapseAuthorities.Authority.PROJECTION_LEDGER)) return EntryStatus.AUTHORITY_UNREADABLE;
            var key = RegistryKey.of(RegistryKeys.WORLD,endpoint.worldKey());
            // M10 spec 6.8：索引那一筆先比端點（不比尺寸），再要求 ledger 那一筆等於索引那一筆（含尺寸）。
            var indexed = index.uniqueSite(key,endpoint.controllerPos()).filter(row -> endpointRow(endpoint,row));
            if (indexed.isEmpty()) return EntryStatus.ENTRY_AUTHORITY_INVALID;
            var ledger = authority.checkedProjection(endpoint.chamberUuid(),endpoint.universeId());
            if (!ledger.succeeded()) return failure(ledger);
            if (!ledger.value().equals(indexed)) return EntryStatus.ENTRY_AUTHORITY_INVALID;
            var catalog = authority.catalogRecord(endpoint.universeId());
            if (!catalog.succeeded()) return failure(catalog);
            var record = catalog.value().orElse(null);
            if (record == null || record.desiredAvailability() != DesiredAvailability.EAGER_ENABLED) return EntryStatus.ENTRY_AUTHORITY_INVALID;
            var descriptor = record.definition().worlds().get(DimensionRole.OVERWORLD);
            if (descriptor == null || !descriptor.worldKey().equals(key)) return EntryStatus.ENTRY_AUTHORITY_INVALID;
            var world = server.getWorld(key);
            if (world == null || !UniverseLifecycleService.ready(server)) return EntryStatus.UNKNOWN;
            if (UniverseLifecycleService.resolveActive(server,endpoint.universeId()).orElse(null) != world)
                return EntryStatus.ENTRY_AUTHORITY_INVALID;
            var frame = new ChamberFrame(endpoint.controllerPos(),endpoint.facing());
            if (!PassageTransferPolicy.homeChunks(frame).stream().allMatch(c -> world.getChunkManager().getWorldChunk(c.x,c.z) != null))
                return EntryStatus.UNKNOWN;
            var controller = actualController(world,frame);
            if (controller == null || controller.instanceKind() != ChamberInstanceKind.PROJECTION
                    || controller.chamberUuid()!=null && !controller.chamberUuid().equals(endpoint.chamberUuid()))
                return EntryStatus.ENTRY_AUTHORITY_INVALID;
            return new ChamberDetector().validate(new WorldChamberBlockView(world),frame).valid()
                    ? EntryStatus.VALID : EntryStatus.ENTRY_AUTHORITY_INVALID;
        } catch (RuntimeException unreadable) { return EntryStatus.AUTHORITY_UNREADABLE; }
    }

    /**
     * M10 spec 6.8：投影 entry 是不是這個端點的已完成投影——chamber、universe、OVERWORLD、ControllerPos、朝向、COMPLETE、未被接管；不比尺寸
     * （M10 之前以 6 欄 entry 的 {@code equals} 比對，高階投影會一律不符）。尺寸由呼叫端另外要求 ledger 那一筆等於索引那一筆。
     */
    static boolean endpointRow(EntryEndpoint endpoint, ProjectionLedger.Entry row) {
        return row.chamberUuid().equals(endpoint.chamberUuid()) && row.universeId().equals(endpoint.universeId())
                && row.role()==DimensionRole.OVERWORLD && row.controllerPos().equals(endpoint.controllerPos())
                && row.outwardFacing()==endpoint.facing() && row.status()==ProjectionLedger.Entry.Status.COMPLETE
                && row.supersededBy().isEmpty();
    }

    private static EntryStatus failure(CollapseAuthorities.Lookup<?> lookup) {
        return lookup.status() == CollapseAuthorities.Lookup.Status.CORRUPT ? EntryStatus.AUTHORITY_CORRUPT : EntryStatus.AUTHORITY_UNREADABLE;
    }

    public static RootStatus checkRoot(MinecraftServer server, ChamberOriginAuthority root, boolean requirePower) {
        if (!server.isOnThread()) throw new IllegalStateException("必須在 server thread 核對原艙");
        if (!canonical(root)) return RootStatus.IDENTITY_MISMATCH;
        try {
            var record = registered(server,root);
            if (record == null || record.destroyed()) return RootStatus.DESTROYED;
            if (!matches(record,root)) return RootStatus.IDENTITY_MISMATCH;
            var world = server.getOverworld();
            var frame = new ChamberFrame(root.controllerPos(), root.facing());
            if (!rootChunksLoaded(server,root)) return RootStatus.UNKNOWN;
            var controller = actualController(world,frame);
            if (controller == null || controller.instanceKind() != ChamberInstanceKind.ORIGIN
                    || !root.chamberUuid().equals(controller.chamberUuid())) return RootStatus.IDENTITY_MISMATCH;
            if (!record.enabled()) return RootStatus.DISABLED;
            if (!new ChamberDetector().validate(new WorldChamberBlockView(world),frame).valid()) return RootStatus.INVALID_STRUCTURE;
            return requirePower && !world.isReceivingRedstonePower(root.controllerPos()) ? RootStatus.LOW : RootStatus.READY;
        } catch (RuntimeException unreadable) { return RootStatus.UNKNOWN; }
    }

    /**
     * G1 spec 第 7 節：原艙 A 的 {@code homeChunks}（供電鄰域與通道預載）在主世界都已載入。{@link #checkRoot} 也用它判斷，所以兩者是同一組區塊；G1 的查看據此分辨
     * 「原艙沒載入」（用登記紀錄的最後記錄，G1 spec D-4）與「checkRoot 例外」。只查詢 {@code getWorldChunk}，不載入、不取票；主世界不存在時為 false。
     */
    public static boolean rootChunksLoaded(MinecraftServer server, ChamberOriginAuthority root) {
        var world = server.getOverworld();
        return world != null && PassageTransferPolicy.homeChunks(new ChamberFrame(root.controllerPos(), root.facing())).stream()
                .allMatch(c -> world.getChunkManager().getWorldChunk(c.x,c.z) != null);
    }

    static boolean canonical(ChamberOriginAuthority root) {
        return root.worldKey().equals(World.OVERWORLD.getValue()) && root.role()==DimensionRole.OVERWORLD
                && root.instanceKind()==ChamberInstanceKind.ORIGIN && root.facing().getAxis().isHorizontal();
    }

    /** 只有健康的 registry 沒有這個 UUID、或紀錄是 destroyed 才是 DEAD；不健康、讀取丟出與身分不符都是 UNVERIFIED。 */
    static RootRecord rootRecord(Supplier<ChamberRegistryState> registry,ChamberOriginAuthority root) {
        try {
            var state=registry.get(); state.requireHealthy();
            var row=state.registry().records().get(root.chamberUuid());
            if (row==null || row.destroyed()) return RootRecord.DEAD;
            return matches(row,root) ? RootRecord.REGISTERED : RootRecord.UNVERIFIED;
        } catch (RuntimeException unreadable) { return RootRecord.UNVERIFIED; }
    }

    static boolean registeredRoot(MinecraftServer server,ChamberOriginAuthority root) {
        return rootRecord(() -> ChamberRegistryState.get(server),root)==RootRecord.REGISTERED;
    }
    private static ChamberRecord registered(MinecraftServer server, ChamberOriginAuthority root) {
        var state = ChamberRegistryState.get(server);
        state.requireHealthy();
        return state.registry().records().get(root.chamberUuid());
    }

    private static boolean matches(ChamberRecord record, ChamberOriginAuthority root) {
        return record.chamberUuid().equals(root.chamberUuid()) && record.originWorldKey().equals(root.worldKey())
                && record.originDimensionRole()==root.role() && record.instanceKind()==root.instanceKind()
                && record.anchorPos().equals(root.controllerPos()) && record.facing()==root.facing();
    }

    private static ChamberControllerBlockEntity actualController(ServerWorld world, ChamberFrame frame) {
        BlockPos pos = frame.controllerPos();
        var chunk = world.getChunkManager().getWorldChunk(pos.getX() >> 4,pos.getZ() >> 4);
        if (chunk == null || !(chunk.getBlockEntity(pos) instanceof ChamberControllerBlockEntity controller)
                || controller.isRemoved() || controller.getWorld()!=world || !controller.getPos().equals(pos)) return null;
        var block = chunk.getBlockState(pos);
        return block.isOf(ModBlocks.CHAMBER_CONTROLLER) && block.equals(controller.getCachedState())
                && block.get(ChamberControllerBlock.FACING)==frame.outwardFacing() ? controller : null;
    }
}
