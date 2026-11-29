package net.godwand.client;

import net.godwand.item.GodWandItem;

final class SkillWheelSelection {
    static final int PAGE_SIZE = 10;

    static int pageCount() {
        return pageCount(GodWandItem.TOTAL_MODES);
    }

    static int pageCount(int totalModes) {
        return Math.max(1, (Math.max(1, totalModes) + PAGE_SIZE - 1) / PAGE_SIZE);
    }

    static int pageOf(int mode) {
        return Math.max(0, mode) / PAGE_SIZE;
    }

    static int stepPage(int currentPage, int delta, int totalModes) {
        int pages = pageCount(totalModes);
        return Math.floorMod(currentPage + delta, pages);
    }

    /** Returns the fixed 10-slot wheel sector (0..9) at wheel-space coordinates, or -1 inside the center deadzone. */
    static int slotAt(double x, double y) {
        if (x * x + y * y < 48 * 48) return -1;
        double angle = Math.atan2(y, x) + Math.PI / 2;
        return Math.floorMod((int) Math.floor(angle / (Math.PI * 2 / PAGE_SIZE) + 0.5), PAGE_SIZE);
    }

    static int modeAt(double x, double y) {
        return modeAt(x, y, 0, GodWandItem.TOTAL_MODES);
    }

    static int modeAt(double x, double y, int page) {
        return modeAt(x, y, page, GodWandItem.TOTAL_MODES);
    }

    static int modeAt(double x, double y, int page, int totalModes) {
        int slot = slotAt(x, y);
        if (slot < 0) return -1;
        int mode = Math.max(0, page) * PAGE_SIZE + slot;
        return mode < totalModes ? mode : -1;
    }

    /** Returns -1 for the left page arrow, +1 for the right page arrow, or 0 otherwise (both stay inside r < 48). */
    static int pageArrowAt(double x, double y) {
        if (y < 2 || y > 22) return 0;
        if (x >= -38 && x <= -14) return -1;
        if (x >= 14 && x <= 38) return 1;
        return 0;
    }

    /** Moves {@code steps} enabled skills forward (negative: backward), skipping bits set in {@code disabledMask}. */
    static int cycle(int current, int steps, int disabledMask) {
        int n = GodWandItem.TOTAL_MODES, mode = current, dir = Integer.signum(steps);
        for (int i = 0; i < Math.abs(steps); i++) {
            int next = mode;
            do next = Math.floorMod(next + dir, n); while ((disabledMask >> next & 1) != 0 && next != mode);
            if ((disabledMask >> next & 1) != 0) return current; // every other skill is disabled
            mode = next;
        }
        return mode;
    }
}
