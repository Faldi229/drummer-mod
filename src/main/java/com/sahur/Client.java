package com.sahur;

import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.model.HumanoidModel;
import net.minecraft.client.model.geom.ModelLayers;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.*;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.*;
import net.minecraft.world.level.block.Blocks;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.*;
import net.minecraftforge.event.TickEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

public class Client {
    static final KeyMapping SWING = new KeyMapping("key.sahur.swing", InputConstants.Type.KEYSYM,
            GLFW.GLFW_KEY_G, "key.categories.sahur");
    static boolean bossNear, held;

    @Mod.EventBusSubscriber(modid = SahurMod.ID, value = Dist.CLIENT, bus = Mod.EventBusSubscriber.Bus.MOD)
    public static class Setup {
        @SubscribeEvent
        public static void keys(RegisterKeyMappingsEvent e) { e.register(SWING); }

        @SubscribeEvent
        public static void renderers(EntityRenderersEvent.RegisterRenderers e) {
            e.registerEntityRenderer(SahurMod.SAHUR.get(), Drummer::new);
            e.registerEntityRenderer(SahurMod.NUGGET.get(), Nugget::new);
        }
    }

    @Mod.EventBusSubscriber(modid = SahurMod.ID, value = Dist.CLIENT)
    public static class Game {
        @SubscribeEvent
        public static void tick(TickEvent.ClientTickEvent e) {
            if (e.phase != TickEvent.Phase.END) return;
            Minecraft mc = Minecraft.getInstance();
            if (mc.player == null || mc.level == null) { held = false; bossNear = false; return; }
            if (SWING.isDown() != held) {
                held = SWING.isDown();
                SahurMod.NET.sendToServer(new SahurMod.SwingPacket(held));
            }
            bossNear = false;
            for (Entity en : mc.level.entitiesForRendering())
                if (en instanceof SahurEntity s && s.mode() == SahurEntity.BOSS) bossNear = true;
            if (bossNear && !mc.isPaused()) { // кровавый дождь
                var blood = new BlockParticleOption(ParticleTypes.FALLING_DUST, Blocks.REDSTONE_BLOCK.defaultBlockState());
                var r = mc.level.random;
                for (int i = 0; i < 60; i++)
                    mc.level.addParticle(blood, mc.player.getX() + r.nextInt(30) - 15 + r.nextDouble(),
                            mc.player.getY() + 4 + r.nextInt(8),
                            mc.player.getZ() + r.nextInt(30) - 15 + r.nextDouble(), 0, 0, 0);
            }
        }

        @SubscribeEvent
        public static void color(ViewportEvent.ComputeFogColor e) {
            if (!bossNear) return;
            e.setRed(0.45f); e.setGreen(0.0f); e.setBlue(0.0f);
        }

        @SubscribeEvent
        public static void fog(ViewportEvent.RenderFog e) {
            if (!bossNear) return;
            e.setNearPlaneDistance(4f);
            e.setFarPlaneDistance(48f);
            e.setCanceled(true);
        }
    }

    static class Drummer extends HumanoidMobRenderer<SahurEntity, HumanoidModel<SahurEntity>> {
        Drummer(EntityRendererProvider.Context c) {
            super(c, new HumanoidModel<>(c.bakeLayer(ModelLayers.PLAYER)), 0.5f);
        }
        @Override public ResourceLocation getTextureLocation(SahurEntity e) {
            return new ResourceLocation(SahurMod.ID, "textures/entity/drummer" + e.color() + ".png");
        }
        @Override protected void scale(SahurEntity e, PoseStack pose, float pt) {
            float s = e.mode() == SahurEntity.BOSS ? 2.0f : 1.2f;
            pose.scale(s, s, s);
        }
    }

    static class Nugget extends EntityRenderer<NuggetEntity> {
        private final ItemRenderer items;
        Nugget(EntityRendererProvider.Context c) { super(c); items = c.getItemRenderer(); }

        @Override
        public void render(NuggetEntity e, float yaw, float pt, PoseStack pose, MultiBufferSource buf, int light) {
            float t = e.tickCount + pt + e.getId() * 3;
            pose.pushPose();
            pose.translate(0, 0.8 + Math.abs(Math.sin(t * 0.3)) * 0.8, 0);
            pose.mulPose(Axis.YP.rotationDegrees(t * 12));
            pose.mulPose(Axis.ZP.rotationDegrees((float) Math.sin(t * 0.6) * 30));
            pose.scale(5, 5, 5);
            items.renderStatic(new ItemStack(Items.GOLD_NUGGET), ItemDisplayContext.GROUND, 15728880,
                    OverlayTexture.NO_OVERLAY, pose, buf, e.level(), e.getId());
            pose.popPose();
        }
        @Override public ResourceLocation getTextureLocation(NuggetEntity e) {
            return new ResourceLocation("minecraft", "textures/item/gold_nugget.png");
        }
    }
}
