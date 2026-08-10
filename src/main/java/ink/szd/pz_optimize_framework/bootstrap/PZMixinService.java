package ink.szd.pz_optimize_framework.bootstrap;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.launch.platform.container.ContainerHandleVirtual;
import org.spongepowered.asm.launch.platform.container.IContainerHandle;
import org.spongepowered.asm.service.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.URL;
import java.util.Collection;
import java.util.List;

public class PZMixinService extends MixinServiceAbstract {
    private final IContainerHandle primaryContainer = new ContainerHandleVirtual("PZMixin");
    private static final ClassProvider classProvider = new ClassProvider();

    @Override
    public String getName() {
        return "ProjectZomboidMixinService";
    }

    @Override
    public boolean isValid() {
        return true;
    }

    @Override
    public IClassProvider getClassProvider() {
        return classProvider;
    }

    @Override
    public IClassBytecodeProvider getBytecodeProvider() {
        return new ClassBytecodeProvider();
    }

    @Override
    public ITransformerProvider getTransformerProvider() {
        return null;
    }

    @Override
    public IClassTracker getClassTracker() {
        return null;
    }

    @Override
    public IMixinAuditTrail getAuditTrail() {
        return null;
    }

    @Override
    public IContainerHandle getPrimaryContainer() {
        return this.primaryContainer;
    }

    @Override
    public Collection<String> getPlatformAgents() {
        return List.of();
    }

    @Override
    public InputStream getResourceAsStream(String name) {
        InputStream is = PZMixinService.class.getClassLoader().getResourceAsStream(name);
        if (is != null) {
            return is;
        }
        return Thread.currentThread().getContextClassLoader().getResourceAsStream(name);
    }

    static class ClassProvider implements IClassProvider {
        @Override
        public URL[] getClassPath() {
            return new URL[0];
        }

        @Override
        public Class<?> findClass(String name) throws ClassNotFoundException {
            return Class.forName(name, true, Thread.currentThread().getContextClassLoader());
        }

        @Override
        public Class<?> findClass(String name, boolean initialize) throws ClassNotFoundException {
            return Class.forName(name, initialize, Thread.currentThread().getContextClassLoader());
        }

        @Override
        public Class<?> findAgentClass(String name, boolean initialize) throws ClassNotFoundException {
            return Class.forName(name, initialize, Thread.currentThread().getContextClassLoader());
        }
    }

    static class ClassBytecodeProvider implements IClassBytecodeProvider {
        @Override
        public ClassNode getClassNode(String name) throws ClassNotFoundException, IOException {
            return getClassNode(name, true);
        }

        @Override
        public ClassNode getClassNode(String name, boolean runTransformers) throws ClassNotFoundException, IOException {
            String resourcePath = name.replace('.', '/') + ".class";
            InputStream is = Thread.currentThread().getContextClassLoader().getResourceAsStream(resourcePath);
            if (is == null) {
                throw new ClassNotFoundException("无法在 ClassLoader 中找到类文件: " + name);
            }

            byte[] bytes;
            try (InputStream stream = is) {
                bytes = readAllBytes(stream);
            }

            ClassNode classNode = new ClassNode();
            ClassReader classReader = new ClassReader(bytes);
            classReader.accept(classNode, 0);
            return classNode;
        }

        private byte[] readAllBytes(InputStream inputStream) throws IOException {
            ByteArrayOutputStream buffer = new ByteArrayOutputStream();
            int nRead;
            byte[] data = new byte[16384];
            while ((nRead = inputStream.read(data, 0, data.length)) != -1) {
                buffer.write(data, 0, nRead);
            }
            return buffer.toByteArray();
        }
    }
}
