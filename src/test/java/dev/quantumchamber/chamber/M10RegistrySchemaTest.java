package dev.quantumchamber.chamber;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.quantumchamber.universe.DimensionRole;
import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtList;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.world.World;
import org.junit.jupiter.api.Test;

/**
 * M10 V03（spec 7.1、第 16 節選項 A）：艙登記檔 schema 3 的 codec。
 * <ul>
 * <li>只有 7 的世界照寫 v2，位元組和 M10 之前相同（預期值以 M10 之前的 9 個鍵手寫，不經 production 的 encode）；最後一座高階艙降級之後也退回 v2；</li>
 * <li>有高階艙時寫 v3，只有 tier 11 的紀錄帶 {@code Tier}（int 11）；v3 往返保留等級，空間索引以外框範圍重建；</li>
 * <li>v3 沒有任何 {@code Tier}、{@code Tier} 不是 int 或不是 11、v3 缺 {@code PowerState}、v1／v2 帶 {@code Tier} 都拒讀，而且拒絕覆寫。</li>
 * </ul>
 * 防的風險：壞檔（讀錯等級、舊版讀到看不懂的欄位、沒有高階艙的世界被迫升版）。v1、v2 的其他規則由 {@code ChamberRegistryStateTest} 照舊守。
 */
class M10RegistrySchemaTest {
    private static final ChamberFrame STANDARD_FRAME = new ChamberFrame(new BlockPos(0, 70, 0), Direction.NORTH);
    private static final ChamberFrame ADVANCED_FRAME = new ChamberFrame(new BlockPos(100, 70, -40), Direction.EAST);
    /** M10 之前每筆紀錄的鍵（v2）。 */
    private static final Set<String> LEGACY_KEYS = Set.of("ChamberUuid", "OriginWorldKey", "OriginDimensionRole", "AnchorPos", "Facing",
            "InstanceKind", "Enabled", "Destroyed", "PowerState");

    @Test
    void standardOnlyRegistryWritesSchemaTwoWithLegacyBytes() throws IOException {
        ChamberRegistryState state = new ChamberRegistryState();
        var registry = state.registry();
        UUID standard = registry.registerOrigin(World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, STANDARD_FRAME).chamberUuid();
        UUID downgraded = registry.registerOrigin(World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, ADVANCED_FRAME, ChamberTier.ADVANCED).chamberUuid();
        assertTrue(registry.setPowerState(standard, ChamberPowerState.POWERED));
        assertEquals(3, state.writeNbt(new NbtCompound()).getInt("SchemaVersion"), "前提：有一座高階艙時寫 v3");
        assertTrue(registry.setTier(downgraded, ChamberTier.STANDARD), "前提：最後一座高階艙降級");

        NbtCompound written = state.writeNbt(new NbtCompound());

        assertEquals(2, written.getInt("SchemaVersion"), "沒有高階艙時寫 v2（最後一座降級之後退回）");
        NbtList records = written.getList("Records", 10);
        NbtCompound expected = new NbtCompound();
        expected.putInt("SchemaVersion", 2);
        NbtList expectedRecords = new NbtList();
        for (int index = 0; index < records.size(); index++) {
            UUID uuid = records.getCompound(index).getUuid("ChamberUuid");
            assertEquals(LEGACY_KEYS, records.getCompound(index).getKeys(), "tier 7 的紀錄恰是 M10 之前的鍵（沒有 Tier）");
            expectedRecords.add(legacyRecord(registry.records().get(uuid)));
        }
        expected.put("Records", expectedRecords);
        assertEquals(2, records.size());
        assertArrayEquals(bytes(expected), bytes(written), "位元組和 M10 之前的編碼相同");

        ChamberRegistryState restored = ChamberRegistryState.fromNbt(written);
        assertTrue(restored.loadError().isEmpty());
        assertTrue(restored.registry().records().values().stream().allMatch(record -> record.tier() == ChamberTier.STANDARD), "v2 讀回的紀錄都是 7");
    }

    @Test
    void advancedRegistryWritesSchemaThreeOnlyAdvancedRecordCarriesTierAndRoundTrips() {
        ChamberRegistryState state = new ChamberRegistryState();
        var registry = state.registry();
        UUID standard = registry.registerOrigin(World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, STANDARD_FRAME).chamberUuid();
        UUID advanced = registry.registerOrigin(World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, ADVANCED_FRAME, ChamberTier.ADVANCED).chamberUuid();
        assertTrue(registry.setPowerState(advanced, ChamberPowerState.OFF));

        NbtCompound written = state.writeNbt(new NbtCompound());

        assertEquals(3, written.getInt("SchemaVersion"));
        NbtList records = written.getList("Records", 10);
        assertEquals(2, records.size());
        for (int index = 0; index < records.size(); index++) {
            NbtCompound record = records.getCompound(index);
            UUID uuid = record.getUuid("ChamberUuid");
            if (uuid.equals(standard)) {
                assertEquals(legacyRecord(registry.records().get(standard)), record, "tier 7 的紀錄在 v3 裡也和 M10 之前相同");
            } else {
                assertEquals(advanced, uuid);
                assertTrue(record.contains("Tier", 3) && record.getInt("Tier") == 11, "高階艙帶 Tier（int 11）");
                NbtCompound withoutTier = record.copy();
                withoutTier.remove("Tier");
                assertEquals(legacyRecord(registry.records().get(advanced)), withoutTier, "高階艙其餘的鍵照舊");
            }
        }

        ChamberRegistryState restored = ChamberRegistryState.fromNbt(written);

        assertTrue(restored.loadError().isEmpty(), () -> restored.loadError().orElse(""));
        assertEquals(registry.records(), restored.registry().records(), "v3 往返保留每筆紀錄（含等級與電位）");
        assertEquals(ChamberTier.ADVANCED, restored.registry().records().get(advanced).tier());
        assertEquals(ChamberTier.STANDARD, restored.registry().records().get(standard).tier());
        assertEquals(advanced, restored.registry().findAt(DimensionRole.OVERWORLD, AdvancedChamberLayout.world(ADVANCED_FRAME, -2, 3, 3))
                .orElseThrow().chamberUuid(), "空間索引以外框範圍重建：外裝甲格是這座艙的");
        assertTrue(restored.registry().findAt(DimensionRole.OVERWORLD, AdvancedChamberLayout.world(ADVANCED_FRAME, -1, 3, 3)).isEmpty(), "夾層不是擁有格");
        assertEquals(3, restored.writeNbt(new NbtCompound()).getInt("SchemaVersion"), "讀回之後照樣寫 v3");
    }

    @Test
    void schemaThreeRejectsMissingWrongTypeOrWrongValueTier() {
        assertFailsClosed(schemaThree(record -> record.remove("Tier")), "v3 整份沒有任何 Tier");
        assertFailsClosed(schemaThree(record -> record.putString("Tier", "11")), "Tier 是字串");
        assertFailsClosed(schemaThree(record -> record.putByte("Tier", (byte) 11)), "Tier 是 byte");
        assertFailsClosed(schemaThree(record -> record.putLong("Tier", 11L)), "Tier 是 long");
        assertFailsClosed(schemaThree(record -> record.putInt("Tier", 7)), "Tier 是 7");
        assertFailsClosed(schemaThree(record -> record.putInt("Tier", 12)), "Tier 是 12");
        assertFailsClosed(schemaThree(record -> record.remove("PowerState")), "v3 缺 PowerState（v2 起必填）");
    }

    @Test
    void schemaOneAndTwoRejectTier() {
        for (int version : new int[] {1, 2}) {
            NbtCompound encoded = schemaThree(record -> { });
            encoded.putInt("SchemaVersion", version);
            if (version == 1) encoded.getList("Records", 10).getCompound(0).remove("PowerState");
            assertFailsClosed(encoded, "v" + version + " 帶 Tier");
        }
    }

    /** 一座高階艙的 v3（電位 OFF），{@code edit} 改那一筆紀錄。 */
    private static NbtCompound schemaThree(Consumer<NbtCompound> edit) {
        ChamberRegistryState state = new ChamberRegistryState();
        UUID advanced = state.registry().registerOrigin(World.OVERWORLD.getValue(), DimensionRole.OVERWORLD, ADVANCED_FRAME, ChamberTier.ADVANCED).chamberUuid();
        state.registry().setPowerState(advanced, ChamberPowerState.OFF);
        NbtCompound encoded = state.writeNbt(new NbtCompound());
        assertEquals(3, encoded.getInt("SchemaVersion"), "前提：v3");
        assertTrue(ChamberRegistryState.fromNbt(encoded.copy()).loadError().isEmpty(), "前提：沒改之前讀得回來");
        edit.accept(encoded.getList("Records", 10).getCompound(0));
        return encoded;
    }

    /** M10 之前（v2）的一筆紀錄：鍵與順序照 M9 的 {@code encodeRecord}。 */
    private static NbtCompound legacyRecord(ChamberRecord record) {
        NbtCompound nbt = new NbtCompound();
        nbt.putUuid("ChamberUuid", record.chamberUuid());
        nbt.putString("OriginWorldKey", record.originWorldKey().toString());
        nbt.putString("OriginDimensionRole", record.originDimensionRole().name());
        nbt.putIntArray("AnchorPos", new int[] {record.anchorPos().getX(), record.anchorPos().getY(), record.anchorPos().getZ()});
        nbt.putString("Facing", record.facing().name());
        nbt.putString("InstanceKind", record.instanceKind().name());
        nbt.putBoolean("Enabled", record.enabled());
        nbt.putBoolean("Destroyed", record.destroyed());
        nbt.putString("PowerState", record.powerState().name());
        return nbt;
    }

    private static byte[] bytes(NbtCompound nbt) throws IOException {
        var out = new ByteArrayOutputStream();
        NbtIo.write(nbt, new DataOutputStream(out));
        return out.toByteArray();
    }

    private static void assertFailsClosed(NbtCompound encoded, String label) {
        ChamberRegistryState restored = ChamberRegistryState.fromNbt(encoded);
        assertTrue(restored.loadError().isPresent(), label + "：要拒讀");
        assertTrue(restored.registry().records().isEmpty(), label + "：不留半份紀錄");
        assertThrows(IllegalStateException.class, () -> restored.writeNbt(new NbtCompound()), label + "：拒絕覆寫");
        assertFalse(restored.loadError().orElseThrow().isBlank(), label);
    }
}
