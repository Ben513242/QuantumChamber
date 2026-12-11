package dev.quantumchamber.chamber;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.quantumchamber.chamber.ChamberSessionGateway.Presence;
import dev.quantumchamber.universe.DimensionRole;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * M9 生存挖掘的定義（spec 6.1.7「沒通電、沒在使用中」第 1～7 點、[D-36]；{@link SurvivalMining#permits}，純函式）：
 * <ul>
 * <li>{@link #registryAbsentOrUnhealthyDenies}：第 4 點，不沿用 {@code mayMutate} 在 registry 沒附掛時放行的行為。</li>
 * <li>{@link #powerNeighborhoodUnloadedDenies}：第 6 點，Controller 的供電鄰域未載入時拒絕，而且不讀紅石（不載入 chunk）。</li>
 * <li>{@link #definitionTableMatchesSpec}：研究稿二 7.2 的對照表逐列（以真的 {@code ChamberProtectionService}、{@code ChamberRegistry} 與協調器的 {@code reconcile} 造出每一列的
 *     狀態，再交給定義），加上第 6 點的紅石輸入、第 7 點的 {@code permitsRemoval}。</li>
 * </ul>
 * M9 改輕量驗證（使用者 2026-12-11）之後不再加原始碼正則守門：plan 的 {@code #controllerBreakOnlyViaDismantleOrigin} 取消，生存拆除的結果由 GameTest
 * （{@code m9_survival_dismantle_controller}、{@code m5_universe_m9_dismantle_makes_projection_dead_and_a9_minable}、{@code m5_universe_m9_other_end_trip_blocks_mining_and_dismantle}）驗。
 */
class M9SurvivalMiningRuleTest {
    private static final ChamberFrame FRAME = new ChamberFrame(new BlockPos(0, 70, 0), Direction.NORTH);
    private static final BlockPos SHELL = ChamberGeometry.localToWorld(FRAME, 0, 3, 3);
    private static final BlockPos ANCHOR = FRAME.controllerPos();

    /** 會記呼叫次數的 supplier。 */
    private static final class Probe implements BooleanSupplier {
        private final boolean value;
        int calls;

        Probe(boolean value) { this.value = value; }

        @Override public boolean getAsBoolean() {
            calls++;
            return value;
        }
    }

    /** 第 4 點：registry 沒附掛（或不健康）時，即使 {@code mayMutate} 為真（沒附掛時它放行）也挖不動；附掛而且健康時同樣的輸入挖得動（對照）。 */
    @Test
    void registryAbsentOrUnhealthyDenies() {
        assertAll(
                () -> assertFalse(SurvivalMining.permits(false, true, true, false, true, false, () -> true, () -> false, false, () -> true),
                        "registry 沒附掛：不在任何登記範圍、mayMutate 為真，仍挖不動"),
                () -> assertFalse(SurvivalMining.permits(false, true, true, false, true, false, () -> true, () -> false, true, () -> true),
                        "registry 沒附掛：控制器也挖不動"),
                () -> assertTrue(SurvivalMining.permits(false, true, true, true, true, false, () -> true, () -> false, false, () -> true),
                        "對照：registry 附掛而且健康時挖得動"));
    }

    /** 第 6 點：在已登記原艙的範圍內，Controller 的供電鄰域未載入時拒絕，而且不讀紅石；鄰域已載入、沒有紅石輸入時挖得動（對照）。 */
    @Test
    void powerNeighborhoodUnloadedDenies() {
        var redstone = new Probe(false);
        boolean unloaded = SurvivalMining.permits(false, true, true, true, true, true, () -> false, redstone, false, () -> true);
        var loadedRedstone = new Probe(false);
        boolean loaded = SurvivalMining.permits(false, true, true, true, true, true, () -> true, loadedRedstone, false, () -> true);
        assertAll(
                () -> assertFalse(unloaded, "供電鄰域未載入：視為不成立"),
                () -> assertEquals(0, redstone.calls, "供電鄰域未載入：不讀紅石（不載入 chunk）"),
                () -> assertTrue(loaded, "對照：鄰域已載入、沒有紅石輸入時挖得動"),
                () -> assertEquals(1, loadedRedstone.calls, "對照：鄰域已載入時讀一次紅石"));
    }

    /**
     * 研究稿二 7.2 的對照表（spec 6.1.7 的「對照」）逐列。每列以真的 registry 與保護服務造出狀態：協調器的結果經 {@code ChamberPowerCoordinator.reconcile}（presence 由測試給），之後
     * {@code completeReconciliation}（與 {@code refreshNow} 尾段相同），再以 {@code mayMutate} 與登記範圍交給 {@link SurvivalMining#permits}。另加第 6 點（紅石輸入）、
     * 第 7 點（挖控制器另要 {@code permitsRemoval}）與第 1～3 點（創造模式、不是三種方塊、非原版維度）。
     */
    @Test
    void definitionTableMatchesSpec() {
        List<Executable> checks = new ArrayList<>();
        // 未登記：可。
        var unregistered = Fixture.unregistered();
        checks.add(() -> assertTrue(unregistered.permitsShell(false), "未登記：可"));
        // registry POWERED、RETURNING、UNKNOWN：否。
        for (var power : List.of(ChamberPowerState.POWERED, ChamberPowerState.RETURNING, ChamberPowerState.UNKNOWN)) {
            var fixture = new Fixture(power, true);
            fixture.reconciled();
            checks.add(() -> assertFalse(fixture.permitsShell(false), "registry " + power + "：否"));
        }
        // OFF，但開服後還沒協調過：否。
        var unreconciled = new Fixture(ChamberPowerState.OFF, true);
        checks.add(() -> assertFalse(unreconciled.permitsShell(false), "OFF、還沒協調過：否"));
        // OFF，同艙另一端剛開始旅程（暫占撤銷核對）：否。
        var claimed = new Fixture(ChamberPowerState.OFF, true);
        claimed.reconciled();
        boolean beforeClaim = claimed.permitsShell(false);
        claimed.protection.revokeReconciliation(claimed.chamber);
        checks.add(() -> assertTrue(beforeClaim && !claimed.permitsShell(false), "OFF、同艙另一端暫占（撤銷核對）：否（暫占之前可）"));
        // presence 非 NONE（任何旅程列）：協調不寫 OFF → 否。
        for (var presence : List.of(Presence.BUSY, Presence.COLLAPSE, Presence.PASSAGE, Presence.ARMING, Presence.ACTIVE, Presence.RETURNING, Presence.UNKNOWN)) {
            var fixture = new Fixture(ChamberPowerState.OFF, true);
            fixture.reconciled();
            fixture.settle(presence, false, false);
            checks.add(() -> assertTrue(fixture.power() != ChamberPowerState.OFF && !fixture.permitsShell(false),
                    "presence " + presence + "：協調不寫 OFF（" + fixture.power() + "）→ 否"));
        }
        // 只剩已確認永久封存、已停用、實際斷電（M7 v1.6 D 的解除）：可（presence COLLAPSE 與 BUSY）。
        for (var presence : List.of(Presence.COLLAPSE, Presence.BUSY)) {
            var fixture = new Fixture(ChamberPowerState.RETURNING, false);
            fixture.settle(presence, false, true);
            checks.add(() -> assertTrue(fixture.power() == ChamberPowerState.OFF && fixture.permitsShell(false), "永久封存解除（" + presence + "）：可"));
        }
        // 停用、閒置、沒電：可。
        var idle = new Fixture(ChamberPowerState.POWERED, false);
        idle.settle(Presence.NONE, false, false);
        checks.add(() -> assertTrue(idle.power() == ChamberPowerState.OFF && idle.permitsShell(false), "停用、閒置、沒電：可"));
        // 第 6 點：OFF、已協調，但 Controller 有紅石輸入：否。
        var powered = new Fixture(ChamberPowerState.OFF, true);
        powered.reconciled();
        checks.add(() -> assertTrue(powered.permitsShell(false) && !powered.permitsShell(true), "OFF、已協調、Controller 有紅石輸入：否（沒有輸入時可）"));
        // 第 7 點：OFF、已協調，挖控制器另要 permitsRemoval。
        var controller = new Fixture(ChamberPowerState.OFF, true);
        controller.reconciled();
        checks.add(() -> assertTrue(controller.permitsController(true) && !controller.permitsController(false), "挖控制器：permitsRemoval 為假時否、為真時可"));
        // 第 1～3 點：創造模式、不是三種方塊、非原版維度：否（同樣是已協調的 OFF）。
        checks.add(() -> assertFalse(SurvivalMining.permits(true, true, true, true, true, false, () -> true, () -> false, false, () -> true), "創造模式不經這個定義"));
        checks.add(() -> assertFalse(SurvivalMining.permits(false, false, true, true, true, false, () -> true, () -> false, false, () -> true), "不是三種方塊（基岩維持原版）"));
        checks.add(() -> assertFalse(SurvivalMining.permits(false, true, false, true, true, false, () -> true, () -> false, false, () -> true), "非原版維度：投影艙一律挖不動"));
        assertAll(checks);
    }

    // ---- fixture ----

    /** 一座以 {@link #FRAME} 為範圍的原艙紀錄（或沒有紀錄）與附掛它的保護服務。 */
    private static final class Fixture {
        final ChamberRegistry registry = new ChamberRegistry();
        final ChamberProtectionService protection = new ChamberProtectionService();
        final UUID chamber = UUID.randomUUID();

        private Fixture() { protection.attach(registry); }

        Fixture(ChamberPowerState power, boolean enabled) {
            registry.putLoaded(new ChamberRecord(chamber, World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, ANCHOR, Direction.NORTH, ChamberInstanceKind.ORIGIN,
                    enabled, false, power));
            protection.attach(registry);
        }

        static Fixture unregistered() { return new Fixture(); }

        /** 協調器尾段的核對發布（{@code completeReconciliation}）：OFF 才算已核對。 */
        void reconciled() { protection.completeReconciliation(registry, chamber); }

        /** 以 {@code presence} 跑一次原艙的協調（{@code reconcile}），再發布核對結果。 */
        void settle(Presence presence, boolean powered, boolean sealedOnly) {
            ChamberPowerCoordinator.reconcile(registry, chamber, powered, ChamberState.INVALID, () -> { throw new AssertionError("沒電時不評估資格"); },
                    new Sessions(presence, sealedOnly));
            reconciled();
        }

        ChamberPowerState power() { return registry.records().get(chamber).powerState(); }

        /** 挖外殼格 {@link #SHELL}（原版維度、registry 附掛而且健康、供電鄰域已載入）。 */
        boolean permitsShell(boolean redstone) {
            return SurvivalMining.permits(false, true, true, true, mayMutate(SHELL), registry.findAt(DimensionRole.OVERWORLD, SHELL).isPresent(),
                    () -> true, () -> redstone, false, () -> true);
        }

        /** 挖控制器（錨點）：{@code removal} 是 {@code permitsRemoval}。 */
        boolean permitsController(boolean removal) {
            boolean registered = registry.findAt(DimensionRole.OVERWORLD, ANCHOR).filter(record -> record.anchorPos().equals(ANCHOR)).isPresent();
            return SurvivalMining.permits(false, true, true, true, mayMutate(ANCHOR), registry.findAt(DimensionRole.OVERWORLD, ANCHOR).isPresent(),
                    () -> true, () -> false, registered, () -> removal);
        }

        private boolean mayMutate(BlockPos pos) { return protection.mayMutate(World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, pos); }
    }

    /** {@code reconcile} 的 session 端：presence 固定；返還只在沒有旅程時成功；不會啟動。 */
    private record Sessions(Presence presence, boolean sealedOnly) implements ChamberPowerCoordinator.SessionActions {
        @Override public boolean activationBlocked() { return false; }
        @Override public boolean heldByStart() { return false; }
        @Override public void setHeldByStart(boolean held) { }
        @Override public boolean candidateRetryRequiresLow() { return false; }
        @Override public void clearCandidateRetryRequiresLow() { }
        @Override public boolean rearmRequiresPlayerClose() { return false; }
        @Override public boolean permanentlySealedOnly() { return sealedOnly; }
        @Override public ChamberSessionGateway.StartResult start(List<UUID> participants) { throw new AssertionError("沒電時不啟動"); }
        @Override public boolean returnToOrigin() { return presence == Presence.NONE; }
    }
}
