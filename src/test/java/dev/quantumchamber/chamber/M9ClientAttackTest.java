package dev.quantumchamber.chamber;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.quantumchamber.chamber.ChamberMaintenanceInteraction.ClientTarget;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.ActionResult;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * M9 V32（spec 6.1.7 第 4 點、[D-43]，v1.1 規格席 S-M7）：{@code ChamberMaintenanceInteraction.attack} 的 client 分支抽成純函式 {@link ChamberMaintenanceInteraction#clientAttack}
 * （輸入：遊戲模式、是否旁觀、方塊種類、client 端看到的 Controller 資料）。逐一列舉：非創造、非旁觀的玩家攻擊三種方塊一律 PASS（包括 Controller 帶 chamber UUID、
 * {@code instanceKind}＝PROJECTION 的組合，模擬之後加了 block entity 同步）；旁觀 FAIL；創造模式的結果與 M8 相同（以獨立寫下的 M8 對照表核對）。GameTest 的 fake 玩家只走
 * server，真 client 的生存挖掘由 H08 驗。M9 改輕量驗證（使用者 2026-12-11）之後不再加原始碼正則守門，plan 的兩個守門方法取消。
 */
class M9ClientAttackTest {
    /** 非創造、非旁觀：三種方塊不論 client 端看到什麼 Controller 資料都 PASS；不是三種方塊也 PASS。 */
    @Test
    void nonCreativeAlwaysPassEvenWithSyncedControllerData() {
        List<Executable> checks = new ArrayList<>();
        for (var target : ClientTarget.values()) for (boolean chamber : new boolean[] {false, true}) for (var kind : ChamberInstanceKind.values()) {
            var result = ChamberMaintenanceInteraction.clientAttack(false, false, target, chamber, kind);
            checks.add(() -> assertEquals(ActionResult.PASS, result, "非創造、" + target + "、chamberUuid=" + chamber + "、" + kind + "：一律 PASS"));
        }
        assertAll(checks);
    }

    /** 旁觀：三種方塊 FAIL（原版 client 對旁觀在呼叫 callback 之前就限制挖掘）；不是三種方塊照原版 PASS。 */
    @Test
    void spectatorFails() {
        List<Executable> checks = new ArrayList<>();
        for (var target : ClientTarget.values()) for (boolean chamber : new boolean[] {false, true}) for (var kind : ChamberInstanceKind.values()) {
            var expected = target == ClientTarget.OTHER ? ActionResult.PASS : ActionResult.FAIL;
            var result = ChamberMaintenanceInteraction.clientAttack(false, true, target, chamber, kind);
            checks.add(() -> assertEquals(expected, result, "旁觀、" + target + "、chamberUuid=" + chamber + "、" + kind));
        }
        assertAll(checks);
    }

    /** 創造模式：與 M8 相同（M8 的 client 分支：Controller 帶 chamber UUID 或不是 ORIGIN 時 SUCCESS，其他 PASS；不是 Controller 一律 PASS）。 */
    @Test
    void creativeUnchanged() {
        List<Executable> checks = new ArrayList<>();
        for (var target : ClientTarget.values()) for (boolean chamber : new boolean[] {false, true}) for (var kind : ChamberInstanceKind.values()) {
            var expected = target == ClientTarget.CONTROLLER && (chamber || kind != ChamberInstanceKind.ORIGIN) ? ActionResult.SUCCESS : ActionResult.PASS;
            var result = ChamberMaintenanceInteraction.clientAttack(true, false, target, chamber, kind);
            checks.add(() -> assertEquals(expected, result, "創造模式、" + target + "、chamberUuid=" + chamber + "、" + kind + "：與 M8 相同"));
        }
        assertAll(checks);
    }
}
