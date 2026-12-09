package net.godwand.api.client;

import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.Supplier;
import net.godwand.client.ClientServerConfig;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

/**
 * Client-side API allowing external God Wand addons (such as mob-caster or companion addons)
 * to integrate their settings directly into God Wand's built-in configuration screen.
 */
public final class GodWandConfigApi {
    /** Builder passed to {@link AddonConfigProvider#build(Builder, boolean)} to populate widgets. */
    public interface Builder {
        Builder section(Component title);

        Builder toggle(Component label, BooleanSupplier getter, Consumer<Boolean> setter,
                       boolean serverOption, boolean fullWidth);

        default Builder toggle(Component label, BooleanSupplier getter, Consumer<Boolean> setter,
                               boolean serverOption) {
            return toggle(label, getter, setter, serverOption, false);
        }

        Builder intSlider(Component label, int current, int min, int max, int step,
                          IntConsumer setter, boolean serverOption, boolean fullWidth);

        default Builder intSlider(Component label, int current, int min, int max, int step,
                                  IntConsumer setter, boolean serverOption) {
            return intSlider(label, current, min, max, step, setter, serverOption, false);
        }

        Builder floatSlider(Component label, float current, float min, float max, float step, String suffix,
                            Consumer<Float> setter, boolean serverOption, boolean fullWidth);

        default Builder floatSlider(Component label, float current, float min, float max, float step, String suffix,
                                    Consumer<Float> setter, boolean serverOption) {
            return floatSlider(label, current, min, max, step, suffix, setter, serverOption, false);
        }

        <T> Builder cycle(Component label, List<T> values, Supplier<T> getter, Consumer<T> setter,
                          Function<T, Component> formatter, boolean serverOption, boolean fullWidth);

        default <T> Builder cycle(Component label, List<T> values, Supplier<T> getter, Consumer<T> setter,
                                  Function<T, Component> formatter, boolean serverOption) {
            return cycle(label, values, getter, setter, formatter, serverOption, false);
        }

        Builder subScreen(Component label, Function<Screen, Screen> screenFactory, boolean fullWidth);

        default Builder subScreen(Component label, Function<Screen, Screen> screenFactory) {
            return subScreen(label, screenFactory, true);
        }

        Builder action(Component label, Runnable onPress, boolean serverOption, boolean fullWidth);

        default Builder action(Component label, Runnable onPress, boolean serverOption) {
            return action(label, onPress, serverOption, false);
        }
    }

    /** Configuration provider registered by a God Wand addon mod on the client. */
    public interface AddonConfigProvider {
        String id();

        Component title();

        void build(Builder builder, boolean canEditServer);

        default void onSave() {}

        default void onReset(boolean canEditServer) {}
    }

    private static final CopyOnWriteArrayList<AddonConfigProvider> PROVIDERS = new CopyOnWriteArrayList<>();

    private GodWandConfigApi() {}

    /** Registers or replaces an addon configuration provider by its unique {@link AddonConfigProvider#id()}. */
    public static synchronized void register(AddonConfigProvider provider) {
        if (provider == null) return;
        String id = provider.id();
        if (id == null || id.isBlank() || provider.title() == null) return;
        PROVIDERS.removeIf(existing -> id.equals(existing.id()));
        PROVIDERS.add(provider);
    }

    /** Unregisters the provider matching {@code id}. Returns true if one was removed. */
    public static synchronized boolean unregister(String id) {
        if (id == null || id.isBlank()) return false;
        return PROVIDERS.removeIf(existing -> id.equals(existing.id()));
    }

    /** Returns an immutable snapshot of all registered addon config providers. */
    public static List<AddonConfigProvider> providers() {
        return List.copyOf(PROVIDERS);
    }

    /** True if at least one addon config provider is currently registered. */
    public static boolean hasProviders() {
        return !PROVIDERS.isEmpty();
    }

    /** True if the local client is allowed to edit server-synced settings. */
    public static boolean canEditServerConfig() {
        return !ClientServerConfig.isSynced() || ClientServerConfig.canEdit();
    }
}
