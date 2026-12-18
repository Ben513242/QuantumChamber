package dev.quantumchamber.status;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

/**
 * G1 R2：右鍵節流（spec 3.3）。GameTest V08 驗同一座控制器的按住與邊界；這裡另補 GameTest 沒走到的：換一座控制器或維度要照常送（不然玩家點完 A 馬上點 B 會沒有報告；
 * 只記最後一座）、離線與停服清除之後馬上能再送、tick 變小（沒清到的舊伺服器紀錄）不能一直擋。不需要 Minecraft bootstrap：只用 {@code RegistryKey}、{@code BlockPos}。
 */
class StatusClickThrottleTest {
    private static final RegistryKey<World> OVERWORLD = RegistryKey.of(RegistryKeys.WORLD, Identifier.of("minecraft", "overworld"));
    private static final RegistryKey<World> NETHER = RegistryKey.of(RegistryKeys.WORLD, Identifier.of("minecraft", "the_nether"));
    private static final BlockPos A = new BlockPos(8, 80, 8);
    private static final BlockPos B = new BlockPos(30, 80, 8);

    @AfterEach
    void clear() {
        StatusClickThrottle.clear();
    }

    /** 使用者 2026-12-18 裁示：被擋下的右鍵也重新計時。按住（每 4 ticks 一次、超過 20 ticks）只送第一份；停手之後距離最後一次右鍵 19 ticks 仍擋、20 ticks 才送。 */
    @Test
    void everyClickRestartsTheWindow_soHoldingGivesOnlyTheFirstReport() {
        var player = UUID.randomUUID();
        boolean first = StatusClickThrottle.allow(player, OVERWORLD, A, 100);
        boolean sameTick = StatusClickThrottle.allow(player, OVERWORLD, A, 100);
        var held = new java.util.ArrayList<Boolean>();
        for (int tick = 104; tick <= 124; tick += 4) held.add(StatusClickThrottle.allow(player, OVERWORLD, A, tick));
        boolean nineteen = StatusClickThrottle.allow(player, OVERWORLD, A, 143);
        boolean twenty = StatusClickThrottle.allow(player, OVERWORLD, A, 163);
        assertAll(
                () -> assertTrue(first, "第一次右鍵要送"),
                () -> assertFalse(sameTick, "同一個 tick 再右鍵不送"),
                () -> assertFalse(held.contains(true), "按住（104～124，離第一份已超過 20 ticks）都不送：" + held),
                () -> assertFalse(nineteen, "距離最後一次右鍵（124）19 ticks 仍擋"),
                () -> assertTrue(twenty, "距離最後一次右鍵（143，被擋的那次也算）20 ticks 才送"));
    }

    @Test
    void otherControllerOtherDimensionAndOtherPlayerAreNotThrottled() {
        var player = UUID.randomUUID();
        StatusClickThrottle.allow(player, OVERWORLD, A, 100);
        boolean otherPlayer = StatusClickThrottle.allow(UUID.randomUUID(), OVERWORLD, A, 101);
        boolean otherController = StatusClickThrottle.allow(player, OVERWORLD, B, 101);
        boolean backToA = StatusClickThrottle.allow(player, OVERWORLD, A, 102);
        boolean otherDimension = StatusClickThrottle.allow(player, NETHER, A, 103);
        assertAll(
                () -> assertTrue(otherPlayer, "別的玩家不受影響"),
                () -> assertTrue(otherController, "換一座控制器要送"),
                () -> assertTrue(backToA, "只記最後一座：回到 A 也要送"),
                () -> assertTrue(otherDimension, "同座標、不同維度是別座控制器"));
    }

    @Test
    void disconnectStopAndOlderTicksDoNotKeepBlocking() {
        var player = UUID.randomUUID();
        StatusClickThrottle.allow(player, OVERWORLD, A, 100);
        StatusClickThrottle.forget(player);
        boolean afterForget = StatusClickThrottle.allow(player, OVERWORLD, A, 101);
        StatusClickThrottle.clear();
        boolean afterClear = StatusClickThrottle.allow(player, OVERWORLD, A, 102);
        boolean olderTick = StatusClickThrottle.allow(player, OVERWORLD, A, 5);
        assertAll(
                () -> assertTrue(afterForget, "離線移除之後馬上能再送"),
                () -> assertTrue(afterClear, "停服清空之後馬上能再送"),
                () -> assertTrue(olderTick, "tick 比上一次小時當作窗口已過"));
    }
}
