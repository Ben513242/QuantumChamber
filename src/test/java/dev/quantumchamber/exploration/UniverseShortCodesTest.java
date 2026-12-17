package dev.quantumchamber.exploration;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;

/** G2 spec 3.4、6.1 第 4 點：短代號的格式、解析與 n 重複時的消歧。 */
class UniverseShortCodesTest {
    private static final UUID FIRST = UUID.fromString("0f0f0f0f-0000-4000-8000-000000000001");
    private static final UUID SEVEN = UUID.fromString("77777777-0000-4000-8000-000000000007");
    private static final UUID SEVEN_A = UUID.fromString("ab12cd34-0000-4000-8000-00000000000a");
    private static final UUID SEVEN_B = UUID.fromString("ef560000-0000-4000-8000-00000000000b");

    @Test
    void codeIsTheAllocationOrdinalPlusOne() {
        assertEquals(Map.of(FIRST, "U-1", SEVEN, "U-7"), UniverseShortCodes.codes(Map.of(FIRST, 0L, SEVEN, 6L)));
    }

    @Test
    void duplicatedOrdinalsAreBothDisambiguatedAndTheBareCodeDoesNotResolve() {
        var codes = UniverseShortCodes.codes(Map.of(FIRST, 0L, SEVEN_A, 6L, SEVEN_B, 6L));
        assertAll(
                () -> assertEquals(Map.of(FIRST, "U-1", SEVEN_A, "U-7-ab12", SEVEN_B, "U-7-ef56"), codes),
                () -> assertEquals(Optional.empty(), UniverseShortCodes.resolve("U-7", codes), "n 重複時裸代號解析不到"),
                () -> assertEquals(Optional.empty(), UniverseShortCodes.resolve("7", codes), "n 重複時純數字也解析不到"),
                () -> assertEquals(Optional.of(SEVEN_A), UniverseShortCodes.resolve("U-7-AB12", codes), "消歧後綴不分大小寫"),
                () -> assertEquals(Optional.of(SEVEN_B), UniverseShortCodes.resolve("u-7-ef56", codes)),
                () -> assertEquals(Optional.of(FIRST), UniverseShortCodes.resolve("U-1", codes), "沒有重複的代號照常解析"));
    }

    @Test
    void acceptedSpellings() {
        var codes = UniverseShortCodes.codes(Map.of(FIRST, 0L, SEVEN, 6L));
        assertAll(
                () -> assertEquals(Optional.of(SEVEN), UniverseShortCodes.resolve("U-7", codes)),
                () -> assertEquals(Optional.of(SEVEN), UniverseShortCodes.resolve("u-7", codes)),
                () -> assertEquals(Optional.of(SEVEN), UniverseShortCodes.resolve(" 7 ", codes)),
                () -> assertEquals(Optional.of(FIRST), UniverseShortCodes.resolve("1", codes)));
    }

    @Test
    void rejectedSpellings() {
        var codes = UniverseShortCodes.codes(Map.of(FIRST, 0L, SEVEN, 6L, SEVEN_A, 41L, SEVEN_B, 41L));
        assertAll(
                () -> assertEquals(Optional.empty(), UniverseShortCodes.resolve("U-", codes)),
                () -> assertEquals(Optional.empty(), UniverseShortCodes.resolve("U-0x7", codes)),
                () -> assertEquals(Optional.empty(), UniverseShortCodes.resolve("U-7-zz", codes)),
                () -> assertEquals(Optional.empty(), UniverseShortCodes.resolve("U-42-zz", codes)),
                () -> assertEquals(Optional.empty(), UniverseShortCodes.resolve("U-99", codes), "不存在的 n"),
                () -> assertEquals(Optional.empty(), UniverseShortCodes.resolve("", codes)),
                () -> assertEquals(Optional.of(SEVEN_A), UniverseShortCodes.resolve("U-42-ab12", codes), "對照：同一組代號的合法消歧拼法"));
    }
}
