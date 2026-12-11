package dev.quantumchamber.chamber;

import static org.junit.jupiter.api.Assertions.assertAll;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.quantumchamber.chamber.ChamberSessionGateway.Presence;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;

/**
 * M9 spec 6.1.5 條件 (4) 的真值表（{@link ChamberPowerCoordinator#convertsOriginShell}，純函式；M9 T6 Step 0，T5 品質席 Q-M1(a)）：
 * <ul>
 * <li>(4a) presence NONE 時只有 registry 記的 power state 是 OFF 或 POWERED 才轉；RETURNING、UNKNOWN 不轉（返還還沒完成或還沒協調過）。</li>
 * <li>(4b) 與 M7 v1.6 D 解除相同的即時條件：實際電位 LOW、已停用、只剩永久封存，三者缺一不轉；不看 registry 的 power state、不另判 presence。</li>
 * <li>啟用或有電時不查 journal（{@code permanentlySealedOnly} 不被呼叫）。</li>
 * </ul>
 * 拿掉 (4a) 的「OFF 或 POWERED」時 {@link #noneRequiresOffOrPowered} 失敗（T6 mutation 表的 (4a) 列）。
 */
class M9OriginShellConversionTest {
    /** 會記呼叫次數的 {@code permanentlySealedOnly}。 */
    private static final class Sealed implements BooleanSupplier {
        private final boolean value;
        int calls;

        Sealed(boolean value) { this.value = value; }

        @Override public boolean getAsBoolean() {
            calls++;
            return value;
        }
    }

    /** (4a)：presence NONE 配四種 power state；(4b) 不成立（啟用、有電），所以結果只由 (4a) 決定，也不查 journal。 */
    @Test
    void noneRequiresOffOrPowered() {
        List<Executable> checks = new ArrayList<>();
        for (ChamberPowerState recorded : ChamberPowerState.values()) {
            boolean expected = recorded == ChamberPowerState.OFF || recorded == ChamberPowerState.POWERED;
            var sealed = new Sealed(true);
            boolean actual = ChamberPowerCoordinator.convertsOriginShell(Presence.NONE, recorded, true, true, sealed);
            checks.add(() -> assertEquals(expected, actual, "presence NONE、power state " + recorded + "：(4a) 只在 OFF 或 POWERED 時轉"));
            checks.add(() -> assertEquals(0, sealed.calls, "presence NONE、power state " + recorded + "：啟用而且有電，不查 journal"));
        }
        assertAll(checks);
    }

    /** (4b)：presence BUSY 與 COLLAPSE、registry 記 OFF（不影響 (4b)）；三個條件全成立才轉，各缺一項都不轉。 */
    @Test
    void releaseConditionsAllRequired() {
        List<Executable> checks = new ArrayList<>();
        for (Presence presence : List.of(Presence.BUSY, Presence.COLLAPSE)) {
            for (ChamberPowerState recorded : ChamberPowerState.values()) {
                checks.add(() -> assertTrue(ChamberPowerCoordinator.convertsOriginShell(presence, recorded, false, false, new Sealed(true)),
                        presence + "、" + recorded + "：LOW、停用、只剩永久封存 → 轉（不看 registry 的 power state）"));
                checks.add(() -> assertFalse(ChamberPowerCoordinator.convertsOriginShell(presence, recorded, true, false, new Sealed(true)),
                        presence + "、" + recorded + "：有電 → 不轉"));
                checks.add(() -> assertFalse(ChamberPowerCoordinator.convertsOriginShell(presence, recorded, false, true, new Sealed(true)),
                        presence + "、" + recorded + "：仍啟用 → 不轉"));
                checks.add(() -> assertFalse(ChamberPowerCoordinator.convertsOriginShell(presence, recorded, false, false, new Sealed(false)),
                        presence + "、" + recorded + "：不是只剩永久封存 → 不轉"));
            }
        }
        assertAll(checks);
    }

    /** 啟用或有電時，(4b) 在查 journal 之前就不成立：{@code permanentlySealedOnly} 一次都不被呼叫（對所有 presence 與 power state）。 */
    @Test
    void enabledOrPoweredNeverQueriesJournal() {
        List<Executable> checks = new ArrayList<>();
        for (Presence presence : Presence.values()) {
            for (ChamberPowerState recorded : ChamberPowerState.values()) {
                for (boolean[] input : new boolean[][] {{true, true}, {true, false}, {false, true}}) {
                    var sealed = new Sealed(true);
                    ChamberPowerCoordinator.convertsOriginShell(presence, recorded, input[0], input[1], sealed);
                    checks.add(() -> assertEquals(0, sealed.calls, presence + "、" + recorded + "、powered=" + input[0] + "、enabled=" + input[1] + "：不查 journal"));
                }
            }
        }
        assertAll(checks);
    }

    /** 其他 presence（旅程中、返還中、狀態未知、通道開）：(4a) 不成立；(4b) 不成立時不轉，不論 registry 記的是什麼。 */
    @Test
    void otherPresencesNeedTheRelease() {
        List<Executable> checks = new ArrayList<>();
        for (Presence presence : List.of(Presence.ARMING, Presence.ACTIVE, Presence.RETURNING, Presence.UNKNOWN, Presence.PASSAGE)) {
            for (ChamberPowerState recorded : ChamberPowerState.values()) {
                checks.add(() -> assertFalse(ChamberPowerCoordinator.convertsOriginShell(presence, recorded, true, true, new Sealed(true)),
                        presence + "、" + recorded + "：旅程中或狀態未知，啟用有電時不轉"));
                checks.add(() -> assertFalse(ChamberPowerCoordinator.convertsOriginShell(presence, recorded, false, false, new Sealed(false)),
                        presence + "、" + recorded + "：不是只剩永久封存時不轉"));
            }
        }
        assertAll(checks);
    }
}
