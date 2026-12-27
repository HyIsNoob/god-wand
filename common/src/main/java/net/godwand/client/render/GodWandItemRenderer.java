package net.godwand.client.render;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.godwand.GodWandMod;
import net.godwand.client.model.AlastorWandModel;
import net.godwand.client.model.AquaHeartiaModel;
import net.godwand.client.model.CommandStaffModel;
import net.godwand.client.model.GodWandModel;
import net.godwand.client.model.ShadowBladeModel;
import net.godwand.client.model.SilentWitchModel;
import net.godwand.config.GodWandConfig;
import net.godwand.config.WandSkin;
import net.godwand.item.GodWandItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;

public class GodWandItemRenderer {
    private static final ResourceLocation TEXTURE = ResourceLocation.fromNamespaceAndPath(GodWandMod.MOD_ID, "textures/item/eclipse_materials.png");
    private static final ResourceLocation CMD_FRONT_SPRITE = ResourceLocation.fromNamespaceAndPath("minecraft", "block/command_block_back");
    private static final ResourceLocation CMD_SIDE_SPRITE = ResourceLocation.fromNamespaceAndPath("minecraft", "block/command_block_side");
    private final GodWandModel model;
    private final AquaHeartiaModel aquaHeartiaModel;
    private final ShadowBladeModel shadowBladeModel;
    private final SilentWitchModel silentWitchModel;
    private final CommandStaffModel commandStaffModel;
    private final AlastorWandModel alastorWandModel;
    private static ItemStack chargingStack, releasedStack;
    private static float previousCharge;
    private static long releaseTick = -100;
    private static net.minecraft.client.multiplayer.ClientLevel trackedWorld;

    public static void tick(Minecraft client) {
        if (trackedWorld != client.level || client.player == null) {
            trackedWorld = client.level;
            chargingStack = releasedStack = null;
            previousCharge = 0;
            releaseTick = -100;
        }
        if (client.player == null || client.level == null) return;
        var active = client.player.getUseItem();
        if (client.player.isUsingItem() && active.is(GodWandMod.GOD_WAND_ITEM)) {
            chargingStack = active;
            previousCharge = chargeRatio(GodWandItem.getSkillMode(active), client.player.getTicksUsingItem());
        } else if (chargingStack != null) {
            if (previousCharge > 0.15f) {
                releasedStack = chargingStack;
                releaseTick = client.level.getGameTime();
            }
            chargingStack = null;
        }
    }

    public static float releaseRecoil(float ticks) {
        return ticks < 0 || ticks >= 12 ? 0 : (float)(ticks * Math.exp(-ticks * 0.65) * 1.7);
    }

    public static int coreColor(int mode, float charge) {
        int target = switch (mode) {
            case 0 -> 0xFF2D55;
            case 1 -> 0xBE88FF;
            case 2 -> 0xFF6D31;
            case 3 -> 0x160D26;
            case 4 -> 0xFFF1C0;
            case 5 -> 0xD950FF;
            case 9 -> 0xEBC64E;
            default -> 0xFF2D55;
        };
        float t = .28f + Math.clamp(charge, 0, 1) * .72f;
        int color = 0xFF000000;
        for (int shift : new int[]{16, 8, 0}) {
            int idle = (0xFF2048 >> shift) & 255;
            color |= Math.round(idle + (((target >> shift) & 255) - idle) * t) << shift;
        }
        return color;
    }

    public GodWandItemRenderer() {
        this.model = new GodWandModel(GodWandModel.getTexturedModelData().bakeRoot());
        this.aquaHeartiaModel = new AquaHeartiaModel(AquaHeartiaModel.getTexturedModelData().bakeRoot());
        this.shadowBladeModel = new ShadowBladeModel(ShadowBladeModel.getTexturedModelData().bakeRoot());
        this.silentWitchModel = new SilentWitchModel(SilentWitchModel.getTexturedModelData().bakeRoot());
        this.commandStaffModel = new CommandStaffModel(CommandStaffModel.getTexturedModelData().bakeRoot());
        this.alastorWandModel = new AlastorWandModel(AlastorWandModel.getTexturedModelData().bakeRoot());
    }

    public static boolean hidesWand(ItemStack stack, ItemDisplayContext mode) {
        int currentMode = GodWandItem.getSkillMode(stack);
        if(GodWandConfig.CLIENT.getActiveSkin(currentMode)==WandSkin.FIST && mode!=ItemDisplayContext.GUI && mode!=ItemDisplayContext.GROUND && mode!=ItemDisplayContext.FIXED)return true;
        if(currentMode==GodWandItem.MODE_FUGA && mode!=ItemDisplayContext.GUI && mode!=ItemDisplayContext.GROUND && mode!=ItemDisplayContext.FIXED)return true;
        // Purple is cast bare-handed in third person too (owner, 2026-11-21); the hotbar, the ground and item frames still show the wand.
        if((currentMode==GodWandItem.MODE_KI||currentMode==GodWandItem.MODE_BLUE_RED||currentMode==GodWandItem.MODE_SWORD_RAIN||currentMode==GodWandItem.MODE_CRIMSON_SHRINE) && net.godwand.config.GodWandConfig.CLIENT.bareHand && mode!=ItemDisplayContext.GUI && mode!=ItemDisplayContext.GROUND && mode!=ItemDisplayContext.FIXED)return true;
        if(currentMode==GodWandItem.MODE_SILENT_GATE && mode!=ItemDisplayContext.GUI && mode!=ItemDisplayContext.GROUND && mode!=ItemDisplayContext.FIXED && net.godwand.client.SilentGateRenderer.holdsWand())return true;
        // the ice slash: the hand holds the ice sword, not the wand (owner, 2026-12-06)
        if(net.godwand.client.IceSlashPose.hidesHeld()&&(mode==ItemDisplayContext.THIRD_PERSON_RIGHT_HAND||mode==ItemDisplayContext.THIRD_PERSON_LEFT_HAND))return true;
        return false;
    }

    public void render(ItemStack stack, ItemDisplayContext mode, PoseStack matrices,
                       MultiBufferSource vertexConsumers, int light, int overlay) {
        WandSkin cosmetic = net.godwand.item.CosmeticSwords.skin(stack);
        if (cosmetic != null) {
            renderModel(stack, mode, matrices, vertexConsumers, light, overlay, cosmetic, 0, 0);
            return;
        }
        if (hidesWand(stack, mode)) return;
        int currentMode = GodWandItem.getSkillMode(stack);
        renderModel(stack, mode, matrices, vertexConsumers, light, overlay,
                GodWandConfig.CLIENT.getActiveSkin(currentMode), currentMode, getChargeRatio(Minecraft.getInstance(), stack));
    }

    public void renderModel(ItemStack stack, ItemDisplayContext mode, PoseStack matrices,
                            MultiBufferSource vertexConsumers, int light, int overlay,
                            WandSkin activeSkin, int currentMode, float chargeRatio) {
        Minecraft client = Minecraft.getInstance();
        float tickDelta = client.getTimer().getGameTimeDeltaPartialTick(false);
        float time = (client.player != null ? client.player.tickCount : 0) + tickDelta;

        if (activeSkin == WandSkin.EA) {
            EaDisplay.draw(mode, matrices, net.minecraft.client.renderer.entity.ItemRenderer.getFoilBufferDirect(
                    vertexConsumers, RenderType.entityCutoutNoCull(EaDisplay.ATLAS), true, stack.hasFoil()), time, light, overlay);
            return;
        }
        matrices.pushPose();

        // Cancel out vanilla ItemRenderer's translate(-0.5, -0.5, -0.5)
        matrices.translate(0.5F, 0.5F, 0.5F);

        // Apply tailored transformation for each view mode
        boolean swordView=activeSkin==WandSkin.SHADOW_BLADE;
        if(swordView&&(mode==ItemDisplayContext.THIRD_PERSON_RIGHT_HAND||mode==ItemDisplayContext.THIRD_PERSON_LEFT_HAND
                ||mode==ItemDisplayContext.GUI||mode==ItemDisplayContext.FIXED)) applySwordDisplayTransform(matrices,mode);
        else applyDisplayTransform(matrices, mode);
        if ((activeSkin == WandSkin.COMMAND_STAFF || activeSkin == WandSkin.ALASTOR_WAND)
                && (mode == ItemDisplayContext.GUI || mode == ItemDisplayContext.FIXED)) {
            // Center tall 42px staves (y = -12..+30) squarely in the inventory/hotbar/frame slot!
            matrices.translate(0.0F, -19.4F / 16.0F, 0.0F);
            matrices.scale(1.12F, 1.12F, 1.12F);
        }
        if(swordView&&currentMode==GodWandItem.MODE_ATOMIC
                &&(mode==ItemDisplayContext.THIRD_PERSON_RIGHT_HAND||mode==ItemDisplayContext.THIRD_PERSON_LEFT_HAND)) {
            var frame=net.godwand.client.AtomicRenderer.heldFrame(stack,tickDelta);
            if(frame!=null&&frame.age()<802)applyAtomicSwordHoldTransform(matrices,frame.age());
        }


        if (!swordView && currentMode == GodWandItem.MODE_ATOMIC && (mode == ItemDisplayContext.THIRD_PERSON_RIGHT_HAND || mode == ItemDisplayContext.THIRD_PERSON_LEFT_HAND)) {
            var frame = net.godwand.client.AtomicRenderer.heldFrame(stack, tickDelta);
            if (frame != null && frame.age() < 802) {
                float weight=1-net.godwand.skill.AtomicSequence.phase(frame.age(),774,802);
                applyAtomicHoldTransform(matrices,net.godwand.skill.AtomicSequence.armPitch(frame.age()),weight);
                matrices.mulPose(Axis.ZP.rotationDegrees(-16*net.godwand.skill.AtomicSequence.armSpread(frame.age())*weight));
            }
        }

        if (mode == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND || mode == ItemDisplayContext.FIRST_PERSON_LEFT_HAND) {
            float recoil = stack == releasedStack && client.level != null
                    ? releaseRecoil(client.level.getGameTime() - releaseTick + tickDelta) * previousCharge : 0;
            applyUseTransform(matrices, chargeRatio, recoil);
        }


        if (activeSkin == WandSkin.AQUA_HEARTIA) {
            this.aquaHeartiaModel.setupProceduralAnimations(time, chargeRatio, currentMode);
            this.aquaHeartiaModel.renderWand(matrices,
                    () -> vertexConsumers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)),
                    () -> vertexConsumers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE)),
                    light, overlay, coreColor(currentMode, chargeRatio));
        } else if (activeSkin == WandSkin.SHADOW_BLADE) {
            var swordFrame=currentMode==GodWandItem.MODE_ATOMIC?net.godwand.client.AtomicRenderer.heldFrame(stack,tickDelta):null;
            if(swordFrame!=null&&(mode==ItemDisplayContext.THIRD_PERSON_RIGHT_HAND||mode==ItemDisplayContext.THIRD_PERSON_LEFT_HAND))
                net.godwand.client.AtomicRenderer.captureSwordTip(swordFrame,matrices.last().pose(),tickDelta);
            float bladePower=swordFrame==null?0:net.godwand.skill.AtomicSequence.phase(swordFrame.age(),294,350)
                    *(1-net.godwand.skill.AtomicSequence.phase(swordFrame.age(),734,774));
            this.shadowBladeModel.setupProceduralAnimations(time, bladePower, currentMode);
            this.shadowBladeModel.renderBlade(matrices,
                    () -> vertexConsumers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)),
                    () -> vertexConsumers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE)),
                    light, overlay, coreColor(currentMode, chargeRatio));
        } else if (activeSkin == WandSkin.SILENT_WITCH) {
            this.silentWitchModel.setupProceduralAnimations(time, chargeRatio, currentMode);
            this.silentWitchModel.renderWand(matrices,
                    () -> vertexConsumers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)),
                    () -> vertexConsumers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE)),
                    light, overlay, coreColor(currentMode, chargeRatio));
        } else if (activeSkin == WandSkin.COMMAND_STAFF) {
            this.commandStaffModel.setupProceduralAnimations(time, chargeRatio, currentMode);
            var blockAtlas = client.getTextureAtlas(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS);
            var frontSp = blockAtlas.apply(CMD_FRONT_SPRITE);
            var sideSp = blockAtlas.apply(CMD_SIDE_SPRITE);
            this.commandStaffModel.renderWand(matrices,
                    () -> vertexConsumers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)),
                    () -> vertexConsumers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE)),
                    () -> vertexConsumers.getBuffer(RenderType.entityCutoutNoCull(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS)),
                    frontSp.getU0(), frontSp.getV0(), frontSp.getU1(), frontSp.getV1(),
                    sideSp.getU0(), sideSp.getV0(), sideSp.getU1(), sideSp.getV1(),
                    light, overlay, coreColor(currentMode, chargeRatio));
        } else if (activeSkin == WandSkin.ALASTOR_WAND) {
            this.alastorWandModel.setupProceduralAnimations(time, chargeRatio, currentMode);
            this.alastorWandModel.renderWand(matrices,
                    () -> vertexConsumers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)),
                    () -> vertexConsumers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE)),
                    light, overlay, coreColor(currentMode, chargeRatio));
        } else {
            this.model.setupProceduralAnimations(time, chargeRatio, currentMode);
            this.model.renderWand(matrices,
                    () -> vertexConsumers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)),
                    () -> vertexConsumers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE)),
                    light, overlay, coreColor(currentMode, chargeRatio));
        }

        matrices.popPose();
    }

    private static void applyUseTransform(PoseStack matrices, float chargeRatio, float recoil) {
        float draw = chargeRatio * chargeRatio;
        // Keep the long shaft away from the camera, including the first frames after cancellation.
        matrices.translate(0, -draw*.08f + recoil*.08f, draw*.14f + recoil*.24f);
        matrices.mulPose(Axis.XP.rotationDegrees(-draw*7 - recoil*16));
    }

    public static void applyAtomicHoldTransform(PoseStack matrices, float armPitch,float weight) {
        // Cancel the arm pitch, vanilla hand rotation and our existing 20-degree display tilt.
        matrices.mulPose(Axis.XP.rotationDegrees((70 + (float)Math.toDegrees(armPitch))*weight));
    }

    public static void applySwordDisplayTransform(PoseStack matrices, ItemDisplayContext mode) {
        if(mode==ItemDisplayContext.THIRD_PERSON_RIGHT_HAND||mode==ItemDisplayContext.THIRD_PERSON_LEFT_HAND) {
            int hand=mode==ItemDisplayContext.THIRD_PERSON_RIGHT_HAND?1:-1;
            // Cancel vanilla's sideways/palm offsets; preserve its ten-pixel distance along the forearm.
            matrices.translate(-hand/16f,-.125f,0);
            matrices.mulPose(Axis.XP.rotationDegrees(20));
            matrices.scale(.44f,.44f,.44f);
        } else if(mode==ItemDisplayContext.GUI||mode==ItemDisplayContext.FIXED) {
            matrices.mulPose(Axis.ZP.rotationDegrees(-45));
            matrices.mulPose(Axis.YP.rotationDegrees(35));
            matrices.scale(.24f,.24f,.24f);
            matrices.translate(0,-1.125f,0);
        }
    }

    public static void applyAtomicSwordHoldTransform(PoseStack matrices,float age) {
        float spread=net.godwand.skill.AtomicSequence.armSpread(age);
        float vertical=net.godwand.skill.AtomicSequence.armRaise(age)
                *(1-net.godwand.skill.AtomicSequence.armWindup(age))*(1-spread);
        float weight=1-net.godwand.skill.AtomicSequence.phase(age,774,802);
        float angle=(70+(float)Math.toDegrees(net.godwand.skill.AtomicSequence.armPitch(age)))*vertical-110*spread;
        matrices.mulPose(Axis.XP.rotationDegrees(angle*weight));
    }

    private void applyDisplayTransform(PoseStack matrices, ItemDisplayContext mode) {
        switch (mode) {
            case FIRST_PERSON_RIGHT_HAND, FIRST_PERSON_LEFT_HAND -> {
                int hand = mode == ItemDisplayContext.FIRST_PERSON_RIGHT_HAND ? 1 : -1;
                matrices.translate(hand * .020f, -.028f, -.040f);
                matrices.mulPose(Axis.XP.rotationDegrees(-35));
                matrices.mulPose(Axis.YP.rotationDegrees(hand * 130));
                matrices.mulPose(Axis.ZP.rotationDegrees(hand * 12));
                matrices.scale(.46f, .46f, .46f);
            }
            case THIRD_PERSON_RIGHT_HAND, THIRD_PERSON_LEFT_HAND -> {
                matrices.mulPose(Axis.XP.rotationDegrees(20));
                matrices.scale(.44f, .44f, .44f);
            }
            case GUI -> {
                // Diagonally across hotbar slot, perfectly centered, showing the crescent profile
                matrices.mulPose(Axis.ZP.rotationDegrees(-45.0F));
                matrices.mulPose(Axis.YP.rotationDegrees(45.0F));
                matrices.scale(0.24F, 0.24F, 0.24F);
                matrices.translate(0.0F, 10F / 16.0F, 0.0F); // Center geometric height in slot
            }
            case FIXED -> {
                // In item frame: tilted 45 degrees, centered
                matrices.mulPose(Axis.ZP.rotationDegrees(-45.0F));
                matrices.mulPose(Axis.YP.rotationDegrees(45.0F));
                matrices.scale(0.25F, 0.25F, 0.25F);
                matrices.translate(0.0F, 10F / 16.0F, 0.0F);
            }
            case GROUND -> {
                // Lay the long staff along the ground instead of burying its lower half.
                matrices.translate(0.0F, 0.08F, 0.0F);
                matrices.mulPose(Axis.XP.rotationDegrees(90));
                matrices.mulPose(Axis.ZP.rotationDegrees(-25));
                matrices.scale(0.30F, 0.30F, 0.30F);
                matrices.translate(0.0F, 10F / 16.0F, 0.0F);
            }
            default -> {
                matrices.scale(0.50F, 0.50F, 0.50F);
                matrices.translate(0.0F, 10F / 16.0F, 0.0F);
            }
        }
    }

    public static float chargeRatio(int mode, int ticks) {
        int maximum = switch (mode) {
            case GodWandItem.MODE_ARCANE_ORB -> 45;
            case GodWandItem.MODE_RATIO_COLLAPSE -> 68;
            case GodWandItem.MODE_SUPERNOVA -> 140;
            case GodWandItem.MODE_STONE_CANNON -> 80;
            case GodWandItem.MODE_ATOMIC -> net.godwand.skill.AtomicSequence.CHARGE_TICKS;
            default -> 0;
        };
        return maximum == 0 ? 0 : Math.clamp((float) ticks / maximum, 0, 1);
    }

    private float getChargeRatio(Minecraft client, ItemStack renderedStack) {
        if (client.player != null && client.player.isUsingItem()) {
            ItemStack stack = client.player.getUseItem();
            if (stack == renderedStack && stack.is(GodWandMod.GOD_WAND_ITEM)) {
                int mode = GodWandItem.getSkillMode(stack);
                return chargeRatio(mode, client.player.getTicksUsingItem());
            }
        }
        return 0.0F;
    }

    /** Silent Gate: the Silent Witch wand model (or manual skin override) with no display transform; the caller places and scales it. */
    public void renderFloating(PoseStack matrices, MultiBufferSource buffers, int light, float time) {
        int noOverlay = net.minecraft.client.renderer.texture.OverlayTexture.NO_OVERLAY;
        WandSkin activeSkin = GodWandConfig.CLIENT.getActiveSkin(GodWandItem.MODE_SILENT_GATE);
        if (activeSkin == WandSkin.AQUA_HEARTIA) {
            this.aquaHeartiaModel.setupProceduralAnimations(time, .6f, GodWandItem.MODE_SILENT_GATE);
            this.aquaHeartiaModel.renderWand(matrices, () -> buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)),
                    () -> buffers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE)), light, noOverlay, 0xFF5CD8FF);
        } else if (activeSkin == WandSkin.SHADOW_BLADE) {
            this.shadowBladeModel.setupProceduralAnimations(time, .6f, GodWandItem.MODE_SILENT_GATE);
            this.shadowBladeModel.renderBlade(matrices, () -> buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)),
                    () -> buffers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE)), light, noOverlay, 0xFF5CD8FF);
        } else if (activeSkin == WandSkin.COMMAND_STAFF) {
            this.commandStaffModel.setupProceduralAnimations(time, .6f, GodWandItem.MODE_SILENT_GATE);
            var blockAtlas = Minecraft.getInstance().getTextureAtlas(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS);
            var frontSp = blockAtlas.apply(CMD_FRONT_SPRITE);
            var sideSp = blockAtlas.apply(CMD_SIDE_SPRITE);
            this.commandStaffModel.renderWand(matrices, () -> buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)),
                    () -> buffers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE)),
                    () -> buffers.getBuffer(RenderType.entityCutoutNoCull(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS)),
                    frontSp.getU0(), frontSp.getV0(), frontSp.getU1(), frontSp.getV1(),
                    sideSp.getU0(), sideSp.getV0(), sideSp.getU1(), sideSp.getV1(),
                    light, noOverlay, 0xFF5CD8FF);
        } else if (activeSkin == WandSkin.ALASTOR_WAND) {
            this.alastorWandModel.setupProceduralAnimations(time, .6f, GodWandItem.MODE_SILENT_GATE);
            this.alastorWandModel.renderWand(matrices, () -> buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)),
                    () -> buffers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE)), light, noOverlay, 0xFF5CD8FF);
        } else if (activeSkin == WandSkin.DEFAULT) {
            this.model.setupProceduralAnimations(time, .6f, GodWandItem.MODE_SILENT_GATE);
            this.model.renderWand(matrices, () -> buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)),
                    () -> buffers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE)), light, noOverlay, 0xFF5CD8FF);
        } else {
            this.silentWitchModel.setupProceduralAnimations(time, .6f, GodWandItem.MODE_SILENT_GATE);
            this.silentWitchModel.renderWand(matrices, () -> buffers.getBuffer(RenderType.entityCutoutNoCull(TEXTURE)),
                    () -> buffers.getBuffer(RenderType.entityTranslucentEmissive(TEXTURE)), light, noOverlay, 0xFF5CD8FF);
        }
    }

    /** Draws only the floating wand's own batches: flushing the whole buffer source mid-level would draw other renderers' pending batches early. */
    public static void endFloating(MultiBufferSource.BufferSource buffers) {
        buffers.endBatch(RenderType.entityCutoutNoCull(TEXTURE));
        buffers.endBatch(RenderType.entityTranslucentEmissive(TEXTURE));
        buffers.endBatch(RenderType.entityCutoutNoCull(net.minecraft.client.renderer.texture.TextureAtlas.LOCATION_BLOCKS));
    }
}
