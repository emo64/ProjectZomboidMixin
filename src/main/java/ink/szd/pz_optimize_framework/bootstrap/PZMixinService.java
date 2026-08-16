package ink.szd.pz_optimize_framework.bootstrap;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.tree.ClassNode;
import org.spongepowered.asm.launch.platform.container.ContainerHandleVirtual;
import org.spongepowered.asm.launch.platform.container.IContainerHandle;
import org.spongepowered.asm.logging.ILogger;
import org.spongepowered.asm.logging.Level;
import org.spongepowered.asm.logging.LoggerAdapterAbstract;
import org.spongepowered.asm.service.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintStream;
import java.net.URL;
import java.util.Collection;
import java.util.List;
import java.util.Locale;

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

    /**
     * Mixin's default adapter sinks every message ("Default Logger (No Logging)"),
     * which is why injection errors/warnings never reached the console even with
     * mixin.debug.verbose enabled. Return a console logger instead so all Mixin
     * internals (Injector, InjectionInfo, InjectionPoint, ...) write to the
     * standard streams.
     */
    @Override
    protected ILogger createLogger(String name) {
        return new ConsoleLogger(name);
    }

    /**
     * Minimal console logger: WARN/ERROR/FATAL go to System.err, INFO/DEBUG/TRACE
     * go to System.out. No logging framework is required at runtime.
     *
     * <p>The verbosity threshold is resolved once at class-load time from the
     * {@code mixin.log.level} system property (values: TRACE DEBUG INFO WARN
     * ERROR FATAL). When the property is absent the threshold follows
     * {@code mixin.debug.verbose}: DEBUG when enabled, otherwise WARN.</p>
     */
    static final class ConsoleLogger extends LoggerAdapterAbstract {

        private static final Level THRESHOLD = resolveThreshold();

        ConsoleLogger(String name) {
            super(name);
        }

        private static Level resolveThreshold() {
            String configured = System.getProperty("mixin.log.level");
            if (configured != null && !configured.isBlank()) {
                try {
                    return Level.valueOf(configured.trim().toUpperCase(Locale.ROOT));
                } catch (IllegalArgumentException ignored) {
                    // fall through to the defaults below
                }
            }
            if ("true".equalsIgnoreCase(System.getProperty("mixin.debug.verbose"))) {
                return Level.DEBUG;
            }
            return Level.WARN;
        }

        @Override
        public String getType() {
            return "PZ Console Logger";
        }

        @Override
        public void catching(Level level, Throwable t) {
            this.log(Level.WARN, "Catching {}: {}", t.getClass().getName(), t.getMessage(), t);
        }

        @Override
        public <T extends Throwable> T throwing(T t) {
            this.log(Level.WARN, "Throwing {}: {}", t.getClass().getName(), t.getMessage(), t);
            return t;
        }

        @Override
        public void log(Level level, String message, Object... params) {
            if (!passes(level)) {
                return;
            }
            PrintStream out = streamFor(level);
            if (out == null) {
                return;
            }
            FormattedMessage formatted = new FormattedMessage(message, params);
            out.println("[mixin] [" + this.getId() + "/" + level + "] " + formatted);
            if (formatted.hasThrowable()) {
                formatted.getThrowable().printStackTrace(out);
            }
        }

        @Override
        public void log(Level level, String message, Throwable t) {
            if (!passes(level)) {
                return;
            }
            PrintStream out = streamFor(level);
            if (out == null) {
                return;
            }
            out.println("[mixin] [" + this.getId() + "/" + level + "] " + message);
            t.printStackTrace(out);
        }

        private static boolean passes(Level level) {
            return rank(level) >= rank(THRESHOLD);
        }

        private static int rank(Level level) {
            switch (level) {
                case FATAL: return 5;
                case ERROR: return 4;
                case WARN:  return 3;
                case INFO:  return 2;
                case DEBUG: return 1;
                case TRACE: return 0;
            }
            return -1;
        }

        private static PrintStream streamFor(Level level) {
            if (level == Level.FATAL || level == Level.ERROR || level == Level.WARN) {
                return System.err;
            }
            if (level == Level.INFO || level == Level.DEBUG || level == Level.TRACE) {
                return System.out;
            }
            return null;
        }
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

        @Override
        public ClassNode getClassNode(String name, boolean runTransformers, int i) throws ClassNotFoundException, IOException {
            return getClassNode(name, runTransformers);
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
