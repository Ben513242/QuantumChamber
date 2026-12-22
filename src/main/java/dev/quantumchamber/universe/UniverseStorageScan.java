package dev.quantumchamber.universe;

import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.NoSuchFileException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.function.Consumer;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 開服時盤點 {@code <save>/dimensions/quantumchamber/universe} 裡不屬於宇宙目錄的東西（1.4.0 spec W3）。純讀，不採用、不搬、不刪。
 * <p>可能是世界資料、或分不清楚的：擋住開服，免得宇宙目錄和資料夾對不上時還繼續生成。確定不是世界資料的（{@code desktop.ini}、壓縮檔、空資料夾……）：
 * 只警告。{@code universe/} 與每個 {@code <id>/} 兩層用同一套規則；登記了、資料夾卻不見時不算（之後重新生成）。
 */
final class UniverseStorageScan {
    /** 一個不認得的資料夾最多看幾個項目、往下幾層；看不完就是分不清楚。 */
    static final int MAX_ENTRIES = 1000;
    private static final int MAX_DEPTH = 3;
    /** WARN 最多列出的路徑數。 */
    private static final int MAX_LISTED = 10;
    private static final Pattern UNIVERSE_ID = Pattern.compile("[0-9a-f]{8}-(?:[0-9a-f]{4}-){3}[0-9a-f]{12}", Pattern.CASE_INSENSITIVE);
    private static final Set<String> WORLD_FOLDERS = Set.of("region", "entities", "poi", "data", "overworld");

    /** 擋住開服的那一個；{@code reason} 含處理方法，不含本機的完整路徑。 */
    record Blocked(Path path, String reason) {}
    /** {@code strays}：只警告的，依兩層的檔名順序；擋住開服時是空的。 */
    record Result(Optional<Blocked> blocked, List<Path> strays) {}
    /** 列出資料夾的內容，最多 {@code max} 個；測試用它注入讀取失敗。 */
    @FunctionalInterface interface Lister { List<Path> list(Path folder, int max) throws IOException; }

    /** 遇到第一個要擋的就停。 */
    private static final class Stop extends Exception {
        private final transient Blocked blocked;
        Stop(Path path, String reason) { super(reason, null, false, false); blocked = new Blocked(path, reason); }
    }

    private final Lister lister;
    private final List<Path> strays = new ArrayList<>();
    /** 目前這個不認得的資料夾還能看幾個項目。 */
    private int remaining;

    private UniverseStorageScan(Lister lister) { this.lister = lister; }

    /** 開服：要擋的丟例外（訊息指出路徑與處理方法），只警告的記一則。 */
    static void requireReady(Path saveRoot, Collection<UniverseRecord> records, Consumer<String> warn) {
        var root = saveRoot.toAbsolutePath().normalize();
        var result = inspect(root, records);
        if (result.blocked().isPresent()) {
            var blocked = result.blocked().get();
            // 只寫存檔內的相對路徑：這則會進 crash report，玩家分享時不該帶出本機的使用者資料夾名稱。
            throw new IllegalStateException("Universe storage 存在 orphan，拒絕物化且保留原始資料：" + root.relativize(blocked.path()) + "（" + blocked.reason() + "）");
        }
        var strays = result.strays();
        if (strays.isEmpty()) return;
        warn.accept("存檔的宇宙資料夾裡有 " + strays.size() + " 個不屬於模組的檔案或資料夾；裡面沒有世界資料，照常開服，模組不會動它們："
                + strays.stream().limit(MAX_LISTED).map(stray -> root.relativize(stray).toString()).collect(Collectors.joining("、"))
                + (strays.size() > MAX_LISTED ? "……（只列前 " + MAX_LISTED + " 個）" : ""));
    }

    static Result inspect(Path saveRoot, Collection<UniverseRecord> records) { return inspect(saveRoot, records, UniverseStorageScan::list); }

    static Result inspect(Path saveRoot, Collection<UniverseRecord> records, Lister lister) {
        Objects.requireNonNull(saveRoot, "saveRoot");
        Objects.requireNonNull(records, "records");
        UniverseRegistry.validate(records);
        var scan = new UniverseStorageScan(lister);
        try {
            scan.scan(saveRoot.toAbsolutePath().normalize().resolve("dimensions"), records);
            return new Result(Optional.empty(), List.copyOf(scan.strays));
        } catch (Stop stop) {
            return new Result(Optional.of(stop.blocked), List.of());
        }
    }

    static List<Path> list(Path folder, int max) throws IOException {
        try (var entries = Files.list(folder)) { return entries.limit(max).toList(); }
    }

    private void scan(Path dimensions, Collection<UniverseRecord> records) throws Stop {
        // Path 在 Windows 不分大小寫，登記的位置照平台自己的規則比對。
        var worlds = new HashSet<Path>();
        var universes = new HashSet<Path>();
        for (var record : records) {
            for (var descriptor : record.definition().worlds().values()) {
                var identifier = descriptor.worldKey().getValue();
                var world = dimensions.resolve(identifier.getNamespace()).resolve(identifier.getPath()).normalize();
                worlds.add(world);
                universes.add(world.getParent());
            }
        }
        var root = dimensions.resolve("quantumchamber").resolve("universe");
        try {
            Files.readAttributes(root, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        } catch (NoSuchFileException absent) {
            return;
        } catch (IOException failure) {
            throw unreadable(root, failure);
        }
        requireRealFolder(root);
        for (var universe : entries(root, Integer.MAX_VALUE)) {
            if (!universes.contains(universe)) { judge(universe); continue; }
            requireRealFolder(universe);
            for (var world : entries(universe, Integer.MAX_VALUE)) {
                if (worlds.contains(world)) requireRealFolder(world); else judge(world);
            }
        }
    }

    /** 登記的位置：檔案與符號連結不行。Windows 的 junction 照 1.3.3 放行：有人用它把宇宙移到別的磁碟，擋下會讓原本開得了的世界開不了。 */
    private static void requireRealFolder(Path place) throws Stop {
        var attributes = attributes(place);
        if (!attributes.isDirectory() || attributes.isSymbolicLink()) throw new Stop(place, "這裡要是宇宙的資料夾，現在是檔案或連結；把真正的資料夾放回這個位置之後再開");
    }

    /** 沒有登記的一個項目：擋，或記進 {@link #strays}。 */
    private void judge(Path stray) throws Stop {
        var attributes = attributes(stray);
        if (attributes.isSymbolicLink() || attributes.isOther()) throw new Stop(stray, "是連結或特殊檔案，分不出裡面有什麼；移走它之後再開");
        var name = stray.getFileName().toString();
        if (attributes.isDirectory()) {
            if (UNIVERSE_ID.matcher(name).find()) throw new Stop(stray, "名稱含宇宙 ID，但宇宙清單裡沒有登記；移走它之後再開");
            remaining = MAX_ENTRIES;
            requireNoWorldData(stray, stray, 1);
        } else if (UNIVERSE_ID.matcher(name).matches()) {
            throw new Stop(stray, "名稱就是宇宙 ID，卻是檔案；移走它之後再開");
        }
        strays.add(stray);
    }

    /** {@code stray} 底下第 {@code depth} 層的 {@code folder} 的內容。只有連結、世界資料、看不完或讀不到時擋。 */
    private void requireNoWorldData(Path stray, Path folder, int depth) throws Stop {
        var entries = entries(folder, remaining + 1);
        remaining -= entries.size();
        if (remaining < 0 || depth > MAX_DEPTH && !entries.isEmpty()) {
            throw new Stop(stray, "項目太多或太深，看不完，不能確定裡面沒有世界資料；移走它之後再開");
        }
        for (var entry : entries) {
            var attributes = attributes(entry);
            if (attributes.isSymbolicLink() || attributes.isOther()) {
                throw new Stop(stray, "裡面有連結或特殊檔案（" + stray.relativize(entry) + "），分不出指向什麼；移走它之後再開");
            }
            var name = entry.getFileName().toString().toLowerCase(Locale.ROOT);
            if (attributes.isDirectory() ? WORLD_FOLDERS.contains(name) || UNIVERSE_ID.matcher(name).find() : name.endsWith(".mca") || name.equals("level.dat")) {
                throw new Stop(stray, "裡面有世界資料（" + stray.relativize(entry) + "），但宇宙清單裡沒有登記；移走它之後再開");
            }
            if (attributes.isDirectory()) requireNoWorldData(stray, entry, depth + 1);
        }
    }

    private List<Path> entries(Path folder, int max) throws Stop {
        try {
            return lister.list(folder, max).stream().sorted().toList();
        } catch (IOException | UncheckedIOException failure) {
            throw unreadable(folder, failure);
        }
    }

    private static BasicFileAttributes attributes(Path path) throws Stop {
        try {
            return Files.readAttributes(path, BasicFileAttributes.class, LinkOption.NOFOLLOW_LINKS);
        } catch (IOException failure) {
            throw unreadable(path, failure);
        }
    }

    /** 只帶失敗的種類：這類例外的訊息是本機的完整路徑。 */
    private static Stop unreadable(Path path, Exception failure) {
        var kind = failure instanceof UncheckedIOException wrapped ? wrapped.getCause() : failure;
        return new Stop(path, "讀取失敗（" + kind.getClass().getSimpleName() + "），分不出裡面有什麼；確認磁碟與權限之後再開");
    }
}
