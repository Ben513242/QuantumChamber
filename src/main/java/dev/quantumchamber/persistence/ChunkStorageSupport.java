package dev.quantumchamber.persistence;

import dev.quantumchamber.mixin.ServerEntityManagerRecoveryStorageAccessor;
import dev.quantumchamber.mixin.ServerWorldRecoveryStorageAccessor;
import dev.quantumchamber.mixin.StorageIoWorkerRegionStorageAccessor;
import java.util.Optional;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.world.storage.EntityChunkDataAccess;
import net.minecraft.world.storage.RegionBasedStorage;
import net.minecraft.world.storage.StorageIoWorker;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * 區塊的存檔元件能不能做 {@link ChunkSaveCheckpoint}（1.7.0）。旅程收尾要確認區塊真的寫進磁碟，看的是原版寫入元件的失敗記錄；別的模組換掉那些元件時永遠核對不到，
 * 旅程收不了尾、艙一直被占住，所以出發前就要擋下。
 * <p>已知的例子是 C2ME 0.4.0 的預設設定：{@code StorageIoWorker} 底下的 region 儲存是 null。這裡看元件本身、不看模組名稱：C2ME 關掉那個設定就能用，其他拿掉原版元件的模組也會被擋下。
 * <p>元件在遊戲啟動時就決定，重試不會變好；這裡只看型別與欄位，不讀寫檔案，每次出發都問也沒有負擔。
 */
public final class ChunkStorageSupport {
    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");
    /** 給管理員的解法；出發被拒的 WARN 與 checkpoint 的例外都帶上。 */
    static final String FIX = "C2ME 的解法：關閉伺服器，把 config/c2me.toml 裡 [ioSystem] 的 replaceImpl 改成 false，再重開。";
    private static volatile boolean warned;

    private ChunkStorageSupport() {}

    /** 出發前問；做不到時記一次 WARN（每次啟動一次），寫明管理員怎麼處理。 */
    public static boolean supported(ServerWorld world) {
        var reason = unsupportedReason(world);
        if (reason.isPresent() && !warned) {
            warned = true;
            LOGGER.warn("有模組換掉了區塊的存檔元件，旅程會收不了尾，所以不出發：{}。{}", reason.get(), FIX);
        }
        return reason.isEmpty();
    }

    /** 做不到的原因；空的代表可以。 */
    static Optional<String> unsupportedReason(ServerWorld world) {
        var manager = ((ServerWorldRecoveryStorageAccessor) world).quantumchamber$entityManager();
        if (manager == null) return Optional.of("沒有原版的實體管理元件");
        var data = ((ServerEntityManagerRecoveryStorageAccessor) manager).quantumchamber$dataAccess();
        if (!(data instanceof EntityChunkDataAccess) || !(data instanceof EntityRecoverySaveAccess entities)) return Optional.of("實體的存檔元件是 " + typeOf(data));
        var worker = world.getChunkManager().getChunkIoWorker();
        if (!(worker instanceof StorageIoWorker blocks)) return Optional.of("區塊的存檔元件是 " + typeOf(worker));
        if (regionStorage(blocks) == null) return Optional.of("區塊的存檔元件底下沒有原版的 region 儲存");
        if (regionStorage(entities.quantumchamber$storageWorker()) == null) return Optional.of("實體的存檔元件底下沒有原版的 region 儲存");
        return Optional.empty();
    }

    /** 原版寫入元件底下的 region 儲存；被別的模組換掉時是 null。 */
    static RegionBasedStorage regionStorage(StorageIoWorker worker) { return worker == null ? null : ((StorageIoWorkerRegionStorageAccessor) worker).quantumchamber$regionStorage(); }

    private static String typeOf(Object component) { return component == null ? "空的" : component.getClass().getName(); }
}
