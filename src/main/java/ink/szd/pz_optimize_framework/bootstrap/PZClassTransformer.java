package ink.szd.pz_optimize_framework.bootstrap;

import org.spongepowered.asm.mixin.transformer.IMixinTransformer;

import java.lang.instrument.ClassFileTransformer;
import java.security.ProtectionDomain;

public record PZClassTransformer(IMixinTransformer transformer) implements ClassFileTransformer {

    @Override
    public byte[] transform(ClassLoader loader, String className, Class<?> classBeingRedefined, ProtectionDomain protectionDomain, byte[] classfileBuffer) {
        if (className == null) return null;
        if (className.startsWith("zombie/")) {
            String classDotName = className.replace('/', '.');
            byte[] result = transformer.transformClassBytes(classDotName, classDotName, classfileBuffer);

            if (className.contains("ISWorldObjectContextMenuLogic")) {
                if (result != null && result != classfileBuffer && result.length != classfileBuffer.length) {
                    System.out.println("[Agent Diagnostics] >>> Mixin Applied !!!");
                } else {
                    System.out.println("[Agent Diagnostics] >>> " + className + " Passed by mixin, but failed to apply [XXX]");
                }
            }

            return result;
        }
        return null;
    }
}
