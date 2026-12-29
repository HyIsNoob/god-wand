package net.godwand.item;

/** Display order is separate from persistent IDs, packet masks and cooldown slots.
 *  All loaders share Crimson at 12 and Enuma Elish at 13. */
public final class SkillModes {
    private static final int[] ORDER = {0,1,2,4,3,5,6,7,10,9,11,8,12,13,14,15};
    public static final int MASK;
    static {
        int bits = 0;
        for (int mode : ORDER) bits |= 1 << mode;
        MASK = bits;
    }

    private SkillModes() {}

    public static int count() { return ORDER.length; }
    public static boolean available(int id) {
        return id >= 0 && id < GodWandItem.TOTAL_MODES && (MASK & (1 << id)) != 0;
    }
    public static int idAt(int position) {
        return position >= 0 && position < ORDER.length ? ORDER[position] : -1;
    }
    public static int positionOf(int id) {
        for (int i = 0; i < ORDER.length; i++) if (ORDER[i] == id) return i;
        return -1;
    }
}
