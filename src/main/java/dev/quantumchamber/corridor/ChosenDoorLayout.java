package dev.quantumchamber.corridor;

import java.util.Objects;
import java.util.UUID;

/** 走廊唯一的指定門（1.7.0 S1）：進走廊後左邊第一扇，和右邊第一扇的 {@link HomeDoorLayout HOME 門}相對。它是一般的候選門，只是目的地由玩家指定。 */
public final class ChosenDoorLayout {
    private static final long STATION = 1;

    private ChosenDoorLayout() {}

    public static DoorKey key(UUID sessionUuid) {
        return new DoorKey(Objects.requireNonNull(sessionUuid, "sessionUuid"), STATION, DoorKey.DoorWallSide.NEGATIVE_LATERAL);
    }

    /** 走廊局部格是否屬於指定門的 25 格；參數同 {@link HomeDoorLayout#isHomeCell}。 */
    static boolean isChosenCell(int x, int y, long logicalZ) {
        return x == 0 && y >= 1 && y <= 5 && Math.floorDiv(logicalZ, 8) == STATION
                && Math.floorMod(logicalZ, 8) >= 1 && Math.floorMod(logicalZ, 8) <= 5;
    }
}
