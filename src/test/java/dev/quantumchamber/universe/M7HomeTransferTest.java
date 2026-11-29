package dev.quantumchamber.universe;

import static dev.quantumchamber.universe.UniverseTransferAuthority.Decision.ALLOW;
import static dev.quantumchamber.universe.UniverseTransferAuthority.Decision.POST_MOVE_VERIFICATION_FAILED;
import static dev.quantumchamber.universe.UniverseTransferAuthority.Decision.REJECT_SERVER_THREAD;
import static dev.quantumchamber.universe.UniverseTransferAuthority.Decision.REJECT_SOURCE_NON_FINITE;
import static dev.quantumchamber.universe.UniverseTransferAuthority.Decision.REJECT_TARGET_IDENTITY;
import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.quantumchamber.universe.HomeTransferResult.Outcome;
import dev.quantumchamber.universe.UniverseTransferResult.MoveEvidence;
import dev.quantumchamber.universe.UniverseTransferResult.NativeOutcome;
import dev.quantumchamber.universe.UniverseTransferResult.Observation;
import dev.quantumchamber.universe.UniverseTransferResult.RollbackEvidence;
import dev.quantumchamber.universe.UniverseTransferResult.RollbackOutcome;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * M7 T6-1（spec §8 :214–218、plan :342、:345、:353；T6 設計稿 6.1、13 節 T6-1）：canonical 原艙傳送的窄 typed 結果與 target 身分。
 * <ul>
 * <li>{@link HomeTransferResult} 的四個 outcome 沿 {@link UniverseTransferResult} 的證據不變式，成功值只換成 canonical target 身分（沒有 catalog receipt）。</li>
 * <li>{@link CanonicalHomeTarget.Identity} 不能讓 canonical OVERWORLD 冒充 Entry，也不能捏造 UniverseId。</li>
 * <li>{@link CatalogUniverseTarget#resolve} 是舊 {@code moveToUniverse} 的 descriptor 核對，搬移之後逐字保留拒絕條件與文字。</li>
 * </ul>
 * 真正的原生移動、A 方塊與 catalog 類 hash 不變，由 testmod 的 {@code M7HomePassageGameTests} 以 live server 見證；這裡只核純值的契約。
 */
class M7HomeTransferTest {
    private static final UUID PLAYER = UUID.fromString("00000000-0000-4000-8000-0000000006a1");
    private static final UUID CHAMBER = UUID.fromString("00000000-0000-4000-8000-0000000006c1");
    private static final UniverseId ENTRY_UNIVERSE = UniverseId.of(UUID.fromString("00000000-0000-4000-8000-0000000006b1"));
    private static final UniverseId OTHER_UNIVERSE = UniverseId.of(UUID.fromString("00000000-0000-4000-8000-0000000006b2"));
    private static final RegistryKey<World> ENTRY = UniverseKeys.world(ENTRY_UNIVERSE, DimensionRole.OVERWORLD);
    private static final Vec3d POSITION = new Vec3d(10.5, 65, 4.25);
    private static final Vec3d VELOCITY = new Vec3d(0.125, 0.03125, -0.0625);
    private static final float YAW = 37.5f;
    private static final float PITCH = -12.5f;
    /** 跨越時的來源：玩家在 Entry（B）的 pose。 */
    private static final UniverseTransferPoint SOURCE = new UniverseTransferPoint(ENTRY, POSITION, VELOCITY, YAW, PITCH);
    private static final CanonicalHomeTarget.Identity IDENTITY =
            new CanonicalHomeTarget.Identity(CHAMBER, new BlockPos(7, 7, 3), Direction.NORTH, ENTRY, ENTRY_UNIVERSE);

    /**
     * plan :345 RED：canonical home 不經 catalog。成功值只帶 canonical target 身分，型別上沒有 receipt、descriptor、catalog record 或原艙／journal 的寫入端；
     * 落點必須是 canonical OVERWORLD，來源必須是 target 記的 exact Entry。舊的 catalog receipt 無法描述 canonical home（只靠既有 catalog route 一定要捏造 UniverseId）。
     */
    @Test
    void canonicalHomeNeverCreatesCatalogOrWritesRoot() throws Exception {
        var home = at(World.OVERWORLD);
        var catalogWorld = UniverseKeys.world(OTHER_UNIVERSE, DimensionRole.OVERWORLD);
        var moveToHome = UniverseTransferService.class.getMethod("moveToHome", ServerPlayerEntity.class, CanonicalHomeTarget.class, TransferSafety.class);
        assertAll(
                () -> assertEquals(HomeTransferResult.class, moveToHome.getReturnType(), "moveToHome 回 HOME 的窄 typed 結果，不是舊的 catalog 結果"),
                () -> assertCatalogAndRootFree(HomeTransferResult.class),
                () -> assertCatalogAndRootFree(CanonicalHomeTarget.class),
                () -> assertCatalogAndRootFree(CanonicalHomeTarget.Identity.class),
                () -> assertThrows(NoSuchMethodException.class, () -> HomeTransferResult.class.getMethod("receipt"), "HOME 結果沒有 catalog receipt"),
                () -> {
                    var result = moved(home);
                    assertSame(IDENTITY, result.target(), "MOVED 帶 canonical target 身分");
                    assertEquals(World.OVERWORLD, result.actual().worldKey(), "落點是 canonical OVERWORLD");
                },
                () -> assertThrows(IllegalArgumentException.class, () -> moved(at(catalogWorld)), "落在 catalog 宇宙不是 canonical home"),
                () -> assertThrows(IllegalArgumentException.class, () -> moved(at(ENTRY)), "仍在 Entry（B）不是 MOVED"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> moved(new UniverseTransferPoint(catalogWorld, POSITION, VELOCITY, YAW, PITCH), home, noRollback(home), IDENTITY),
                        "source 必須是 target 記的 exact Entry"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new CanonicalHomeTarget.Identity(CHAMBER, BlockPos.ORIGIN, Direction.NORTH, World.OVERWORLD, ENTRY_UNIVERSE),
                        "canonical OVERWORLD 不能冒充 Entry"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new CanonicalHomeTarget.Identity(CHAMBER, BlockPos.ORIGIN, Direction.NORTH, ENTRY, OTHER_UNIVERSE),
                        "Entry key 與 UniverseId 不一致（不能捏造 UniverseId）"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new CanonicalHomeTarget.Identity(CHAMBER, BlockPos.ORIGIN, Direction.UP, ENTRY, ENTRY_UNIVERSE), "朝向必須水平"),
                () -> assertThrows(IllegalArgumentException.class, () -> new UniverseTransferReceipt(PLAYER, ENTRY_UNIVERSE, SOURCE,
                        new UniverseTransferPoint(World.OVERWORLD, POSITION, VELOCITY, YAW, PITCH), World.OVERWORLD, UUID.randomUUID(), UUID.randomUUID()),
                        "舊 catalog receipt 不能描述 canonical home"));
    }

    /**
     * plan :345 RED、spec §8 :218：FAILED_ROLLED_BACK 要有移動嘗試、回滾原生成功，而且實際觀測核回 source（不能拿預期 pose 補成成功）；
     * FAILED_RECOVERY_REQUIRED 保留移動與失敗／不可能回滾的實際觀測。非成功的舊結果轉成 HOME 結果時沿用同一份證據。
     */
    @Test
    void failedNativeRollbackNeedsActualObservation() {
        var backInEntry = at(ENTRY);
        var stillHome = at(World.OVERWORLD);
        var reportedFailure = moveOf(NativeOutcome.REPORTED_FAILURE, stillHome);
        var threw = moveOf(NativeOutcome.THREW, stillHome);
        var notAttempted = moveOf(NativeOutcome.NOT_ATTEMPTED, backInEntry);
        assertAll(
                () -> assertEquals(Outcome.FAILED_ROLLED_BACK,
                        failure(Outcome.FAILED_ROLLED_BACK, reportedFailure, rollbackOf(RollbackOutcome.SUCCEEDED, NativeOutcome.REPORTED_SUCCESS, backInEntry)).outcome(),
                        "實際回到 B 才是 rolled back"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> failure(Outcome.FAILED_ROLLED_BACK, reportedFailure, rollbackOf(RollbackOutcome.SUCCEEDED, NativeOutcome.REPORTED_SUCCESS, stillHome)),
                        "原生回報回滾成功但實際仍在 A：不能當成回滾成功"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> failure(Outcome.FAILED_ROLLED_BACK, reportedFailure, rollbackOf(RollbackOutcome.SUCCEEDED, NativeOutcome.REPORTED_SUCCESS,
                                observed(ENTRY, POSITION.add(0, 0.5, 0), VELOCITY, YAW, PITCH, true, true, true))),
                        "回到 B 但 pose 不同"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> failure(Outcome.FAILED_ROLLED_BACK, reportedFailure, rollbackOf(RollbackOutcome.SUCCEEDED, NativeOutcome.REPORTED_SUCCESS,
                                observed(ENTRY, POSITION, VELOCITY, YAW, PITCH, true, true, false))),
                        "回到 B 但 world entity 不是 exact"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> failure(Outcome.FAILED_ROLLED_BACK, reportedFailure, rollbackOf(RollbackOutcome.FAILED, NativeOutcome.REPORTED_SUCCESS, backInEntry)),
                        "回滾 FAILED 不是 rolled back"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> failure(Outcome.FAILED_ROLLED_BACK, notAttempted, rollbackOf(RollbackOutcome.SUCCEEDED, NativeOutcome.REPORTED_SUCCESS, backInEntry)),
                        "沒有移動嘗試不能 rolled back"),
                () -> {
                    var result = failure(Outcome.FAILED_RECOVERY_REQUIRED, reportedFailure, rollbackOf(RollbackOutcome.FAILED, NativeOutcome.REPORTED_FAILURE, stillHome));
                    assertSame(stillHome, result.move().actual(), "保留移動的實際觀測");
                    assertSame(stillHome, result.actual(), "保留回滾之後的實際觀測，不以預期 pose 補成成功");
                },
                () -> assertEquals(Outcome.FAILED_RECOVERY_REQUIRED,
                        failure(Outcome.FAILED_RECOVERY_REQUIRED, threw, rollbackOf(RollbackOutcome.SOURCE_UNSAFE, NativeOutcome.NOT_ATTEMPTED, stillHome)).outcome(),
                        "回滾不可能（來源不安全）也保留實際觀測"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> failure(Outcome.FAILED_RECOVERY_REQUIRED, reportedFailure, noRollback(stillHome)), "沒有回滾證據不能進 recovery required"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> failure(Outcome.FAILED_RECOVERY_REQUIRED, reportedFailure, rollbackOf(RollbackOutcome.SUCCEEDED, NativeOutcome.REPORTED_SUCCESS, backInEntry)),
                        "回滾成功就不是 recovery required"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> failure(Outcome.FAILED_RECOVERY_REQUIRED, notAttempted, rollbackOf(RollbackOutcome.FAILED, NativeOutcome.REPORTED_FAILURE, stillHome)),
                        "沒有移動嘗試不能 recovery required"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new HomeTransferResult(Outcome.FAILED_ROLLED_BACK, POST_MOVE_VERIFICATION_FAILED, SOURCE, reportedFailure,
                                rollbackOf(RollbackOutcome.SUCCEEDED, NativeOutcome.REPORTED_SUCCESS, backInEntry), IDENTITY, ""),
                        "只有 MOVED 帶 canonical target 身分"),
                () -> {
                    var legacy = new UniverseTransferResult(UniverseTransferResult.Outcome.FAILED_RECOVERY_REQUIRED, POST_MOVE_VERIFICATION_FAILED, SOURCE,
                            reportedFailure, rollbackOf(RollbackOutcome.FAILED, NativeOutcome.REPORTED_FAILURE, stillHome), null, "d");
                    var converted = HomeTransferResult.of(legacy);
                    assertEquals(Outcome.FAILED_RECOVERY_REQUIRED, converted.outcome());
                    assertSame(legacy.move(), converted.move(), "轉換沿用同一份移動證據");
                    assertSame(legacy.rollback(), converted.rollback(), "轉換沿用同一份回滾證據");
                    assertNull(converted.target());
                    assertEquals("d", converted.detail());
                },
                () -> assertThrows(IllegalArgumentException.class, () -> HomeTransferResult.of(catalogMoved()), "catalog 的 MOVED（帶 receipt）不能轉成 HOME 結果"));
    }

    /**
     * 設計稿 13 節 T6-1 的 mutation「postcheck 減一欄」的殺手：MOVED 的實際觀測必須逐欄與 canonical 落點相同（位置、速度、yaw、pitch、world key 與三個 exact 身分）。
     */
    @Test
    void homeMovedRequiresExactPostcheck() {
        var off = new LinkedHashMap<String, Observation>();
        off.put("x", observed(World.OVERWORLD, POSITION.add(1e-3, 0, 0), VELOCITY, YAW, PITCH, true, true, true));
        off.put("y", observed(World.OVERWORLD, POSITION.add(0, 1e-3, 0), VELOCITY, YAW, PITCH, true, true, true));
        off.put("z", observed(World.OVERWORLD, POSITION.add(0, 0, 1e-3), VELOCITY, YAW, PITCH, true, true, true));
        off.put("velocity.x", observed(World.OVERWORLD, POSITION, VELOCITY.add(1e-3, 0, 0), YAW, PITCH, true, true, true));
        off.put("velocity.y", observed(World.OVERWORLD, POSITION, VELOCITY.add(0, 1e-3, 0), YAW, PITCH, true, true, true));
        off.put("velocity.z", observed(World.OVERWORLD, POSITION, VELOCITY.add(0, 0, 1e-3), YAW, PITCH, true, true, true));
        off.put("yaw", observed(World.OVERWORLD, POSITION, VELOCITY, YAW + 0.01f, PITCH, true, true, true));
        off.put("pitch", observed(World.OVERWORLD, POSITION, VELOCITY, YAW, PITCH + 0.01f, true, true, true));
        off.put("world", observed(World.NETHER, POSITION, VELOCITY, YAW, PITCH, true, true, true));
        off.put("playerExact", observed(World.OVERWORLD, POSITION, VELOCITY, YAW, PITCH, false, true, true));
        off.put("worldExact", observed(World.OVERWORLD, POSITION, VELOCITY, YAW, PITCH, true, false, true));
        off.put("worldEntityExact", observed(World.OVERWORLD, POSITION, VELOCITY, YAW, PITCH, true, true, false));
        var checks = new ArrayList<Executable>();
        checks.add(() -> assertDoesNotThrow(() -> moved(at(World.OVERWORLD)), "exact 的 postcheck 通過"));
        checks.add(() -> assertDoesNotThrow(() -> moved(observed(World.OVERWORLD, POSITION, VELOCITY, YAW + 360, PITCH, true, true, true)), "yaw 只差整圈仍相同"));
        for (var entry : off.entrySet()) {
            checks.add(() -> assertThrows(IllegalArgumentException.class, () -> moved(entry.getValue()), "MOVED 的 postcheck 少了「" + entry.getKey() + "」"));
        }
        assertAll(checks);
    }

    /**
     * spec §8 :217–218 的四個 outcome（設計稿 13 節 T6-1 的 mutation「MOVED 允許帶 rollback」的殺手）：REJECTED_BEFORE_MOVE 無 native／rollback；
     * MOVED 有 target、原生成功、無 rollback；只有 off-thread 可省 source／觀測，非有限來源保 raw 觀測；RETURNED 不是 HOME outcome。
     */
    @Test
    void homeTransferResultEvidenceInvariants() {
        var home = at(World.OVERWORLD);
        var inEntry = at(ENTRY);
        var success = moveOf(NativeOutcome.REPORTED_SUCCESS, home);
        var nonFinite = observed(ENTRY, new Vec3d(Double.NaN, 65, 4.25), VELOCITY, YAW, PITCH, true, true, true);
        assertAll(
                () -> assertEquals(List.of("REJECTED_BEFORE_MOVE", "MOVED", "FAILED_ROLLED_BACK", "FAILED_RECOVERY_REQUIRED"),
                        Arrays.stream(Outcome.values()).map(Enum::name).toList(), "HOME outcome 恰為四種"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> moved(SOURCE, home, rollbackOf(RollbackOutcome.SUCCEEDED, NativeOutcome.REPORTED_SUCCESS, home), IDENTITY), "MOVED 不得帶回滾（回報成功）"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> moved(SOURCE, home, rollbackOf(RollbackOutcome.FAILED, NativeOutcome.REPORTED_FAILURE, home), IDENTITY), "MOVED 不得帶回滾（失敗）"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> moved(SOURCE, home, rollbackOf(RollbackOutcome.SOURCE_UNSAFE, NativeOutcome.NOT_ATTEMPTED, home), IDENTITY), "MOVED 不得帶略過的回滾"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new HomeTransferResult(Outcome.MOVED, ALLOW, SOURCE, moveOf(NativeOutcome.REPORTED_FAILURE, home), noRollback(home), IDENTITY, ""),
                        "MOVED 要原生回報成功"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new HomeTransferResult(Outcome.MOVED, ALLOW, SOURCE, moveOf(NativeOutcome.THREW, home), noRollback(home), IDENTITY, ""), "MOVED 不能是原生例外"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new HomeTransferResult(Outcome.MOVED, POST_MOVE_VERIFICATION_FAILED, SOURCE, success, noRollback(home), IDENTITY, ""), "MOVED 的 decision 是 ALLOW"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new HomeTransferResult(Outcome.MOVED, ALLOW, SOURCE, success, noRollback(home), null, ""), "MOVED 必須帶 target"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new HomeTransferResult(Outcome.REJECTED_BEFORE_MOVE, REJECT_TARGET_IDENTITY, SOURCE, moveOf(NativeOutcome.NOT_ATTEMPTED, inEntry),
                                noRollback(inEntry), IDENTITY, ""), "前置拒絕不帶 target"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new HomeTransferResult(Outcome.REJECTED_BEFORE_MOVE, REJECT_TARGET_IDENTITY, SOURCE, moveOf(NativeOutcome.REPORTED_FAILURE, inEntry),
                                noRollback(inEntry), null, ""), "前置拒絕不做 native move"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new HomeTransferResult(Outcome.REJECTED_BEFORE_MOVE, REJECT_TARGET_IDENTITY, SOURCE, moveOf(NativeOutcome.NOT_ATTEMPTED, inEntry),
                                rollbackOf(RollbackOutcome.FAILED, NativeOutcome.REPORTED_FAILURE, inEntry), null, ""), "前置拒絕不做 rollback"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new HomeTransferResult(Outcome.REJECTED_BEFORE_MOVE, ALLOW, SOURCE, moveOf(NativeOutcome.NOT_ATTEMPTED, inEntry),
                                noRollback(inEntry), null, ""), "前置拒絕的 decision 不是 ALLOW"),
                () -> assertDoesNotThrow(() -> new HomeTransferResult(Outcome.REJECTED_BEFORE_MOVE, REJECT_SERVER_THREAD, null,
                        moveOf(NativeOutcome.NOT_ATTEMPTED, null), noRollback(null), null, ""), "off-thread 才可沒有 source 與觀測"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new HomeTransferResult(Outcome.REJECTED_BEFORE_MOVE, REJECT_TARGET_IDENTITY, null, moveOf(NativeOutcome.NOT_ATTEMPTED, null),
                                noRollback(null), null, ""), "其他前置拒絕必有 source 與觀測"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new HomeTransferResult(Outcome.REJECTED_BEFORE_MOVE, REJECT_SERVER_THREAD, SOURCE, moveOf(NativeOutcome.NOT_ATTEMPTED, inEntry),
                                noRollback(inEntry), null, ""), "off-thread 拒絕不讀觀測"),
                () -> assertDoesNotThrow(() -> new HomeTransferResult(Outcome.REJECTED_BEFORE_MOVE, REJECT_SOURCE_NON_FINITE, null,
                        moveOf(NativeOutcome.NOT_ATTEMPTED, nonFinite), noRollback(nonFinite), null, ""), "非有限來源保 raw 觀測"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new HomeTransferResult(Outcome.REJECTED_BEFORE_MOVE, REJECT_SOURCE_NON_FINITE, null, moveOf(NativeOutcome.NOT_ATTEMPTED, inEntry),
                                noRollback(inEntry), null, ""), "非有限來源的觀測必須是非有限的 raw 值"),
                () -> {
                    var thread = HomeTransferResult.of(UniverseTransferService.preflight(false, () -> { throw new AssertionError("off-thread 不讀觀測"); }).rejectedResult());
                    assertEquals(Outcome.REJECTED_BEFORE_MOVE, thread.outcome());
                    assertEquals(REJECT_SERVER_THREAD, thread.decision());
                    assertNull(thread.source());
                    assertNull(thread.actual());
                },
                () -> {
                    var raw = HomeTransferResult.of(UniverseTransferService.preflight(true, () -> nonFinite).rejectedResult());
                    assertEquals(REJECT_SOURCE_NON_FINITE, raw.decision());
                    assertSame(nonFinite, raw.actual());
                },
                () -> assertThrows(IllegalArgumentException.class,
                        () -> HomeTransferResult.of(new UniverseTransferResult(UniverseTransferResult.Outcome.RETURNED, ALLOW, SOURCE,
                                moveOf(NativeOutcome.REPORTED_SUCCESS, inEntry), noRollback(inEntry), null, "")), "RETURNED 不是 HOME outcome"),
                () -> assertThrows(NullPointerException.class,
                        () -> new HomeTransferResult(null, ALLOW, SOURCE, success, noRollback(home), IDENTITY, ""), "outcome 不得為 null"));
    }

    /**
     * 舊 {@code moveToUniverse} 的 descriptor 核對搬進 {@link CatalogUniverseTarget#resolve}（T6-1 只加包裝、不重排）：接受與拒絕的條件、順序與拒絕文字都不變。
     * 設計稿 13 節 T6-1 的 mutation「{@code CatalogUniverseTarget} 拿掉 schema 核對」另由這裡具名殺（既有 M3／M5 測試沒有 descriptor 拒絕的案例）。
     */
    @Test
    void catalogUniverseTargetKeepsSchemaOneOverworldCheck() {
        var valid = descriptor(ENTRY, DimensionRole.OVERWORLD);
        String invalidUuid;
        try {
            UUID.fromString("not-a-uuid");
            invalidUuid = "UUID.fromString 沒有拒絕";
        } catch (IllegalArgumentException failure) {
            invalidUuid = failure.toString();
        }
        var invalidUuidDetail = invalidUuid;
        assertAll(
                () -> {
                    var resolution = CatalogUniverseTarget.resolve(valid);
                    assertEquals(new CatalogUniverseTarget(ENTRY_UNIVERSE, valid), resolution.target(), "schema 1 Overworld descriptor 解析出原 UniverseId");
                    assertEquals("", resolution.detail());
                },
                () -> assertRejected(descriptor(UniverseKeys.world(ENTRY_UNIVERSE, DimensionRole.NETHER), DimensionRole.NETHER), "不是 schema 1 Overworld descriptor"),
                () -> assertRejected(descriptor(ENTRY, DimensionRole.NETHER), "不是 schema 1 Overworld descriptor"),
                () -> assertRejected(descriptor(key("quantumchamber", "universe/" + ENTRY_UNIVERSE.value()), DimensionRole.OVERWORLD), "不是 schema 1 Overworld descriptor"),
                () -> assertRejected(descriptor(key("other", "universe/" + ENTRY_UNIVERSE.value() + "/overworld"), DimensionRole.OVERWORLD), "Universe UUID 與 key 不一致"),
                () -> assertRejected(descriptor(key("quantumchamber", "universe/not-a-uuid/overworld"), DimensionRole.OVERWORLD), invalidUuidDetail),
                () -> assertThrows(IllegalArgumentException.class, () -> new CatalogUniverseTarget(OTHER_UNIVERSE, valid), "target 的 UniverseId 與 descriptor key 必須一致"),
                () -> assertThrows(IllegalArgumentException.class,
                        () -> new CatalogUniverseTarget(ENTRY_UNIVERSE, descriptor(UniverseKeys.world(ENTRY_UNIVERSE, DimensionRole.NETHER), DimensionRole.NETHER)),
                        "只接受 OVERWORLD descriptor"));
    }

    private static void assertRejected(UniverseWorldDescriptor descriptor, String detail) {
        var resolution = CatalogUniverseTarget.resolve(descriptor);
        assertNull(resolution.target(), "應拒絕：" + descriptor.worldKey().getValue());
        assertEquals(detail, resolution.detail(), "拒絕文字：" + descriptor.worldKey().getValue());
    }

    /** 型別不持有 catalog 的值或寫入端，也不持有原艙／journal／走廊的型別（T6-1 的 universe 頂層不 import persistence／chamber／collapse）。 */
    private static void assertCatalogAndRootFree(Class<?> type) {
        var forbidden = Set.<Class<?>>of(UniverseTransferReceipt.class, UniverseWorldDescriptor.class, UniverseRecord.class, UniverseDefinition.class,
                UniverseRegistryState.class, UniverseCatalogStore.class, DynamicDimensionBackend.class, CatalogUniverseTarget.class);
        var packages = List.of("dev.quantumchamber.chamber", "dev.quantumchamber.persistence", "dev.quantumchamber.collapse",
                "dev.quantumchamber.corridor", "dev.quantumchamber.superposition", "dev.quantumchamber.candidate");
        for (var field : type.getDeclaredFields()) {
            if (Modifier.isStatic(field.getModifiers())) continue;
            var fieldType = field.getType();
            assertFalse(forbidden.stream().anyMatch(catalog -> catalog.isAssignableFrom(fieldType)),
                    type.getSimpleName() + "." + field.getName() + " 持有 catalog 型別 " + fieldType.getName());
            assertFalse(packages.stream().anyMatch(fieldType.getPackageName()::startsWith),
                    type.getSimpleName() + "." + field.getName() + " 持有原艙／journal 端的型別 " + fieldType.getName());
        }
    }

    private static UniverseTransferResult catalogMoved() {
        var origin = new UniverseTransferPoint(World.OVERWORLD, POSITION, VELOCITY, YAW, PITCH);
        var arrival = at(ENTRY);
        var receipt = new UniverseTransferReceipt(PLAYER, ENTRY_UNIVERSE, origin, SOURCE, ENTRY, UUID.randomUUID(), UUID.randomUUID());
        return new UniverseTransferResult(UniverseTransferResult.Outcome.MOVED, ALLOW, origin, moveOf(NativeOutcome.REPORTED_SUCCESS, arrival),
                noRollback(arrival), receipt, "");
    }

    private static HomeTransferResult moved(Observation actual) {
        return moved(SOURCE, actual, noRollback(actual), IDENTITY);
    }

    private static HomeTransferResult moved(UniverseTransferPoint source, Observation actual, RollbackEvidence rollback, CanonicalHomeTarget.Identity target) {
        return new HomeTransferResult(Outcome.MOVED, ALLOW, source, moveOf(NativeOutcome.REPORTED_SUCCESS, actual), rollback, target, "");
    }

    private static HomeTransferResult failure(Outcome outcome, MoveEvidence move, RollbackEvidence rollback) {
        return new HomeTransferResult(outcome, POST_MOVE_VERIFICATION_FAILED, SOURCE, move, rollback, null, "原生移動後未通過完整實際狀態驗證");
    }

    private static MoveEvidence moveOf(NativeOutcome outcome, Observation actual) {
        return new MoveEvidence(outcome, actual, "");
    }

    private static RollbackEvidence noRollback(Observation actual) {
        return new RollbackEvidence(RollbackOutcome.NOT_ATTEMPTED, NativeOutcome.NOT_ATTEMPTED, actual, "");
    }

    private static RollbackEvidence rollbackOf(RollbackOutcome outcome, NativeOutcome nativeOutcome, Observation actual) {
        return new RollbackEvidence(outcome, nativeOutcome, actual, "");
    }

    private static Observation at(RegistryKey<World> world) {
        return observed(world, POSITION, VELOCITY, YAW, PITCH, true, true, true);
    }

    private static Observation observed(RegistryKey<World> world, Vec3d position, Vec3d velocity, float yaw, float pitch,
            boolean playerExact, boolean worldExact, boolean entityExact) {
        return new Observation(PLAYER, world, position, velocity, yaw, pitch, playerExact, worldExact, entityExact);
    }

    private static UniverseWorldDescriptor descriptor(RegistryKey<World> key, DimensionRole role) {
        return new UniverseWorldDescriptor(key, role, null, SeedPolicy.EXPLICIT_ROOT_SEED_V1, 1);
    }

    private static RegistryKey<World> key(String namespace, String path) {
        return RegistryKey.of(RegistryKeys.WORLD, Identifier.of(namespace, path));
    }
}
