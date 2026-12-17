package dev.quantumchamber.exploration;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.quantumchamber.exploration.ExplorationJournal.Event;
import dev.quantumchamber.exploration.ExplorationJournal.HomeEntry;
import dev.quantumchamber.exploration.ExplorationJournal.UniverseEntry;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtInt;
import net.minecraft.nbt.NbtList;
import org.junit.jupiter.api.Test;

/** G2 spec 6.1 第 1～3 點：NBT 往返與拒讀、上限與字元規則、到達與回家的記錄規則。 */
class ExplorationJournalTest {
    private static final UUID U1 = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID U2 = UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final UUID S1 = UUID.fromString("aaaaaaaa-aaaa-4aaa-8aaa-aaaaaaaaaaaa");
    private static final UUID S2 = UUID.fromString("bbbbbbbb-bbbb-4bbb-8bbb-bbbbbbbbbbbb");

    private static UniverseEntry entry(UUID universe, String from, Optional<String> name, Optional<String> note) {
        return new UniverseEntry(universe, 100, 200, 1, 2, 3, S1, from, name, note);
    }

    private static ExplorationJournal sample() {
        return new ExplorationJournal(List.of(entry(U1, ExplorationJournal.FROM_ROOT, Optional.of("藍色的海"), Optional.of("有村莊😀")),
                entry(U2, U1.toString(), Optional.empty(), Optional.empty())), Optional.of(new HomeEntry(4, 10, 20, 1, 3, S2)));
    }

    /** 對 {@link #sample} 的 NBT 做一次修改之後必須拒讀。 */
    private static void rejects(Consumer<NbtCompound> edit) {
        var nbt = sample().toNbt();
        edit.accept(nbt);
        assertThrows(IllegalArgumentException.class, () -> ExplorationJournal.fromNbt(nbt), nbt::toString);
    }

    private static NbtCompound firstUniverse(NbtCompound nbt) {
        return nbt.getList("Universes", NbtElement.COMPOUND_TYPE).getCompound(0);
    }

    // ---------------------------------------------------------------- 往返

    @Test void roundTripsEmptyNamedHomeAndBothKindsOfLastFrom() {
        assertEquals(ExplorationJournal.EMPTY, ExplorationJournal.fromNbt(ExplorationJournal.EMPTY.toNbt()));
        assertEquals(Set.of("SchemaVersion", "Universes"), ExplorationJournal.EMPTY.toNbt().getKeys());
        var journal = sample();
        var nbt = journal.toNbt();
        assertEquals(journal, ExplorationJournal.fromNbt(nbt));
        assertEquals(Set.of("SchemaVersion", "Universes", "Home"), nbt.getKeys());
        assertEquals("ROOT", firstUniverse(nbt).getString("LastFrom"));
        assertEquals(U1.toString(), nbt.getList("Universes", NbtElement.COMPOUND_TYPE).getCompound(1).getString("LastFrom"));
        assertFalse(nbt.getList("Universes", NbtElement.COMPOUND_TYPE).getCompound(1).contains("Name"), "沒有名字就不寫 key");
        assertEquals(List.of(U1, U2), ExplorationJournal.fromNbt(nbt).universes().stream().map(UniverseEntry::universe).toList(), "保持插入順序");
    }

    // ---------------------------------------------------------------- 拒讀

    @Test void rejectsUnknownMissingVersionAndTypes() {
        assertThrows(IllegalArgumentException.class, () -> ExplorationJournal.fromNbt(NbtInt.of(1)));
        rejects(nbt -> nbt.putInt("Extra", 1));
        rejects(nbt -> nbt.remove("Universes"));
        rejects(nbt -> nbt.putInt("SchemaVersion", 2));
        rejects(nbt -> nbt.putLong("SchemaVersion", 1));
        rejects(nbt -> firstUniverse(nbt).putInt("Extra", 1));
        rejects(nbt -> firstUniverse(nbt).remove("LastSession"));
        rejects(nbt -> firstUniverse(nbt).putString("Arrivals", "3"));
        rejects(nbt -> firstUniverse(nbt).putInt("FirstArrival", 100));
        rejects(nbt -> nbt.getCompound("Home").putInt("Extra", 1));
        rejects(nbt -> nbt.getCompound("Home").remove("Returns"));
        rejects(nbt -> nbt.putInt("Home", 1));
        rejects(nbt -> {
            var list = new NbtList();
            list.add(NbtInt.of(1));
            nbt.put("Universes", list);
        });
    }

    @Test void rejectsDuplicatesAndImplausibleValues() {
        rejects(nbt -> nbt.getList("Universes", NbtElement.COMPOUND_TYPE).getCompound(1).putUuid("Universe", U1));
        rejects(nbt -> firstUniverse(nbt).putInt("Arrivals", 0));
        rejects(nbt -> firstUniverse(nbt).putInt("FirstDay", 0));
        rejects(nbt -> firstUniverse(nbt).putInt("LastDay", -1));
        rejects(nbt -> nbt.getCompound("Home").putInt("Returns", 0));
        rejects(nbt -> nbt.getCompound("Home").putInt("FirstDay", 0));
        rejects(nbt -> firstUniverse(nbt).putString("LastFrom", "OVERWORLD"));
        rejects(nbt -> firstUniverse(nbt).putString("LastFrom", S1.toString().toUpperCase()));
        rejects(nbt -> firstUniverse(nbt).putIntArray("Universe", new int[] {1, 2, 3}));
    }

    @Test void rejectsNamesAndNotesThatBreakTheCharacterRules() {
        rejects(nbt -> firstUniverse(nbt).putString("Name", "§c紅字"));
        rejects(nbt -> firstUniverse(nbt).putString("Name", "第一行\n第二行"));
        rejects(nbt -> firstUniverse(nbt).putString("Name", " 頭尾空白 "));
        rejects(nbt -> firstUniverse(nbt).putString("Name", ""));
        rejects(nbt -> firstUniverse(nbt).putString("Name", "字".repeat(25)));
        rejects(nbt -> firstUniverse(nbt).putString("Note", "字".repeat(101)));
        rejects(nbt -> firstUniverse(nbt).putString("Note", "\u0007"));
        var ok = sample().toNbt();
        firstUniverse(ok).putString("Name", "字".repeat(24));
        firstUniverse(ok).putString("Note", "字".repeat(100));
        assertEquals("字".repeat(24), ExplorationJournal.fromNbt(ok).find(U1).orElseThrow().name().orElseThrow());
    }

    @Test void rejectsMoreThanTheCapButAcceptsExactlyTheCap() {
        var many = new ArrayList<UniverseEntry>();
        for (int i = 0; i < ExplorationJournal.MAX_UNIVERSES; i++) many.add(entry(new UUID(7, i), ExplorationJournal.FROM_ROOT, Optional.empty(), Optional.empty()));
        var full = new ExplorationJournal(many, Optional.empty());
        assertEquals(full, ExplorationJournal.fromNbt(full.toNbt()));
        var extra = new ExplorationJournal(List.of(entry(new UUID(8, 0), ExplorationJournal.FROM_ROOT, Optional.empty(), Optional.empty())), Optional.empty());
        var over = full.toNbt();
        over.getList("Universes", NbtElement.COMPOUND_TYPE).add(firstUniverse(extra.toNbt()));
        assertEquals(ExplorationJournal.MAX_UNIVERSES + 1, over.getList("Universes", NbtElement.COMPOUND_TYPE).size());
        assertThrows(IllegalArgumentException.class, () -> ExplorationJournal.fromNbt(over));
    }

    @Test void acceptsLastDayBeforeFirstDay() {
        var nbt = sample().toNbt();
        firstUniverse(nbt).putInt("FirstDay", 9);
        firstUniverse(nbt).putInt("LastDay", 2);
        nbt.getCompound("Home").putInt("FirstDay", 5);
        nbt.getCompound("Home").putInt("LastDay", 1);
        var decoded = ExplorationJournal.fromNbt(nbt);
        assertEquals(9, decoded.find(U1).orElseThrow().firstDay());
        assertEquals(2, decoded.find(U1).orElseThrow().lastDay());
    }

    // ---------------------------------------------------------------- 字元規則

    @Test void normalizeTextCountsCodePointsStripsAndRejectsFormattingAndControl() {
        assertEquals(Optional.of("😀".repeat(24)), ExplorationJournal.normalizeText("😀".repeat(24), 24));
        assertThrows(IllegalArgumentException.class, () -> ExplorationJournal.normalizeText("😀".repeat(25), 24));
        assertEquals(Optional.of("名字"), ExplorationJournal.normalizeText("  名字　", 24));
        assertEquals(Optional.empty(), ExplorationJournal.normalizeText("   ", 24));
        assertEquals(Optional.empty(), ExplorationJournal.normalizeText("", 24));
        assertThrows(IllegalArgumentException.class, () -> ExplorationJournal.normalizeText("a§b", 24));
        assertThrows(IllegalArgumentException.class, () -> ExplorationJournal.normalizeText("鈴\u0007", 24));
        assertThrows(IllegalArgumentException.class, () -> ExplorationJournal.normalizeText("尾端換行\n", 24));
    }

    // ---------------------------------------------------------------- 記錄規則

    @Test void firstArrivalThenRevisitFromAnotherSession() {
        var first = ExplorationJournal.EMPTY.recordArrival(U1, S1, ExplorationJournal.FROM_ROOT, 500, 3);
        assertEquals(Set.of(Event.ARRIVAL), first.events());
        assertFalse(first.capped());
        assertEquals(new UniverseEntry(U1, 500, 500, 3, 3, 1, S1, "ROOT", Optional.empty(), Optional.empty()), first.journal().find(U1).orElseThrow());
        var named = first.journal().withName(U1, Optional.of("家")).withNote(U1, Optional.of("備註"));
        var second = named.recordArrival(U1, S2, U2.toString(), 900, 5);
        assertEquals(Set.of(Event.ARRIVAL, Event.REVISIT), second.events());
        assertEquals(new UniverseEntry(U1, 500, 900, 3, 5, 2, S2, U2.toString(), Optional.of("家"), Optional.of("備註")), second.journal().find(U1).orElseThrow());
        assertTrue(second.journal().home().isEmpty());
    }

    @Test void replayOfTheSameSessionChangesNothing() {
        var journal = ExplorationJournal.EMPTY.recordArrival(U1, S1, "ROOT", 500, 3).journal();
        var replay = journal.recordArrival(U1, S1, "ROOT", 999, 9);
        assertSame(journal, replay.journal());
        assertEquals(Set.of(), replay.events());
        assertFalse(replay.capped());
    }

    @Test void atTheCapANewUniverseIsCappedButKnownOnesStillUpdate() {
        var many = new ArrayList<UniverseEntry>();
        for (int i = 0; i < ExplorationJournal.MAX_UNIVERSES; i++) many.add(entry(new UUID(7, i), ExplorationJournal.FROM_ROOT, Optional.empty(), Optional.empty()));
        var full = new ExplorationJournal(many, Optional.empty());
        var capped = full.recordArrival(U1, S2, "ROOT", 1000, 4);
        assertTrue(capped.capped());
        assertSame(full, capped.journal());
        assertEquals(Set.of(Event.ARRIVAL), capped.events());
        var known = full.recordArrival(new UUID(7, 5), S2, "ROOT", 1000, 4);
        assertFalse(known.capped());
        assertEquals(4, known.journal().find(new UUID(7, 5)).orElseThrow().arrivals());
        assertEquals(Set.of(Event.ARRIVAL, Event.REVISIT), known.events());
    }

    @Test void homeReturnsCountAndReplayDoesNothing() {
        var first = ExplorationJournal.EMPTY.recordHome(S1, 100, 2);
        assertEquals(Set.of(Event.HOME), first.events());
        assertEquals(new HomeEntry(1, 100, 100, 2, 2, S1), first.journal().home().orElseThrow());
        var second = first.journal().recordHome(S2, 300, 4);
        assertEquals(Set.of(Event.HOME), second.events());
        assertEquals(new HomeEntry(2, 100, 300, 2, 4, S2), second.journal().home().orElseThrow());
        var replay = second.journal().recordHome(S2, 999, 9);
        assertSame(second.journal(), replay.journal());
        assertEquals(Set.of(), replay.events());
        assertTrue(second.journal().universes().isEmpty());
    }

    @Test void editingAUniverseNotInTheJournalIsRejected() {
        assertThrows(IllegalArgumentException.class, () -> ExplorationJournal.EMPTY.withName(U1, Optional.of("x")));
        assertThrows(IllegalArgumentException.class, () -> ExplorationJournal.EMPTY.withNote(U1, Optional.empty()));
    }

    @Test void dayOfFollowsTheInGameDayAndNeverOverflows() {
        assertEquals(1, ExplorationJournal.dayOf(0));
        assertEquals(1, ExplorationJournal.dayOf(23999));
        assertEquals(2, ExplorationJournal.dayOf(24000));
        assertEquals(1, ExplorationJournal.dayOf(-1));
        assertEquals(1, ExplorationJournal.dayOf(Long.MIN_VALUE));
        assertEquals(Integer.MAX_VALUE, ExplorationJournal.dayOf(Long.MAX_VALUE));
    }
}
