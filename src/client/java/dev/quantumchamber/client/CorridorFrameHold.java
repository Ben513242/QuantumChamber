package dev.quantumchamber.client;

import com.mojang.blaze3d.platform.GlConst;
import com.mojang.blaze3d.platform.GlStateManager;
import com.mojang.blaze3d.systems.RenderSystem;
import dev.quantumchamber.superposition.SuperpositionWorld;
import net.minecraft.client.MinecraftClient;
import net.minecraft.client.gl.Framebuffer;
import net.minecraft.client.gl.SimpleFramebuffer;
import net.minecraft.client.gui.screen.DownloadingTerrainScreen;
import net.minecraft.client.network.ClientPlayerEntity;
import net.minecraft.client.world.ClientWorld;
import net.minecraft.util.Util;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.Vec3d;

/**
 * 1.5.0 P4：在走廊走到下一段時，人會被傳送到約 1500 格外新蓋好的走廊。那裡的牆還沒畫出來之前（約 0.2～0.3 秒），畫面停在上一格，不讓玩家看到整片天空；兩段走廊長得一樣，看起來
 * 像沒有中斷。最多停 {@value #MAX_MILLIS} 毫秒。
 * <p>世界照常在背後繪製（否則牆永遠畫不出來），只有送上螢幕的那一步改用複本，所以不影響 Sodium、Iris 或光影的繪製流程。只在 render thread 使用。
 */
public final class CorridorFrameHold {
    private static final long MAX_MILLIS = 1000;
    /** 近距離的位置修正不算換段。 */
    private static final double FAR = 64;
    private static Framebuffer copy;
    private static long until;

    private CorridorFrameHold() { }

    /** 收到伺服器的位置變更、還沒套用之前：這時主畫面緩衝裡還是上一格畫面。 */
    public static void beforeMove(MinecraftClient client, Vec3d delta) {
        if (client.world == null || !client.world.getRegistryKey().equals(SuperpositionWorld.KEY) || delta.lengthSquared() < FAR * FAR
                || client.currentScreen instanceof DownloadingTerrainScreen) return;
        var main = client.getFramebuffer();
        if (copy == null) copy = new SimpleFramebuffer(main.textureWidth, main.textureHeight, false, MinecraftClient.IS_SYSTEM_MAC);
        else if (copy.textureWidth != main.textureWidth || copy.textureHeight != main.textureHeight) copy.resize(main.textureWidth, main.textureHeight, MinecraftClient.IS_SYSTEM_MAC);
        RenderSystem.assertOnRenderThread();
        GlStateManager._glBindFramebuffer(GlConst.GL_READ_FRAMEBUFFER, main.fbo);
        GlStateManager._glBindFramebuffer(GlConst.GL_DRAW_FRAMEBUFFER, copy.fbo);
        GlStateManager._glBlitFrameBuffer(0, 0, main.textureWidth, main.textureHeight, 0, 0, copy.textureWidth, copy.textureHeight, GlConst.GL_COLOR_BUFFER_BIT, GlConst.GL_NEAREST);
        GlStateManager._glBindFramebuffer(GlConst.GL_FRAMEBUFFER, 0);
        until = Util.getMeasuringTimeMs() + MAX_MILLIS;
    }

    /** 這一格要送上螢幕的畫面：等待中是複本，其他時候是 {@code current}。 */
    public static Framebuffer presented(MinecraftClient client, Framebuffer current) {
        if (until == 0) return current;
        if (client.world == null || client.player == null || !client.world.getRegistryKey().equals(SuperpositionWorld.KEY) || Util.getMeasuringTimeMs() >= until
                || drawn(client, client.world, client.player)) {
            until = 0;
            return current;
        }
        return copy;
    }

    /** 眼睛所在的區段，以及視線方向 32 格內、腳下有地板（仍是走廊）的區段都畫好了。背後與走廊外面不等：前者看不到，後者永遠不會畫。 */
    private static boolean drawn(MinecraftClient client, ClientWorld world, ClientPlayerEntity player) {
        var eye = player.getEyePos();
        if (!ready(client, world, BlockPos.ofFloored(eye))) return false;
        var look = player.getRotationVector();
        for (var side : Direction.Type.HORIZONTAL) {
            if (look.x * side.getOffsetX() + look.z * side.getOffsetZ() < 0.3) continue;
            for (int distance = 16; distance <= 32; distance += 16) {
                var ahead = BlockPos.ofFloored(eye).offset(side, distance);
                if (!arrived(world, ahead)) return false;
                if (floorBelow(world, ahead) && !ready(client, world, ahead)) return false;
            }
        }
        return true;
    }

    private static boolean ready(MinecraftClient client, ClientWorld world, BlockPos pos) {
        return arrived(world, pos) && client.worldRenderer.isRenderingReady(pos);
    }

    /** 區塊資料到了沒。客戶端的 {@code World.isChunkLoaded} 永遠回 true，所以問 chunk manager。 */
    private static boolean arrived(ClientWorld world, BlockPos pos) {
        return world.getChunkManager().isChunkLoaded(pos.getX() >> 4, pos.getZ() >> 4);
    }

    private static boolean floorBelow(ClientWorld world, BlockPos pos) {
        for (int down = 1; down <= 6; down++) if (!world.getBlockState(pos.down(down)).isAir()) return true;
        return false;
    }
}
