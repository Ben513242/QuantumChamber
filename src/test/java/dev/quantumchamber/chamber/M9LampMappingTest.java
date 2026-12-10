package dev.quantumchamber.chamber;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * M9 T4（spec 1.5.1、5.3 的燈號表；V21）：燈號對照純函式 {@code ChamberLamp.lamp(ChamberState, 是否 Dead)}。期望值照 spec 的表逐列寫出（不由 production 推導），
 * 並與 {@link ChamberStatusSignal} 的比較器值一一對照。
 */
class M9LampMappingTest {
    /** spec 1.5.1 的表：燈號 → (ChamberState, 是否 Dead, 比較器)。 */
    private record Row(int lamp, ChamberState state, boolean dead, int comparator) { }

    private static final List<Row> TABLE = List.of(
            new Row(0, ChamberState.INVALID, false, 0),
            new Row(1, ChamberState.IDLE, false, 3),
            new Row(2, ChamberState.READY, false, 7),
            new Row(3, ChamberState.ARMED, false, 11),
            new Row(4, ChamberState.PASSAGE, false, 15),
            new Row(5, ChamberState.INVALID, true, 0));

    @Test
    void onlyInvalidPlusDeadIsFive() {
        List<Executable> checks = new ArrayList<>();
        for (ChamberState state : ChamberState.values()) {
            for (boolean dead : new boolean[] {false, true}) {
                int lamp = ChamberLamp.lamp(state, dead);
                boolean five = state == ChamberState.INVALID && dead;
                checks.add(() -> assertEquals(five, lamp == 5, state + " dead=" + dead + " → " + lamp + "：只有 INVALID＋Dead 是 5"));
                // Dead 只在 INVALID 時改變燈號；其他狀態 Dead 與否燈號相同（spec 5.3：Dead 只在 next＝INVALID 時查）。
                if (state != ChamberState.INVALID) {
                    checks.add(() -> assertEquals(ChamberLamp.lamp(state, false), lamp, state + "：Dead 不改變非 INVALID 的燈號"));
                }
            }
        }
        assertAll(checks);
    }

    @Test
    void matchesComparatorTable() {
        List<Executable> checks = new ArrayList<>();
        Map<Integer, Integer> comparatorByLamp = new HashMap<>();
        for (Row row : TABLE) {
            checks.add(() -> assertEquals(row.lamp(), ChamberLamp.lamp(row.state(), row.dead()), "燈號表：" + row));
            checks.add(() -> assertEquals(row.comparator(), ChamberStatusSignal.forState(row.state()), "比較器表：" + row));
            comparatorByLamp.put(row.lamp(), row.comparator());
        }
        // 燈號與比較器一一對應，只多分出 Dead Chamber（[Q14]）：燈號 0～4 的比較器兩兩不同；5 與 0 同為 0。
        checks.add(() -> assertEquals(5, comparatorByLamp.entrySet().stream().filter(entry -> entry.getKey() != 5).map(Map.Entry::getValue).distinct().count(),
                "燈號 0～4 的比較器兩兩不同：" + comparatorByLamp));
        checks.add(() -> assertEquals(comparatorByLamp.get(0), comparatorByLamp.get(5), "Dead Chamber 的比較器與熄滅相同（0）"));
        // 每一個 ChamberState（不 Dead）都有一列，燈號表沒有漏列。
        for (ChamberState state : ChamberState.values()) {
            checks.add(() -> assertEquals(1, TABLE.stream().filter(row -> row.state() == state && !row.dead()).count(), state + " 在燈號表恰一列"));
        }
        assertAll(checks);
    }
}
