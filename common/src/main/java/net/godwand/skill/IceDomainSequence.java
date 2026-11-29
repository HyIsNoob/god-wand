package net.godwand.skill;

/** Ice Domain cutscene clocks, frost wave propagation, and freeze drain curves. Pure functions shared by server and client. */
public final class IceDomainSequence {
    private IceDomainSequence() {}

    /** Cutscene shot starts (20 ticks/s): 0 wand planted, 1 snowflake top-down, 2 frost wave, 3 mob close-up, 4 ice column + crown, 5 crystal world, 6 glide back. */
    public static final int[] SHOT_STARTS = {0, 40, 90, 140, 170, 210, 240};
    public static final int CUTSCENE_TICKS = 260;

    /** Frost wave expansion window during the cutscene. */
    public static final int WAVE_START = 90;
    public static final int WAVE_END = 170;

    /** Climax beats: ice column rise and spiky crown burst. */
    public static final int COLUMN_START = 170;
    public static final int CROWN_BURST = 188;
    public static final int WORLD_WIDE = 210;
    public static final int RETURN_START = 240;

    /** Max concurrent Ice Domain casts per world. */
    public static final int MAX_TASKS_PER_WORLD = 4;

    /** Health floor for frozen players (1 heart = 2.0 HP). */
    public static final float PLAYER_FLOOR_HP = 2.0f;
    /** Freeze ticks removed per thaw attack by a trapped player. */
    public static final int HIT_THAW_REDUCTION = 20;
    /** Ticks over which the cold night eases in and eases back out after the domain ends. */
    public static final int NIGHT_FADE_IN = 45;
    public static final int NIGHT_FADE_OUT = 50;

    private static double smooth(double x) {
        x = Math.max(0.0, Math.min(1.0, x));
        return x * x * (3.0 - 2.0 * x);
    }

    /** Active cutscene shot index 0..6 for the given tick age. */
    public static int shot(double age) {
        for (int i = SHOT_STARTS.length - 1; i >= 0; i--) {
            if (age >= SHOT_STARTS[i]) return i;
        }
        return 0;
    }

    /** Tick at which the expanding frost wave reaches {@code distance} blocks inside a domain of {@code radiusBlocks}. */
    public static double waveArrival(double distance, double radiusBlocks) {
        if (radiusBlocks <= 0.0) return WAVE_START;
        double u = Math.max(0.0, Math.min(1.0, distance / radiusBlocks));
        return WAVE_START + (WAVE_END - WAVE_START) * u;
    }

    /** Current radius (in blocks) reached by the frost wave at cutscene tick {@code age}. */
    public static double waveRadius(double age, double radiusBlocks) {
        if (age < WAVE_START || radiusBlocks <= 0.0) return 0.0;
        if (age >= WAVE_END) return radiusBlocks;
        return radiusBlocks * (age - WAVE_START) / (double) (WAVE_END - WAVE_START);
    }

    /**
     * Health drained this tick for a frozen entity.
     * Players drain smoothly toward {@link #PLAYER_FLOOR_HP} (1 heart); non-players drain toward 0.
     */
    public static double drainPerTick(float maxHealth, float health, boolean player, int ticksLeft) {
        double floor = player ? PLAYER_FLOOR_HP : 0.0;
        if (ticksLeft <= 0 || health <= floor) return 0.0;
        double remaining = health - floor;
        return Math.min(remaining, remaining / ticksLeft);
    }

    /** Remaining freeze ticks after a trapped player lands one thaw attack. */
    public static int thawTicksAfterHit(int ticksLeft) {
        return Math.max(0, ticksLeft - HIT_THAW_REDUCTION);
    }

    /** Immediate health cost applied when a trapped player speeds up their thaw with one attack. */
    public static double hitThawDrain(float maxHealth, float health, boolean player, int ticksLeft) {
        int next = thawTicksAfterHit(ticksLeft);
        int removed = ticksLeft - next;
        if (removed <= 0) return 0.0;
        double floor = player ? PLAYER_FLOOR_HP : 0.0;
        if (health <= floor) return 0.0;
        return Math.min(health - floor, drainPerTick(maxHealth, health, player, ticksLeft) * removed);
    }

    /** Compresses remaining freeze duration when the domain ends or is cancelled, preserving the same end health. */
    public static int thawRemaining(int ticksLeft, int thawTicks) {
        if (ticksLeft <= 0 || thawTicks <= 0) return 0;
        return Math.min(ticksLeft, thawTicks);
    }

    /** Cold night intensity 0..1: falls during the opening, holds across cutscene + domain, eases back once {@code endAge >= 0}. */
    public static double nightDepth(double age, double endAge) {
        double in = smooth(age / NIGHT_FADE_IN);
        if (endAge < 0.0) return in;
        return in * (1.0 - smooth(endAge / NIGHT_FADE_OUT));
    }
}
