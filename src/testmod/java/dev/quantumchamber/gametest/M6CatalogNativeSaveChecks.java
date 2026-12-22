package dev.quantumchamber.gametest;

import dev.quantumchamber.universe.DesiredAvailability;
import dev.quantumchamber.universe.UniverseCatalogStore;
import dev.quantumchamber.universe.UniverseRegistryState;
import net.minecraft.test.TestContext;
import net.minecraft.util.WorldSavePath;
import org.apache.logging.log4j.Level;

/**
 * 1.3.3 S4：宇宙目錄的正式檔被外部改過時，原生存檔（autosave、/save-all、停服）不把核對失敗丟進原版存檔鏈。防的風險是
 * 整台伺服器在 autosave 崩潰、停服存檔在同一點中斷。這項核對只在有 server owner 的 schema2 catalog 上發生，所以用真 server 驗；
 * 寫入失敗的情形在 JUnit（{@code UniverseRegistryStateTest}）。整段在同一個 tick 內同步完成，結束前把正式檔放回原內容。
 */
final class M6CatalogNativeSaveChecks {
    private M6CatalogNativeSaveChecks() {}

    static void externallyChangedFileIsNotOverwrittenAndDoesNotThrow(TestContext context) throws Exception {
        var server = context.getWorld().getServer();
        var id = M6UniverseReloadGameTests.allocate(server);
        var catalog = UniverseRegistryState.get(server);
        var file = server.getSavePath(WorldSavePath.ROOT).resolve("data").resolve(UniverseRegistryState.STATE_ID + ".dat");
        var lookup = server.getRegistryManager();
        var checked = UniverseCatalogStore.read(file);
        var external = checked.copy();
        external.putInt("DataVersion", checked.getInt("DataVersion") + 1);
        catalog.changeAvailability(id, DesiredAvailability.DISABLED);
        boolean restored = false;
        try (var logs = new LogCapture(UniverseRegistryState.class.getName())) {
            UniverseCatalogStore.write(file, external);

            catalog.save(file.toFile(), lookup);
            catalog.save(file.toFile(), lookup);

            context.assertTrue(catalog.isDirty(), "CATALOG_NATIVE：核對失敗後應保持 dirty");
            context.assertTrue(catalog.flushedRecords().get(id).desiredAvailability() == DesiredAvailability.EAGER_ENABLED, "CATALOG_NATIVE：flushed 不應前進");
            context.assertTrue(external.equals(UniverseCatalogStore.read(file)), "CATALOG_NATIVE：外部改過的正式檔不應被覆寫");
            context.assertTrue(errors(logs) == 1, "CATALOG_NATIVE：同一段失敗期間應只記一則 ERROR，實際 " + errors(logs));
            boolean checkedThrows = false;
            try { catalog.flush(server); } catch (IllegalStateException expected) { checkedThrows = true; }
            context.assertTrue(checkedThrows, "CATALOG_NATIVE：checked flush 應照舊丟出");

            UniverseCatalogStore.write(file, checked);
            restored = true;
            catalog.save(file.toFile(), lookup);

            context.assertTrue(!catalog.isDirty(), "CATALOG_NATIVE：正式檔恢復後應寫得進去");
            context.assertTrue(catalog.flushedRecords().get(id).desiredAvailability() == DesiredAvailability.DISABLED, "CATALOG_NATIVE：恢復後 flushed 應前進");
            context.assertTrue(UniverseRegistryState.fromNbt(UniverseCatalogStore.read(file).getCompound("data")).records().equals(catalog.records()),
                    "CATALOG_NATIVE：恢復後磁碟內容應等於 current");
            context.assertTrue(errors(logs) == 1, "CATALOG_NATIVE：恢復後不應再記 ERROR，實際 " + errors(logs));
        } finally {
            // 中途失敗時把正式檔放回原內容，不影響同一個 server 的其他 batch；之後的寫出會帶著 current。
            if (!restored) UniverseCatalogStore.write(file, checked);
        }
    }

    private static int errors(LogCapture logs) {
        return logs.matching(Level.ERROR, "Universe catalog 原生存檔沒有確認寫出").size();
    }
}
