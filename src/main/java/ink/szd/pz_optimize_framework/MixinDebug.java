package ink.szd.pz_optimize_framework;

import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.InputStream;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Scans every class on the classpath that carries a {@code @Mixin} annotation and
 * records, per mixin, the target class(es) and the target method(s) referenced by
 * its handler annotations.
 *
 * All information is read from raw bytecode (ASM) so that the mixin classes never
 * need to be Class.forName'ed (which would fail early during agent bootstrap).
 */
public final class MixinDebug {

    /** FQCN of the Sponge Mixin annotation (kept as a string to avoid hard dependency). */
    private static final String MIXIN_ANN = "Lorg/spongepowered/asm/mixin/Mixin;";

    /** Handler annotation descriptors we recognise and pull "method = ..." from. */
    private static final List<String> HANDLER_ANNOTATIONS = List.of(
            "Lorg/spongepowered/asm/mixin/injection/Inject;",
            "Lorg/spongepowered/asm/mixin/injection/Redirect;",
            "Lorg/spongepowered/asm/mixin/injection/ModifyConstant;",
            "Lorg/spongepowered/asm/mixin/injection/ModifyArg;",
            "Lorg/spongepowered/asm/mixin/injection/ModifyArgs;",
            "Lorg/spongepowered/asm/mixin/injection/ModifyVariable;",
            "Lorg/spongepowered/asm/mixin/injection/ModifyReturnValue;",
            "Lorg/spongepowered/asm/mixin/injection/ModifyExpressionValue;",
            "Lorg/spongepowered/asm/mixin/injection/ModifyReceiver;",
            "Lorg/spongepowered/asm/mixin/injection/WrapOperation;",
            "Lorg/spongepowered/asm/mixin/injection/WrapWithCondition;",
            "Lorg/spongepowered/asm/mixin/Overwrite;",
            "Lorg/spongepowered/asm/mixin/Mutable;",
            "Lorg/spongepowered/asm/mixin/gen/Accessor;",
            "Lorg/spongepowered/asm/mixin/gen/Invoker;"
    );

    private static final Map<String, MixinInfo> MIXINS = new LinkedHashMap<>();
    private static final ArrayList<String> APPLIED_TARGETS = new ArrayList<>();

    /** Soft width limit for a single output line before wrapping. */
    private static final int MAX_WIDTH = 80;

    private static volatile boolean dumped = false;

    /** A single discovered mixin and the target class names it declares. */
    public static final class MixinInfo {
        public final String mixinSimpleName;
        public final List<String> targetClasses = new ArrayList<>();
        /** map: declared target class -> sorted, ':'-joined list of handler methods */
        public final Map<String, String> targetMethods = new LinkedHashMap<>();

        MixinInfo(String simpleName) {
            this.mixinSimpleName = simpleName;
        }
    }

    /**
     * Scans the context classloader resources under {@code packageName} for classes
     * annotated with {@code @Mixin} and parses their target methods from bytecode.
     */
    public static void scanPackage(String packageName) {
        String path = packageName.replace('.', '/');
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        try {
            java.util.Enumeration<java.net.URL> resources = loader.getResources(path);
            while (resources.hasMoreElements()) {
                java.net.URL resource = resources.nextElement();
                scanUrl(resource, packageName, loader);
            }
        } catch (Exception e) {
            System.err.println("[MixinDebug] Failed to scan package " + packageName + ": " + e);
        }
    }

    private static void scanUrl(java.net.URL resource, String packageName, ClassLoader loader) {
        String url = resource.toString();
        try {
            // JAR entries: jar:file:/path/to.jar!/ink/szd/.../mixins
            int bang = url.indexOf("!/");
            if (bang >= 0) {
                String jarFile = url.substring(4, bang); // strip leading "jar:"
                if (jarFile.startsWith("file:")) {
                    java.io.File jar = new java.io.File(new java.net.URI(jarFile));
                    if (jar.isFile()) {
                        scanJar(jar, packageName, loader);
                        return;
                    }
                }
            }
            // Plain directory on disk (e.g. build/classes during dev).
            if ("file".equals(resource.getProtocol())) {
                java.io.File dir = new java.io.File(resource.toURI());
                if (dir.isDirectory()) {
                    scanDirectory(dir, packageName, loader);
                }
            }
        } catch (Exception e) {
            System.err.println("[MixinDebug] Failed to scan " + url + ": " + e);
        }
    }

    private static void scanJar(java.io.File jar, String packageName, ClassLoader loader) {
        String prefix = packageName.replace('.', '/') + "/";
        try (java.util.jar.JarFile jf = new java.util.jar.JarFile(jar)) {
            java.util.Enumeration<java.util.jar.JarEntry> entries = jf.entries();
            while (entries.hasMoreElements()) {
                java.util.jar.JarEntry entry = entries.nextElement();
                String name = entry.getName();
                if (name.startsWith(prefix) && name.endsWith(".class")) {
                    String className = name.substring(0, name.length() - 6).replace('/', '.');
                    byte[] bytes;
                    try (InputStream is = jf.getInputStream(entry)) {
                        bytes = readAll(is);
                    }
                    scanClassBytes(className, bytes);
                }
            }
        } catch (Exception e) {
            System.err.println("[MixinDebug] Failed to scan jar " + jar + ": " + e);
        }
    }

    private static byte[] readAll(InputStream is) throws java.io.IOException {
        java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = is.read(buf)) != -1) {
            out.write(buf, 0, n);
        }
        return out.toByteArray();
    }

    private static void scanDirectory(java.io.File dir, String packageName, ClassLoader loader) {
        java.io.File[] files = dir.listFiles();
        if (files == null) {
            return;
        }
        for (java.io.File file : files) {
            if (file.isDirectory()) {
                scanDirectory(file, packageName + '.' + file.getName(), loader);
            } else if (file.getName().endsWith(".class")) {
                String className = packageName + '.' + file.getName().substring(0, file.getName().length() - 6);
                scanClass(className, loader);
            }
        }
    }

    private static void scanClass(String className, ClassLoader loader) {
        String resourcePath = className.replace('.', '/') + ".class";
        try (InputStream is = loader.getResourceAsStream(resourcePath)) {
            if (is == null) {
                return;
            }
            byte[] bytes = readAll(is);
            scanClassBytes(className, bytes);
        } catch (Exception e) {
            System.err.println("[MixinDebug] Failed to parse " + className + ": " + e);
        }
    }

    private static void scanClassBytes(String className, byte[] bytes) {
        try {
            ClassReader reader = new ClassReader(bytes);
            ClassNode node = new ClassNode();
            reader.accept(node, 0);

            AnnotationNode mixinAnn = findAnnotation(node.visibleAnnotations);
            if (mixinAnn == null) {
                mixinAnn = findAnnotation(node.invisibleAnnotations);
            }
            if (mixinAnn == null) {
                return;
            }

            String simpleName = node.name.substring(node.name.lastIndexOf('/') + 1);
            MixinInfo info = new MixinInfo(simpleName);

            extractTargetClasses(mixinAnn, info);
            extractTargetMethods(node, info);

            MIXINS.put(className, info);
        } catch (Exception e) {
            System.err.println("[MixinDebug] Failed to parse " + className + ": " + e);
        }
    }

    private static void extractTargetClasses(AnnotationNode mixinAnn, MixinInfo info) {
        for (int i = 0; i < mixinAnn.values.size() - 1; i += 2) {
            String key = (String) mixinAnn.values.get(i);
            Object value = mixinAnn.values.get(i + 1);
            if ("value".equals(key)) {
                if (value instanceof List<?> list) {
                    for (Object v : list) {
                        addTarget(info, typeName(v));
                    }
                } else {
                    addTarget(info, typeName(value));
                }
            }
        }
    }

    private static void addTarget(MixinInfo info, String target) {
        if (target != null && !info.targetClasses.contains(target)) {
            info.targetClasses.add(target);
            info.targetMethods.put(target, "");
        }
    }

    private static String typeName(Object typeValue) {
        if (typeValue instanceof Type t) {
            return t.getClassName();
        }
        if (typeValue instanceof String s) {
            return s.replace('/', '.');
        }
        return null;
    }

    private static void extractTargetMethods(ClassNode node, MixinInfo info) {
        for (MethodNode method : node.methods) {
            List<String> targets = new ArrayList<>();
            List<AnnotationNode> anns = method.visibleAnnotations;
            if (anns == null) {
                anns = method.invisibleAnnotations;
            } else if (method.invisibleAnnotations != null) {
                anns = new ArrayList<>(anns);
                anns.addAll(method.invisibleAnnotations);
            }
            if (anns != null) {
                for (AnnotationNode ann : anns) {
                    String desc = ann.desc;
                    if (desc != null && HANDLER_ANNOTATIONS.contains(desc)) {
                        if ("Lorg/spongepowered/asm/mixin/Overwrite;".equals(desc)) {
                            targets.add(method.name);
                        } else {
                            String m = annotationMethod(ann);
                            if (m != null && !m.isEmpty()) {
                                targets.add(m);
                            }
                        }
                    }
                }
            }
            // A handler method is "declared for" the first declared target only; the
            // mapping is informational, so one class per mixin is sufficient.
            if (!targets.isEmpty() && !info.targetClasses.isEmpty()) {
                String target = info.targetClasses.getFirst();
                List<String> merged = new ArrayList<>();
                String existing = info.targetMethods.get(target);
                if (existing != null && !existing.isEmpty()) {
                    for (String s : existing.split(":")) {
                        if (!s.isEmpty()) {
                            merged.add(s);
                        }
                    }
                }
                for (String t : targets) {
                    if (!merged.contains(t)) {
                        merged.add(t);
                    }
                }
                Collections.sort(merged);
                info.targetMethods.put(target, String.join(":", merged));
            }
        }
    }

    private static String annotationMethod(AnnotationNode ann) {
        if (ann.values == null) {
            return null;
        }
        for (int i = 0; i < ann.values.size() - 1; i += 2) {
            String key = (String) ann.values.get(i);
            if ("method".equals(key)) {
                Object value = ann.values.get(i + 1);
                if (value instanceof List<?> list && !list.isEmpty()) {
                    return (String) list.getFirst();
                }
                if (value instanceof String s) {
                    return s;
                }
            }
        }
        return null;
    }

    private static AnnotationNode findAnnotation(List<AnnotationNode> annotations) {
        if (annotations == null) {
            return null;
        }
        for (AnnotationNode ann : annotations) {
            if (MixinDebug.MIXIN_ANN.equals(ann.desc)) {
                return ann;
            }
        }
        return null;
    }

    /** Records whether the given target class got a non-identical bytecode result. */
    public static void recordApplied(String targetClass, boolean applied) {
        if (!applied || APPLIED_TARGETS.contains(targetClass)) {
            return;
        }
        APPLIED_TARGETS.add(targetClass);
    }

    /** True if the given target class has ever been seen as applied. */
    public static boolean isApplied(String targetClass) {
        return APPLIED_TARGETS.contains(targetClass);
    }

    /**
     * Prints a tree per mixin (target -> methods) plus a summary. This is the
     * entry point wired to {@code GameWindow.enter()}.
     */
    public static void dumpAll() {
        if (dumped) {
            return;
        }
        dumped = true;

        if (MIXINS.isEmpty()) {
            System.out.println("[MixinDebug] No mixins discovered (package scan found nothing).");
            return;
        }

        System.out.println("[MixinDebug] Dumping Mixin Debug Info:");
        int total = MIXINS.size();
        int failed = 0;
        int idx = 0;

        for (Map.Entry<String, MixinInfo> entry : MIXINS.entrySet()) {
            MixinInfo info = entry.getValue();
            boolean lastMixin = (++idx == total);

            System.out.println("  |-- " + info.mixinSimpleName);

            boolean mixinFailed = false;
            int tCount = info.targetClasses.size();
            for (int ti = 0; ti < tCount; ti++) {
                String target = info.targetClasses.get(ti);
                boolean lastTarget = (ti == tCount - 1);
                String targetBranch = lastTarget ? "  |    --> " : "  |    |-- ";
                System.out.println(targetBranch + target);

                String methods = info.targetMethods.getOrDefault(target, "");
                boolean targetApplied = isApplied(target);
                if (!targetApplied) {
                    mixinFailed = true;
                }
                printMethods(targetApplied, methods);
            }

            if (mixinFailed) {
                failed++;
            }
            if (!lastMixin) {
                System.out.println();
            }
        }

        System.out.println();
        System.out.println(total + " Mixins, " + failed + " Failed!!!");
    }

    private static void printMethods(boolean applied, String methods) {
        String status = applied ? " applied" : " failed, maybe wrong method annotations?";
        String firstPrefix = "  |    ||-- ";
        String contPrefix = "  |    |     ";

        if (methods == null || methods.isEmpty()) {
            System.out.println(firstPrefix + "[???]" + status);
            return;
        }

        String bracket = "[" + methods + "]";
        if (firstPrefix.length() + bracket.length() + status.length() <= MAX_WIDTH) {
            System.out.println(firstPrefix + bracket + status);
            return;
        }

        String[] parts = methods.split(":");
        StringBuilder content = new StringBuilder();
        int col = 0;
        int budget = MAX_WIDTH - firstPrefix.length() - status.length() - 1; // reserve ']' + status
        boolean first = true;
        for (String p : parts) {
            int add = p.length() + (first ? 0 : 1);
            if (col + add > budget) {
                content.append('\n');
                col = 0;
                budget = MAX_WIDTH - contPrefix.length();
                first = true;
                add = p.length();
            }
            if (!first) {
                content.append(':');
            }
            content.append(p);
            col += add;
            first = false;
        }

        String[] lines = content.toString().split("\n");
        for (int i = 0; i < lines.length; i++) {
            String prefix = (i == 0) ? firstPrefix : contPrefix;
            if (i == lines.length - 1) {
                System.out.println(prefix + "[" + lines[i] + "]" + status);
            } else {
                System.out.println(prefix + lines[i]);
            }
        }
    }
}
