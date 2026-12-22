package dev.quantumchamber.chamber;

import static dev.quantumchamber.chamber.AdvancedChamberLayout.world;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.quantumchamber.universe.DimensionRole;
import java.util.UUID;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;
import org.junit.jupiter.api.Test;

/**
 * M10 V04（JUnit 部分）與 V05（spec 3.3、5.1～5.4）：登記等級的時機與結果、{@code setTier} 的索引與保護、重疊。讀世界的部分以注入的 {@link ChamberTierJudgment.WorldFacts}
 * 取代（「外框範圍沒載入」在 GameTest 構造不出來，plan 審查 I-2）。座標都以 NORTH 的 Controller 排在同一條 x 軸上：Controller 在 x＝c 的艙，本體是 x c−3..c+3、
 * 夾層到 c±4、外裝甲到 c±5（手算；格的歸屬另由 {@link AdvancedChamberLayout} 的手寫規則產生）。
 * 防的風險：等級錯（時機不對、沒載入就降級、撞到鄰艙仍判 11）、壞檔（逐欄重建時等級被重設）、保護殘留或沒跟上、投影互相覆寫（外框範圍重疊）。
 */
class M10ChamberTierJudgmentTest {
    private static final ChamberFrame ORIGIN = frameAt(0);

    // ---------------------------------------------------------------- V04：第一次登記

    @Test
    void firstRegistrationIsAdvancedWhenArmorIsCompleteAndBodyValid() {
        var registry = new ChamberRegistry();
        var probe = new WorldFacts();

        var registration = register(registry, ORIGIN, probe);

        assertEquals(ChamberRegistrationResult.Status.CREATED, registration.result().status());
        UUID uuid = registration.result().chamberUuid();
        assertEquals(ChamberTier.ADVANCED, registry.records().get(uuid).tier(), "第一次登記判 11");
        assertTrue(registration.outcome().judged() && registration.outcome().tier() == ChamberTier.ADVANCED && registration.outcome().convertsArmor(),
                "判成 11、外裝甲有基岩：同一次刷新轉外裝甲");
        assertEquals(uuid, registry.findAt(DimensionRole.OVERWORLD, world(ORIGIN, -2, 3, 3)).orElseThrow().chamberUuid(), "外裝甲是擁有格");
        // 空間索引以 chunk 為單位：正面裝甲框 local (−1,3,−2)＝(4,67,−2) 在 chunk (0,−1)，本體只在 chunk z＝0。索引若只加本體範圍，這格就找不到（規格席 I-1）。
        assertEquals(uuid, registry.findAt(DimensionRole.OVERWORLD, world(ORIGIN, -1, 3, -2)).orElseThrow().chamberUuid(), "本體 chunk 以外的外裝甲也是擁有格");
        assertEquals(uuid, registry.findAt(DimensionRole.OVERWORLD, world(ORIGIN, 3, 3, 3)).orElseThrow().chamberUuid(), "本體是擁有格");
        assertTrue(registry.findAt(DimensionRole.OVERWORLD, world(ORIGIN, -1, 3, 3)).isEmpty(), "夾層不是擁有格");
        assertTrue(registry.findAt(DimensionRole.OVERWORLD, world(ORIGIN, 3, 3, -1)).isEmpty(), "門前通道不是擁有格");
    }

    @Test
    void firstRegistrationWithUnloadedOuterBoundsIsStandardWithoutReadingArmor() {
        var registry = new ChamberRegistry();
        var probe = new WorldFacts();
        probe.loaded = false;

        var registration = register(registry, ORIGIN, probe);

        assertEquals(ChamberRegistrationResult.Status.CREATED, registration.result().status());
        assertEquals(ChamberTier.STANDARD, registry.records().get(registration.result().chamberUuid()).tier(), "外框範圍沒載入：第一次登記是 7");
        assertFalse(registration.outcome().judged() || registration.outcome().convertsArmor(), "沒有判定、不轉外裝甲");
        assertEquals(0, probe.armorReads + probe.bodyReads, "沒載入時不讀外裝甲與本體");
    }

    @Test
    void firstRegistrationWithIncompleteArmorOrInvalidBodyIsStandard() {
        var incomplete = new WorldFacts();
        incomplete.complete = false;
        var registry = new ChamberRegistry();
        var registration = register(registry, ORIGIN, incomplete);
        assertEquals(ChamberTier.STANDARD, registry.records().get(registration.result().chamberUuid()).tier(), "外裝甲不成立：7");
        assertTrue(registration.outcome().judged() && !registration.outcome().convertsArmor(), "有判定（7），不轉外裝甲");
        assertEquals(0, incomplete.bodyReads, "外裝甲不成立就不再讀本體");

        var invalid = new WorldFacts();
        invalid.valid = false;
        var other = new ChamberRegistry();
        UUID invalidBody = register(other, ORIGIN, invalid).result().chamberUuid();
        assertEquals(ChamberTier.STANDARD, other.records().get(invalidBody).tier(), "本體 validate 無效：7");
    }

    /**
     * V04「11 外框範圍撞鄰艙判 7」，也是 P2 審查 M-1 的情境：鄰艙（7×7×7）和本艙的本體只隔 1 格，鄰艙的外殼正好在本艙外裝甲的位置上。本艙以 11 登記會撞到，所以改用 7
     * 登記、不轉外裝甲（鄰艙的外殼不會被當成外裝甲改寫）。7 也撞到時才回 OVERLAP（現行行為）。
     */
    @Test
    void firstRegistrationFallsBackToStandardWhenAdvancedBoundsOverlapANeighbor() {
        var registry = new ChamberRegistry();
        UUID neighbor = registry.registerOrigin(World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, frameAt(8)).chamberUuid();
        assertEquals(neighbor, registry.findAt(DimensionRole.OVERWORLD, world(ORIGIN, -2, 3, 3)).orElseThrow().chamberUuid(),
                "前提：鄰艙的外殼在本艙外裝甲的位置（local (−2,3,3)，x＝5）");

        var registration = register(registry, ORIGIN, new WorldFacts());

        assertEquals(ChamberRegistrationResult.Status.CREATED, registration.result().status(), "高階艙不會因 11 重疊而不能用");
        assertEquals(ChamberTier.STANDARD, registry.records().get(registration.result().chamberUuid()).tier(), "11 撞到鄰艙：改用 7 登記");
        assertTrue(registration.outcome().judged() && registration.outcome().tier() == ChamberTier.STANDARD && !registration.outcome().convertsArmor(),
                "判成 7、不轉外裝甲（M-1：鄰艙外殼不被改寫）");

        var blocked = new ChamberRegistry();
        UUID body = blocked.registerOrigin(World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, frameAt(6)).chamberUuid();
        var overlap = register(blocked, ORIGIN, new WorldFacts());
        assertEquals(ChamberRegistrationResult.Status.OVERLAP, overlap.result().status(), "7 也撞到時照現行回 OVERLAP");
        assertEquals(body, overlap.result().chamberUuid());
        assertEquals(1, blocked.records().size(), "OVERLAP 不寫任何東西");
    }

    // ---------------------------------------------------------------- V04：已登記的艙

    @Test
    void poweredRecordIsNotRejudgedEvenIfArmorIsNowComplete() {
        var registry = new ChamberRegistry();
        UUID uuid = standard(registry, ORIGIN, ChamberPowerState.POWERED);
        var probe = new WorldFacts();

        var outcome = ChamberTierJudgment.refresh(registry, uuid, true, probe);

        assertFalse(outcome.judged() || outcome.convertsArmor(), "POWERED 期間不判定（通電中補外裝甲維持 7）");
        assertEquals(ChamberTier.STANDARD, outcome.tier());
        assertEquals(ChamberTier.STANDARD, registry.records().get(uuid).tier());
        assertEquals(0, probe.reads(), "POWERED 期間不讀世界");
    }

    @Test
    void unpoweredRefreshIsNotJudged() {
        for (ChamberPowerState recorded : ChamberPowerState.values()) {
            var registry = new ChamberRegistry();
            UUID uuid = standard(registry, ORIGIN, recorded);
            var probe = new WorldFacts();
            assertFalse(ChamberTierJudgment.refresh(registry, uuid, false, probe).judged(), recorded + "：這次沒電不判定");
            assertEquals(0, probe.reads());
        }
    }

    @Test
    void everyNonPoweredStateTurningPoweredIsJudged() {
        for (ChamberPowerState recorded : new ChamberPowerState[] {ChamberPowerState.OFF, ChamberPowerState.UNKNOWN, ChamberPowerState.RETURNING}) {
            var registry = new ChamberRegistry();
            UUID uuid = standard(registry, ORIGIN, recorded);

            var outcome = ChamberTierJudgment.refresh(registry, uuid, true, new WorldFacts());

            assertTrue(outcome.judged() && outcome.tier() == ChamberTier.ADVANCED && outcome.convertsArmor(), recorded + " 接上電：判定、升成 11");
            assertEquals(ChamberTier.ADVANCED, registry.records().get(uuid).tier());
            assertEquals(recorded, registry.records().get(uuid).powerState(), "判定不改電位（電位交給 reconcile）");
        }
        assertTrue(ChamberTierJudgment.due(ChamberPowerState.RETURNING, true), "RETURNING 接上電直接轉 POWERED，所以也要判（窄審 N-I1）");
        assertFalse(ChamberTierJudgment.due(ChamberPowerState.POWERED, true));
    }

    @Test
    void offThenPoweredDowngradesWhenArmorIsBroken() {
        var registry = new ChamberRegistry();
        UUID uuid = advanced(registry, ORIGIN, ChamberPowerState.OFF);
        var broken = new WorldFacts();
        broken.complete = false;

        var outcome = ChamberTierJudgment.refresh(registry, uuid, true, broken);

        assertTrue(outcome.judged() && outcome.tier() == ChamberTier.STANDARD && !outcome.convertsArmor(), "斷電、拆一格外裝甲、通電：判 7");
        assertEquals(ChamberTier.STANDARD, registry.records().get(uuid).tier());
        assertTrue(registry.findAt(DimensionRole.OVERWORLD, world(ORIGIN, -2, 3, 3)).isEmpty(), "降級之後外裝甲不再是擁有格");
    }

    @Test
    void unloadedOuterBoundsKeepTheRegisteredTier() {
        for (ChamberTier registered : ChamberTier.values()) {
            var registry = new ChamberRegistry();
            UUID uuid = registered == ChamberTier.ADVANCED ? advanced(registry, ORIGIN, ChamberPowerState.OFF) : standard(registry, ORIGIN, ChamberPowerState.OFF);
            var probe = new WorldFacts();
            probe.loaded = false;
            probe.complete = registered == ChamberTier.STANDARD;

            var outcome = ChamberTierJudgment.refresh(registry, uuid, true, probe);

            assertFalse(outcome.judged() || outcome.convertsArmor(), registered + "：外框範圍沒載入，這次不判定");
            assertEquals(registered, outcome.tier());
            assertEquals(registered, registry.records().get(uuid).tier(), registered + "：維持原等級（不因 chunk 載入順序降級）");
            assertEquals(0, probe.armorReads + probe.bodyReads, "沒載入時不讀外裝甲與本體");
        }
    }

    @Test
    void sameTierIsNotWrittenAndChangedTierMarksDirty() {
        var state = new ChamberRegistryState();
        var registry = state.registry();
        UUID uuid = advanced(registry, ORIGIN, ChamberPowerState.OFF);
        state.setDirty(false);

        var same = ChamberTierJudgment.refresh(registry, uuid, true, new WorldFacts());

        assertTrue(same.judged() && same.tier() == ChamberTier.ADVANCED);
        assertFalse(state.isDirty(), "值和紀錄相同時不做事、不 markDirty");
        var broken = new WorldFacts();
        broken.complete = false;
        ChamberTierJudgment.refresh(registry, uuid, true, broken);
        assertTrue(state.isDirty(), "等級改變時 markDirty");
    }

    @Test
    void setEnabledAndSetPowerStateKeepTheTier() {
        var registry = new ChamberRegistry();
        UUID uuid = advanced(registry, ORIGIN, ChamberPowerState.OFF);
        var lifecycle = new ChamberLifecycleService(registry);

        assertTrue(registry.setPowerState(uuid, ChamberPowerState.POWERED));
        assertEquals(ChamberTier.ADVANCED, registry.records().get(uuid).tier(), "setPowerState 保留等級");
        assertTrue(lifecycle.setEnabled(uuid, false));
        assertEquals(ChamberTier.ADVANCED, registry.records().get(uuid).tier(), "停用保留等級");
        assertTrue(lifecycle.setEnabled(uuid, true));
        assertEquals(ChamberTier.ADVANCED, registry.records().get(uuid).tier(), "啟用保留等級");
        assertEquals(uuid, registry.findAt(DimensionRole.OVERWORLD, world(ORIGIN, -2, 3, 3)).orElseThrow().chamberUuid(), "索引仍是外框範圍");
    }

    /** V04「保護跟著 setTier 更新」：升成 11 之後外裝甲格的 {@code mayMutate} 為否；降成 7 之後同一格放行；鄰艙可以在讓出的外框範圍內登記。 */
    @Test
    void protectionAndNeighborRoomFollowTheTier() {
        var registry = new ChamberRegistry();
        UUID uuid = standard(registry, ORIGIN, ChamberPowerState.OFF);
        var protection = new ChamberProtectionService();
        protection.attach(registry);
        BlockPos armor = world(ORIGIN, -2, 3, 3);
        // 正面裝甲框 (4,67,−2) 在 chunk (0,−1)，不在本體的 chunk 裡：索引沒以 11 的外框範圍加入時，只有這格會漏掉保護（規格席 I-1）。
        BlockPos farArmor = world(ORIGIN, -1, 3, -2);
        BlockPos interlayer = world(ORIGIN, -1, 3, 3);
        BlockPos shell = world(ORIGIN, 0, 3, 3);

        assertTrue(mayMutate(protection, farArmor), "前提：tier 7 不擁有外裝甲");
        assertTrue(ChamberTierJudgment.refresh(registry, uuid, true, new WorldFacts()).tier() == ChamberTier.ADVANCED, "前提：升成 11");
        registry.setPowerState(uuid, ChamberPowerState.POWERED);
        assertFalse(mayMutate(protection, armor), "升成 11 之後外裝甲受保護");
        assertFalse(mayMutate(protection, farArmor), "升成 11 之後，本體 chunk 以外的外裝甲也受保護");
        assertTrue(mayMutate(protection, interlayer), "夾層照常放行");
        assertFalse(mayMutate(protection, shell), "本體照舊受保護");
        var blocked = registry.registerOrigin(World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, frameAt(8));
        assertEquals(ChamberRegistrationResult.Status.OVERLAP, blocked.status(), "鄰艙蓋不進 11 的外框範圍");

        registry.setPowerState(uuid, ChamberPowerState.OFF);
        var broken = new WorldFacts();
        broken.complete = false;
        assertTrue(ChamberTierJudgment.refresh(registry, uuid, true, broken).tier() == ChamberTier.STANDARD, "前提：降成 7");
        registry.setPowerState(uuid, ChamberPowerState.POWERED);
        assertTrue(mayMutate(protection, armor), "降成 7 之後同一格放行（保護沒有殘留）");
        assertTrue(mayMutate(protection, farArmor), "降成 7 之後，本體 chunk 以外的外裝甲也放行");
        assertFalse(mayMutate(protection, shell), "本體照舊受保護");
        var neighbor = registry.registerOrigin(World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, frameAt(8));
        assertEquals(ChamberRegistrationResult.Status.CREATED, neighbor.status(), "鄰艙可以在讓出的外框範圍內登記");

        registry.setPowerState(uuid, ChamberPowerState.OFF);
        var again = ChamberTierJudgment.refresh(registry, uuid, true, new WorldFacts());
        assertTrue(again.judged() && again.tier() == ChamberTier.STANDARD && !again.convertsArmor(), "外裝甲補回之後再通電，但 11 撞到鄰艙：判 7、不轉");
        assertEquals(ChamberTier.STANDARD, registry.records().get(uuid).tier());
    }

    // ---------------------------------------------------------------- V05：重疊

    /** V05：7×7×7 蓋進高階艙的夾層（或外裝甲那一層）時登記回 OVERLAP；完全在外框範圍外才可以。 */
    @Test
    void standardChamberCannotBeBuiltIntoAdvancedInterlayerOrArmor() {
        var registry = new ChamberRegistry();
        UUID advanced = advanced(registry, ORIGIN, ChamberPowerState.POWERED);

        var intoInterlayer = registry.registerOrigin(World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, frameAt(7));
        var intoArmor = registry.registerOrigin(World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, frameAt(8));

        assertEquals(ChamberRegistrationResult.Status.OVERLAP, intoInterlayer.status(), "本體外殼落在高階艙夾層（x＝4）");
        assertEquals(advanced, intoInterlayer.chamberUuid());
        assertEquals(ChamberRegistrationResult.Status.OVERLAP, intoArmor.status(), "本體外殼落在高階艙外裝甲那一層（x＝5）");
        assertEquals(ChamberRegistrationResult.Status.CREATED,
                registry.registerOrigin(World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, frameAt(9)).status(), "完全在外框範圍外（x≥6）可以登記");
        assertEquals(ChamberRegistrationResult.Status.CREATED,
                registry.registerOrigin(World.NETHER.getValue(), DimensionRole.NETHER, frameAt(7)).status(), "不同 role 不算重疊");
    }

    /** V05：兩座高階艙外框範圍相接（不重疊）可以各自是 11；再靠近 1 格，後登記的那座改用 7（各自用自己的外框範圍）。 */
    @Test
    void touchingAdvancedOuterBoundsMayBothBeAdvanced() {
        var registry = new ChamberRegistry();
        var first = register(registry, ORIGIN, new WorldFacts());
        var touching = register(registry, frameAt(11), new WorldFacts());

        assertEquals(ChamberRegistrationResult.Status.CREATED, touching.result().status());
        assertEquals(ChamberTier.ADVANCED, registry.records().get(first.result().chamberUuid()).tier());
        assertEquals(ChamberTier.ADVANCED, registry.records().get(touching.result().chamberUuid()).tier(), "外框範圍相接（x＝5 與 x＝6）：兩座都是 11");

        var closer = new ChamberRegistry();
        register(closer, ORIGIN, new WorldFacts());
        var shared = register(closer, frameAt(10), new WorldFacts());
        assertEquals(ChamberRegistrationResult.Status.CREATED, shared.result().status());
        assertEquals(ChamberTier.STANDARD, closer.records().get(shared.result().chamberUuid()).tier(), "外框範圍重疊 1 層（x＝5）：後登記的那座是 7");
    }

    // ---------------------------------------------------------------- 1.3.3 S17：接手控制器已不在的舊紀錄

    /** 舊紀錄可以接手時，不論它擋住的是 7 的本體，或只擋住 11 的外框範圍，新艙都照判定的等級登記，舊紀錄移除。 */
    @Test
    void abandonedRecordYieldsToTheNewChamberAtBothTiers() {
        var registry = new ChamberRegistry();
        UUID outer = standard(registry, frameAt(8), ChamberPowerState.POWERED);
        var advanced = register(registry, ORIGIN, new WorldFacts(), id -> id.equals(outer) && registry.removeOrigin(id));
        assertEquals(ChamberRegistrationResult.Status.CREATED, advanced.result().status());
        assertEquals(java.util.Set.of(advanced.result().chamberUuid()), registry.records().keySet(), "舊紀錄移除");
        assertEquals(ChamberTier.ADVANCED, registry.records().get(advanced.result().chamberUuid()).tier(), "舊紀錄只擋住 11 的外框範圍：仍登記成 11");

        var facts = new WorldFacts();
        facts.complete = false;
        var other = new ChamberRegistry();
        UUID body = standard(other, frameAt(1), ChamberPowerState.POWERED);
        var standard = register(other, ORIGIN, facts, id -> id.equals(body) && other.removeOrigin(id));
        assertEquals(ChamberRegistrationResult.Status.CREATED, standard.result().status());
        assertEquals(java.util.Set.of(standard.result().chamberUuid()), other.records().keySet());
    }

    /** 同時撞到一筆可以接手的舊紀錄和一座真的鄰艙：照舊回 OVERLAP，鄰艙不受影響。 */
    @Test
    void aLiveNeighborStillBlocksTheRegistration() {
        var registry = new ChamberRegistry();
        UUID abandoned = standard(registry, frameAt(-6), ChamberPowerState.POWERED);
        UUID neighbor = standard(registry, frameAt(6), ChamberPowerState.POWERED);

        var registration = register(registry, ORIGIN, new WorldFacts(), id -> id.equals(abandoned) && registry.removeOrigin(id));

        assertEquals(ChamberRegistrationResult.Status.OVERLAP, registration.result().status());
        assertTrue(registry.records().containsKey(neighbor));
    }

    // ---------------------------------------------------------------- 共用

    /** NORTH、Controller 在 (x, 70, 0) 的艙：本體 x−3..x+3。 */
    private static ChamberFrame frameAt(int x) {
        return new ChamberFrame(new BlockPos(x, 70, 0), Direction.NORTH);
    }

    private static ChamberTierJudgment.Registration register(ChamberRegistry registry, ChamberFrame frame, WorldFacts probe) {
        return register(registry, frame, probe, other -> false);
    }

    private static ChamberTierJudgment.Registration register(ChamberRegistry registry, ChamberFrame frame, WorldFacts probe,
            java.util.function.Predicate<UUID> reclaim) {
        return ChamberTierJudgment.register(registry, World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, frame, probe, reclaim);
    }

    private static UUID standard(ChamberRegistry registry, ChamberFrame frame, ChamberPowerState power) {
        UUID uuid = registry.registerOrigin(World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, frame).chamberUuid();
        registry.setPowerState(uuid, power);
        return uuid;
    }

    private static UUID advanced(ChamberRegistry registry, ChamberFrame frame, ChamberPowerState power) {
        UUID uuid = registry.registerOrigin(World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, frame, ChamberTier.ADVANCED).chamberUuid();
        registry.setPowerState(uuid, power);
        return uuid;
    }

    private static boolean mayMutate(ChamberProtectionService protection, BlockPos pos) {
        return protection.mayMutate(World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, pos);
    }

    /** 注入的世界事實：預設是外框範圍已載入、外裝甲成立而且有基岩、本體有效；記下每一項被讀了幾次。 */
    private static final class WorldFacts implements ChamberTierJudgment.WorldFacts {
        boolean loaded = true;
        boolean complete = true;
        boolean valid = true;
        int loadedReads, armorReads, bodyReads;

        @Override public boolean advancedBoundsLoaded() { loadedReads++; return loaded; }
        @Override public ArmorJudgment armor() { armorReads++; return new ArmorJudgment(complete, true); }
        @Override public boolean bodyValid() { bodyReads++; return valid; }

        int reads() { return loadedReads + armorReads + bodyReads; }
    }
}
