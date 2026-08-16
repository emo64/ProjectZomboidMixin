package ink.szd.pz_optimize_framework;

import com.llamalad7.mixinextras.MixinExtrasBootstrap;
import ink.szd.pz_optimize_framework.bootstrap.PZClassTransformer;
import ink.szd.pz_optimize_framework.bootstrap.PZMixinTransformer;
import org.spongepowered.asm.launch.MixinBootstrap;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.Mixins;
import org.spongepowered.asm.mixin.extensibility.IMixinConfigSource;

import java.lang.instrument.Instrumentation;
import java.lang.reflect.Method;
import java.util.jar.JarFile;

public class AgentMain {
    public static void premain(String agentArgs, Instrumentation inst) {
        System.setProperty("mixin.env.disableRefMap", "true");
        System.setProperty("mixin.debug.export", "true");
        System.setProperty("mixin.debug.verbose", "true");

        System.out.println("[AgentJar] PZ Optimize Framework injecting...");

        try {
            String agentPath = AgentMain.class.getProtectionDomain().getCodeSource().getLocation().toURI().getPath();
            if (agentPath.startsWith("/") && agentPath.contains(":")) {
                agentPath = agentPath.substring(1);
            }
            inst.appendToSystemClassLoaderSearch(new JarFile(agentPath));
        } catch (Throwable ignored) {
        }

        ClassLoader agentLoader = AgentMain.class.getClassLoader();
        Thread.currentThread().setContextClassLoader(agentLoader);

        MixinBootstrap.init();
        setMixinPhaseToDefault();
        var mixinTransformer = new PZMixinTransformer();
        MixinExtrasBootstrap.init();
        Mixins.addConfiguration("mixins.pz.json", (IMixinConfigSource) null);

        inst.addTransformer(new PZClassTransformer(mixinTransformer), true);
        System.out.println("[AgentJar] Mixin loaded successfully!");
    }


    private static void setMixinPhaseToDefault() {
        try {
            Method gotoPhase = MixinEnvironment.class.getDeclaredMethod("gotoPhase", MixinEnvironment.Phase.class);
            gotoPhase.setAccessible(true);
            gotoPhase.invoke(null, MixinEnvironment.Phase.DEFAULT);
        } catch (Throwable t) {
            System.err.println("[AgentJar] Mixin phase cannot set to next phase: default, abort!:\n" + t.getMessage());
        }
    }
}