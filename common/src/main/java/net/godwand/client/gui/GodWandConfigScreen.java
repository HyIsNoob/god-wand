package net.godwand.client.gui;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleFunction;
import java.util.function.Function;
import java.util.function.IntConsumer;
import java.util.function.IntFunction;
import java.util.function.Supplier;
import net.godwand.api.client.GodWandConfigApi;
import net.godwand.client.ClientServerConfig;
import net.godwand.config.GodWandConfig;
import net.godwand.config.WandSkin;
import net.godwand.network.BlockDominionInputPayload;
import net.godwand.network.ServerConfigUpdatePayload;
import net.godwand.platform.Services;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractSliderButton;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.CommonComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

public class GodWandConfigScreen extends Screen {
    public enum Tab {
        CLIENT("gui.godwand.config.tab.client"),
        SERVER("gui.godwand.config.tab.server"),
        TERRAIN("gui.godwand.config.tab.terrain"),
        SKILLS("gui.godwand.config.tab.skills"),
        ADDONS("gui.godwand.config.tab.addons");

        final String translationKey;

        Tab(String translationKey) {
            this.translationKey = translationKey;
        }
    }

    private static final int ROW_HEIGHT = 20;
    private static final int ROW_GAP = 4;
    private static final int HEADER_HEIGHT = 16;
    private static final int SCROLL_STEP = 22;

    private static final class ScrollEntry {
        final Component header;
        final AbstractWidget widget;
        final int x;
        final int baseY;

        ScrollEntry(Component header, int x, int baseY) {
            this.header = header;
            this.widget = null;
            this.x = x;
            this.baseY = baseY;
        }

        ScrollEntry(AbstractWidget widget, int baseY) {
            this.header = null;
            this.widget = widget;
            this.x = widget.getX();
            this.baseY = baseY;
        }
    }

    private final Screen parent;
    private final List<ScrollEntry> scrollEntries = new ArrayList<>();

    private Tab activeTab = Tab.CLIENT;
    private GodWandConfig.Server serverDraft;
    private int seenServerRevision = -1;
    private boolean clientDirty;
    private boolean serverDirty;
    private boolean addonDirty;

    private int scrollOffset;
    private int maxScroll;
    private int viewportLeft;
    private int viewportRight;
    private int scrollTop;
    private int scrollBottom;
    private int colLeft;
    private int colRight;
    private int colWidth;
    private int fullWidth;
    private int buildY;

    private Button scrollUpButton;
    private Button scrollDownButton;
    private Button resetTabButton;
    private Button applyButton;

    public GodWandConfigScreen(Screen parent) {
        super(Component.translatable("gui.godwand.config.title"));
        this.parent = parent;
        this.serverDraft = ClientServerConfig.workingCopy();
        this.seenServerRevision = ClientServerConfig.revision();
    }

    private boolean canEditServer() {
        return !ClientServerConfig.isSynced() || ClientServerConfig.canEdit();
    }

    private boolean hasPendingChanges() {
        return clientDirty || (serverDirty && canEditServer()) || addonDirty;
    }

    private static Component toggleLabel(String key, boolean enabled) {
        return toggleLabel(Component.translatable(key), enabled);
    }

    private static Component toggleLabel(Component label, boolean enabled) {
        return Component.translatable("gui.godwand.config.option_state",
                label,
                enabled ? CommonComponents.OPTION_ON : CommonComponents.OPTION_OFF);
    }

    private static Component valueLabel(String key, String value) {
        return valueLabel(Component.translatable(key), Component.literal(value));
    }

    private static Component valueLabel(String key, Component value) {
        return valueLabel(Component.translatable(key), value);
    }

    private static Component valueLabel(Component label, Component value) {
        return Component.translatable("gui.godwand.config.option_state", label, value);
    }

    private static String formatOneDecimal(double val) {
        return String.format(Locale.ROOT, "%.1f", val);
    }

    private static String nextCycleValue(String current, String... values) {
        for (int i = 0; i < values.length; i++) {
            if (values[i].equals(current)) {
                return values[(i + 1) % values.length];
            }
        }
        return values[0];
    }

    private static Component targetModeLabel(String key, String mode) {
        String modeKey = switch (mode) {
            case "all" -> "gui.godwand.config.target.all";
            case "hostile" -> "gui.godwand.config.target.hostile";
            default -> "gui.godwand.config.target.no_pets";
        };
        return valueLabel(key, Component.translatable(modeKey));
    }

    private static Component vfxQualityLabel(boolean lite) {
        return valueLabel("gui.godwand.config.vfx_quality",
                Component.translatable(lite ? "gui.godwand.config.vfx_quality.lite" : "gui.godwand.config.vfx_quality.full"));
    }

    @Override
    protected void init() {
        scrollEntries.clear();

        List<Tab> visibleTabs = new ArrayList<>();
        visibleTabs.add(Tab.CLIENT);
        visibleTabs.add(Tab.SERVER);
        visibleTabs.add(Tab.TERRAIN);
        visibleTabs.add(Tab.SKILLS);
        if (GodWandConfigApi.hasProviders()) {
            visibleTabs.add(Tab.ADDONS);
        } else if (activeTab == Tab.ADDONS) {
            activeTab = Tab.CLIENT;
        }

        int panelWidth = Math.min(356, Math.max(220, this.width - 16));
        int panelLeft = this.width / 2 - panelWidth / 2;
        int scrollBarStrip = 16;
        viewportLeft = panelLeft;
        viewportRight = panelLeft + panelWidth - scrollBarStrip;
        colLeft = viewportLeft + 6;
        fullWidth = Math.max(180, (viewportRight - viewportLeft) - 12);
        colWidth = (fullWidth - 8) / 2;
        colRight = colLeft + colWidth + 8;

        scrollTop = 46;
        int footerY = this.height - 26;
        scrollBottom = Math.max(scrollTop + 44, footerY - 6);

        int tabGap = 4;
        int tabWidth = (panelWidth - tabGap * (visibleTabs.size() - 1)) / visibleTabs.size();
        for (int i = 0; i < visibleTabs.size(); i++) {
            Tab tab = visibleTabs.get(i);
            int tx = panelLeft + i * (tabWidth + tabGap);
            Button btn = addRenderableWidget(Button.builder(Component.translatable(tab.translationKey), b -> switchTab(tab))
                    .bounds(tx, 22, tabWidth, 20)
                    .build());
            btn.active = tab != activeTab;
        }

        int scrollBtnX = viewportRight + 3;
        scrollUpButton = addRenderableWidget(Button.builder(Component.literal("\u25B2"), b -> scrollBy(-SCROLL_STEP))
                .bounds(scrollBtnX, scrollTop, 13, 14)
                .build());
        scrollDownButton = addRenderableWidget(Button.builder(Component.literal("\u25BC"), b -> scrollBy(SCROLL_STEP))
                .bounds(scrollBtnX, scrollBottom - 14, 13, 14)
                .build());

        int footerGap = 6;
        int footerBtnWidth = Math.min(106, (panelWidth - footerGap * 2) / 3);
        int footerLeft = this.width / 2 - (footerBtnWidth * 3 + footerGap * 2) / 2;
        resetTabButton = addRenderableWidget(Button.builder(Component.translatable("gui.godwand.config.reset_tab"), b -> resetActiveTab())
                .bounds(footerLeft, footerY, footerBtnWidth, 20)
                .build());
        applyButton = addRenderableWidget(Button.builder(Component.translatable("gui.godwand.config.apply"), b -> applyChanges(false))
                .bounds(footerLeft + footerBtnWidth + footerGap, footerY, footerBtnWidth, 20)
                .build());
        addRenderableWidget(Button.builder(CommonComponents.GUI_DONE, b -> onClose())
                .bounds(footerLeft + (footerBtnWidth + footerGap) * 2, footerY, footerBtnWidth, 20)
                .build());

        buildY = scrollTop + 6;
        switch (activeTab) {
            case CLIENT -> buildClientTab();
            case SERVER -> buildServerTab();
            case TERRAIN -> buildTerrainTab();
            case SKILLS -> buildSkillsTab();
            case ADDONS -> buildAddonsTab();
        }

        int contentHeight = (buildY - scrollTop) + 4;
        int viewportHeight = scrollBottom - scrollTop;
        maxScroll = Math.max(0, contentHeight - viewportHeight);
        scrollOffset = Math.max(0, Math.min(scrollOffset, maxScroll));
        updateActionButtons();
        updateScrollPositions();
    }

    private void switchTab(Tab tab) {
        if (activeTab == tab) return;
        activeTab = tab;
        scrollOffset = 0;
        rebuildWidgets();
    }

    private void scrollBy(int delta) {
        if (maxScroll <= 0) return;
        int next = Mth.clamp(scrollOffset + delta, 0, maxScroll);
        if (next != scrollOffset) {
            scrollOffset = next;
            updateScrollPositions();
        }
    }

    private void updateActionButtons() {
        boolean hasScroll = maxScroll > 0;
        scrollUpButton.visible = hasScroll;
        scrollDownButton.visible = hasScroll;
        scrollUpButton.active = hasScroll && scrollOffset > 0;
        scrollDownButton.active = hasScroll && scrollOffset < maxScroll;
        resetTabButton.active = activeTab == Tab.CLIENT
                || (activeTab == Tab.ADDONS ? GodWandConfigApi.hasProviders() : canEditServer());
        applyButton.active = hasPendingChanges();
    }

    private void updateScrollPositions() {
        for (ScrollEntry entry : scrollEntries) {
            if (entry.widget == null) continue;
            int wy = entry.baseY - scrollOffset;
            entry.widget.setY(wy);
            entry.widget.visible = (wy + entry.widget.getHeight() > scrollTop + 2) && (wy < scrollBottom - 2);
        }
        updateActionButtons();
    }

    private void addSection(String translationKey) {
        addSectionComponent(Component.translatable(translationKey));
    }

    private void addSectionComponent(Component title) {
        scrollEntries.add(new ScrollEntry(title, colLeft, buildY));
        buildY += HEADER_HEIGHT;
    }

    private void addRowGap() {
        buildY += ROW_HEIGHT + ROW_GAP;
    }

    private AbstractWidget addScrollWidget(AbstractWidget widget, int baseY) {
        addWidget(widget);
        scrollEntries.add(new ScrollEntry(widget, baseY));
        return widget;
    }

    private void addToggle(int x, int w, int y, String key, BooleanSupplier getter, Consumer<Boolean> setter, boolean enabled) {
        Button btn = Button.builder(toggleLabel(key, getter.getAsBoolean()), b -> {
            boolean next = !getter.getAsBoolean();
            setter.accept(next);
            b.setMessage(toggleLabel(key, next));
            updateActionButtons();
        }).bounds(x, y, w, ROW_HEIGHT).build();
        btn.active = enabled;
        addScrollWidget(btn, y);
    }

    private void addButton(int x, int w, int y, Component label, Consumer<Button> onPress, boolean enabled) {
        Button btn = Button.builder(label, onPress::accept).bounds(x, y, w, ROW_HEIGHT).build();
        btn.active = enabled;
        addScrollWidget(btn, y);
    }

    private void addSlider(int x, int w, int y, double initialNorm, DoubleFunction<Component> labelFn,
                           DoubleConsumer applyFn, boolean enabled) {
        AbstractSliderButton slider = new AbstractSliderButton(x, y, w, ROW_HEIGHT, labelFn.apply(initialNorm),
                Mth.clamp(initialNorm, 0.0, 1.0)) {
            @Override
            protected void updateMessage() {
                setMessage(labelFn.apply(this.value));
            }

            @Override
            protected void applyValue() {
                applyFn.accept(this.value);
                updateActionButtons();
            }
        };
        slider.active = enabled;
        addScrollWidget(slider, y);
    }

    private void addClientToggle(int x, int w, String key, BooleanSupplier getter, Consumer<Boolean> setter) {
        addToggle(x, w, buildY, key, getter, v -> {
            setter.accept(v);
            clientDirty = true;
        }, true);
    }

    private void addServerToggle(int x, int w, String key, BooleanSupplier getter, Consumer<Boolean> setter) {
        addToggle(x, w, buildY, key, getter, v -> {
            setter.accept(v);
            serverDirty = true;
        }, canEditServer());
    }

    private void addIntSlider(int x, int w, String key, int current, int min, int max, int step, Consumer<Integer> setter) {
        addIntSlider(x, w, key, current, min, max, step, setter, val -> Integer.toString(val));
    }

    private void addIntSlider(int x, int w, String key, int current, int min, int max, int step, Consumer<Integer> setter,
                              IntFunction<String> text) {
        double norm = (double) (Mth.clamp(current, min, max) - min) / Math.max(1, max - min);
        addSlider(x, w, buildY, norm, n -> {
            int val = quantizeInt(n, min, max, step);
            return valueLabel(key, text.apply(val));
        }, n -> {
            setter.accept(quantizeInt(n, min, max, step));
            serverDirty = true;
        }, canEditServer());
    }

    private void addCutDamage(int x,int w,String key,float current,float min,float max,float step,
            String suffix,java.util.function.Consumer<Float> setter){
        // Allocate most of the slider to the low end so sub-hit values stay usable.
        double norm=Math.cbrt(Math.max(0,Math.min(1,current/max)));
        addSlider(x,w,buildY,norm,n->valueLabel(key,formatOneDecimal(quantizeFloat(n*n*n,min,max,step))+suffix),
            n->{setter.accept(quantizeFloat(n*n*n,min,max,step));serverDirty=true;},canEditServer());
    }
    private void addFloatSlider(int x, int w, String key, float current, float min, float max, float step,
                                String suffix, Consumer<Float> setter) {
        double norm = (Mth.clamp(current, min, max) - min) / Math.max(0.001f, max - min);
        addSlider(x, w, buildY, norm, n -> {
            float val = quantizeFloat(n, min, max, step);
            return valueLabel(key, formatOneDecimal(val) + suffix);
        }, n -> {
            setter.accept(quantizeFloat(n, min, max, step));
            serverDirty = true;
        }, canEditServer());
    }

    private void addSecondsSlider(int x, int w, String key, int currentTicks, int maxSeconds, Consumer<Integer> setter) {
        int curSec = Mth.clamp(Math.round(currentTicks / 20.0f), 0, maxSeconds);
        double norm = (double) curSec / Math.max(1, maxSeconds);
        addSlider(x, w, buildY, norm, n -> {
            int sec = (int) Math.round(n * maxSeconds);
            return valueLabel(key, sec + "s");
        }, n -> {
            int sec = (int) Math.round(n * maxSeconds);
            setter.accept(sec * 20);
            serverDirty = true;
        }, canEditServer());
    }

    private static int quantizeInt(double norm, int min, int max, int step) {
        int raw = min + (int) Math.round(norm * (max - min));
        if (step > 1) {
            raw = min + Math.round((raw - min) / (float) step) * step;
        }
        return Mth.clamp(raw, min, max);
    }

    private static float quantizeFloat(double norm, float min, float max, float step) {
        double raw = min + norm * (max - min);
        if (step > 0) {
            raw = Math.round(raw / step) * step;
        }
        return Mth.clamp((float) raw, min, max);
    }

    private void buildClientTab() {
        addSection("gui.godwand.config.section.visuals");
        addButton(colLeft, fullWidth, buildY,
                valueLabel("gui.godwand.config.wand_skin", GodWandConfig.CLIENT.wandSkin.getDisplayName()), b -> {
                    WandSkin[] all = WandSkin.values();
                    WandSkin next = all[(GodWandConfig.CLIENT.wandSkin.ordinal() + 1) % all.length];
                    GodWandConfig.CLIENT.wandSkin = next;
                    clientDirty = true;
                    b.setMessage(valueLabel("gui.godwand.config.wand_skin", next.getDisplayName()));
                    updateActionButtons();
                }, true);
        addRowGap();

        addButton(colLeft, fullWidth, buildY,
                vfxQualityLabel(GodWandConfig.CLIENT.liteVfx), b -> {
                    GodWandConfig.CLIENT.liteVfx = !GodWandConfig.CLIENT.liteVfx;
                    clientDirty = true;
                    b.setMessage(vfxQualityLabel(GodWandConfig.CLIENT.liteVfx));
                    updateActionButtons();
                }, true);
        addRowGap();

        addClientToggle(colLeft, colWidth, "gui.godwand.config.post_effects",
                () -> GodWandConfig.CLIENT.postEffects, v -> GodWandConfig.CLIENT.postEffects = v);
        addClientToggle(colRight, colWidth, "gui.godwand.config.impact_frames",
                () -> GodWandConfig.CLIENT.impactFrames, v -> GodWandConfig.CLIENT.impactFrames = v);
        addRowGap();

        addClientToggle(colLeft, colWidth, "gui.godwand.config.sky_blackout",
                () -> GodWandConfig.CLIENT.skyBlackout, v -> GodWandConfig.CLIENT.skyBlackout = v);
        addClientToggle(colRight, colWidth, "gui.godwand.config.camera_fov",
                () -> GodWandConfig.CLIENT.cameraFov, v -> GodWandConfig.CLIENT.cameraFov = v);
        addRowGap();

        addClientToggle(colLeft, colWidth, "gui.godwand.config.target_marker",
                () -> GodWandConfig.CLIENT.targetMarker, v -> GodWandConfig.CLIENT.targetMarker = v);
        addClientToggle(colRight, colWidth, "gui.godwand.config.cutscenes",
                () -> GodWandConfig.CLIENT.cutscenes(), v -> GodWandConfig.CLIENT.cutscenes(v));
        addRowGap();

        addSlider(colLeft, colWidth, buildY, GodWandConfig.CLIENT.bloomStrength / 1.5,
                n -> Component.translatable("gui.godwand.config.bloom", (int) Math.round(n * 150)),
                n -> { GodWandConfig.CLIENT.bloomStrength = (float) (n * 1.5); clientDirty = true; }, true);
        addSlider(colRight, colWidth, buildY, GodWandConfig.CLIENT.cameraShake,
                n -> Component.translatable("gui.godwand.config.camera_shake", (int) Math.round(n * 100)),
                n -> { GodWandConfig.CLIENT.cameraShake = (float) n; clientDirty = true; }, true);
        addRowGap();

        addSlider(colLeft, colWidth, buildY, GodWandConfig.CLIENT.soundVolume,
                n -> Component.translatable("gui.godwand.config.sound_volume", (int) Math.round(n * 100)),
                n -> { GodWandConfig.CLIENT.soundVolume = (float) n; clientDirty = true; }, true);
        addSlider(colRight, colWidth, buildY, GodWandConfig.CLIENT.domainBgmVolume,
                n -> Component.translatable("gui.godwand.config.domain_bgm", (int) Math.round(n * 100)),
                n -> { GodWandConfig.CLIENT.domainBgmVolume = (float) n; clientDirty = true; }, true);
        addRowGap();
        addClientToggle(colLeft, colWidth, "gui.godwand.config.bare_hand",
                () -> GodWandConfig.CLIENT.bareHand, v -> GodWandConfig.CLIENT.bareHand = v);
        addRowGap();

        addSection("gui.godwand.config.section.hud_gameplay");
        addClientToggle(colLeft, colWidth, "gui.godwand.config.skill_hud",
                () -> GodWandConfig.CLIENT.skillHud, v -> GodWandConfig.CLIENT.skillHud = v);
        addClientToggle(colRight, colWidth, "gui.godwand.config.dominion_guide",
                () -> GodWandConfig.CLIENT.dominionGuide, v -> GodWandConfig.CLIENT.dominionGuide = v);
        addRowGap();

        addClientToggle(colLeft, colWidth, "gui.godwand.config.dominion_wing_perch",
                () -> GodWandConfig.CLIENT.dominionWingPerch, v -> GodWandConfig.CLIENT.dominionWingPerch = v);
        addToggle(colRight, colWidth, buildY, "gui.godwand.config.dominion_auto_defense",
                () -> GodWandConfig.CLIENT.dominionAutoDefense, v -> {
                    GodWandConfig.CLIENT.dominionAutoDefense = v;
                    clientDirty = true;
                    if (this.minecraft != null && this.minecraft.getConnection() != null) {
                        Services.NETWORK.sendToServer(BlockDominionInputPayload.setAutoDefense(v));
                    }
                }, true);
        addRowGap();

        addClientToggle(colLeft, colWidth, "gui.godwand.config.dominion_cutscene_wings",
                () -> GodWandConfig.CLIENT.dominionCutsceneWings, v -> GodWandConfig.CLIENT.dominionCutsceneWings = v);
        addClientToggle(colRight, colWidth, "gui.godwand.config.bluered_third_person",
                () -> GodWandConfig.CLIENT.blueRedThirdPerson, v -> GodWandConfig.CLIENT.blueRedThirdPerson = v);
        addRowGap();

        addClientToggle(colLeft, fullWidth, "gui.godwand.config.enuma_camera",
                () -> GodWandConfig.CLIENT.enumaCamera, v -> GodWandConfig.CLIENT.enumaCamera = v);
        addRowGap();

        addClientToggle(colLeft, colWidth, "gui.godwand.config.red_recoil",
                () -> GodWandConfig.CLIENT.redRecoil, v -> GodWandConfig.CLIENT.redRecoil = v);
        addClientToggle(colRight, colWidth, "gui.godwand.config.ice_move_cameras",
                () -> GodWandConfig.CLIENT.iceMoveCameras, v -> GodWandConfig.CLIENT.iceMoveCameras = v);
        addRowGap();
        addClientToggle(colLeft, colWidth, "gui.godwand.config.crimson_opening",
                () -> GodWandConfig.CLIENT.crimsonCutscene, v -> GodWandConfig.CLIENT.crimsonCutscene = v);
        addClientToggle(colRight, colWidth, "gui.godwand.config.crimson_shoulder",
                () -> GodWandConfig.CLIENT.crimsonShoulder, v -> GodWandConfig.CLIENT.crimsonShoulder = v);
        addRowGap();
        addClientToggle(colLeft, colWidth, "gui.godwand.config.ki_cutscene",
                () -> GodWandConfig.CLIENT.kiCutscene, v -> GodWandConfig.CLIENT.kiCutscene = v);
        addClientToggle(colRight, colWidth, "gui.godwand.config.instinct_first_person",
                () -> GodWandConfig.CLIENT.instinctCamera == 1, v -> GodWandConfig.CLIENT.instinctCamera = v ? 1 : 0);
        addRowGap();
        addClientToggle(colLeft, colWidth, "gui.godwand.config.instinct_step_up",
                () -> GodWandConfig.CLIENT.instinctStepUp, v -> GodWandConfig.CLIENT.instinctStepUp = v);
        addRowGap();
        addClientToggle(colLeft, colWidth, "gui.godwand.config.cleave_shoulder",
                () -> GodWandConfig.CLIENT.cleaveShoulder, v -> GodWandConfig.CLIENT.cleaveShoulder = v);
        addRowGap();
    }

    private void buildServerTab() {
        boolean editable = canEditServer();
        addSection("gui.godwand.config.section.combat");
        addServerToggle(colLeft, colWidth, "gui.godwand.config.pvp",
                () -> serverDraft.pvp, v -> serverDraft.pvp = v);
        addButton(colRight, colWidth, buildY,
                targetModeLabel("gui.godwand.config.spell_targets", serverDraft.spellTargets), b -> {
                    serverDraft.spellTargets = nextCycleValue(serverDraft.spellTargets, "no_pets", "all", "hostile");
                    serverDirty = true;
                    b.setMessage(targetModeLabel("gui.godwand.config.spell_targets", serverDraft.spellTargets));
                    updateActionButtons();
                }, editable);
        addRowGap();

        addServerToggle(colLeft, colWidth, "gui.godwand.config.protect_teammates",
                () -> serverDraft.protectTeammates, v -> serverDraft.protectTeammates = v);
        addRowGap();

        addFloatSlider(colLeft, colWidth, "gui.godwand.config.damage_multiplier",
                serverDraft.damageMultiplier, 0.0f, 10.0f, 0.1f, "x", v -> serverDraft.damageMultiplier = v);
        addFloatSlider(colRight, colWidth, "gui.godwand.config.cooldown_multiplier",
                serverDraft.cooldownMultiplier, 0.1f, 5.0f, 0.1f, "x", v -> serverDraft.cooldownMultiplier = v);
        addRowGap();

        addSection("gui.godwand.config.section.dominion");
        addIntSlider(colLeft, colWidth, "gui.godwand.config.dominion_capacity",
                serverDraft.blockDominionCapacity, 4, 96, 2, v -> serverDraft.blockDominionCapacity = v);
        addFloatSlider(colRight, colWidth, "gui.godwand.config.dominion_damage",
                serverDraft.blockDominionDamage, 0.0f, 200.0f, 5.0f, "", v -> serverDraft.blockDominionDamage = v);
        addRowGap();

        addFloatSlider(colLeft, colWidth, "gui.godwand.config.dominion_speed",
                serverDraft.blockDominionProjectileSpeed, 0.5f, 10.0f, 0.1f, "", v -> serverDraft.blockDominionProjectileSpeed = v);
        addFloatSlider(colRight, colWidth, "gui.godwand.config.dominion_blast_radius",
                serverDraft.blockDominionBlastRadius, 0.0f, 16.0f, 0.5f, "", v -> serverDraft.blockDominionBlastRadius = v);
        addRowGap();

        int maxWingSteps = 24;
        int wingStep = serverDraft.blockDominionWingMaxTicks <= 0 ? 0
                : Mth.clamp(Math.round(serverDraft.blockDominionWingMaxTicks / 100.0f), 1, maxWingSteps);
        addSlider(colLeft, colWidth, buildY, (double) wingStep / maxWingSteps, n -> {
            int step = (int) Math.round(n * maxWingSteps);
            Component val = step <= 0
                    ? Component.translatable("gui.godwand.config.unlimited")
                    : Component.literal((step * 5) + "s");
            return valueLabel("gui.godwand.config.dominion_wing_max", val);
        }, n -> {
            int step = (int) Math.round(n * maxWingSteps);
            serverDraft.blockDominionWingMaxTicks = step <= 0 ? 0 : step * 100;
            serverDirty = true;
        }, editable);
        addServerToggle(colRight, colWidth, "gui.godwand.config.dominion_landing_cd",
                () -> serverDraft.blockDominionLandingCooldown, v -> serverDraft.blockDominionLandingCooldown = v);
        addRowGap();

        addFloatSlider(colLeft, fullWidth, "gui.godwand.config.dominion_wing_speed",
                serverDraft.blockDominionWingMaxSpeedBps, 20.0f, 100.0f, 1.0f, " blocks/s",
                v -> serverDraft.blockDominionWingMaxSpeedBps = v);
        addRowGap();

        addServerToggle(colLeft, fullWidth, "gui.godwand.config.dominion_allow_unbreakable",
                () -> serverDraft.blockDominionAllowUnbreakable, v -> serverDraft.blockDominionAllowUnbreakable = v);
        addRowGap();

        addSection("gui.godwand.config.section.ultimates");
        addButton(colLeft, colWidth, buildY,
                targetModeLabel("gui.godwand.config.gate_targets", serverDraft.gateTargetMode), b -> {
                    serverDraft.gateTargetMode = nextCycleValue(serverDraft.gateTargetMode, "hostile", "all");
                    serverDirty = true;
                    b.setMessage(targetModeLabel("gui.godwand.config.gate_targets", serverDraft.gateTargetMode));
                    updateActionButtons();
                }, editable);
        addButton(colRight, colWidth, buildY,
                targetModeLabel("gui.godwand.config.sword_targets", serverDraft.swordTargetMode), b -> {
                    serverDraft.swordTargetMode = nextCycleValue(serverDraft.swordTargetMode, "hostile", "all");
                    serverDirty = true;
                    b.setMessage(targetModeLabel("gui.godwand.config.sword_targets", serverDraft.swordTargetMode));
                    updateActionButtons();
                }, editable);
        addRowGap();

        addFloatSlider(colLeft, colWidth, "gui.godwand.config.supernova_kill_hp",
                serverDraft.supernovaInstantKillHealthThreshold, 0.0f, 200.0f, 5.0f, "", v -> serverDraft.supernovaInstantKillHealthThreshold = v);
        addIntSlider(colRight, colWidth, "gui.godwand.config.supernova_max_displays",
                serverDraft.supernovaMaxDisplays, 0, 1800, 100, v -> serverDraft.supernovaMaxDisplays = v);
        addRowGap();


        addSection("gui.godwand.config.section.single");
        addFloatSlider(colLeft, colWidth, "gui.godwand.config.peak", serverDraft.supernovaDamageMultiplier * 460f, 0, 4600, 10, "", v -> serverDraft.supernovaDamageMultiplier = v / 460f);
        addFloatSlider(colRight, colWidth, "gui.godwand.config.atomic_damage",
                serverDraft.atomicDamage, 0.0f, 10000.0f, 100.0f, "", v -> serverDraft.atomicDamage = v);
        addRowGap();
        addFloatSlider(colLeft, colWidth, "gui.godwand.config.fuga_damage",
                serverDraft.fugaDamage, 0.0f, 10000.0f, 100.0f, "", v -> serverDraft.fugaDamage = v);
        addFloatSlider(colRight, colWidth, "gui.godwand.config.gate_beam_damage",
                serverDraft.gateBeamDamage, 0.0f, 500.0f, 10.0f, "", v -> serverDraft.gateBeamDamage = v);
        addRowGap();
        addFloatSlider(colLeft, colWidth, "gui.godwand.config.sword_damage",
                serverDraft.swordDamage, 0.0f, 500.0f, 10.0f, "", v -> serverDraft.swordDamage = v);
        addRowGap();
        addSection("gui.godwand.config.section.purpleKit");
        addServerToggle(colLeft, colWidth, "gui.godwand.config.small_purple",
                () -> serverDraft.smallPurple, v -> serverDraft.smallPurple = v);
        addServerToggle(colRight, colWidth, "gui.godwand.config.purple_full_red",
                () -> serverDraft.purpleNeedsFullRed, v -> serverDraft.purpleNeedsFullRed = v);
        addRowGap();
        addFloatSlider(colLeft, colWidth, "gui.godwand.config.blue_damage",
                serverDraft.blueReadyDamage, 1.0f, 500.0f, 5.0f, "", v -> serverDraft.blueReadyDamage = v);
        addFloatSlider(colRight, colWidth, "gui.godwand.config.red_damage",
                serverDraft.redDamage, 0.0f, 2000.0f, 25.0f, "", v -> serverDraft.redDamage = v);
        addRowGap();
        addFloatSlider(colLeft, colWidth, "gui.godwand.config.purple_damage",
                serverDraft.purpleDamage, 0.0f, 10000.0f, 100.0f, "", v -> serverDraft.purpleDamage = v);
        addCutDamage(colRight, colWidth, "gui.godwand.config.horizonDamage", serverDraft.horizonDamage, 0, 5000, .1f, "", v -> serverDraft.horizonDamage = v);
        addRowGap();
        addSection("gui.godwand.config.section.crimsonKit");
        addCutDamage(colLeft, colWidth, "gui.godwand.config.rendDamage", serverDraft.rendDamage, 0, 5000, .1f, "", v -> serverDraft.rendDamage = v);
        addCutDamage(colRight, colWidth, "gui.godwand.config.rendFinalDamage", serverDraft.rendFinalDamage, 0, 5000, .1f, "", v -> serverDraft.rendFinalDamage = v);
        addRowGap();
        addCutDamage(colLeft, colWidth, "gui.godwand.config.rendDomainDamage", serverDraft.rendDomainDamage, 0, 5000, .1f, "", v -> serverDraft.rendDomainDamage = v);
        addCutDamage(colRight, colWidth, "gui.godwand.config.shrineDamage", serverDraft.shrineDamage, 0, 5000, .1f, "", v -> serverDraft.shrineDamage = v);
        addRowGap();
        addCutDamage(colLeft, colWidth, "gui.godwand.config.cleaveDamage", serverDraft.cleaveDamage, 0, 5000, .1f, "", v -> serverDraft.cleaveDamage = v);
        addCutDamage(colRight, colWidth, "gui.godwand.config.pursuitDamage", serverDraft.pursuitDamage, 0, 5000, .1f, "", v -> serverDraft.pursuitDamage = v);
        addRowGap();
        addCutDamage(colLeft, colWidth, "gui.godwand.config.chainDamage", serverDraft.chainDamage, 0, 5000, .1f, "", v -> serverDraft.chainDamage = v);
        addCutDamage(colRight, colWidth, "gui.godwand.config.worldSlashDamage", serverDraft.worldSlashDamage, 0, 50000, .1f, "", v -> serverDraft.worldSlashDamage = v);
        addRowGap();
        addSection("skill.godwand.14");
        addCutDamage(colLeft, colWidth, "gui.godwand.config.kiBeamDamage", serverDraft.kiBeamDamage, 0, 5000, .1f, "", v -> serverDraft.kiBeamDamage = v);
        addCutDamage(colRight, colWidth, "gui.godwand.config.kiBombDamage", serverDraft.kiBombDamage, 0, 50000, .1f, "", v -> serverDraft.kiBombDamage = v);
        addRowGap();
        addServerToggle(colLeft, colWidth, "gui.godwand.config.instinctDodgePlayers", () -> serverDraft.instinctDodgePlayers, v -> serverDraft.instinctDodgePlayers = v);
        addIntSlider(colRight, colWidth, "gui.godwand.config.kiTeleportRange", serverDraft.kiTeleportRange, 16, 256, 1, v -> serverDraft.kiTeleportRange = v);
        addRowGap();
        addServerToggle(colLeft, colWidth, "gui.godwand.config.instinctDodgeKill", () -> serverDraft.instinctDodgeKill, v -> serverDraft.instinctDodgeKill = v);
        addRowGap();
        addSection("skill.godwand.15");
        addCutDamage(colLeft, colWidth, "gui.godwand.config.disintegration_damage", serverDraft.disintegrationDamage, 0, 50000, 50f, "", v -> serverDraft.disintegrationDamage = v);
        addIntSlider(colRight, colWidth, "gui.godwand.config.disintegration_range", serverDraft.disintegrationRange, 16, 256, 1, v -> serverDraft.disintegrationRange = v);
        addRowGap();
        addIntSlider(colLeft, colWidth, "gui.godwand.config.disintegration_radius", serverDraft.disintegrationRadius, 4, 48, 1, v -> serverDraft.disintegrationRadius = v);
        addServerToggle(colRight, colWidth, "gui.godwand.config.disintegration_terrain", () -> serverDraft.disintegrationTerrain, v -> serverDraft.disintegrationTerrain = v);
        addRowGap();
        addSection("gui.godwand.config.section.iceKit");
        addServerToggle(colLeft, colWidth, "gui.godwand.config.ice_moves_without_domain",
                () -> serverDraft.iceMovesWithoutDomain, v -> serverDraft.iceMovesWithoutDomain = v);
        addFloatSlider(colRight, colWidth, "gui.godwand.config.ice_dive_damage",
                serverDraft.iceDiveDamage, 0.0f, 500.0f, 2.0f, "", v -> serverDraft.iceDiveDamage = v);
        addRowGap();

        addFloatSlider(colLeft, colWidth, "gui.godwand.config.ice_slash_damage",
                serverDraft.iceSlashDamage, 0.0f, 500.0f, 5.0f, "", v -> serverDraft.iceSlashDamage = v);
        addFloatSlider(colRight, colWidth, "gui.godwand.config.ice_aura_damage",
                serverDraft.iceAuraDamage, 0.0f, 50.0f, 0.5f, "", v -> serverDraft.iceAuraDamage = v);
        addRowGap();

        addFloatSlider(colLeft, colWidth, "gui.godwand.config.ice_time_scale",
                serverDraft.iceTimeScale, 0.0f, 1.0f, 0.1f, "x", v -> serverDraft.iceTimeScale = v);
        addRowGap();

        addSection("skill.godwand.13");
        addEnumaDamageSlider(colLeft, "gui.godwand.config.enuma_damage",
                serverDraft.enumaDamage, 5000, v -> serverDraft.enumaDamage = v);
        addEnumaDamageSlider(colRight, "gui.godwand.config.enuma_final_damage",
                serverDraft.enumaFinalDamage, 50000, v -> serverDraft.enumaFinalDamage = v);
        addRowGap();
        addIntSlider(colLeft, colWidth, "gui.godwand.config.enuma_length",
                serverDraft.enumaLength, 16, 400, 1, v -> serverDraft.enumaLength = v);
        addIntSlider(colRight, colWidth, "gui.godwand.config.enuma_width",
                serverDraft.enumaWidth, 8, 160, 1, v -> serverDraft.enumaWidth = v);
        addRowGap();
    }

    private void addEnumaDamageSlider(int x, String key, float current, float max, Consumer<Float> setter) {
        // The playable low end needs more slider travel than the high-damage extremes.
        double norm = Math.cbrt(Mth.clamp(current / max, 0.0f, 1.0f));
        addSlider(x, colWidth, buildY, norm,
                n -> valueLabel(key, formatOneDecimal(quantizeFloat(n*n*n, 0, max, .1f))),
                n -> {
                    setter.accept(quantizeFloat(n*n*n, 0, max, .1f));
                    serverDirty = true;
                }, canEditServer());
    }

    private void buildTerrainTab() {
        addSection("gui.godwand.config.section.terrain_master");
        addServerToggle(colLeft, fullWidth, "gui.godwand.config.terrain_damage",
                () -> serverDraft.terrainDamage, v -> serverDraft.terrainDamage = v);
        addRowGap();

        addSection("gui.godwand.config.section.terrain_skills");
        addServerToggle(colLeft, colWidth, "gui.godwand.config.rendTerrain", () -> serverDraft.rendTerrain, v -> serverDraft.rendTerrain = v);
        addServerToggle(colRight, colWidth, "gui.godwand.config.cleaveTerrain", () -> serverDraft.cleaveTerrain, v -> serverDraft.cleaveTerrain = v);
        addRowGap();
        addServerToggle(colLeft, colWidth, "gui.godwand.config.worldSlashTerrain", () -> serverDraft.worldSlashTerrain, v -> serverDraft.worldSlashTerrain = v);
        addServerToggle(colRight, colWidth, "gui.godwand.config.worldSlashUnbreakable", () -> serverDraft.worldSlashUnbreakable, v -> serverDraft.worldSlashUnbreakable = v);
        addRowGap();
        addServerToggle(colLeft, fullWidth, "gui.godwand.config.shrineTerrain", () -> serverDraft.shrineTerrain, v -> serverDraft.shrineTerrain = v);
        addRowGap();
        addServerToggle(colLeft, colWidth, "gui.godwand.config.kiBeamTerrain", () -> serverDraft.kiBeamTerrain, v -> serverDraft.kiBeamTerrain = v);
        addServerToggle(colRight, colWidth, "gui.godwand.config.kiBombTerrain", () -> serverDraft.kiBombTerrain, v -> serverDraft.kiBombTerrain = v);
        addRowGap();
        addServerToggle(colLeft, colWidth, "gui.godwand.config.terrain.earth_drill",
                () -> serverDraft.earthDrillTerrainDamage, v -> serverDraft.earthDrillTerrainDamage = v);
        addServerToggle(colRight, colWidth, "gui.godwand.config.terrain.earth_drill_lift",
                () -> serverDraft.earthDrillBlockLift, v -> serverDraft.earthDrillBlockLift = v);
        addRowGap();

        addServerToggle(colLeft, colWidth, "gui.godwand.config.terrain.stone_cannon",
                () -> serverDraft.stoneCannonTerrainDamage, v -> serverDraft.stoneCannonTerrainDamage = v);
        addServerToggle(colRight, colWidth, "gui.godwand.config.terrain.block_dominion",
                () -> serverDraft.blockDominionTerrainDamage, v -> serverDraft.blockDominionTerrainDamage = v);
        addRowGap();

        addServerToggle(colLeft, colWidth, "gui.godwand.config.terrain.supernova",
                () -> serverDraft.supernovaTerrainDamage, v -> serverDraft.supernovaTerrainDamage = v);
        addServerToggle(colRight, colWidth, "gui.godwand.config.terrain.supernova_lift",
                () -> serverDraft.supernovaBlockLift, v -> serverDraft.supernovaBlockLift = v);
        addRowGap();

        addServerToggle(colLeft, colWidth, "gui.godwand.config.terrain.atomic",
                () -> serverDraft.atomicTerrainDamage, v -> serverDraft.atomicTerrainDamage = v);
        addServerToggle(colRight, colWidth, "gui.godwand.config.terrain.fuga",
                () -> serverDraft.fugaTerrainDamage, v -> serverDraft.fugaTerrainDamage = v);
        addRowGap();

        addServerToggle(colLeft, colWidth, "gui.godwand.config.terrain.gate",
                () -> serverDraft.gateTerrainDamage, v -> serverDraft.gateTerrainDamage = v);
        addServerToggle(colRight, colWidth, "gui.godwand.config.terrain.sword",
                () -> serverDraft.swordTerrainDamage, v -> serverDraft.swordTerrainDamage = v);
        addRowGap();

        addServerToggle(colLeft, colWidth, "gui.godwand.config.terrain.blue",
                () -> serverDraft.blueTerrainDamage, v -> serverDraft.blueTerrainDamage = v);
        addServerToggle(colRight, colWidth, "gui.godwand.config.terrain.red",
                () -> serverDraft.redTerrainDamage, v -> serverDraft.redTerrainDamage = v);
        addRowGap();

        addServerToggle(colLeft, colWidth, "gui.godwand.config.terrain.purple",
                () -> serverDraft.purpleTerrainDamage, v -> serverDraft.purpleTerrainDamage = v);
        addServerToggle(colRight, colWidth, "gui.godwand.config.terrain.ice",
                () -> serverDraft.iceTerrainDamage, v -> serverDraft.iceTerrainDamage = v);
        addRowGap();

        addServerToggle(colLeft, colWidth, "gui.godwand.config.terrain.enuma",
                () -> serverDraft.enumaTerrain, v -> serverDraft.enumaTerrain = v);
        addIntSlider(colRight, colWidth, "gui.godwand.config.enuma_budget",
                serverDraft.enumaTerrainBudget, 0, 65536, 1, v -> serverDraft.enumaTerrainBudget = v);
        addRowGap();

        addSection("gui.godwand.config.section.terrain_radii");
        addFloatSlider(colLeft, colWidth, "gui.godwand.config.radius.dominion_crater",
                serverDraft.blockDominionCraterRadius, 0.0f, 8.0f, 0.2f, "", v -> serverDraft.blockDominionCraterRadius = v);
        addIntSlider(colRight, colWidth, "gui.godwand.config.radius.supernova",
                serverDraft.supernovaTerrainRadius, 16, 180, 4, v -> serverDraft.supernovaTerrainRadius = v);
        addRowGap();

        addIntSlider(colLeft, colWidth, "gui.godwand.config.radius.atomic",
                serverDraft.atomicTerrainRadius, 0, 98, 2, v -> serverDraft.atomicTerrainRadius = v);
        addIntSlider(colRight, colWidth, "gui.godwand.config.radius.fuga",
                serverDraft.fugaTerrainRadius, 0, 64, 2, v -> serverDraft.fugaTerrainRadius = v);
        addRowGap();

        addIntSlider(colLeft, colWidth, "gui.godwand.config.radius.gate",
                serverDraft.gateCraterRadius, 0, 6, 1, v -> serverDraft.gateCraterRadius = v);
        addIntSlider(colRight, colWidth, "gui.godwand.config.radius.sword_finisher",
                serverDraft.swordFinisherRadius, 0, 48, 2, v -> serverDraft.swordFinisherRadius = v);
        addRowGap();

        addIntSlider(colLeft, colWidth, "gui.godwand.config.radius.purple",
                serverDraft.purpleRadius, 0, 64, 2, v -> serverDraft.purpleRadius = v);
        addIntSlider(colRight, colWidth, "gui.godwand.config.radius.ki_bomb",
                serverDraft.kiBombRadius, 4, 48, 1, v -> serverDraft.kiBombRadius = v);
        addRowGap();
    }

    private void buildSkillsTab() {
        boolean editable = canEditServer();
        int enabledCount = 0;
        for (int m = 0; m < GodWandConfig.SKILL_IDS.length; m++) {
            if (!serverDraft.skillDisabled(m)) enabledCount++;
        }

        addSection("gui.godwand.config.section.enabled_skills");
        for (int i = 0; i < GodWandConfig.SKILL_IDS.length; i += 2) {
            final int modeLeft = net.godwand.client.SkillWheelSelection.idAt(i, GodWandConfig.SKILL_IDS.length);
            boolean leftEditable = editable && (enabledCount > 1 || serverDraft.skillDisabled(modeLeft));
            addToggle(colLeft, i + 1 < GodWandConfig.SKILL_IDS.length ? colWidth : fullWidth, buildY,
                    "skill.godwand." + modeLeft,
                    () -> !serverDraft.skillDisabled(modeLeft),
                    v -> toggleSkillEnabled(modeLeft, v), leftEditable);
            if (i + 1 < GodWandConfig.SKILL_IDS.length) {
                final int modeRight = net.godwand.client.SkillWheelSelection.idAt(i+1, GodWandConfig.SKILL_IDS.length);
                boolean rightEditable = editable && (enabledCount > 1 || serverDraft.skillDisabled(modeRight));
                addToggle(colRight, colWidth, buildY,
                        "skill.godwand." + modeRight,
                        () -> !serverDraft.skillDisabled(modeRight),
                        v -> toggleSkillEnabled(modeRight, v), rightEditable);
            }
            addRowGap();
        }


        addSection("gui.godwand.config.section.duration");
        addIntSlider(colLeft, colWidth, "gui.godwand.config.time.ice", serverDraft.iceDomainTicks/20, 5, 360, 1, v -> serverDraft.iceDomainTicks = v*20);
        addIntSlider(colRight, colWidth, "gui.godwand.config.time.horizon", serverDraft.horizonDomainTicks/20, 5, 360, 1, v -> serverDraft.horizonDomainTicks = v*20);
        addRowGap();
        addIntSlider(colLeft, colWidth, "gui.godwand.config.time.shrine", serverDraft.shrineDomainTicks/20, 5, 360, 1, v -> serverDraft.shrineDomainTicks = v*20);
        addRowGap();
        addSection("gui.godwand.config.section.single");
        addSecondsSlider(colLeft, colWidth, "gui.godwand.config.cd.spatial_path",
                serverDraft.spatialPathCooldownTicks, 30, v -> serverDraft.spatialPathCooldownTicks = v);
        addSecondsSlider(colRight, colWidth, "gui.godwand.config.cd.block_dominion",
                serverDraft.blockDominionCooldownTicks, 60, v -> serverDraft.blockDominionCooldownTicks = v);
        addRowGap();
        addSecondsSlider(colLeft, colWidth, "gui.godwand.config.cd.supernova",
                serverDraft.supernovaCooldownTicks, 180, v -> serverDraft.supernovaCooldownTicks = v);
        addSecondsSlider(colRight, colWidth, "gui.godwand.config.cd.atomic",
                serverDraft.atomicCooldownTicks, 180, v -> serverDraft.atomicCooldownTicks = v);
        addRowGap();
        addSecondsSlider(colLeft, colWidth, "gui.godwand.config.cd.fuga",
                serverDraft.fugaCooldownTicks, 180, v -> serverDraft.fugaCooldownTicks = v);
        addSecondsSlider(colRight, colWidth, "gui.godwand.config.cd.gate",
                serverDraft.gateCooldownTicks, 180, v -> serverDraft.gateCooldownTicks = v);
        addRowGap();
        addSecondsSlider(colLeft, colWidth, "gui.godwand.config.cd.sword",
                serverDraft.swordCooldownTicks, 180, v -> serverDraft.swordCooldownTicks = v);
        addRowGap();
        addSection("gui.godwand.config.section.purpleKit");
        addSecondsSlider(colLeft, colWidth, "gui.godwand.config.cd.blue",
                serverDraft.blueCooldownTicks, 60, v -> serverDraft.blueCooldownTicks = v);
        addSecondsSlider(colRight, colWidth, "gui.godwand.config.cd.red",
                serverDraft.redCooldownTicks, 60, v -> serverDraft.redCooldownTicks = v);
        addRowGap();
        addSecondsSlider(colLeft, colWidth, "gui.godwand.config.cd.purple",
                serverDraft.purpleCooldownTicks, 180, v -> serverDraft.purpleCooldownTicks = v);
        addSecondsSlider(colRight, colWidth, "gui.godwand.config.horizonCooldownTicks", serverDraft.horizonCooldownTicks, 300, v -> serverDraft.horizonCooldownTicks = v);
        addRowGap();
        addSection("gui.godwand.config.section.crimsonKit");
        addSecondsSlider(colLeft, colWidth, "gui.godwand.config.rendCooldownTicks", serverDraft.rendCooldownTicks, 60, v -> serverDraft.rendCooldownTicks = v);
        addSecondsSlider(colRight, colWidth, "gui.godwand.config.cleaveCooldownTicks", serverDraft.cleaveCooldownTicks, 60, v -> serverDraft.cleaveCooldownTicks = v);
        addRowGap();
        addSecondsSlider(colLeft, colWidth, "gui.godwand.config.worldCooldownTicks", serverDraft.worldCooldownTicks < 0 ? net.godwand.neoforge.crimson.CrimsonRules.WORLD_CD.get() : serverDraft.worldCooldownTicks, 300, v -> serverDraft.worldCooldownTicks = v);
        addSecondsSlider(colRight, colWidth, "gui.godwand.config.shrineCooldownTicks", serverDraft.shrineCooldownTicks < 0 ? net.godwand.neoforge.crimson.CrimsonRules.DOMAIN_CD.get() : serverDraft.shrineCooldownTicks, 300, v -> serverDraft.shrineCooldownTicks = v);
        addRowGap();
        addSection("skill.godwand.14");
        addServerToggle(colLeft, serverDraft.instinctTicks == 0 ? fullWidth : colWidth, "gui.godwand.config.instinctForever",
                () -> serverDraft.instinctTicks == 0, v -> {
                    serverDraft.instinctTicks = v ? 0 : new GodWandConfig.Server().instinctTicks;
                    int scroll = scrollOffset;
                    serverDirty = true;
                    rebuildWidgets();
                    scrollOffset = Mth.clamp(scroll, 0, maxScroll);
                    updateScrollPositions();
                });
        if (serverDraft.instinctTicks != 0) {
            addIntSlider(colRight, colWidth, "gui.godwand.config.time.instinct", Math.min(600, serverDraft.instinctTicks/20), 5, 600, 1, v -> serverDraft.instinctTicks = v*20);
        }
        addRowGap();
        addSecondsSlider(colLeft, colWidth, "gui.godwand.config.cd.instinct",
                serverDraft.instinctCooldownTicks, 600, v -> serverDraft.instinctCooldownTicks = v);
        addSecondsSlider(colRight, colWidth, "gui.godwand.config.cd.ki_bomb",
                serverDraft.kiBombCooldownTicks, 600, v -> serverDraft.kiBombCooldownTicks = v);
        addRowGap();
        addSecondsSlider(colLeft, colWidth, "gui.godwand.config.cd.ki_step",
                serverDraft.kiTeleportCooldownTicks, 60, v -> serverDraft.kiTeleportCooldownTicks = v);
        addSecondsSlider(colRight, colWidth, "gui.godwand.config.cd.ki_wave",
                serverDraft.kiBeamCooldownTicks, 60, v -> serverDraft.kiBeamCooldownTicks = v);
        addRowGap();
        addSection("gui.godwand.config.section.iceKit");
        addSecondsSlider(colLeft, colWidth, "gui.godwand.config.cd.ice",
                serverDraft.iceCooldownTicks, 300, v -> serverDraft.iceCooldownTicks = v);
        addSecondsSlider(colRight, colWidth, "gui.godwand.config.cd.ice_slash",
                serverDraft.iceSlashCooldownTicks, 60, v -> serverDraft.iceSlashCooldownTicks = v);
        addRowGap();

        addSecondsSlider(colLeft, colWidth, "gui.godwand.config.cd.ice_dive",
                serverDraft.iceDiveCooldownTicks, 60, v -> serverDraft.iceDiveCooldownTicks = v);
        addSecondsSlider(colRight, colWidth, "gui.godwand.config.cd.ice_aura",
                serverDraft.iceAuraCooldownTicks, 60, v -> serverDraft.iceAuraCooldownTicks = v);
        addRowGap();

        addSection("skill.godwand.13");
        addSecondsSlider(colLeft, fullWidth, "gui.godwand.config.cd.enuma",
                serverDraft.enumaCooldownTicks, 300, v -> serverDraft.enumaCooldownTicks = v);
        addRowGap();

        addSection("skill.godwand.15");
        addSecondsSlider(colLeft, fullWidth, "gui.godwand.config.cd.disintegration",
                serverDraft.disintegrationCooldownTicks, 300, v -> serverDraft.disintegrationCooldownTicks = v);
        addRowGap();
    }

    private void buildAddonsTab() {
        boolean editable = canEditServer();
        for (GodWandConfigApi.AddonConfigProvider provider : GodWandConfigApi.providers()) {
            addSectionComponent(provider.title());
            AddonBuilder builder = new AddonBuilder(editable);
            provider.build(builder, editable);
            builder.finishRow();
        }
    }

    private final class AddonBuilder implements GodWandConfigApi.Builder {
        private final boolean serverEditable;
        private boolean halfRowOpen;

        AddonBuilder(boolean serverEditable) {
            this.serverEditable = serverEditable;
        }

        void finishRow() {
            if (halfRowOpen) {
                halfRowOpen = false;
                addRowGap();
            }
        }

        private int nextX(boolean full) {
            if (full) {
                finishRow();
                return colLeft;
            }
            return halfRowOpen ? colRight : colLeft;
        }

        private void advance(boolean full) {
            if (full) {
                addRowGap();
            } else if (halfRowOpen) {
                halfRowOpen = false;
                addRowGap();
            } else {
                halfRowOpen = true;
            }
        }

        private boolean canEditOption(boolean serverOption) {
            return !serverOption || serverEditable;
        }

        @Override
        public GodWandConfigApi.Builder section(Component title) {
            if (title != null) {
                finishRow();
                addSectionComponent(title);
            }
            return this;
        }

        @Override
        public GodWandConfigApi.Builder toggle(Component label, BooleanSupplier getter, Consumer<Boolean> setter,
                                               boolean serverOption, boolean full) {
            int x = nextX(full);
            int w = full ? fullWidth : colWidth;
            Button btn = Button.builder(toggleLabel(label, getter.getAsBoolean()), b -> {
                boolean next = !getter.getAsBoolean();
                setter.accept(next);
                addonDirty = true;
                b.setMessage(toggleLabel(label, next));
                updateActionButtons();
            }).bounds(x, buildY, w, ROW_HEIGHT).build();
            btn.active = canEditOption(serverOption);
            addScrollWidget(btn, buildY);
            advance(full);
            return this;
        }

        @Override
        public GodWandConfigApi.Builder intSlider(Component label, int current, int min, int max, int step,
                                                  IntConsumer setter, boolean serverOption, boolean full) {
            int x = nextX(full);
            int w = full ? fullWidth : colWidth;
            double norm = (double) (Mth.clamp(current, min, max) - min) / Math.max(1, max - min);
            addSlider(x, w, buildY, norm, n -> {
                int val = quantizeInt(n, min, max, step);
                return valueLabel(label, Component.literal(Integer.toString(val)));
            }, n -> {
                setter.accept(quantizeInt(n, min, max, step));
                addonDirty = true;
            }, canEditOption(serverOption));
            advance(full);
            return this;
        }

        @Override
        public GodWandConfigApi.Builder floatSlider(Component label, float current, float min, float max, float step,
                                                    String suffix, Consumer<Float> setter, boolean serverOption, boolean full) {
            int x = nextX(full);
            int w = full ? fullWidth : colWidth;
            String sfx = suffix != null ? suffix : "";
            double norm = (Mth.clamp(current, min, max) - min) / Math.max(0.001f, max - min);
            addSlider(x, w, buildY, norm, n -> {
                float val = quantizeFloat(n, min, max, step);
                return valueLabel(label, Component.literal(formatOneDecimal(val) + sfx));
            }, n -> {
                setter.accept(quantizeFloat(n, min, max, step));
                addonDirty = true;
            }, canEditOption(serverOption));
            advance(full);
            return this;
        }

        @Override
        public <T> GodWandConfigApi.Builder cycle(Component label, List<T> values, Supplier<T> getter,
                                                  Consumer<T> setter, Function<T, Component> formatter,
                                                  boolean serverOption, boolean full) {
            if (values == null || values.isEmpty()) {
                return this;
            }
            int x = nextX(full);
            int w = full ? fullWidth : colWidth;
            Function<T, Component> fmt = formatter != null ? formatter : v -> Component.literal(String.valueOf(v));
            T cur = getter.get();
            addButton(x, w, buildY, valueLabel(label, fmt.apply(cur)), b -> {
                T now = getter.get();
                int idx = -1;
                for (int i = 0; i < values.size(); i++) {
                    if (Objects.equals(values.get(i), now)) {
                        idx = i;
                        break;
                    }
                }
                T next = values.get((idx + 1) % values.size());
                setter.accept(next);
                addonDirty = true;
                b.setMessage(valueLabel(label, fmt.apply(next)));
                updateActionButtons();
            }, canEditOption(serverOption));
            advance(full);
            return this;
        }

        @Override
        public GodWandConfigApi.Builder subScreen(Component label, Function<Screen, Screen> screenFactory, boolean full) {
            int x = nextX(full);
            int w = full ? fullWidth : colWidth;
            addButton(x, w, buildY, label, b -> {
                if (screenFactory == null) return;
                Screen next = screenFactory.apply(GodWandConfigScreen.this);
                if (next != null) {
                    applyChanges(true);
                    openScreen(next);
                }
            }, true);
            advance(full);
            return this;
        }

        @Override
        public GodWandConfigApi.Builder action(Component label, Runnable onPress, boolean serverOption, boolean full) {
            int x = nextX(full);
            int w = full ? fullWidth : colWidth;
            addButton(x, w, buildY, label, b -> {
                if (onPress != null) {
                    onPress.run();
                }
                addonDirty = true;
                updateActionButtons();
            }, canEditOption(serverOption));
            advance(full);
            return this;
        }
    }

    private void toggleSkillEnabled(int mode, boolean enable) {
        if (serverDraft.disabledSkills == null) {
            serverDraft.disabledSkills = new ArrayList<>();
        }
        int savedScroll = scrollOffset;
        if (enable) {
            serverDraft.disabledSkills.removeIf(entry -> GodWandConfig.resolveSkillMode(entry) == mode);
        } else {
            int enabledCount = 0;
            for (int m = 0; m < GodWandConfig.SKILL_IDS.length; m++) {
                if (!serverDraft.skillDisabled(m)) enabledCount++;
            }
            if (enabledCount <= 1) {
                return;
            }
            if (!serverDraft.skillDisabled(mode)) {
                serverDraft.disabledSkills.add(GodWandConfig.SKILL_IDS[mode]);
            }
        }
        serverDirty = true;
        rebuildWidgets();
        scrollOffset = Mth.clamp(savedScroll, 0, maxScroll);
        updateScrollPositions();
    }

    private void resetActiveTab() {
        if (activeTab == Tab.CLIENT) {
            GodWandConfig.Client def = new GodWandConfig.Client();
            GodWandConfig.CLIENT.wandSkin = def.wandSkin;
            GodWandConfig.CLIENT.liteVfx = def.liteVfx;
            GodWandConfig.CLIENT.postEffects = def.postEffects;
            GodWandConfig.CLIENT.impactFrames = def.impactFrames;
            GodWandConfig.CLIENT.cameraFov = def.cameraFov;
            GodWandConfig.CLIENT.skyBlackout = def.skyBlackout;
            GodWandConfig.CLIENT.targetMarker = def.targetMarker;
            GodWandConfig.CLIENT.cutscenes(true);
            GodWandConfig.CLIENT.blueRedThirdPerson = def.blueRedThirdPerson;
            GodWandConfig.CLIENT.soundVolume = def.soundVolume; GodWandConfig.CLIENT.domainBgmVolume = def.domainBgmVolume;
            GodWandConfig.CLIENT.skillHud = def.skillHud;
            GodWandConfig.CLIENT.dominionGuide = def.dominionGuide;
            GodWandConfig.CLIENT.dominionWingPerch = def.dominionWingPerch;
            GodWandConfig.CLIENT.dominionAutoDefense = def.dominionAutoDefense;
            GodWandConfig.CLIENT.dominionCutsceneWings = def.dominionCutsceneWings;
            GodWandConfig.CLIENT.bareHand = def.bareHand;
            GodWandConfig.CLIENT.redRecoil = def.redRecoil;
            GodWandConfig.CLIENT.iceMoveCameras = def.iceMoveCameras;
            GodWandConfig.CLIENT.crimsonCutscene = def.crimsonCutscene;
            GodWandConfig.CLIENT.crimsonShoulder = def.crimsonShoulder;
            GodWandConfig.CLIENT.kiCutscene = def.kiCutscene;
            GodWandConfig.CLIENT.instinctCamera = def.instinctCamera;
            GodWandConfig.CLIENT.instinctStepUp = def.instinctStepUp;
            GodWandConfig.CLIENT.cleaveShoulder = def.cleaveShoulder;
            GodWandConfig.CLIENT.cameraShake = def.cameraShake;
            GodWandConfig.CLIENT.bloomStrength = def.bloomStrength;
            clientDirty = true;
            if (this.minecraft != null && this.minecraft.getConnection() != null) {
                Services.NETWORK.sendToServer(BlockDominionInputPayload.setAutoDefense(def.dominionAutoDefense));
            }
        } else if (activeTab == Tab.ADDONS) {
            boolean canEdit = canEditServer();
            for (GodWandConfigApi.AddonConfigProvider provider : GodWandConfigApi.providers()) {
                provider.onReset(canEdit);
            }
            addonDirty = true;
        } else if (canEditServer()) {
            GodWandConfig.Server def = new GodWandConfig.Server();
            switch (activeTab) {
                case SERVER -> {
                    serverDraft.pvp = def.pvp;
                    serverDraft.protectTeammates = def.protectTeammates;
                    serverDraft.spellTargets = def.spellTargets;
                    serverDraft.damageMultiplier = def.damageMultiplier;
                    serverDraft.cooldownMultiplier = def.cooldownMultiplier;
                    serverDraft.blockDominionCapacity = def.blockDominionCapacity;
                    serverDraft.blockDominionDamage = def.blockDominionDamage;
                    serverDraft.blockDominionProjectileSpeed = def.blockDominionProjectileSpeed;
                    serverDraft.blockDominionBlastRadius = def.blockDominionBlastRadius;
                    serverDraft.blockDominionWingMaxTicks = def.blockDominionWingMaxTicks;
                    serverDraft.blockDominionWingMaxSpeedBps = def.blockDominionWingMaxSpeedBps;
                    serverDraft.blockDominionLandingCooldown = def.blockDominionLandingCooldown;
                    serverDraft.blockDominionAllowUnbreakable = def.blockDominionAllowUnbreakable;
                    serverDraft.gateTargetMode = def.gateTargetMode;
                    serverDraft.swordTargetMode = def.swordTargetMode;
                    serverDraft.smallPurple = def.smallPurple;
                    serverDraft.purpleNeedsFullRed = def.purpleNeedsFullRed;
                    serverDraft.supernovaInstantKillHealthThreshold = def.supernovaInstantKillHealthThreshold;
                    serverDraft.supernovaMaxDisplays = def.supernovaMaxDisplays;
                    serverDraft.supernovaDamageMultiplier = def.supernovaDamageMultiplier;
                    serverDraft.atomicDamage = def.atomicDamage;
                    serverDraft.rendDamage = def.rendDamage;
                    serverDraft.rendFinalDamage = def.rendFinalDamage;
                    serverDraft.rendDomainDamage = def.rendDomainDamage;
                    serverDraft.cleaveDamage = def.cleaveDamage;
                    serverDraft.pursuitDamage = def.pursuitDamage;
                    serverDraft.chainDamage = def.chainDamage;
                    serverDraft.worldSlashDamage = def.worldSlashDamage;
                    serverDraft.shrineDamage = def.shrineDamage;
                    serverDraft.kiBeamDamage = def.kiBeamDamage;
                    serverDraft.kiBombDamage = def.kiBombDamage;
                    serverDraft.instinctDodgePlayers = def.instinctDodgePlayers;
                    serverDraft.instinctDodgeKill = def.instinctDodgeKill;
                    serverDraft.kiTeleportRange = def.kiTeleportRange;
                    serverDraft.horizonDamage = def.horizonDamage;
                    serverDraft.fugaDamage = def.fugaDamage;
                    serverDraft.gateBeamDamage = def.gateBeamDamage;
                    serverDraft.swordDamage = def.swordDamage;
                    serverDraft.blueReadyDamage = def.blueReadyDamage;
                    serverDraft.redDamage = def.redDamage;
                    serverDraft.purpleDamage = def.purpleDamage;
                    serverDraft.iceMovesWithoutDomain = def.iceMovesWithoutDomain;
                    serverDraft.iceDiveDamage = def.iceDiveDamage;
                    serverDraft.iceSlashDamage = def.iceSlashDamage;
                    serverDraft.iceAuraDamage = def.iceAuraDamage;
                    serverDraft.iceTimeScale = def.iceTimeScale;
                    serverDraft.enumaDamage = def.enumaDamage;
                    serverDraft.enumaFinalDamage = def.enumaFinalDamage;
                    serverDraft.enumaLength = def.enumaLength;
                    serverDraft.enumaWidth = def.enumaWidth;
                }
                case TERRAIN -> {
                    serverDraft.terrainDamage = def.terrainDamage;
                    serverDraft.earthDrillTerrainDamage = def.earthDrillTerrainDamage;
                    serverDraft.earthDrillBlockLift = def.earthDrillBlockLift;
                    serverDraft.stoneCannonTerrainDamage = def.stoneCannonTerrainDamage;
                    serverDraft.blockDominionTerrainDamage = def.blockDominionTerrainDamage;
                    serverDraft.supernovaTerrainDamage = def.supernovaTerrainDamage;
                    serverDraft.supernovaBlockLift = def.supernovaBlockLift;
                    serverDraft.atomicTerrainDamage = def.atomicTerrainDamage;
                    serverDraft.rendTerrain = def.rendTerrain;
                    serverDraft.cleaveTerrain = def.cleaveTerrain;
                    serverDraft.worldSlashTerrain = def.worldSlashTerrain;
                    serverDraft.worldSlashUnbreakable = def.worldSlashUnbreakable;
                    serverDraft.shrineTerrain = def.shrineTerrain;
                    serverDraft.kiBeamTerrain = def.kiBeamTerrain;
                    serverDraft.kiBombTerrain = def.kiBombTerrain;
                    serverDraft.fugaTerrainDamage = def.fugaTerrainDamage;
                    serverDraft.gateTerrainDamage = def.gateTerrainDamage;
                    serverDraft.swordTerrainDamage = def.swordTerrainDamage;
                    serverDraft.blueTerrainDamage = def.blueTerrainDamage;
                    serverDraft.redTerrainDamage = def.redTerrainDamage;
                    serverDraft.purpleTerrainDamage = def.purpleTerrainDamage;
                    serverDraft.iceTerrainDamage = def.iceTerrainDamage;
                    serverDraft.enumaTerrain = def.enumaTerrain;
                    serverDraft.enumaTerrainBudget = def.enumaTerrainBudget;
                    serverDraft.blockDominionCraterRadius = def.blockDominionCraterRadius;
                    serverDraft.supernovaTerrainRadius = def.supernovaTerrainRadius;
                    serverDraft.atomicTerrainRadius = def.atomicTerrainRadius;
                    serverDraft.fugaTerrainRadius = def.fugaTerrainRadius;
                    serverDraft.gateCraterRadius = def.gateCraterRadius;
                    serverDraft.swordFinisherRadius = def.swordFinisherRadius;
                    serverDraft.purpleRadius = def.purpleRadius;
                    serverDraft.kiBombRadius = def.kiBombRadius;
                }
                case SKILLS -> {
                    serverDraft.disabledSkills = new ArrayList<>();
                    serverDraft.enumaCooldownTicks = def.enumaCooldownTicks;
                    serverDraft.disintegrationCooldownTicks = def.disintegrationCooldownTicks;
                    serverDraft.spatialPathCooldownTicks = def.spatialPathCooldownTicks;
                    serverDraft.blockDominionCooldownTicks = def.blockDominionCooldownTicks;
                    serverDraft.blueCooldownTicks = def.blueCooldownTicks;
                    serverDraft.redCooldownTicks = def.redCooldownTicks;
                    serverDraft.supernovaCooldownTicks = def.supernovaCooldownTicks;
                    serverDraft.atomicCooldownTicks = def.atomicCooldownTicks;
                    serverDraft.shrineCooldownTicks = def.shrineCooldownTicks;
                    serverDraft.horizonCooldownTicks = def.horizonCooldownTicks;
                    serverDraft.iceDomainTicks = def.iceDomainTicks;
                    serverDraft.horizonDomainTicks = def.horizonDomainTicks;
                    serverDraft.shrineDomainTicks = def.shrineDomainTicks;
                    serverDraft.instinctTicks = def.instinctTicks;
                    serverDraft.instinctCooldownTicks = def.instinctCooldownTicks;
                    serverDraft.kiBombCooldownTicks = def.kiBombCooldownTicks;
                    serverDraft.kiTeleportCooldownTicks = def.kiTeleportCooldownTicks;
                    serverDraft.kiBeamCooldownTicks = def.kiBeamCooldownTicks;
                    serverDraft.worldCooldownTicks = def.worldCooldownTicks;
                    serverDraft.rendCooldownTicks = def.rendCooldownTicks;
                    serverDraft.cleaveCooldownTicks = def.cleaveCooldownTicks;
                    serverDraft.fugaCooldownTicks = def.fugaCooldownTicks;
                    serverDraft.gateCooldownTicks = def.gateCooldownTicks;
                    serverDraft.purpleCooldownTicks = def.purpleCooldownTicks;
                    serverDraft.swordCooldownTicks = def.swordCooldownTicks;
                    serverDraft.iceCooldownTicks = def.iceCooldownTicks;
                    serverDraft.iceSlashCooldownTicks = def.iceSlashCooldownTicks;
                    serverDraft.iceDiveCooldownTicks = def.iceDiveCooldownTicks;
                    serverDraft.iceAuraCooldownTicks = def.iceAuraCooldownTicks;
                }
                default -> {}
            }
            serverDirty = true;
        }
        scrollOffset = 0;
        rebuildWidgets();
    }

    private void applyChanges(boolean closing) {
        GodWandConfig.CLIENT.validate();
        GodWandConfig.saveClient();
        clientDirty = false;

        if (serverDirty && canEditServer()) {
            serverDraft.validate();
            if (ClientServerConfig.isSynced()) {
                if (this.minecraft != null && this.minecraft.getConnection() != null) {
                    Services.NETWORK.sendToServer(
                            new ServerConfigUpdatePayload(GodWandConfig.serializeServerForSync(serverDraft)));
                }
            } else {
                GodWandConfig.SERVER = GodWandConfig.copyServer(serverDraft);
                GodWandConfig.saveServer();
            }
            serverDirty = false;
        }

        if (addonDirty) {
            for (GodWandConfigApi.AddonConfigProvider provider : GodWandConfigApi.providers()) {
                provider.onSave();
            }
            addonDirty = false;
        }

        if (!closing) {
            updateActionButtons();
        }
    }

    @Override
    public void tick() {
        super.tick();
        int rev = ClientServerConfig.revision();
        if (rev != seenServerRevision) {
            seenServerRevision = rev;
            if (!serverDirty) {
                serverDraft = ClientServerConfig.workingCopy();
                rebuildWidgets();
            }
        }
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        if (maxScroll > 0 && mouseY >= scrollTop && mouseY <= scrollBottom) {
            scrollBy((int) Math.round(-scrollY * SCROLL_STEP));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    private void renderChrome(GuiGraphics context) {
        context.drawCenteredString(this.font, this.title, this.width / 2, 8, 0xFFFFFFFF);

        context.fill(viewportLeft, scrollTop, viewportRight, scrollBottom, 0x40000000);
        context.fill(viewportLeft, scrollTop, viewportRight, scrollTop + 1, 0x60000000);
        context.fill(viewportLeft, scrollBottom - 1, viewportRight, scrollBottom, 0x60000000);

        if (maxScroll > 0) {
            int trackX = viewportRight + 7;
            int trackTop = scrollTop + 16;
            int trackBottom = scrollBottom - 16;
            int trackH = Math.max(8, trackBottom - trackTop);
            context.fill(trackX, trackTop, trackX + 5, trackBottom, 0x66000000);
            int viewH = scrollBottom - scrollTop;
            int thumbH = Math.max(12, Math.round(trackH * ((float) viewH / (viewH + maxScroll))));
            int thumbTop = trackTop + Math.round((trackH - thumbH) * ((float) scrollOffset / maxScroll));
            context.fill(trackX, thumbTop, trackX + 5, thumbTop + thumbH, 0xFF808080);
            context.fill(trackX, thumbTop, trackX + 5, thumbTop + 1, 0xFFC0C0C0);
        }
    }

    private void renderScrollArea(GuiGraphics context, int mouseX, int mouseY, float delta) {
        int effMouseY = (mouseY >= scrollTop && mouseY <= scrollBottom) ? mouseY : -10000;
        context.enableScissor(viewportLeft + 1, scrollTop + 1, viewportRight - 1, scrollBottom - 1);
        for (ScrollEntry entry : scrollEntries) {
            if (entry.header != null) {
                int hy = entry.baseY - scrollOffset;
                if (hy + HEADER_HEIGHT > scrollTop && hy < scrollBottom) {
                    context.drawString(this.font, entry.header, entry.x, hy + 2, 0xFFE0E0E0);
                    context.fill(entry.x, hy + 12, colLeft + fullWidth, hy + 13, 0x33FFFFFF);
                }
            } else if (entry.widget != null && entry.widget.visible) {
                entry.widget.render(context, mouseX, effMouseY, delta);
            }
        }
        context.disableScissor();
    }

    @Override
    public void render(GuiGraphics context, int mouseX, int mouseY, float delta) {
        renderBackground(context, mouseX, mouseY, delta);
        super.render(context, mouseX, mouseY, delta);
        renderChrome(context);
        renderScrollArea(context, mouseX, mouseY, delta);
    }

    private void openScreen(Screen target) {
        if (this.minecraft != null) {
            this.minecraft.setScreen(target);
        }
    }

    @Override
    public void onClose() {
        applyChanges(true);
        openScreen(this.parent);
    }
}
