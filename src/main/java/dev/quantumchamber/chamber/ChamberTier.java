package dev.quantumchamber.chamber;

/**
 * 艙的等級（M10 spec 1.1、plan P-1）：{@link #STANDARD} 是現行的 7×7×7 艙；{@link #ADVANCED} 是高階艙，外框範圍 11×11×11（本體外隔 1 格夾層再包一圈外裝甲）。
 * {@link #size()} 是外框範圍每邊的格數，也是存檔裡的整數值（只有 11 會寫，spec 7.1、7.2）。幾何見 {@link ChamberTierGeometry}。
 */
public enum ChamberTier {
    STANDARD(7),
    ADVANCED(11);

    private final int size;

    ChamberTier(int size) {
        this.size = size;
    }

    /** 外框範圍每邊的格數：7 或 11。 */
    public int size() {
        return size;
    }
}
