package com.stormlab.tornado.mobile;

import com.mojang.logging.LogUtils;
import com.stormlab.tornado.client.VolumeRenderer;
import java.util.Locale;
import net.minecraftforge.client.event.RegisterShadersEvent;
import org.lwjgl.opengl.GL11;

/** Only the tornado compositor needs the copied depth target. Keep StormSky separate. */
public final class MobileRender {
    private static boolean safe = true;
    private MobileRender() {}

    public static void register(RegisterShadersEvent e) {
        String driver = (GL11.glGetString(GL11.GL_RENDERER) + " " + GL11.glGetString(GL11.GL_VERSION)
            + " " + System.getProperty("java.vendor", "") + " " + System.getProperty("java.runtime.name", "")
            + " " + System.getProperty("os.arch", "")).toLowerCase(Locale.ROOT);
        safe = driver.contains("mobileglues") || driver.contains("mali") || driver.contains("adreno")
            || driver.contains("powervr") || driver.contains("opengl es") || driver.contains("android")
            || driver.contains("aarch64") || driver.contains("arm64") || driver.contains("gl4es")
            || Boolean.getBoolean("tornadomod.safeRenderer");
        if (safe) {
            LogUtils.getLogger().info("[TornadoMobile] Mesh funnels active; no tornado framebuffer or depth copy");
        } else {
            VolumeRenderer.register(e);
        }
    }

    public static boolean volumeReady() {
        return !safe && VolumeRenderer.ready();
    }

    public static int detail(int requested) {
        return safe ? Math.min(1, requested) : requested;
    }
}
