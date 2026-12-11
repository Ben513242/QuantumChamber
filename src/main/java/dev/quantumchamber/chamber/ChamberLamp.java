package dev.quantumchamber.chamber;

import java.util.Objects;

/**
 * M9 Controller 燈號（spec 1.5.1、5.3、[D-17]；plan [P-6]）：({@link ChamberState}, 是否 Dead Chamber) → {@code lamp} 的純函式。燈號與比較器
 * （{@link ChamberStatusSignal}）一一對應，只多分出 Dead Chamber（[Q14]）。寫入在 {@code ChamberPowerCoordinator.writeLamp}（燈號的唯一寫入點）。
 */
public final class ChamberLamp {
    /** 熄滅：INVALID，而且不是 Dead Chamber（比較器 0）。 */
    public static final int OFF = 0;
    /** 待機：IDLE（比較器 3）。 */
    public static final int IDLE = 1;
    /** 就緒：READY（比較器 7）。 */
    public static final int READY = 2;
    /** 旅程中：ARMED（比較器 11；含 COLLAPSE、BUSY、SEALED、返還）。 */
    public static final int ACTIVE = 3;
    /** 通道開：PASSAGE（比較器 15）。 */
    public static final int PASSAGE = 4;
    /** Dead Chamber：INVALID，而且這座是投影、原艙已拆除（比較器 0）。也是 {@link ChamberControllerBlock#LAMP} 的上限。 */
    public static final int DEAD = 5;

    private ChamberLamp() {}

    /** 這次協調要寫的 {@code ChamberState} 與 Dead 判定對應的燈號；只有 INVALID＋Dead 是 {@link #DEAD}，其他狀態 Dead 與否燈號相同。 */
    public static int lamp(ChamberState state, boolean dead) {
        // case 標籤是 ChamberState 的常數，箭頭右邊是本類別的燈號常數（同名的寫成限定名，避免誤讀）。
        return switch (Objects.requireNonNull(state, "state")) {
            case INVALID -> dead ? ChamberLamp.DEAD : ChamberLamp.OFF;
            case IDLE -> ChamberLamp.IDLE;
            case READY -> ChamberLamp.READY;
            case ARMED -> ChamberLamp.ACTIVE;
            case PASSAGE -> ChamberLamp.PASSAGE;
        };
    }
}
