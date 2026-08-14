package ink.szd.pz_optimize_framework.bootstrap;

import ink.szd.pz_optimize_framework.debug.MixinDebug;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;

public record PZClassTransformer(IMixinTransformer transformer) implements ClassFileTransformer {
    @Override
    public byte[] transform(ClassLoader loader, String className, Class<?> classBeingRedefined, ProtectionDomain protectionDomain, byte[] classfileBuffer) {
        if (className == null) return null;
        if (className.startsWith("zombie/")) {
            String classDotName = className.replace('/', '.');
            MixinDebug.recordSeen(classDotName);
            byte[] result = transformer.transformClassBytes(classDotName, classDotName, classfileBuffer);

            boolean applied = result != null && !java.util.Arrays.equals(result, classfileBuffer);
            MixinDebug.recordApplied(classDotName, applied);
            if (applied) {
                MixinDebug.recordMerged(classDotName, result);
            }

            if (className.contains("GameWindow")) {
                if (applied) {
                    System.out.println("[Agent Diagnostics] >>> [" + className + "] Mixin Applied !!!");
                } else if (!MixinDebug.isApplied(classDotName)) {
                    System.out.println("[Agent Diagnostics] >>> warning, mixin debug dumps will not be available since [GameWindow] is not being transformed.");
                }
            }
            return result;
        }
        return null;
    }
}
