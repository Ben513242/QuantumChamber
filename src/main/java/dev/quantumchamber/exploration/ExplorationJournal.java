package dev.quantumchamber.exploration;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtList;

/**
 * 一位玩家的探險紀錄（G2 spec 3.2、3.3）：到過的宇宙與回家的次數。不可變的值，純邏輯，不碰 server；掛在玩家資料上的讀寫在
 * {@link ExplorationJournalAccess}，記錄的時點在 {@link ExplorationRecorder}。
 * <ul>
 * <li>NBT key {@value #NBT_KEY}，{@code SchemaVersion} 1。decode 用 exact keys 白名單，任何不合法的內容都丟 {@link IllegalArgumentException}（fail-closed），
 *     由呼叫端保留原始 NBT。不檢查 {@code FirstDay} 與 {@code LastDay} 的大小關係（{@code /time set} 會讓它倒退）。</li>
 * <li>上限：{@code Universes} 最多 {@value #MAX_UNIVERSES} 筆；名字最多 {@value #MAX_NAME}、備註最多 {@value #MAX_NOTE} 個 code point。</li>
 * <li>{@code universes} 保持插入順序；顯示時的排序交給指令。</li>
 * </ul>
 */
public record ExplorationJournal(List<UniverseEntry> universes, Optional<HomeEntry> home) {
    public static final String NBT_KEY = "quantumchamber:exploration_journal";
    public static final int SCHEMA_VERSION = 1, MAX_UNIVERSES = 4096, MAX_NAME = 24, MAX_NOTE = 100;
    /** {@code LastFrom} 的「原本世界」。 */
    public static final String FROM_ROOT = "ROOT";
    public static final ExplorationJournal EMPTY = new ExplorationJournal(List.of(), Optional.empty());
    private static final long TICKS_PER_DAY = 24000L;
    private static final Set<String> TOP_REQUIRED = Set.of("SchemaVersion", "Universes"), TOP_OPTIONAL = Set.of("Home");
    private static final Set<String> UNIVERSE_REQUIRED = Set.of("Universe", "FirstArrival", "LastArrival", "FirstDay", "LastDay", "Arrivals", "LastSession", "LastFrom"),
            UNIVERSE_OPTIONAL = Set.of("Name", "Note");
    private static final Set<String> HOME_REQUIRED = Set.of("Returns", "FirstReturn", "LastReturn", "FirstDay", "LastDay", "LastSession");

    public ExplorationJournal {
        universes = List.copyOf(Objects.requireNonNull(universes, "universes"));
        Objects.requireNonNull(home, "home");
        if (universes.size() > MAX_UNIVERSES) throw new IllegalArgumentException("Universes 超過 " + MAX_UNIVERSES + " 筆：" + universes.size());
        var seen = new HashSet<UUID>();
        for (var entry : universes) if (!seen.add(entry.universe())) throw new IllegalArgumentException("Universe 重複：" + entry.universe());
    }

    /** 一個到過的宇宙。{@code lastFrom} 是 {@value #FROM_ROOT} 或出發宇宙 UUID 的標準字串。 */
    public record UniverseEntry(UUID universe, long firstArrival, long lastArrival, int firstDay, int lastDay,
                                int arrivals, UUID lastSession, String lastFrom, Optional<String> name, Optional<String> note) {
        public UniverseEntry {
            Objects.requireNonNull(universe, "universe");
            Objects.requireNonNull(lastSession, "lastSession");
            Objects.requireNonNull(lastFrom, "lastFrom");
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(note, "note");
            if (arrivals < 1) throw new IllegalArgumentException("Arrivals 必須 ≥ 1：" + arrivals);
            if (firstDay < 1 || lastDay < 1) throw new IllegalArgumentException("天數必須 ≥ 1：" + firstDay + "／" + lastDay);
            if (!validFrom(lastFrom)) throw new IllegalArgumentException("LastFrom 必須是 ROOT 或 UUID 的標準字串");
            name.ifPresent(text -> requireNormalized("Name", text, MAX_NAME));
            note.ifPresent(text -> requireNormalized("Note", text, MAX_NOTE));
        }
    }

    /** 回家的紀錄。 */
    public record HomeEntry(int returns, long firstReturn, long lastReturn, int firstDay, int lastDay, UUID lastSession) {
        public HomeEntry {
            Objects.requireNonNull(lastSession, "lastSession");
            if (returns < 1) throw new IllegalArgumentException("Returns 必須 ≥ 1：" + returns);
            if (firstDay < 1 || lastDay < 1) throw new IllegalArgumentException("天數必須 ≥ 1：" + firstDay + "／" + lastDay);
        }
    }

    /** 一次記錄產生的事件（J3 的成就用）。 */
    public enum Event { ARRIVAL, HOME, REVISIT }

    /** capped：宇宙數已達上限、這次沒有新增。journal 沒變時 events 也可能不是空的（到達照樣發生）。 */
    public record Update(ExplorationJournal journal, Set<Event> events, boolean capped) {
        public Update {
            Objects.requireNonNull(journal, "journal");
            events = Set.copyOf(events);
        }
    }

    // ---------------------------------------------------------------- 記錄規則（spec 3.3）

    /**
     * 到達 {@code universe}：同一筆的 {@code LastSession} 等於 {@code session} 時不變、沒有事件；沒有那一筆而且已達上限時不變、{@code capped}、事件 {@code ARRIVAL}；
     * 沒有那一筆時新增（{@code Arrivals=1}，初次＝最近），事件 {@code ARRIVAL}；有那一筆時 {@code Arrivals+1}、更新最近抵達與出發地，事件 {@code ARRIVAL}、{@code REVISIT}。
     */
    public Update recordArrival(UUID universe, UUID session, String from, long time, int day) {
        Objects.requireNonNull(universe, "universe");
        Objects.requireNonNull(session, "session");
        int index = indexOf(universe);
        if (index < 0) {
            if (universes.size() >= MAX_UNIVERSES) return new Update(this, Set.of(Event.ARRIVAL), true);
            var next = new ArrayList<>(universes);
            next.add(new UniverseEntry(universe, time, time, day, day, 1, session, from, Optional.empty(), Optional.empty()));
            return new Update(new ExplorationJournal(next, home), Set.of(Event.ARRIVAL), false);
        }
        var entry = universes.get(index);
        if (entry.lastSession().equals(session)) return new Update(this, Set.of(), false);
        var next = new ArrayList<>(universes);
        next.set(index, new UniverseEntry(universe, entry.firstArrival(), time, entry.firstDay(), day, saturatingIncrement(entry.arrivals()), session, from,
                entry.name(), entry.note()));
        return new Update(new ExplorationJournal(next, home), Set.of(Event.ARRIVAL, Event.REVISIT), false);
    }

    /** 回家：{@code LastSession} 相同時不變、沒有事件；沒有 {@code Home} 就建立（{@code Returns=1}），有就 {@code Returns+1}、更新最近回家。事件 {@code HOME}。 */
    public Update recordHome(UUID session, long time, int day) {
        Objects.requireNonNull(session, "session");
        if (home.isPresent() && home.get().lastSession().equals(session)) return new Update(this, Set.of(), false);
        var next = home.map(h -> new HomeEntry(saturatingIncrement(h.returns()), h.firstReturn(), time, h.firstDay(), day, session))
                .orElseGet(() -> new HomeEntry(1, time, time, day, day, session));
        return new Update(new ExplorationJournal(universes, Optional.of(next)), Set.of(Event.HOME), false);
    }

    /** 替紀錄裡的 {@code universe} 取名或清除（{@code name} 必須已經過 {@link #normalizeText}）；不在紀錄裡丟 {@link IllegalArgumentException}。 */
    public ExplorationJournal withName(UUID universe, Optional<String> name) {
        var entry = require(universe);
        return replace(new UniverseEntry(entry.universe(), entry.firstArrival(), entry.lastArrival(), entry.firstDay(), entry.lastDay(), entry.arrivals(),
                entry.lastSession(), entry.lastFrom(), name, entry.note()));
    }

    /** 替紀錄裡的 {@code universe} 寫備註或清除（{@code note} 必須已經過 {@link #normalizeText}）；不在紀錄裡丟 {@link IllegalArgumentException}。 */
    public ExplorationJournal withNote(UUID universe, Optional<String> note) {
        var entry = require(universe);
        return replace(new UniverseEntry(entry.universe(), entry.firstArrival(), entry.lastArrival(), entry.firstDay(), entry.lastDay(), entry.arrivals(),
                entry.lastSession(), entry.lastFrom(), entry.name(), note));
    }

    public Optional<UniverseEntry> find(UUID universe) {
        int index = indexOf(universe);
        return index < 0 ? Optional.empty() : Optional.of(universes.get(index));
    }

    // ---------------------------------------------------------------- 字元規則與天數

    /**
     * 名字與備註的字元規則（spec 3.2）：含 ISO 控制字元（{@link Character#isISOControl}）或 {@code §} 丟 {@link IllegalArgumentException}（不論位置，先於去空白檢查）；
     * 去頭尾空白（{@link String#strip}）之後是空字串回 empty；超過 {@code maxCodePoints} 個 code point 丟 {@link IllegalArgumentException}。
     */
    public static Optional<String> normalizeText(String raw, int maxCodePoints) {
        Objects.requireNonNull(raw, "raw");
        if (raw.codePoints().anyMatch(c -> c == '§' || Character.isISOControl(c))) throw new IllegalArgumentException("含格式碼或控制字元");
        var stripped = raw.strip();
        if (stripped.isEmpty()) return Optional.empty();
        int length = stripped.codePointCount(0, stripped.length());
        if (length > maxCodePoints) throw new IllegalArgumentException("超過 " + maxCodePoints + " 個字：" + length);
        return Optional.of(stripped);
    }

    /** 顯示用的天數：{@code floorDiv(timeOfDay, 24000) + 1}，夾在 [1, {@link Integer#MAX_VALUE}]（spec 第 11 節第 2 題）。 */
    public static int dayOf(long timeOfDay) {
        long day = Math.floorDiv(timeOfDay, TICKS_PER_DAY) + 1;
        return (int) Math.max(1L, Math.min(Integer.MAX_VALUE, day));
    }

    // ---------------------------------------------------------------- NBT

    public NbtCompound toNbt() {
        var nbt = new NbtCompound();
        nbt.putInt("SchemaVersion", SCHEMA_VERSION);
        var list = new NbtList();
        for (var entry : universes) {
            var e = new NbtCompound();
            e.putUuid("Universe", entry.universe());
            e.putLong("FirstArrival", entry.firstArrival());
            e.putLong("LastArrival", entry.lastArrival());
            e.putInt("FirstDay", entry.firstDay());
            e.putInt("LastDay", entry.lastDay());
            e.putInt("Arrivals", entry.arrivals());
            e.putUuid("LastSession", entry.lastSession());
            e.putString("LastFrom", entry.lastFrom());
            entry.name().ifPresent(name -> e.putString("Name", name));
            entry.note().ifPresent(note -> e.putString("Note", note));
            list.add(e);
        }
        nbt.put("Universes", list);
        home.ifPresent(h -> {
            var e = new NbtCompound();
            e.putInt("Returns", h.returns());
            e.putLong("FirstReturn", h.firstReturn());
            e.putLong("LastReturn", h.lastReturn());
            e.putInt("FirstDay", h.firstDay());
            e.putInt("LastDay", h.lastDay());
            e.putUuid("LastSession", h.lastSession());
            nbt.put("Home", e);
        });
        return nbt;
    }

    /** 損壞（型別、key、版本、數值、字元規則、重複、筆數）一律丟 {@link IllegalArgumentException}，訊息寫原因；不輸出存檔內的字串。 */
    public static ExplorationJournal fromNbt(NbtElement raw) {
        if (!(raw instanceof NbtCompound nbt)) throw new IllegalArgumentException("探險紀錄必須是 compound");
        requireType(nbt, "SchemaVersion", NbtElement.INT_TYPE);
        if (nbt.getInt("SchemaVersion") != SCHEMA_VERSION) throw new IllegalArgumentException("不認得的 SchemaVersion：" + nbt.getInt("SchemaVersion"));
        keys("探險紀錄", nbt, TOP_REQUIRED, TOP_OPTIONAL);
        requireType(nbt, "Universes", NbtElement.LIST_TYPE);
        var list = (NbtList) nbt.get("Universes");
        if (!list.isEmpty() && list.getHeldType() != NbtElement.COMPOUND_TYPE) throw new IllegalArgumentException("Universes 必須包含 compound");
        if (list.size() > MAX_UNIVERSES) throw new IllegalArgumentException("Universes 超過 " + MAX_UNIVERSES + " 筆：" + list.size());
        var universes = new ArrayList<UniverseEntry>(list.size());
        for (int i = 0; i < list.size(); i++) universes.add(universe(list.getCompound(i)));
        Optional<HomeEntry> home = Optional.empty();
        if (nbt.contains("Home")) {
            requireType(nbt, "Home", NbtElement.COMPOUND_TYPE);
            home = Optional.of(home(nbt.getCompound("Home")));
        }
        return new ExplorationJournal(universes, home);
    }

    private static UniverseEntry universe(NbtCompound e) {
        keys("Universes[]", e, UNIVERSE_REQUIRED, UNIVERSE_OPTIONAL);
        return new UniverseEntry(uuid(e, "Universe"), longValue(e, "FirstArrival"), longValue(e, "LastArrival"), intValue(e, "FirstDay"), intValue(e, "LastDay"),
                intValue(e, "Arrivals"), uuid(e, "LastSession"), string(e, "LastFrom"), optionalString(e, "Name"), optionalString(e, "Note"));
    }

    private static HomeEntry home(NbtCompound e) {
        keys("Home", e, HOME_REQUIRED, Set.of());
        return new HomeEntry(intValue(e, "Returns"), longValue(e, "FirstReturn"), longValue(e, "LastReturn"), intValue(e, "FirstDay"), intValue(e, "LastDay"),
                uuid(e, "LastSession"));
    }

    // ---------------------------------------------------------------- 內部

    private int indexOf(UUID universe) {
        for (int i = 0; i < universes.size(); i++) if (universes.get(i).universe().equals(universe)) return i;
        return -1;
    }

    private UniverseEntry require(UUID universe) {
        return find(universe).orElseThrow(() -> new IllegalArgumentException("紀錄裡沒有這個宇宙"));
    }

    private ExplorationJournal replace(UniverseEntry entry) {
        var next = new ArrayList<>(universes);
        next.set(indexOf(entry.universe()), entry);
        return new ExplorationJournal(next, home);
    }

    private static int saturatingIncrement(int value) {
        return value == Integer.MAX_VALUE ? value : value + 1;
    }

    private static boolean validFrom(String from) {
        if (FROM_ROOT.equals(from)) return true;
        try {
            return UUID.fromString(from).toString().equals(from);
        } catch (IllegalArgumentException invalid) {
            return false;
        }
    }

    private static void requireNormalized(String field, String text, int max) {
        Optional<String> normalized;
        try {
            normalized = normalizeText(text, max);
        } catch (IllegalArgumentException invalid) {
            throw new IllegalArgumentException(field + " 違反字元規則：" + invalid.getMessage());
        }
        if (!normalized.equals(Optional.of(text))) throw new IllegalArgumentException(field + " 有頭尾空白或是空的");
    }

    private static void keys(String where, NbtCompound nbt, Set<String> required, Set<String> optional) {
        var actual = nbt.getKeys();
        if (!actual.containsAll(required)) throw new IllegalArgumentException(where + " 缺少必要欄位");
        long unknown = actual.stream().filter(key -> !required.contains(key) && !optional.contains(key)).count();
        if (unknown > 0) throw new IllegalArgumentException(where + " 含未知欄位：" + unknown + " 個");
    }

    private static void requireType(NbtCompound nbt, String key, int type) {
        if (!nbt.contains(key, type)) throw new IllegalArgumentException(key + " 缺失或 NBT 型別錯誤");
    }

    private static int intValue(NbtCompound nbt, String key) {
        requireType(nbt, key, NbtElement.INT_TYPE);
        return nbt.getInt(key);
    }

    private static long longValue(NbtCompound nbt, String key) {
        requireType(nbt, key, NbtElement.LONG_TYPE);
        return nbt.getLong(key);
    }

    private static String string(NbtCompound nbt, String key) {
        requireType(nbt, key, NbtElement.STRING_TYPE);
        return nbt.getString(key);
    }

    private static Optional<String> optionalString(NbtCompound nbt, String key) {
        return nbt.contains(key) ? Optional.of(string(nbt, key)) : Optional.empty();
    }

    private static UUID uuid(NbtCompound nbt, String key) {
        if (!nbt.containsUuid(key)) throw new IllegalArgumentException(key + " 必須是有效 UUID");
        return nbt.getUuid(key);
    }
}
