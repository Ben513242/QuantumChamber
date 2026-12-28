package dev.quantumchamber.status;

import dev.quantumchamber.chamber.ChamberTier;
import dev.quantumchamber.chamber.StartRejection;
import dev.quantumchamber.collapse.HomeEndpointAuthority.RootStatus;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;

/**
 * G1 spec 4：一座艙在查看那一刻的「事實快照」，只放 {@link ChamberStatusReport#compose} 組報告需要的值，不放世界物件，也沒有座標、UUID、session 與其他玩家的名字（spec D-8）。
 * 讀取（R1a、R1b）負責把世界上的狀態轉成這份快照；組報告是純函式，不再讀任何東西。
 * <p>讀取端要遵守的約定：
 * <ul>
 * <li>{@code blockers} 是 spec 4.3 乙表的「成立的原因」，組報告不再自己推導（例如結構不完整要由讀取端放進 {@link Blocker#STRUCTURE}）。
 *     乙 9 的四種原因由 {@link Root.Checked} 的 LOW、DISABLED、INVALID_STRUCTURE、IDENTITY_MISMATCH 轉成 {@code ROOT_*}。</li>
 * <li>{@code structure == INCOMPLETE} 時 {@code faults} 至少要有一類（否則建構時丟 {@link IllegalArgumentException}）；{@code structure == UNKNOWN} 時 {@code faults} 與 {@code blockers} 的結構相關項都不採用。</li>
 * <li>{@code size} 為空代表沒有可用的大小（讀碼勘誤第 14 點）；{@code enabled} 只有已登記、身分相符的原艙才有值。</li>
 * <li>{@code root} 只有 {@link Kind#PROJECTION} 才讀；{@code universeCode} 只用在投影艙。</li>
 * </ul>
 */
public record ChamberStatusSnapshot(
        Kind kind,
        Optional<ChamberTier> size,
        Place place,
        Optional<String> universeCode,
        boolean powered,
        Optional<Boolean> enabled,
        Structure structure,
        Set<Fault> faults,
        Lamp lamp,
        int comparator,
        Optional<Root> root,
        Activity activity,
        boolean ready,
        Optional<StartRejection> lastRejection,
        Set<Blocker> blockers,
        int occupants,
        int withoutEffect,
        boolean doorOpen) {

    public ChamberStatusSnapshot {
        Objects.requireNonNull(kind, "kind");
        Objects.requireNonNull(size, "size");
        Objects.requireNonNull(place, "place");
        Objects.requireNonNull(universeCode, "universeCode");
        Objects.requireNonNull(enabled, "enabled");
        Objects.requireNonNull(structure, "structure");
        Objects.requireNonNull(lamp, "lamp");
        Objects.requireNonNull(root, "root");
        Objects.requireNonNull(activity, "activity");
        Objects.requireNonNull(lastRejection, "lastRejection");
        // EnumSet：迭代順序就是宣告順序，組報告靠它得到固定的原因順序與缺項順序
        faults = copy(Fault.class, faults);
        blockers = copy(Blocker.class, blockers);
        // 不完整卻說不出缺哪一類，是讀取端的 bug；寧可丟例外讓上層改送「無法讀取」一行，也不要顯示「不完整（）」
        if (structure == Structure.INCOMPLETE && faults.isEmpty()) {
            throw new IllegalArgumentException("structure INCOMPLETE requires at least one Fault, but faults is empty");
        }
    }

    /**
     * 走廊入口艙（spec 4.4）：報告只有一行，讀取端不讀其他狀態。其餘欄位是組報告不會讀到的中性值（C1 審查 Minor 3），不代表世界上的任何狀態。
     */
    public static ChamberStatusSnapshot corridorEntrance() {
        return new ChamberStatusSnapshot(Kind.CORRIDOR_ENTRANCE, Optional.empty(), Place.UNIVERSE, Optional.empty(), false, Optional.empty(),
                Structure.UNKNOWN, Set.of(), Lamp.OFF, 0, Optional.empty(), Activity.NONE, false, Optional.empty(), Set.of(), 0, 0, false);
    }

    private static <E extends Enum<E>> Set<E> copy(Class<E> type, Set<E> source) {
        var copy = EnumSet.noneOf(type);
        copy.addAll(Objects.requireNonNull(source, type.getSimpleName() + " set"));
        return Collections.unmodifiableSet(copy);
    }

    /** 這座控制器是什麼。 */
    public enum Kind {
        ORIGIN,
        /** 還沒登記的原艙（控制器沒有 UUID、登記也沒有紀錄）。 */
        ORIGIN_UNREGISTERED,
        PROJECTION,
        /** 平行宇宙裡認不得的控制器（不是任何原艙的投影）。 */
        UNRECOGNIZED,
        CORRIDOR_ENTRANCE
    }

    public enum Place { HOME_WORLD, NETHER, END, UNIVERSE }

    public enum Structure { COMPLETE, INCOMPLETE, UNKNOWN }

    /** 結構缺的類別；宣告順序就是報告列出的順序（外殼、艙門、艙門混用）。 */
    public enum Fault { SHELL, BULKHEAD, MIXED }

    public enum Lamp { OFF, IDLE, READY, TRIP, PASSAGE, DEAD }

    /**
     * 旅程狀態（spec 4.3 甲）：TRIP 涵蓋 ARMING、ACTIVE、RETURNING、COLLAPSE、UNKNOWN；OTHER_END_BUSY 是 BUSY。1.3.3 S11：WAITING 是選門之後（COLLAPSE）、正在等這座艙的條件
     * 恢復的旅程，和一般的旅程進行中分開。
     */
    public enum Activity { NONE, TRIP, WAITING, OTHER_END_BUSY, PASSAGE, SEALED }

    /** 原艙登記紀錄的最後電位（spec 4.2 第 5 點）。 */
    public enum LastPower { POWERED, OFF, RETURNING, UNKNOWN }

    /**
     * spec 4.3 乙表的原因；宣告順序就是列出的順序（乙 1～13，乙 9 的四種原因排在同一格）。
     * {@code STRUCTURE} 的缺項附加在快照的 {@code faults}。
     * <p>{@code DIMENSION}（1.8.1 S2，原艙在地獄或終界）與 {@code WORLD_UNSUPPORTED}（1.8.0 S2，地形不支援）只有原艙才有，排在玩家自己修得好的原因之前：補好結構、
     * 接好電也出發不了。只有這兩個會和「就緒」同時成立：艙體的條件齊了，出發還是被拒。
     */
    public enum Blocker {
        REGISTRY,
        DEAD,
        IDENTITY,
        ENTRY_UNVERIFIED,
        DIMENSION,
        WORLD_UNSUPPORTED,
        STRUCTURE,
        OVERLAP,
        UNPOWERED,
        DISABLED,
        ROOT_UNPOWERED,
        ROOT_DISABLED,
        ROOT_INVALID,
        ROOT_IDENTITY,
        DOOR_FAULT,
        REARM,
        ENTRY_RETRY,
        ORIGIN_RETRY
    }

    /** 投影艙「原艙」那一行的來源（spec 4.2 第 5 點）。 */
    public sealed interface Root {
        /** 原艙的區塊都已載入，{@code checkRoot} 的結果；{@link RootStatus#UNKNOWN} 寫「無法確認」。 */
        record Checked(RootStatus status) implements Root {
            public Checked {
                Objects.requireNonNull(status, "status");
            }
        }

        /** 原艙的區塊沒有全部載入：用登記紀錄的最後記錄（spec D-4）。 */
        record Unloaded(LastPower lastPower, boolean enabled) implements Root {
            public Unloaded {
                Objects.requireNonNull(lastPower, "lastPower");
            }
        }

        /** 讀不到、不能確認。 */
        record Unknown() implements Root {}
    }
}
