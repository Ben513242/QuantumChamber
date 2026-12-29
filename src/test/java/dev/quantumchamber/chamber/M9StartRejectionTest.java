package dev.quantumchamber.chamber;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.junit.jupiter.api.Test;

/**
 * M9 T8（spec 3.2、3.3、[D-7]、[D-27]、V10）：出發被拒提示的純邏輯。原因與 key 的對照（{@link StartRejection}）、session manager 交給協調器的「讀一次」紀錄
 * （{@link StartRejectionHandoff}）、去重與同一 tick 的查詢（{@link StartRejectionNotices}）。不需要 Minecraft bootstrap：只用 {@code RegistryKey}、{@code BlockPos}。
 */
class M9StartRejectionTest {
    private static final RegistryKey<World> OVERWORLD = RegistryKey.of(RegistryKeys.WORLD, Identifier.of("minecraft", "overworld"));
    private static final RegistryKey<World> OTHER = RegistryKey.of(RegistryKeys.WORLD, Identifier.of("quantumchamber", "universe_test"));
    private static final BlockPos POS = new BlockPos(8, 80, 8);
    private static final UUID A = UUID.fromString("00000000-0000-0000-0000-00000000000a");
    private static final UUID B = UUID.fromString("00000000-0000-0000-0000-00000000000b");
    private static final UUID C = UUID.fromString("00000000-0000-0000-0000-00000000000c");

    /**
     * 走廊預留被拒時的原因：等別隊離開就有空間的是走廊容量已滿；走廊全空也放不下的是世界邊界太小（1.4.0 W1）；其他例外是走廊暫時開不起來（1.9.0 F4）。
     * 防的風險：不是客滿時提示「空出來後會自動出發」，玩家一直等、一直耗藥效。
     */
    @Test
    void corridorRefusalCategory() {
        assertEquals(StartRejection.CORRIDOR_FULL, StartRejection.corridorRefusal(new dev.quantumchamber.corridor.CorridorSpaceFull("x", false, true)));
        assertEquals(StartRejection.BORDER_TOO_SMALL, StartRejection.corridorRefusal(new dev.quantumchamber.corridor.CorridorSpaceFull("x", false, false)));
        assertEquals(StartRejection.CORRIDOR_UNAVAILABLE, StartRejection.corridorRefusal(new IllegalStateException("x")));
    }

    /**
     * M9 spec 3.2 的五類依序對到 spec 第 10 節的 key（key 不變），接著是投影艙電路 spec 4.3、[D-13] 的六類原艙檢查（沿用 M7、M8 的 key 或新增 {@code depart.*}）；不多不少。
     */
    @Test
    void categoryToKey() {
        var expected = List.of(
                List.of("PARTICIPANT_BUSY", "message.quantumchamber.m9.start_rejected.participant_busy"),
                List.of("PARTICIPANT_RIDING", "message.quantumchamber.m9.start_rejected.participant_riding"),
                List.of("CREW_TOO_LARGE", "message.quantumchamber.m9.start_rejected.crew_too_large"),
                List.of("PLATFORM_UNSUPPORTED", "message.quantumchamber.m9.start_rejected.platform_unsupported"),
                List.of("STORAGE_REPLACED", "message.quantumchamber.m9.start_rejected.storage_replaced"),
                List.of("DIMENSION_UNSUPPORTED", "message.quantumchamber.m9.start_rejected.dimension_unsupported"),
                List.of("WORLD_UNSUPPORTED", "message.quantumchamber.m9.start_rejected.world_unsupported"),
                List.of("DATA_UNAVAILABLE", "message.quantumchamber.m9.start_rejected.data_unavailable"),
                List.of("CORRIDOR_FULL", "message.quantumchamber.m9.start_rejected.corridor_full"),
                List.of("BORDER_TOO_SMALL", "message.quantumchamber.m9.start_rejected.border_too_small"),
                List.of("CORRIDOR_UNAVAILABLE", "message.quantumchamber.m9.start_rejected.corridor_unavailable"),
                List.of("JOURNAL_UNAVAILABLE", "message.quantumchamber.m9.start_rejected.journal_unavailable"),
                List.of("JOURNAL_STOPPED", "message.quantumchamber.journal_stopped"),
                List.of("ROOT_CHECKING", "message.quantumchamber.m7.checking_root"),
                List.of("ROOT_UNPOWERED", "message.quantumchamber.depart.root_unpowered"),
                List.of("ROOT_DISABLED", "message.quantumchamber.depart.root_disabled"),
                List.of("ROOT_INVALID", "message.quantumchamber.depart.root_invalid"),
                List.of("ROOT_UNVERIFIED", "message.quantumchamber.m7.entry_unverified"),
                List.of("ROOT_DESTROYED", "message.quantumchamber.m8.dead_chamber"));
        var values = StartRejection.values();
        assertEquals(expected.size(), values.length, "M9_REJECT_CATEGORIES：只有 M9 spec 3.2 的五類、1.3.3 S6 的騎乘、1.4.0 W4 的停止寫入、1.4.0 W1 的世界邊界、1.7.0 的存檔元件、1.8.0 S2 的地形、1.8.1 的人數與維度、1.9.0 的走廊開不起來，以及原艙檢查的六類，共十九類");
        var checks = new java.util.ArrayList<org.junit.jupiter.api.function.Executable>();
        for (int i = 0; i < values.length; i++) {
            var value = values[i];
            var want = expected.get(i);
            checks.add(() -> assertEquals(want.get(0), value.name(), "第 " + value.ordinal() + " 類的名稱"));
            checks.add(() -> assertEquals(want.get(1), value.key(), "M9_REJECT_KEY：" + value + " 的 key"));
        }
        assertAll(checks);
    }

    /**
     * 去重（spec 3.3）：沒有紀錄時送；同類別距上一則 199 ticks 不送、200 ticks 送；類別不同時立即送；清除之後同類別立即送。送出的對象是這次的在線參與者，
     * 不送時是空集合。純函式 {@code shouldSend} 與實例的 {@code rejected} 一致。
     */
    @Test
    void dedupeNoRecordSame199Same200DifferentCleared() {
        var notices = new StartRejectionNotices();
        var key = new StartRejectionNotices.Key(OVERWORLD, POS);
        var online = List.of(A, B);
        assertAll(
                () -> assertEquals(Set.of(A, B), notices.rejected(key, StartRejection.CORRIDOR_FULL, 1000, online), "沒有紀錄：送給在線參與者"),
                () -> assertEquals(Set.of(), notices.rejected(key, StartRejection.CORRIDOR_FULL, 1199, online), "同類別、距上一則 199 ticks：不送"),
                () -> assertEquals(Set.of(A, B), notices.rejected(key, StartRejection.CORRIDOR_FULL, 1200, online), "同類別、距上一則 200 ticks：送"),
                () -> assertEquals(Set.of(), notices.rejected(key, StartRejection.CORRIDOR_FULL, 1201, online), "上一則改成 1200 之後，1201 不送"),
                () -> assertEquals(Set.of(A, B), notices.rejected(key, StartRejection.DATA_UNAVAILABLE, 1202, online), "類別不同：立即送"),
                () -> assertEquals(Set.of(A, B), notices.rejected(key, StartRejection.CORRIDOR_FULL, 1203, online), "類別再改回：立即送"));
        notices.clear(key);
        assertEquals(Set.of(A), notices.rejected(key, StartRejection.CORRIDOR_FULL, 1204, List.of(A)), "清除之後同類別：立即送（視同沒有紀錄）");
        var other = new StartRejectionNotices.Key(OVERWORLD, POS.up());
        assertEquals(Set.of(B), notices.rejected(other, StartRejection.CORRIDOR_FULL, 1205, List.of(B)), "另一座 Controller 的紀錄互不影響");
        var dimension = new StartRejectionNotices.Key(OTHER, POS);
        assertEquals(Set.of(B), notices.rejected(dimension, StartRejection.CORRIDOR_FULL, 1206, List.of(B)), "同座標、不同維度的紀錄互不影響");
        assertAll(
                () -> assertTrue(StartRejectionNotices.shouldSend(null, StartRejection.PLATFORM_UNSUPPORTED, 0), "純函式：沒有紀錄送"),
                () -> assertFalse(StartRejectionNotices.shouldSend(new StartRejectionNotices.Entry(StartRejection.PLATFORM_UNSUPPORTED, 100, 100, Set.of()),
                        StartRejection.PLATFORM_UNSUPPORTED, 299), "純函式：同類別 199 不送"),
                () -> assertTrue(StartRejectionNotices.shouldSend(new StartRejectionNotices.Entry(StartRejection.PLATFORM_UNSUPPORTED, 100, 100, Set.of()),
                        StartRejection.PLATFORM_UNSUPPORTED, 300), "純函式：同類別 200 送"),
                () -> assertTrue(StartRejectionNotices.shouldSend(new StartRejectionNotices.Entry(StartRejection.PLATFORM_UNSUPPORTED, 100, 100, Set.of()),
                        StartRejection.PARTICIPANT_BUSY, 101), "純函式：類別不同送"));
        // 一次刷新沒有走到 start：清除（spec 3.3「這次刷新沒有走到 start 時」）；走到 start 時保留。
        notices.begin(key);
        notices.end(key);
        assertEquals(Set.of(A), notices.rejected(key, StartRejection.CORRIDOR_FULL, 1207, List.of(A)), "沒有走到 start 的刷新清除紀錄：同類別立即送");
        notices.begin(key);
        notices.started(key);
        notices.end(key);
        assertEquals(Set.of(), notices.rejected(key, StartRejection.CORRIDOR_FULL, 1208, List.of(A)), "走到 start 的刷新不清除：同類別不送");
        notices.clearAll();
        assertEquals(Set.of(A), notices.rejected(key, StartRejection.CORRIDOR_FULL, 1209, List.of(A)), "SERVER_STOPPED 的全部清空");
    }

    /** {@code consumeStartRejection} 讀一次就清（spec 3.3）：讀到之後再讀是空；讀的不是這座 Controller 時回空，也一併清掉。 */
    @Test
    void consumeReadsOnce() {
        var handoff = new StartRejectionHandoff();
        handoff.put(OVERWORLD, POS, StartRejection.DATA_UNAVAILABLE);
        assertEquals(Optional.of(StartRejection.DATA_UNAVAILABLE), handoff.consume(OVERWORLD, POS), "讀到記下的原因");
        assertEquals(Optional.empty(), handoff.consume(OVERWORLD, POS), "讀一次就清");
        handoff.put(OVERWORLD, POS, StartRejection.JOURNAL_UNAVAILABLE);
        assertEquals(Optional.empty(), handoff.consume(OTHER, POS), "不同維度：回空");
        assertEquals(Optional.empty(), handoff.consume(OVERWORLD, POS), "讀錯 Controller 也清掉，不留到下一次");
        handoff.put(OVERWORLD, POS, StartRejection.PLATFORM_UNSUPPORTED);
        handoff.put(OVERWORLD, POS.up(), StartRejection.CORRIDOR_FULL);
        assertEquals(Optional.of(StartRejection.CORRIDOR_FULL), handoff.consume(OVERWORLD, POS.up()), "只留最近一次");
        assertEquals(Optional.empty(), new StartRejectionHandoff().consume(OVERWORLD, POS), "沒有紀錄：空");
    }

    /**
     * 同一 tick 的被拒類別（[D-27]）：同 tick 回類別與這個 tick 已送出的對象，下一 tick 回空。去重沒有送時仍回類別、對象是空集合；同一 tick 第二次被拒（同類別）保留
     * 第一次送出的對象；類別在同一 tick 改變時，對象是新類別送出的那一批。
     */
    @Test
    void sameTickQueryReturnsCategoryAndSentSetNextTickEmpty() {
        var notices = new StartRejectionNotices();
        var key = new StartRejectionNotices.Key(OVERWORLD, POS);
        notices.rejected(key, StartRejection.PLATFORM_UNSUPPORTED, 500, List.of(A, B));
        assertAll(
                () -> assertEquals(Optional.of(new StartRejectionNotices.SameTick(StartRejection.PLATFORM_UNSUPPORTED, Set.of(A, B))), notices.sameTick(key, 500),
                        "同 tick：類別與送出的對象"),
                () -> assertEquals(Optional.empty(), notices.sameTick(key, 501), "下一 tick：空"),
                () -> assertEquals(Optional.empty(), notices.sameTick(new StartRejectionNotices.Key(OVERWORLD, POS.up()), 500), "別座 Controller：空"));
        notices.rejected(key, StartRejection.PLATFORM_UNSUPPORTED, 500, List.of(A, B));
        assertEquals(Optional.of(new StartRejectionNotices.SameTick(StartRejection.PLATFORM_UNSUPPORTED, Set.of(A, B))), notices.sameTick(key, 500),
                "同一 tick 再被拒（去重不送）：保留這個 tick 已送出的對象");
        notices.rejected(key, StartRejection.PLATFORM_UNSUPPORTED, 510, List.of(A, B));
        assertEquals(Optional.of(new StartRejectionNotices.SameTick(StartRejection.PLATFORM_UNSUPPORTED, Set.of())), notices.sameTick(key, 510),
                "去重沒有送：仍回這個 tick 的類別，對象是空集合");
        notices.rejected(key, StartRejection.CORRIDOR_FULL, 510, List.of(B));
        assertEquals(Optional.of(new StartRejectionNotices.SameTick(StartRejection.CORRIDOR_FULL, Set.of(B))), notices.sameTick(key, 510),
                "同一 tick 類別改變：對象是新類別送出的那一批");
        notices.clear(key);
        assertEquals(Optional.empty(), notices.sameTick(key, 510), "清除之後：空");
    }

    /** onUse（3.3、[D-27]）：點擊者在這個 tick 已送出的對象之內時不再送；不在之內（艙外的人、或去重沒有送）時送一則。 */
    @Test
    void clickerInSentSetGetsNothingElseOne() {
        var sent = new StartRejectionNotices.SameTick(StartRejection.PARTICIPANT_BUSY, Set.of(A, B));
        var none = new StartRejectionNotices.SameTick(StartRejection.PARTICIPANT_BUSY, Set.of());
        assertAll(
                () -> assertFalse(StartRejectionNotices.onUseSends(sent, A), "點擊者已由協調器收到：不再送"),
                () -> assertTrue(StartRejectionNotices.onUseSends(sent, C), "點擊者在艙外：送一則"),
                () -> assertTrue(StartRejectionNotices.onUseSends(none, A), "去重沒有送：點擊者也送一則"));
    }
}
