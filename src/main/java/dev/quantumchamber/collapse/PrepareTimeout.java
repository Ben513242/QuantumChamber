package dev.quantumchamber.collapse;

/** M9 T9 RED 骨架：等待提示的時點（GREEN 時補上）。 */
public final class PrepareTimeout {
    public static final int WAIT_PROMPT_TICKS = 0;

    private PrepareTimeout() {}

    public static boolean waitPromptDue(long since, long now) { return false; }

    public static boolean waitPrompt(long since, long now, boolean ownsDoor) { return false; }
}
