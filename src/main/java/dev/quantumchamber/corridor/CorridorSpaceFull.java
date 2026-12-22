package dev.quantumchamber.corridor;

/**
 * 走廊配不到空間（1.4.0 W1）：區塊票的額度、slot 或世界邊界內的位置不夠放這次要的新空間。只有這一種情形用這個例外；離線、藥效失效、實體超過上限、journal 寫入失敗都不是它，照舊返還。
 * <p>首次入場時它讓出發被拒（玩家留在原艙），提示依 {@link #fitsWhenEmpty} 分成「走廊容量已滿」與「世界邊界太小」。換頁時 {@code CorridorPageManager} 先把這次多拿的東西完整撤回再原樣丟出，
 * {@code CorridorRepositionService} 接到之後讓那一趟留在原本的走廊排隊等待，不轉返還。
 */
public final class CorridorSpaceFull extends IllegalStateException {
    private final boolean fitsWhenIdle, fitsWhenEmpty;

    public CorridorSpaceFull(String message,boolean fitsWhenIdle,boolean fitsWhenEmpty) {
        super(message);
        this.fitsWhenIdle=fitsWhenIdle; this.fitsWhenEmpty=fitsWhenEmpty;
    }

    /**
     * 別隊都靜止下來（正在換頁的換完並歸還舊空間、收尾中的歸還）之後，這次要的空間放不放得下。true 表示只要等，很快輪得到；false 表示要等到有隊伍離開走廊
     * （或世界邊界內根本沒有位置），等待序不讓這種請求擋住後面的隊。
     */
    public boolean fitsWhenIdle() { return fitsWhenIdle; }

    /** 走廊完全沒有別人時，這次要的空間放不放得下。false 表示等別隊離開也沒有用（世界邊界太小）；出發被拒時用它決定提示。 */
    public boolean fitsWhenEmpty() { return fitsWhenEmpty; }
}
