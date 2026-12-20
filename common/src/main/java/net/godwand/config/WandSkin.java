package net.godwand.config;

import net.minecraft.network.chat.Component;

public enum WandSkin {
    AUTO("auto", "skin.godwand.auto"),
    DEFAULT("default", "skin.godwand.default"),
    AQUA_HEARTIA("aqua_heartia", "skin.godwand.aqua_heartia"),
    SHADOW_BLADE("shadow_blade", "skin.godwand.shadow_blade"),
    SILENT_WITCH("silent_witch", "skin.godwand.silent_witch"),
    COMMAND_STAFF("command_staff", "skin.godwand.command_staff"),
    ALASTOR_WAND("alastor_wand", "skin.godwand.alastor_wand"),
    EA("ea", "skin.godwand.ea"),
    FIST("fist", "skin.godwand.fist");

    public static final java.util.List<String> COSMETIC_NAMES = java.util.List.of(
            "Magitech Wand", "Aqua Heartia", "Shadow Blade", "Silent Witch", "Command Staff", "Alastor", "Ea");

    private final String id;
    private final String translationKey;

    WandSkin(String id, String translationKey) {
        this.id = id;
        this.translationKey = translationKey;
    }

    public String getId() {
        return id;
    }

    public Component getDisplayName() {
        return Component.translatable(translationKey);
    }

    /** Only explicit anvil names, never the default translated item name. */
    public static WandSkin cosmeticName(String name) {
        return switch (name.strip().toLowerCase(java.util.Locale.ROOT)) {
            case "god wand", "magitech wand", "魔导科技法杖" -> DEFAULT;
            case "aqua heartia", "aqua", "水之心" -> AQUA_HEARTIA;
            case "shadow blade", "暗影之刃" -> SHADOW_BLADE;
            case "silent witch", "silent witch staff", "沉默魔女之杖" -> SILENT_WITCH;
            case "command staff", "命令法杖" -> COMMAND_STAFF;
            case "alastor", "alastor wand", "阿拉斯托魔杖" -> ALASTOR_WAND;
            case "ea", "乖离剑" -> EA;
            default -> null;
        };
    }

    public static WandSkin fromId(String id) {
        for (WandSkin skin : values()) {
            if (skin.id.equalsIgnoreCase(id)) return skin;
        }
        return AUTO;
    }
}
