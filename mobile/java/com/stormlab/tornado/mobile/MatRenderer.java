package com.stormlab.tornado.mobile;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.stormlab.tornado.Tornado;
import com.stormlab.tornado.client.ClientState;
import com.stormlab.tornado.client.StormField;
import com.stormlab.tornado.client.StormSky;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LightTexture;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraftforge.api.distmarker.Dist;
import net.minecraftforge.client.event.EntityRenderersEvent;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.fml.common.Mod;
import java.util.List;

/** One player-centred, north-up radar shared by all visible panels. */
@Mod.EventBusSubscriber(modid = "tornadomod", bus = Mod.EventBusSubscriber.Bus.MOD, value = Dist.CLIENT)
public final class MatRenderer implements BlockEntityRenderer<WeatherMat.Panel> {
    private static final int N = 128, MID = N / 2, SCALE = 16;
    private static final ResourceLocation TEX = new ResourceLocation("tornadomod", "dynamic/weather_mat");
    private DynamicTexture texture;
    private long last;
    private int levelId;

    @SubscribeEvent public static void register(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(WeatherMat.type, context -> new MatRenderer());
    }

    @Override public int getViewDistance() { return 36; }

    @Override public void render(WeatherMat.Panel mat, float partial, PoseStack pose,
                                 MultiBufferSource buffers, int light, int overlay) {
        Minecraft mc = Minecraft.getInstance();
        if (mc.player == null || mc.level == null) return;
        long tick = mc.level.getGameTime();
        int world = System.identityHashCode(mc.level);
        if (texture == null || levelId != world || tick < last || tick - last >= 10) {
            if (texture == null) {
                texture = new DynamicTexture(N, N, false);
                mc.getTextureManager().register(TEX, texture);
            }
            update(texture.getPixels(), mc.player.getX(), mc.player.getZ(), tick,
                mc.level.dimension().equals(Level.OVERWORLD) ? StormSky.power(partial) : 0F);
            texture.upload();
            last = tick;
            levelId = world;
        }
        VertexConsumer out = buffers.getBuffer(RenderType.entityCutoutNoCull(TEX));
        PoseStack.Pose p = pose.last();
        corner(out, p, -2, -2, 0, 0);
        corner(out, p, -2,  3, 0, 1);
        corner(out, p,  3,  3, 1, 1);
        corner(out, p,  3, -2, 1, 0);
    }

    private static void corner(VertexConsumer out, PoseStack.Pose p, float x, float z, float u, float v) {
        out.vertex(p.pose(), x, 0.071F, z).color(255,255,255,255).uv(u,v)
            .overlayCoords(OverlayTexture.NO_OVERLAY).uv2(LightTexture.FULL_BRIGHT)
            .normal(p.normal(),0,1,0).endVertex();
    }

    private static void pixel(NativeImage img, int x, int y, int rgb) {
        if (x >= 0 && y >= 0 && x < N && y < N)
            img.setPixelRGBA(x, y, 0xff000000 | (rgb & 255) << 16 | (rgb & 0xff00) | rgb >> 16);
    }

    private static int mix(int a, int b, float t) {
        t = Mth.clamp(t, 0, 1);
        return (int)Mth.lerp(t, a >> 16, b >> 16) << 16 |
               (int)Mth.lerp(t, (a >> 8) & 255, (b >> 8) & 255) << 8 |
               (int)Mth.lerp(t, a & 255, b & 255);
    }

    private static int palette(float e, int base) {
        if (e < .15f) return mix(base,0x71b8bb, e / .15f);
        if (e < .33f) return mix(0x71b8bb,0x299452,(e-.15f)/.18f);
        if (e < .60f) return mix(0x299452,0x7cc51b,(e-.33f)/.27f);
        if (e < .82f) return mix(0x7cc51b,0xf0d62d,(e-.60f)/.22f);
        return mix(0xf0d62d,0xff6734,(e-.82f)/.18f);
    }

    private static void update(NativeImage img, double px, double pz, long tick, float wet) {
        List<StormField.Cell> cells = wet > .01f ? StormField.collect(px, pz, tick, 2000) : List.of();
        for (int z=0; z<N; ++z) for (int x=0; x<N; ++x) {
            double wx = px + (x-MID)*SCALE, wz = pz + (z-MID)*SCALE;
            int r2 = (x-MID)*(x-MID)+(z-MID)*(z-MID);
            boolean line = x==MID || z==MID || Math.abs(r2-1024)<26 || Math.abs(r2-3600)<48;
            int base = line ? 0x638452 : 0x486937;
            float echo = cells.isEmpty() ? 0 : StormField.intensity(cells,wx,wz)*wet;
            int color = palette(echo,base);
            if (x==0 || z==0 || x==N-1 || z==N-1) color=0x223f35;
            if (z<6 && Math.abs(x-MID)<=z/2) color=0xe8efca;
            pixel(img,x,z,color);
        }
        for (Tornado t : ClientState.list) {
            int x = MID+(int)Math.round((t.x-px)/SCALE), z = MID+(int)Math.round((t.z-pz)/SCALE);
            for (int v=-4;v<=4;v++) for (int u=-4;u<=4;u++) {
                int d = u*u+v*v;
                if (d>=8 && d<=17) pixel(img,x+u,z+v,d>13?0x4c1437:0xff66cb);
            }
        }
        for(int i=-2;i<=2;i++) for(int j=-2;j<=2;j++) if(i*i+j*j<=5)
            pixel(img,MID+i,MID+j,i*i+j*j<=2?0xff2926:0xffeed0);
    }
}
