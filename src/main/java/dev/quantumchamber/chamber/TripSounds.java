package dev.quantumchamber.chamber;

import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.sound.SoundCategory;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/** 旅程的四種提示音（1.6.0 C4）。都是原版音效、跟著「方塊」音量，只送給指定的那位玩家，附近的人聽不到。 */
public enum TripSounds {
    /** 只差關門就會出發（{@link DepartureCue}）。 */
    READY_TO_DEPART(SoundEvents.BLOCK_AMETHYST_BLOCK_CHIME, 1.0F),
    /** 選門已寫入，之後不能改選；回到艙內時播（{@link DoorLockedCue}）。 */
    DOOR_LOCKED(SoundEvents.ITEM_LODESTONE_COMPASS_LOCK, 1.0F),
    /** 門口的量子膜變成可以穿過。 */
    PASSAGE_OPENED(SoundEvents.BLOCK_BEACON_ACTIVATE, 1.0F),
    /** 出發或點門被拒。 */
    REFUSED(SoundEvents.BLOCK_NOTE_BLOCK_BASS.value(), 0.6F);

    private static final Logger LOGGER = LoggerFactory.getLogger("quantumchamber");
    private final SoundEvent sound;
    private final float pitch;

    TripSounds(SoundEvent sound, float pitch) {
        this.sound = sound;
        this.pitch = pitch;
    }

    public SoundEvent sound() { return sound; }

    public static void initialize() {
        DepartureCue.initialize();
        DoorLockedCue.initialize();
    }

    /** 玩家是 null 或送出丟出時不做事（只記 DEBUG）：提示音不影響流程。 */
    public void play(PlayerEntity player) {
        if (player == null) return;
        try { player.playSoundToPlayer(sound, SoundCategory.BLOCKS, 1.0F, pitch); }
        catch (RuntimeException failure) { LOGGER.debug("提示音沒有送出（{}）：{}", this, failure.toString()); }
    }
}
