package dev.quantumchamber.status;

/**
 * G1 R1a（spec 9.1 V11）：換掉 {@link ChamberStatusReader} 的讀取（同 package，比照 {@code DepartureRootCheckFixture}）。替換點是全域 static，
 * 用的 test 要放在自己的 batch，收尾一定呼叫 {@link #restore}。
 */
public final class ChamberStatusReaderFixture {
    private ChamberStatusReaderFixture() { }

    /** 之後的查看讀取一律丟出 {@link IllegalStateException}（模擬讀取途中出錯）。 */
    public static void failing() {
        ChamberStatusReader.readerForTest((world, pos) -> {
            throw new IllegalStateException("G1 V11：testmod 注入的讀取失敗");
        });
    }

    /** 換回正式讀取。 */
    public static void restore() {
        ChamberStatusReader.readerForTest(ChamberStatusReader.NATIVE);
    }
}
