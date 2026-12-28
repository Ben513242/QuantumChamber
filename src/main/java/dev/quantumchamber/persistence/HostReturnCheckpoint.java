package dev.quantumchamber.persistence;

import dev.quantumchamber.mixin.PlayerManagerSaveInvoker;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.util.*;
import java.util.function.Predicate;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.nbt.NbtIo;
import net.minecraft.nbt.NbtSizeTracker;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.network.ServerPlayerEntity;
import net.minecraft.util.WorldSavePath;

/**
 * 1.3.3 S14：單人（與開放區網）的主機，重開世界時讀的是 {@code level.dat}，不是 {@code playerdata}。沒選門就返還的收尾移除旅程紀錄之前，主機目前的資料必須已在
 * {@code level.dat} 裡；否則在下一次存檔之前當機，主機會以「人在走廊」的舊資料重開，旅程紀錄卻已不在。專用伺服器沒有主機，一律不需要。
 */
public final class HostReturnCheckpoint {
    private HostReturnCheckpoint() {}

    /** 移除紀錄之前要不要先存檔：不是專用伺服器，而且參與者裡有主機。 */
    static boolean required(boolean dedicated,Collection<UUID> participants,Predicate<UUID> host) {
        return !dedicated && participants.stream().anyMatch(host);
    }

    public static boolean required(MinecraftServer server,SessionRecoveryRecord record) {
        return required(server.isDedicated(),record.participants().stream().map(SessionRecoveryRecord.Participant::playerUuid).toList(),id -> host(server,id).isPresent());
    }

    /** {@link #save} 的前置條件（相關 chunk 都已載入）；未就緒時下一個 tick 再問，不算失敗。 */
    public static boolean ready(MinecraftServer server,SessionRecoveryRecord record) {
        return MeasuredWorldSaveCheckpoint.chunks(server,record).entrySet().stream().allMatch(entry -> ChunkSaveCheckpoint.ready(entry.getKey(),entry.getValue()));
    }

    /**
     * 以主機目前的資料做一次世界存檔（走廊已清空、主機已在原艙），並核對 {@code level.dat} 真的寫進去：原版寫 {@code level.dat} 失敗只記 log、不丟例外。
     * 任何失敗都丟出，由呼叫端保留紀錄並退避重試。
     */
    public static void save(MinecraftServer server,SessionRecoveryRecord record) {
        var host=record.participants().stream().map(person -> host(server,person.playerUuid())).flatMap(Optional::stream).findFirst()
                .orElseThrow(() -> new IllegalStateException("主機不在線上"));
        ((PlayerManagerSaveInvoker)server.getPlayerManager()).quantumchamber$savePlayerData(host);
        ChunkSaveCheckpoint.save(server,MeasuredWorldSaveCheckpoint.chunks(server,record));
        try { verify(server.getSavePath(WorldSavePath.LEVEL_DAT),server.getPlayerManager().getUserData()); }
        catch(IOException failure) { throw new IllegalStateException("level.dat 沒有寫進主機目前的資料",failure); }
    }

    private static Optional<ServerPlayerEntity> host(MinecraftServer server,UUID id) {
        return Optional.ofNullable(server.getPlayerManager().getPlayer(id)).filter(player -> server.isHost(player.getGameProfile()));
    }

    /** {@code level.dat} 的主機資料就是 {@code expected}，並強制落到磁碟（之後移除的旅程紀錄也是強制落盤的）。 */
    static void verify(Path levelDat,NbtCompound expected) throws IOException {
        var saved=NbtIo.readCompressed(levelDat,NbtSizeTracker.ofUnlimitedBytes()).getCompound("Data").getCompound("Player");
        if(expected==null || !expected.equals(saved)) throw new IOException("level.dat 的主機資料不是這次存檔的內容");
        try(var channel=FileChannel.open(levelDat,StandardOpenOption.WRITE)) { channel.force(true); }
        DirectorySync.afterRename(levelDat);
    }
}
