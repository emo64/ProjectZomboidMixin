package ink.szd.pz_optimize_framework.bootstrap;

import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.mixin.MixinEnvironment;
import org.spongepowered.asm.mixin.transformer.IMixinTransformer;
import org.spongepowered.asm.mixin.transformer.ext.IExtensionRegistry;

import java.util.List;

public class PZMixinTransformer implements IMixinTransformer {

    private final IMixinTransformer delegate;

    public PZMixinTransformer() {
        try {
            Class<?> transformerClass = Class.forName("org.spongepowered.asm.mixin.transformer.MixinTransformer");
            var constructor = transformerClass.getDeclaredConstructor();
            constructor.setAccessible(true);
            this.delegate = (IMixinTransformer) constructor.newInstance();

            MixinEnvironment.getCurrentEnvironment().setActiveTransformer(this);

        } catch (Exception e) {
            throw new RuntimeException("[AgentJar] Failed to initialize [Sponge Mixin - MixinTransformer]", e);
        }
    }

    @Override
    public byte[] transformClassBytes(String name, String transformedName, byte[] basicClass) {
        return this.delegate.transformClassBytes(name, transformedName, basicClass);

    }

    @Override
    public byte[] transformClass(MixinEnvironment environment, String name, byte[] classBytes) {
        return transformClassBytes(name, name, classBytes);
    }

    @Override
    public boolean transformClass(MixinEnvironment environment, String name, ClassNode classNode) {
        return this.delegate.transformClass(environment, name, classNode);
    }

    @Override
    public byte[] generateClass(MixinEnvironment environment, String name) {
        return this.delegate.generateClass(environment, name);
    }

    @Override
    public boolean generateClass(MixinEnvironment environment, String name, ClassNode classNode) {
        return this.delegate.generateClass(environment, name, classNode);
    }

    @Override
    public IExtensionRegistry getExtensions() {
        return this.delegate.getExtensions();
    }

    @Override
    public void audit(MixinEnvironment environment) {
        this.delegate.audit(environment);
    }

    @Override
    public List<String> reload(String mixinClass, ClassNode classNode) {
        return this.delegate.reload(mixinClass, classNode);
    }

    @Override
    public boolean computeFramesForClass(MixinEnvironment environment, String name, ClassNode classNode) {
        return this.delegate.computeFramesForClass(environment, name, classNode);
    }
}