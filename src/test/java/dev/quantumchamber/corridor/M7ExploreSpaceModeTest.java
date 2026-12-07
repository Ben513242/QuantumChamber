package dev.quantumchamber.corridor;

import static dev.quantumchamber.corridor.M7ExploreDoorLayoutTest.LATERAL;
import static org.junit.jupiter.api.Assertions.*;

import dev.quantumchamber.candidate.CandidateBytes;
import dev.quantumchamber.candidate.CandidateId;
import dev.quantumchamber.candidate.CandidateLedgerEntry;
import dev.quantumchamber.candidate.CandidatePolicySnapshot;
import dev.quantumchamber.candidate.CandidateSelection;
import dev.quantumchamber.candidate.QuantumCandidate;
import dev.quantumchamber.candidate.SourceFamilyRef;
import dev.quantumchamber.chamber.ChamberInstanceKind;
import dev.quantumchamber.chamber.ChamberOriginAuthority;
import dev.quantumchamber.chamber.QuantumBulkheadBlock;
import dev.quantumchamber.corridor.CorridorPageManager.MappingSet;
import dev.quantumchamber.corridor.CorridorPageManager.MappingView;
import dev.quantumchamber.corridor.CorridorPageManager.PreparedMappings;
import dev.quantumchamber.corridor.CorridorPageManager.Space;
import dev.quantumchamber.corridor.HomeDoorLayout.Mode;
import dev.quantumchamber.persistence.HomeSessionRecord;
import dev.quantumchamber.persistence.HomeSessionRecord.Destination;
import dev.quantumchamber.persistence.HomeSessionRecord.EntryEndpoint;
import dev.quantumchamber.persistence.HomeSessionRecord.Explore;
import dev.quantumchamber.persistence.HomeSessionRecord.Home;
import dev.quantumchamber.persistence.HomeSessionRecord.None;
import dev.quantumchamber.persistence.HomeSessionRecord.Selected;
import dev.quantumchamber.persistence.HomeSessionRecord.Selection;
import dev.quantumchamber.persistence.HomeSessionRecord.Unselected;
import dev.quantumchamber.persistence.SessionRecoveryRecord.Participant;
import dev.quantumchamber.persistence.SessionRecoveryRecord.SpaceLease;
import dev.quantumchamber.registry.ModBlocks;
import dev.quantumchamber.superposition.SessionState;
import dev.quantumchamber.universe.DimensionRole;
import dev.quantumchamber.universe.UniverseId;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockBox;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

/**
 * M8 T5（spec D-25）：走廊的幾何模式屬於 Space。reservation 時決定，換頁的新實例沿用；開服重建時依列的 RecordVersion 選。
 * 真 server 上的 reservation 由 M7 段（M7 模式）與 T6 起的投影出發（M8 模式）涵蓋。
 */
class M7ExploreSpaceModeTest {
    private static final UUID SID = M7ExploreDoorLayoutTest.SESSION, PLAYER = new UUID(5, 1), CHAMBER = new UUID(5, 2);
    private static final UniverseId HERE = UniverseId.of(new UUID(5, 3)), ELSEWHERE = UniverseId.of(new UUID(5, 4));
    private static final BlockPos POS = new BlockPos(8, 70, 8);
    private static final ChamberOriginAuthority ROOT = new ChamberOriginAuthority(CHAMBER, World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, POS, Direction.NORTH,
            ChamberInstanceKind.ORIGIN);
    private static final EntryEndpoint ENTRY = new EntryEndpoint(CHAMBER, HERE, Identifier.of("quantumchamber", "universe/" + HERE.value() + "/overworld"),
            DimensionRole.OVERWORLD, POS, Direction.NORTH, ChamberInstanceKind.PROJECTION);
    private static final List<Participant> PEOPLE = List.of(new Participant(PLAYER, Vec3d.ZERO, Vec3d.ZERO, 0, 0, new NbtCompound(), false));
    private static final List<SpaceLease> LEASES = List.of(new SpaceLease(0, new BlockBox(610000, 64, 610000, 610006, 70, 610006)));

    @BeforeAll static void bootstrap() { M7ExploreDoorLayoutTest.bootstrap(); }

    @Test void restoreModeFollowsRecordVersion() throws Exception {
        for (var state : List.of(SessionState.ARMING, SessionState.SUPERPOSITION, SessionState.RETURNING)) {
            restored(3, Mode.HOME_WITH_CANDIDATES, row(state, new Unselected(), Optional.of(unselected())));
            restored(2, Mode.HOME_ONLY, row(state, new Unselected(), Optional.empty()));
        }
        var explore = unselected(); var door = explore.candidateLedger().getFirst();
        var chosen = explore.withSelection(new CandidateSelection.Selected(door.doorKey(), door.candidate().candidateId(), PLAYER, 20, 1));
        restored(3, Mode.HOME_WITH_CANDIDATES, row(SessionState.MEASURED, new Unselected(), Optional.of(chosen)));
        restored(3, Mode.HOME_WITH_CANDIDATES, row(SessionState.COLLAPSING, new Unselected(), Optional.of(chosen.withDestination(new Destination.Universe(ELSEWHERE)))));
        // M8 列選 HOME 的那一筆寫入去掉 Explore，變成 RecordVersion 2（spec D-2）；與 SuperpositionSessionManager.commitHomeSelect 相同，用 8 參數建構子。
        var before = row(SessionState.SUPERPOSITION, new Unselected(), Optional.of(explore)); var home = new Selected(HomeDoorLayout.key(SID), PLAYER, 20);
        restored(2, Mode.HOME_ONLY, new HomeSessionRecord(before.sessionUuid(), before.chamberUuid(), before.rootAnchor(), before.entryEndpoint(), before.participants(),
                before.spaceLeases(), SessionState.MEASURED, home(SessionState.MEASURED, home)));
        restored(2, Mode.HOME_ONLY, row(SessionState.COLLAPSING, home, Optional.empty()));
    }

    /** 期待的門數是字面值：每個 station 兩側各一扇，扣掉入口所在的 station0 兩側與 HOME 門。 */
    @Test void modeFixedAtReservation() {
        for (var mode : List.of(Mode.HOME_WITH_CANDIDATES, Mode.HOME_ONLY)) {
            boolean candidates = mode == Mode.HOME_WITH_CANDIDATES;
            var space = new Space(SID, ROOT, ENTRY, PEOPLE, LATERAL, mode);
            var first = view(0, 0L);
            assertEquals(Map.of(0, new Doors(1, candidates ? 357 : 0)), prepare(space, first), mode + " 初始頁，180 個 station");
            var wide = view(1, 0L, 1L);
            assertEquals(Map.of(1, new Doors(1, candidates ? 381 : 0)), prepare(space, wide), mode + " 走到第二頁，192 個 station");
            var far = view(2, 20L);
            assertEquals(Map.of(2, new Doors(0, candidates ? 360 : 0)), prepare(space, wide, far), mode + " 分開的遠頁；沿用的實例不重建");
            assertEquals(mode, space.mode);
        }
        var legacy = new Space(SID, ROOT, PEOPLE, LATERAL);
        assertEquals(Map.of(0, new Doors(0, 358)), prepare(legacy, view(0, 0L)), "從 A 出發：station1 POSITIVE 也是一般門");
        assertThrows(IllegalArgumentException.class, () -> new Space(SID, ROOT, ENTRY, PEOPLE, LATERAL, Mode.LEGACY), "從投影出發一定有 HOME 門");
        assertThrows(IllegalArgumentException.class, () -> new Space(SID, ROOT, null, PEOPLE, LATERAL, Mode.HOME_WITH_CANDIDATES), "從 A 出發沒有 HOME 門");
    }

    // ---- 開服重建 ----

    private static void restored(int version, Mode expected, HomeSessionRecord row) throws Exception {
        var label = "RecordVersion " + version + " " + row.state();
        // codec 是 persistence 的套件私有類別；這裡要看的是實際寫進 journal 的版本。
        var encode = Class.forName("dev.quantumchamber.persistence.HomeJournalCodec").getDeclaredMethod("encode", HomeSessionRecord.class); encode.setAccessible(true);
        assertEquals(version, ((NbtCompound) encode.invoke(null, row)).getInt("RecordVersion"), label);
        assertTrue(CorridorPageManager.homeAttachAction(row).space(), label + " 開服時會重建 space");
        var space = CorridorPageManager.restoredHomeSpace(row);
        assertEquals(expected, space.mode, label);
        assertTrue(space.home && space.id.equals(SID) && space.origin.equals(ROOT) && space.entry.equals(ENTRY) && space.source.equals(PEOPLE) && space.semantics == LATERAL, label);
    }

    private static Explore unselected() {
        var context = new CandidatePolicySnapshot(Identifier.of("quantumchamber:m6_profiles_v1"), 3, 2, 5, 20, 75, 0, 4096, new CandidateBytes(new byte[32]),
                new SourceFamilyRef.Catalog(HERE, DimensionRole.OVERWORLD));
        var entry = new CandidateLedgerEntry(new DoorKey(SID, 2, DoorKey.DoorWallSide.NEGATIVE_LATERAL),
                new QuantumCandidate.Existing(new CandidateId(new CandidateBytes(new byte[32])), ELSEWHERE));
        return new Explore(context, List.of(entry), new CandidateSelection.Selectable(), new Destination.None(), Optional.empty());
    }

    private static Home home(SessionState state, Selection selection) {
        return new Home(selection, state == SessionState.COLLAPSING ? 30 : -1, -1, -1, List.of(), List.of(), Optional.empty(), -1, new None(), Optional.empty());
    }

    private static HomeSessionRecord row(SessionState state, Selection selection, Optional<Explore> explore) {
        return new HomeSessionRecord(SID, CHAMBER, ROOT, ENTRY, PEOPLE, LEASES, state, home(state, selection), explore);
    }

    // ---- 建造 ----

    /** 一個實例的門：帶 HOME 標記的與一般的，各幾扇（每扇 25 格）；不含入口返還門。 */
    private record Doors(int home, int plain) {}

    /** 走廊朝向是 EAST：艙面向 NORTH，lateral 語意轉 90 度。 */
    private static MappingView view(int slot, Long... pages) {
        return M7ExploreDoorLayoutTest.view(CorridorLayout.plan(Set.of(pages), 576).getFirst(), LATERAL.corridorFacing(ROOT.facing()), slot);
    }

    /** 排入並發佈一組實例，回傳實際建造的 slot 與門數。 */
    private static Map<Integer, Doors> prepare(Space space, MappingView... instances) {
        long epoch = space.current.epoch();
        space.pending = new PreparedMappings(UUID.randomUUID(), SID, epoch, new MappingSet(epoch + 1, List.of(instances)));
        space.queueBuilds();
        var built = new HashMap<Integer, Doors>();
        space.builds.forEach((slot, build) -> built.put(slot, doors(build)));
        space.current = space.pending.target(); space.pending = null; space.builds.clear();
        return built;
    }

    private static Doors doors(CorridorPageManager.Build build) {
        var home = new HashMap<DoorKey, Integer>(); var plain = new HashMap<DoorKey, Integer>();
        for (CorridorGeometry.Cell cell; (cell = build.builder.next()) != null; ) if (cell.state().isOf(ModBlocks.QUANTUM_BULKHEAD))
            (cell.state().get(QuantumBulkheadBlock.HOME_MARKER) ? home : plain)
                    .merge(CorridorGeometry.sideDoorKey(SID, build.view, LATERAL, cell.position()).orElseThrow(), 1, Integer::sum);
        if (CorridorGeometry.hasEntrance(build.view)) assertEquals(25, plain.remove(new DoorKey(SID, 0, DoorKey.DoorWallSide.POSITIVE_LATERAL)), "入口返還門");
        for (var count : List.of(home, plain)) count.forEach((key, cells) -> assertEquals(25, cells, key.toString()));
        return new Doors(home.size(), plain.size());
    }
}
