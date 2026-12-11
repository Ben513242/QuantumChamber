package dev.quantumchamber.chamber;

import dev.quantumchamber.registry.ModBlocks;
import java.util.Objects;
import net.minecraft.block.BlockState;
import net.minecraft.block.Blocks;
import net.minecraft.server.world.ServerWorld;

/**
 * M9 外殼的合金目標（spec 6.1.5、6.1.6、[D-35]；plan [P-6]）：燈條格的位置與每個外殼格的目標。供電協調器（原艙與投影的外殼轉換，{@link #convert}）與 collapse 的
 * {@code ProjectionWriter}（投影寫入的外殼目標，只用 {@link #target}）共用這一份（collapse 可以 import chamber，反過來不行）。
 * <ul>
 * <li>外殼格：7×7×7 的邊界扣掉門板 25 格（local x、y 1～5，z 0）與 Controller（local (3,6,0)），共 {@value #CELLS} 格（{@link #isShell}）。</li>
 * <li>燈條格：Controller 左右兩格 local (2,6,0)、(4,6,0)（{@link #isStrip}），目標是 {@code adaptive_alloy[strip=true]}；其餘外殼格是 {@code adaptive_alloy[strip=false]}。
 *     位置只由 local 座標決定，世界座標經 {@link ChamberGeometry#localToWorld} 隨朝向換算，所以四個朝向都是 Controller 沿門平面左右相鄰的兩格。</li>
 * <li>轉換（{@link #convert}）：只換目前是基岩的格、只改 {@code strip} 與目標不同的合金；其他格（空氣、別的方塊）、門板、Controller、interior 一律不碰，也不補缺格。
 *     全部在 {@link ChamberProtectionService#authorizedMutation} 內以 {@link DoorPanels#FLAGS} 寫（不通知鄰格、不做形狀更新：貼著外殼的 observer 不觸發）。
 *     {@code M9AppearanceWriteGuardTest} 守門：外殼轉換恰一處寫入、旗標是 chamber 端的常數，合金的 {@code strip} 只由 {@link #target} 給出；守門只掃 chamber package
 *     （collapse 的 {@code ProjectionWriter} 只用 {@link #target} 當寫入目標，不在這個守門內）。誰在什麼條件下轉換見
 *     {@code ChamberPowerCoordinator}（spec 6.1.5 的 (1)～(4)、6.1.6）。</li>
 * </ul>
 */
public final class ShellTargets {
    /** 一座艙的外殼格數。 */
    public static final int CELLS = 192;
    private static final int LAST = ChamberGeometry.OUTER_SIZE - 1;

    private ShellTargets() {}

    /** local (x, y, z) 是外殼格：邊界，而且不是門板、不是 Controller。座標不在 0～6 時丟 IllegalArgumentException（{@link ChamberGeometry#isShellCell}）。 */
    public static boolean isShell(int x, int y, int z) {
        if (!ChamberGeometry.isShellCell(x, y, z)) return false;
        if (z == 0 && x >= 1 && x <= LAST - 1 && y >= 1 && y <= LAST - 1) return false;
        var controller = ChamberGeometry.CONTROLLER_LOCAL_POS;
        return x != controller.getX() || y != controller.getY() || z != controller.getZ();
    }

    /** local (x, y, z) 是燈條格（Controller 左右兩格 local (2,6,0)、(4,6,0)；[Q28]、[D-35]）。 */
    public static boolean isStrip(int x, int y, int z) {
        return y == 6 && z == 0 && (x == 2 || x == 4);
    }

    /** 外殼格 local (x, y, z) 的合金目標：燈條格 {@code strip=true}，其餘 {@code strip=false}。不是外殼格時丟 IllegalArgumentException。 */
    public static BlockState target(int x, int y, int z) {
        if (!isShell(x, y, z)) throw new IllegalArgumentException("不是外殼格：(" + x + "," + y + "," + z + ")");
        return ModBlocks.ADAPTIVE_ALLOY.getDefaultState().with(AdaptiveAlloyBlock.STRIP, isStrip(x, y, z));
    }

    /** 外殼格 local (x, y, z) 目前的方塊 {@code current} 要不要轉：基岩，或是 {@code strip} 與目標不同的合金。其他方塊（含空氣）一律不轉。 */
    static boolean needsConversion(BlockState current, int x, int y, int z) {
        if (current.isOf(Blocks.BEDROCK)) return true;
        return current.isOf(ModBlocks.ADAPTIVE_ALLOY) && current.get(AdaptiveAlloyBlock.STRIP) != isStrip(x, y, z);
    }

    /**
     * 把 {@code frame} 這座艙的外殼轉成合金（見類別說明），回傳寫了幾格（0＝已經轉好）。呼叫端確認轉換的條件、bounds 已載入、結構有效之後，在 server thread 呼叫：bounds 已載入是
     * 呼叫端的保證，這個方法本身不檢查（讀寫的都是已載入的格，所以不會載入 chunk）。冪等；不寫 registry、journal、ledger。寫到一半丟出時已寫的格留著：外殼是基岩與合金混合，
     * 結構判定照樣有效（spec 6.1.3），下一次呼叫補完。
     */
    public static int convert(ServerWorld world, ChamberFrame frame) {
        Objects.requireNonNull(world, "world"); Objects.requireNonNull(frame, "frame");
        int[] written = {0};
        ChamberProtectionService.get().authorizedMutation(() -> {
            for (int x = 0; x <= LAST; x++) for (int y = 0; y <= LAST; y++) for (int z = 0; z <= LAST; z++) {
                if (!isShell(x, y, z)) continue;
                var pos = ChamberGeometry.localToWorld(frame, x, y, z);
                if (!needsConversion(world.getBlockState(pos), x, y, z)) continue;
                if (world.setBlockState(pos, target(x, y, z), DoorPanels.FLAGS)) written[0]++;
            }
        });
        return written[0];
    }
}
