package dev.quantumchamber.universe;

import static org.junit.jupiter.api.Assertions.*;

import java.util.HexFormat;
import net.minecraft.nbt.*;
import org.junit.jupiter.api.Test;

/** 指紋存在世界裡，所以編碼要逐 byte 固定；改了就認不得已存在的宇宙。 */
class CanonicalNbtTest {
    private static String hex(NbtElement value) { return HexFormat.of().formatHex(CanonicalNbt.encode(value, 8192)); }

    @Test void numbersAndArraysAreFixedBigEndianBytes() {
        assertEquals("0301020304", hex(NbtInt.of(0x01020304)));
        assertEquals("0101", hex(NbtByte.of((byte) 1)));
        assertEquals("020102", hex(NbtShort.of((short) 0x0102)));
        assertEquals("040102030405060708", hex(NbtLong.of(0x0102030405060708L)));
        assertEquals("0b0000000201020304ffffffff", hex(new NbtIntArray(new int[] {0x01020304, -1})));
        assertEquals("0c000000010102030405060708", hex(new NbtLongArray(new long[] {0x0102030405060708L})));
        assertEquals("070000000201ff", hex(new NbtByteArray(new byte[] {1, -1})));
        assertEquals("057fc00001", hex(NbtFloat.of(Float.intBitsToFloat(0x7fc00001))));
        assertEquals("067ff8000000000001", hex(NbtDouble.of(Double.longBitsToDouble(0x7ff8000000000001L))));
    }

    @Test void compoundKeysFollowUtf8OrderAndListsKeepTheirs() {
        var nbt = new NbtCompound(); nbt.putInt("😀", 2); nbt.putInt("\ue000", 1);
        assertEquals("0a0000000200000003ee8080030000000100000004f09f98800300000002", hex(nbt));
        var a = new NbtCompound(); a.putInt("b", 2); a.putInt("a", 1);
        var b = new NbtCompound(); b.putInt("a", 1); b.putInt("b", 2);
        assertEquals(hex(a), hex(b));
        var list = new NbtList(); list.add(NbtString.of("b")); list.add(NbtString.of("a"));
        assertEquals("0900000002080000000162080000000161", hex(list));
    }

    @Test void limitsAndUnsupportedValuesAreRejected() {
        assertEquals("BUDGET_CANONICAL", assertThrows(IllegalStateException.class, () -> CanonicalNbt.encode(NbtInt.of(1), 4)).getMessage());
        assertDoesNotThrow(() -> CanonicalNbt.encode(NbtInt.of(1), 5));
        NbtElement nested = NbtInt.of(1);
        for (int i = 0; i < 129; i++) { var list = new NbtList(); list.add(nested); nested = list; }
        var deep = nested;
        assertEquals("BUDGET_DEPTH", assertThrows(IllegalStateException.class, () -> CanonicalNbt.encode(deep, 8192)).getMessage());
        assertEquals("UNSUPPORTED_NBT_TYPE", assertThrows(IllegalStateException.class, () -> CanonicalNbt.encode(NbtEnd.INSTANCE, 8192)).getMessage());
        assertThrows(IllegalArgumentException.class, () -> CanonicalNbt.encode(NbtString.of("\ud800"), 8192));
    }
}
