package net.godwand.client;

import com.mojang.blaze3d.platform.InputConstants;
import net.godwand.platform.Services;
import net.godwand.item.GodWandItem;
import net.godwand.network.SelectSkillPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import org.lwjgl.glfw.GLFW;

public final class SkillWheelScreen extends Screen {
    public static final KeyMapping OPEN = new KeyMapping("key.godwand.skill_wheel",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_V, "key.categories.godwand");
    public static final KeyMapping OPEN_CONFIG = new KeyMapping("key.godwand.config",
            InputConstants.Type.KEYSYM, GLFW.GLFW_KEY_K, "key.categories.godwand");
    // Unbound by default; controller mods (Controlify, Controllable) can bind these to gamepad buttons.
    public static final KeyMapping NEXT_SKILL = new KeyMapping("key.godwand.next_skill",
            InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), "key.categories.godwand");
    public static final KeyMapping PREV_SKILL = new KeyMapping("key.godwand.prev_skill",
            InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), "key.categories.godwand");
    // Unbound by default: stand-ins for left/right click while holding the wand; both held = both buttons.
    public static final KeyMapping PRIMARY = new KeyMapping("key.godwand.primary",
            InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), "key.categories.godwand");
    public static final KeyMapping SECONDARY = new KeyMapping("key.godwand.secondary",
            InputConstants.Type.KEYSYM, InputConstants.UNKNOWN.getValue(), "key.categories.godwand");
    private static final net.minecraft.resources.ResourceLocation ART = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("godwand", "textures/gui/skill_wheel.png");
    private static final net.minecraft.resources.ResourceLocation SECTORS = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("godwand", "textures/gui/skill_sectors.png");
    private static final double SECTOR = Math.PI * 2 / SkillWheelSelection.PAGE_SIZE;
    private final InteractionHand hand;
    private final int slot;
    private final ItemStack wand;
    private int page;
    private int hovered = -1;

    private SkillWheelScreen(InteractionHand hand, int slot, ItemStack wand) {
        super(Component.translatable("key.godwand.skill_wheel"));
        this.hand = hand;
        this.slot = slot;
        this.wand = wand;
        this.page = SkillWheelSelection.pageOf(GodWandItem.getSkillMode(wand));
    }

    public static void handleKeyInput(Minecraft client) {
        while (OPEN_CONFIG.consumeClick()) {
            if (client.player != null && !client.player.isUsingItem() && !AtomicCinematic.movementLocked() && !FugaCinematic.movementLocked() && !SilentGateCinematic.movementLocked() && !SwordRainCinematic.movementLocked() && !IceDomainCinematic.movementLocked()
                    && client.screen == null) {
                client.setScreen(new net.godwand.client.gui.GodWandConfigScreen(client.screen));
            }
        }
        while (OPEN.consumeClick()) {
            if (client.screen != null || client.player == null || client.level == null
                    || !client.isWindowActive() || !client.player.isAlive()
                    || client.player.isSpectator() || client.player.isUsingItem() || SilentGateCinematic.movementLocked() || SwordRainCinematic.movementLocked() || IceDomainCinematic.movementLocked()) continue;
            InteractionHand hand = client.player.getMainHandItem().getItem() instanceof GodWandItem
                    ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
            ItemStack stack = client.player.getItemInHand(hand);
            if (stack.getItem() instanceof GodWandItem) {
                if (net.godwand.item.WandSkillLock.isLocked(stack)) {
                    client.player.displayClientMessage(Component.translatable("message.godwand.skill_locked", Component.translatable("skill.godwand." + GodWandItem.getSkillMode(stack))), true);
                    continue;
                }
                client.setScreen(new SkillWheelScreen(hand,
                        hand == InteractionHand.MAIN_HAND ? client.player.getInventory().selected : 40, stack));
            }
        }
        int step = 0;
        while (NEXT_SKILL.consumeClick()) step++;
        while (PREV_SKILL.consumeClick()) step--;
        if (step == 0 || client.screen != null || client.player == null || !client.player.isAlive()
                || client.player.isSpectator() || client.player.isUsingItem() || SilentGateCinematic.movementLocked() || SwordRainCinematic.movementLocked() || IceDomainCinematic.movementLocked()) return;
        InteractionHand hand = client.player.getMainHandItem().getItem() instanceof GodWandItem
                ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        ItemStack stack = client.player.getItemInHand(hand);
        if (!(stack.getItem() instanceof GodWandItem)) return;
        if (net.godwand.item.WandSkillLock.isLocked(stack)) {
            client.player.displayClientMessage(Component.translatable("message.godwand.skill_locked", Component.translatable("skill.godwand." + GodWandItem.getSkillMode(stack))), true);
            return;
        }
        int current = GodWandItem.getSkillMode(stack);
        int mode = SkillWheelSelection.cycle(current, step, net.godwand.item.WandSkillLock.disabledMask(stack));
        if (mode != current) Services.NETWORK.sendToServer(new SelectSkillPayload(mode,
                hand == InteractionHand.MAIN_HAND ? client.player.getInventory().selected : 40));
    }

    private float wheelScale() {
        return Math.min(1f, Math.min(width, height) / 290f);
    }

    private boolean canSelect() {
        return minecraft != null && minecraft.level != null && minecraft.player != null
                && minecraft.player.isAlive() && !minecraft.player.isSpectator() && !minecraft.player.isUsingItem()
                && minecraft.player.getItemInHand(hand) == wand
                && (hand == InteractionHand.OFF_HAND || minecraft.player.getInventory().selected == slot);
    }

    private int choose(double x,double y,int page){
            return net.godwand.skill.SkillAccess.clientDomain()==-1?SkillWheelSelection.modeAt(x,y,page):DomainWheel.at(wand,x,y);
        }
        private void updateSelection() {
        double x = minecraft.mouseHandler.xpos() * width / minecraft.getWindow().getScreenWidth();
        double y = minecraft.mouseHandler.ypos() * height / minecraft.getWindow().getScreenHeight();
        hovered = choose((x - width / 2.0) / wheelScale(),
                (y - height / 2.0) / wheelScale(), page);
    }

    private void turnPage(int delta) {
        if (delta == 0 || SkillWheelSelection.pageCount() <= 1) return;
        page = SkillWheelSelection.stepPage(page, delta, GodWandItem.TOTAL_MODES);
        updateSelection();
    }

    private boolean handlePageClick(double mouseX, double mouseY, int button) {
        if (button != 0 || SkillWheelSelection.pageCount() <= 1) return false;
        int delta = SkillWheelSelection.pageArrowAt((mouseX - width / 2.0) / wheelScale(),
                (mouseY - height / 2.0) / wheelScale());
        if (delta == 0) return false;
        turnPage(delta);
        return true;
    }

    private boolean handlePageKey(int keyCode) {
        if (SkillWheelSelection.pageCount() <= 1) return false;
        if (keyCode == InputConstants.KEY_LEFT || keyCode == InputConstants.KEY_A) {
            turnPage(-1);
            return true;
        }
        if (keyCode == InputConstants.KEY_RIGHT || keyCode == InputConstants.KEY_D || keyCode == InputConstants.KEY_TAB) {
            turnPage(1);
            return true;
        }
        return false;
    }

    private void confirm() {
        if (canSelect() && minecraft.isWindowActive()) {
            updateSelection();
            if (hovered >= 0 && (net.godwand.item.WandSkillLock.disabledMask(wand) >> hovered & 1) != 0) {
                if ((net.godwand.skill.SkillAccess.clientGated() & (1 << hovered)) != 0)
                    GodWandItem.explainLock(minecraft.player, hovered, true);
                hovered = -1;
            }
            if (hovered >= 0 && hovered != GodWandItem.getSkillMode(wand)) {
                Services.NETWORK.sendToServer(new SelectSkillPayload(hovered, slot));
            }
        }
        onClose();
    }

    @Override
    public void tick() {
        if (!canSelect() || !minecraft.isWindowActive()) {
            onClose();
            return;
        }
        // Opening a Screen clears KeyBinding state; poll the physical key while it is open.
        InputConstants.Key key = InputConstants.getKey(OPEN.saveString());
        boolean held = key.getType() == InputConstants.Type.MOUSE
                ? GLFW.glfwGetMouseButton(minecraft.getWindow().getWindow(), key.getValue()) == GLFW.GLFW_PRESS
                : key.getType() == InputConstants.Type.SCANCODE
                || InputConstants.isKeyDown(minecraft.getWindow().getWindow(), key.getValue());
        if (!held) confirm();
    }

    @Override
    public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
        if (handlePageKey(keyCode)) return true;
        return super.keyPressed(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
        if (OPEN.matches(keyCode, scanCode)) {
            confirm();
            return true;
        }
        return super.keyReleased(keyCode, scanCode, modifiers);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (handlePageClick(mouseX, mouseY, button)) return true;
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (OPEN.matchesMouse(button)) {
            confirm();
            return true;
        }
        return true;
    }

    @Override
    public boolean mouseScrolled(double mouseX, double mouseY, double scrollX, double scrollY) {
        double delta = scrollY != 0 ? scrollY : scrollX;
        if (delta != 0 && SkillWheelSelection.pageCount() > 1) {
            turnPage(delta < 0 ? 1 : -1);
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    @Override
    public boolean isPauseScreen() { return false; }

    @Override
    public void renderBackground(GuiGraphics context, int mouseX, int mouseY, float delta) { }

    @Override
    public void render(GuiGraphics context, int mouseX, int mouseY, float delta) {
        if (!canSelect()) return;
        double wheelX = (mouseX - width / 2.0) / wheelScale();
        double wheelY = (mouseY - height / 2.0) / wheelScale();
        BuildTag.draw(context, font);
        if(net.godwand.skill.SkillAccess.clientDomain()!=-1){
            hovered=choose(wheelX,wheelY,page);
            DomainWheel.draw(context,font,width,height,wheelScale(),wand,hovered,OPEN.getTranslatedKeyMessage());
            return;
        }
        hovered = SkillWheelSelection.modeAt(wheelX, wheelY, page);
        int disabled = net.godwand.item.WandSkillLock.disabledMask(wand);
        if (hovered >= 0 && (disabled >> hovered & 1) != 0) hovered = -1;
        int current = Math.max(0, Math.min(GodWandItem.TOTAL_MODES - 1, GodWandItem.getSkillMode(wand)));
        int shown = hovered >= 0 ? hovered : current;
        float[] cooldown = new float[GodWandItem.TOTAL_MODES];
        for (int i = 0; i < cooldown.length; i++) cooldown[i] = SkillCooldownClient.fraction(i);
        int pages = SkillWheelSelection.pageCount();
        int arrowHover = pages > 1 ? SkillWheelSelection.pageArrowAt(wheelX, wheelY) : 0;
        context.fill(0, 0, width, height, 0x38100D17);
        context.pose().pushPose();
        context.pose().translate(width / 2f, height / 2f, 0);
        context.pose().scale(wheelScale(), wheelScale(), 1);
        drawWheel(context, current, hovered, cooldown, disabled, page);
        context.drawCenteredString(font, Component.translatable("skill.godwand." + current), 0, pages > 1 ? -11 : -4, skillColor(current));
        if (pages > 1) {
            context.drawCenteredString(font, Component.literal("<"), -26, 8, arrowHover < 0 ? 0xFFFFDF8A : 0xFFC8BEB2);
            context.drawCenteredString(font, Component.literal((page + 1) + " / " + pages), 0, 8, 0xFFE0D5C8);
            context.drawCenteredString(font, Component.literal(">"), 26, 8, arrowHover > 0 ? 0xFFFFDF8A : 0xFFC8BEB2);
        }
        if (hovered >= 0 && hovered != current)
            context.drawCenteredString(font, Component.translatable("skill.godwand." + shown), 0, -124, skillColor(shown));
        context.drawCenteredString(font, Component.translatable("gui.godwand.release", OPEN.getTranslatedKeyMessage()), 0, 127, 0xFFE0D5C8);
        context.pose().popPose();
    }

    static void drawWheel(GuiGraphics context, int current, int hovered, float[] cooldown) { drawWheel(context, current, hovered, cooldown, 0, 0); }

    /** {@code disabled}: bit n set, skill n is turned off on this server and left out of the wheel. */
    static void drawWheel(GuiGraphics context, int current, int hovered, float[] cooldown, int disabled) { drawWheel(context, current, hovered, cooldown, disabled, 0); }

    static void drawWheel(GuiGraphics context, int current, int hovered, float[] cooldown, int disabled, int page) {
        int totalModes = cooldown.length;
        int slots = SkillWheelSelection.PAGE_SIZE;
        int start = Math.max(0, page) * slots;
        int end = Math.min(totalModes, start + slots);
        context.blit(SECTORS, -112, -112, slots * 224f, 0f, 224, 224, (slots + 1) * 224, 224);
        int pos=SkillWheelSelection.positionOf(hovered); if (pos >= start && pos < end)
            context.blit(SECTORS, -112, -112, (pos - start) * 224f, 0f, 224, 224, (slots + 1) * 224, 224);
        for (int index=start; index<end; index++) {
            int mode=SkillWheelSelection.idAt(index,totalModes); boolean gated = (net.godwand.skill.SkillAccess.clientGated() & (1 << mode)) != 0;
            // DomainWheel supplies the lock icon
            int slot = index - start;
            double angle = -Math.PI / 2 + slot * SECTOR;
            int x = (int) Math.round(Math.cos(angle) * 82) - 20;
            int y = (int) Math.round(Math.sin(angle) * 82) - 20;
            if (!gated && (disabled >> mode & 1) != 0) { DomainWheel.lock(context,x,y); continue; } int row = mode == hovered ? 2 : mode == current ? 1 : 0;
            if (mode == GodWandItem.MODE_ENUMA_ELISH) EnumaIcon.draw(context,x,y,row); else if (mode == GodWandItem.MODE_CRIMSON_SHRINE) net.godwand.neoforge.client.crimson.CrimsonIcon.draw(context,x,y,row); else if (mode == GodWandItem.MODE_KI) net.godwand.neoforge.client.crimson.CrimsonIcon.drawKi(context,x,y,row); else if (mode == GodWandItem.MODE_DISINTEGRATION) net.godwand.neoforge.client.crimson.DisintegrationClient.drawIcon(context,x,y,row); else context.blit(ART, x, y, mode * 40f, row * 40f, 40, 40, 480, 120);
            if (gated) {
                context.fill(x + 2, y + 2, x + 38, y + 38, 0xBB36383E);
                context.fill(x + 15, y + 18, x + 25, y + 26, 0xFFE9EDF2);
                context.fill(x + 17, y + 13, x + 23, y + 19, 0xFFE9EDF2);
                context.fill(x + 18, y + 14, x + 22, y + 18, 0xFF36383E);
                continue;
            }
            float skillCooldown = cooldown[mode];
            if (skillCooldown > 0) {
                context.fill(x + 6, y + 32, x + 34, y + 34, 0xFF17131C);
                int remaining = (int) Math.ceil(28 * Math.max(0, Math.min(1, skillCooldown)));
                context.fill(x + 6, y + 32, x + 6 + remaining, y + 34, 0xFFE9BF70);
            }
        }
    }

    private static int skillColor(int mode) {
        return switch (mode) {
            case 0 -> 0xFF8BD8FF;
            case 1 -> 0xFF4898FF;
            case 2 -> 0xFFFF6436;
            case 3 -> 0xFFF18BAB;
            case 4 -> 0xFFB08759;
            case 6 -> 0xFFFF9C38;
            case 7 -> 0xFF68D6FF;
            case 8 -> 0xFF5A8CFF;
            case 9 -> 0xFFEBC64E;
            case 10 -> 0xFFFFCF5A;
            case 11 -> 0xFFB8F0FF; case 12 -> 0xFFFF365B; case 13 -> 0xFFFFB951;
            default -> 0xFFC17AF2;
        };
    }
}
