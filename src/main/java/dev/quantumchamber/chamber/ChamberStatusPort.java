package dev.quantumchamber.chamber;

import java.util.Objects;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;

/**
 * G1 拿望遠鏡右鍵查看（spec 3.2、第 7 節、D-9）：控制器往 {@code status} 套件的反轉介面。{@code chamber} 不 import {@code status} 與 {@code collapse}，
 * 由 {@code StatusModule.initialize()} 在 mod 初始化時安裝實作（比照 {@link ChamberCollapsePort}、{@link ChamberSessions#install}）。
 * <p>沒有安裝時是 {@link #NONE}：什麼都不做（例如只有 chamber 的 JUnit）。實作只在 server thread 呼叫，例外由實作自己接住（讀碼勘誤第 23 點）。
 */
@FunctionalInterface
public interface ChamberStatusPort {
    /** 沒有安裝時：什麼都不做。 */
    ChamberStatusPort NONE = (player, world, controller) -> { };

    /** {@code player} 主手拿望遠鏡、不蹲下，右鍵了 {@code world} 裡 {@code controller} 這座控制器（server 端）。 */
    void click(ServerPlayerEntity player, ServerWorld world, BlockPos controller);

    /** 安裝實作（取代之前安裝的）。 */
    static void install(ChamberStatusPort replacement) {
        Installed.port = Objects.requireNonNull(replacement, "port");
    }

    /** 目前安裝的實作；沒有安裝時是 {@link #NONE}。 */
    static ChamberStatusPort get() {
        return Installed.port;
    }

    /** 安裝點：介面不能有可變的 static 欄位，所以放在這個巢狀類別。 */
    final class Installed {
        private static volatile ChamberStatusPort port = NONE;

        private Installed() { }
    }
}
