package dev.quantumchamber.universe;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Objects;
import net.minecraft.nbt.NbtByte;
import net.minecraft.nbt.NbtByteArray;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtDouble;
import net.minecraft.nbt.NbtElement;
import net.minecraft.nbt.NbtFloat;
import net.minecraft.nbt.NbtInt;
import net.minecraft.nbt.NbtIntArray;
import net.minecraft.nbt.NbtList;
import net.minecraft.nbt.NbtLong;
import net.minecraft.nbt.NbtLongArray;
import net.minecraft.nbt.NbtShort;

/**
 * 生成設定指紋用的固定 NBT 編碼：big-endian、保留數值原型別、compound 依 UTF-8 無符號順序排列。
 * 已存檔的宇宙都帶著由它算出的指紋，輸出的 bytes 不能改變。
 */
final class CanonicalNbt {
    private static final int MAX_DEPTH = 128;
    private final ByteArrayOutputStream buffer = new ByteArrayOutputStream();
    private final DataOutputStream out = new DataOutputStream(buffer);
    private final long cap;

    private CanonicalNbt(long cap) { this.cap = cap; }

    /** 超過 {@code cap} bytes 或 {@value #MAX_DEPTH} 層時拒絕。 */
    static byte[] encode(NbtElement value, long cap) {
        var encoder = new CanonicalNbt(cap);
        try { encoder.write(Objects.requireNonNull(value), 0); }
        catch (IOException impossible) { throw new UncheckedIOException(impossible); }
        return encoder.buffer.toByteArray();
    }

    private void write(NbtElement value, int depth) throws IOException {
        if (depth > MAX_DEPTH) throw new IllegalStateException("BUDGET_DEPTH");
        room(1);
        out.writeByte(value.getType());
        switch (value.getType()) {
            case NbtElement.BYTE_TYPE -> { room(1); out.writeByte(((NbtByte) value).byteValue()); }
            case NbtElement.SHORT_TYPE -> { room(2); out.writeShort(((NbtShort) value).shortValue()); }
            case NbtElement.INT_TYPE -> integer(((NbtInt) value).intValue());
            case NbtElement.LONG_TYPE -> { room(8); out.writeLong(((NbtLong) value).longValue()); }
            case NbtElement.FLOAT_TYPE -> integer(Float.floatToRawIntBits(((NbtFloat) value).floatValue()));
            case NbtElement.DOUBLE_TYPE -> { room(8); out.writeLong(Double.doubleToRawLongBits(((NbtDouble) value).doubleValue())); }
            case NbtElement.STRING_TYPE -> text(value.asString());
            case NbtElement.BYTE_ARRAY_TYPE -> {
                byte[] array = ((NbtByteArray) value).getByteArray();
                room(4L + array.length);
                out.writeInt(array.length);
                out.write(array);
            }
            case NbtElement.INT_ARRAY_TYPE -> {
                int[] array = ((NbtIntArray) value).getIntArray();
                room(4L + 4L * array.length);
                out.writeInt(array.length);
                for (int item : array) out.writeInt(item);
            }
            case NbtElement.LONG_ARRAY_TYPE -> {
                long[] array = ((NbtLongArray) value).getLongArray();
                room(4L + 8L * array.length);
                out.writeInt(array.length);
                for (long item : array) out.writeLong(item);
            }
            case NbtElement.LIST_TYPE -> {
                var list = (NbtList) value;
                integer(list.size());
                for (var item : list) write(item, depth + 1);
            }
            case NbtElement.COMPOUND_TYPE -> {
                var compound = (NbtCompound) value;
                integer(compound.getSize());
                var keys = new ArrayList<>(compound.getKeys());
                // 有效 Unicode 的 code point 順序就是無符號 UTF-8 的順序。
                keys.sort(CODE_POINTS);
                for (String key : keys) { text(key); write(compound.get(key), depth + 1); }
            }
            default -> throw new IllegalStateException("UNSUPPORTED_NBT_TYPE");
        }
    }

    private static final Comparator<String> CODE_POINTS = (left, right) ->
            java.util.Arrays.compare(left.codePoints().toArray(), right.codePoints().toArray());

    private void integer(int value) throws IOException { room(4); out.writeInt(value); }

    private void text(String value) throws IOException {
        // 不成對的 surrogate 編成 UTF-8 會變成問號，兩個不同的字串就會得到同樣的 bytes。
        if (!StandardCharsets.UTF_8.newEncoder().canEncode(value)) throw new IllegalArgumentException("CANONICAL_TEXT_INVALID");
        byte[] bytes = value.getBytes(StandardCharsets.UTF_8);
        room(4L + bytes.length);
        out.writeInt(bytes.length);
        out.write(bytes);
    }

    private void room(long count) {
        if (count > cap - buffer.size()) throw new IllegalStateException("BUDGET_CANONICAL");
    }
}
