package ink.szd.pz_optimize_framework.debug;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.Type;
import org.objectweb.asm.tree.AnnotationNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.MethodNode;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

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

    /** Annotation Mixin stamps onto every member it successfully merges into a target. */
    private static final String MIXIN_MERGED_ANN = "Lorg/spongepowered/asm/mixin/transformer/meta/MixinMerged;";

    private static final String OVERWRITE_ANN = "Lorg/spongepowered/asm/mixin/Overwrite;";
    private static final String ACCESSOR_ANN = "Lorg/spongepowered/asm/mixin/gen/Accessor;";
    private static final String INVOKER_ANN = "Lorg/spongepowered/asm/mixin/gen/Invoker;";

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
    /** Every zombie/* class that has been offered to the mixin transformer. */
    private static final ArrayList<String> SEEN_TARGETS = new ArrayList<>();

    /**
     * Per-target merge evidence read from the TRANSFORMED bytecode: each member
     * that Mixin actually merged carries a visible {@code @MixinMerged} whose
     * "mixin" value is the mixin FQCN. Keying:
     * target class -> mixin simple name -> set of original handler names merged.
     */
    private static final Map<String, Map<String, Set<String>>> MERGED = new LinkedHashMap<>();

    /** Mixin class simple names declared in the mixins array of mixins.pz.json. */
    private static final Set<String> REGISTERED_MIXINS = new LinkedHashSet<>();

    private static volatile boolean dumped = false;

    /**
     * Scans the context classloader resources under {@code packageName} for classes
     * annotated with {@code @Mixin} and parses their target methods from bytecode.
     */
    public static void scanPackage(String packageName) {
        loadConfig("mixins.pz.json");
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

    /**
     * Loads the mixin config resource and collects the simple class names listed
     * in its "mixins" (and "client"/"server") arrays. Any scanned mixin not listed
     * here is treated as disabled.
     */
    private static void loadConfig(String resourcePath) {
        if (!REGISTERED_MIXINS.isEmpty()) {
            return;
        }
        ClassLoader loader = Thread.currentThread().getContextClassLoader();
        try (InputStream is = loader.getResourceAsStream(resourcePath)) {
            if (is == null) {
                System.err.println("[MixinDebug] Config not found: " + resourcePath);
                return;
            }
            String json = new String(readAll(is), StandardCharsets.UTF_8);
            JsonObject root = JsonParser.parseString(json).getAsJsonObject();
            collectArray(root, "mixins");
            collectArray(root, "client");
            collectArray(root, "server");
        } catch (Exception e) {
            System.err.println("[MixinDebug] Failed to load config " + resourcePath + ": " + e);
        }
    }

    private static void collectArray(JsonObject root, String key) {
        JsonElement element = root.get(key);
        if (element == null || !element.isJsonArray()) {
            return;
        }
        JsonArray array = element.getAsJsonArray();
        for (JsonElement e : array) {
            if (e.isJsonPrimitive()) {
                String className = e.getAsString();
                int lastDot = className.lastIndexOf('.');
                if (lastDot >= 0) {
                    className = className.substring(lastDot + 1);
                }
                REGISTERED_MIXINS.add(className);
            }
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

            AnnotationNode mixinAnn = findAnnotation(node.visibleAnnotations, MIXIN_ANN);
            if (mixinAnn == null) {
                mixinAnn = findAnnotation(node.invisibleAnnotations, MIXIN_ANN);
            }
            if (mixinAnn == null) {
                return;
            }

            String simpleName = node.name.substring(node.name.lastIndexOf('/') + 1);
            MixinInfo info = new MixinInfo(simpleName);
            info.disabled = !REGISTERED_MIXINS.contains(simpleName);

            extractTargetClasses(mixinAnn, info);
            extractHandlers(node, info);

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

    /**
     * Walks every method of the mixin, groups the handler methods (those carrying
     * one of the recognised injector annotations) per declared target class and
     * records each handler's original name plus the target method(s) it refers to.
     */
    private static void extractHandlers(ClassNode node, MixinInfo info) {
        if (info.targetClasses.isEmpty()) {
            return;
        }
        for (MethodNode method : node.methods) {
            List<String> refs = new ArrayList<>();
            boolean handler = false;
            List<AnnotationNode> anns = allAnnotations(method);
            if (anns != null) {
                for (AnnotationNode ann : anns) {
                    String desc = ann.desc;
                    if (desc == null) {
                        continue;
                    }
                    if (ACCESSOR_ANN.equals(desc) || INVOKER_ANN.equals(desc)) {
                        handler = true;
                        List<String> v = annotationValues(ann, "value");
                        if (v != null) {
                            refs.addAll(v);
                        }
                    } else if (HANDLER_ANNOTATIONS.contains(desc)) {
                        handler = true;
                        if (OVERWRITE_ANN.equals(desc)) {
                            refs.add(method.name);
                        } else {
                            List<String> m = annotationValues(ann, "method");
                            if (m != null) {
                                refs.addAll(m);
                            }
                        }
                    }
                }
            }
            if (!handler || refs.isEmpty()) {
                continue;
            }
            List<String> sorted = new ArrayList<>(new LinkedHashSet<>(refs));
            Collections.sort(sorted);
            MixinInfo.HandlerInfo handlerInfo = new MixinInfo.HandlerInfo(method.name, sorted);
            for (String target : info.targetClasses) {
                info.handlers.computeIfAbsent(target, k -> new ArrayList<>()).add(handlerInfo);
            }
        }
    }

    private static List<AnnotationNode> allAnnotations(MethodNode method) {
        List<AnnotationNode> visible = method.visibleAnnotations;
        List<AnnotationNode> invisible = method.invisibleAnnotations;
        if (visible == null) {
            return invisible;
        }
        if (invisible == null) {
            return visible;
        }
        List<AnnotationNode> merged = new ArrayList<>(visible.size() + invisible.size());
        merged.addAll(visible);
        merged.addAll(invisible);
        return merged;
    }

    /** Returns every value of the named annotation member, or null when absent. */
    private static List<String> annotationValues(AnnotationNode ann, String member) {
        if (ann.values == null) {
            return null;
        }
        for (int i = 0; i < ann.values.size() - 1; i += 2) {
            String key = (String) ann.values.get(i);
            if (member.equals(key)) {
                List<String> result = new ArrayList<>();
                Object value = ann.values.get(i + 1);
                if (value instanceof List<?> list) {
                    for (Object v : list) {
                        if (v instanceof String s) {
                            result.add(s);
                        }
                    }
                } else if (value instanceof String s) {
                    result.add(s);
                }
                return result;
            }
        }
        return null;
    }

    private static AnnotationNode findAnnotation(List<AnnotationNode> annotations, String desc) {
        if (annotations == null) {
            return null;
        }
        for (AnnotationNode ann : annotations) {
            if (desc.equals(ann.desc)) {
                return ann;
            }
        }
        return null;
    }

    /**
     * Records which mixin members were actually merged into {@code targetClass}
     * by inspecting the transformed bytecode for visible {@code @MixinMerged}
     * annotations. This is the precise per-mixin/per-method "applied" signal,
     * replacing the coarse whole-class bytecode-diff heuristic.
     */
    public static void recordMerged(String targetClass, byte[] transformedBytes) {
        try {
            ClassNode node = new ClassNode();
            new ClassReader(transformedBytes).accept(node, ClassReader.SKIP_FRAMES);
            for (MethodNode method : node.methods) {
                String mixin = mergedMixinName(method);
                if (mixin == null) {
                    continue;
                }
                String simpleName = mixin.substring(mixin.lastIndexOf('.') + 1);
                MERGED.computeIfAbsent(targetClass, k -> new LinkedHashMap<>())
                      .computeIfAbsent(simpleName, k -> new LinkedHashSet<>())
                      .add(mergedOriginalName(method.name));
            }
        } catch (Exception e) {
            System.err.println("[MixinDebug] Failed to inspect merged members of " + targetClass + ": " + e);
        }
    }

    private static String mergedMixinName(MethodNode method) {
        AnnotationNode ann = findAnnotation(method.visibleAnnotations, MIXIN_MERGED_ANN);
        if (ann == null) {
            ann = findAnnotation(method.invisibleAnnotations, MIXIN_MERGED_ANN);
        }
        if (ann == null || ann.values == null) {
            return null;
        }
        for (int i = 0; i < ann.values.size() - 1; i += 2) {
            if ("mixin".equals(ann.values.get(i))) {
                return (String) ann.values.get(i + 1);
            }
        }
        return null;
    }

    /**
     * Decodes the mangled merged method name ("handler$&lt;uid&gt;$&lt;originalName&gt;")
     * back to the original handler name. Non-injector merged members (e.g.
     * {@code @Overwrite}) keep their plain name and are returned unchanged.
     */
    private static String mergedOriginalName(String mergedName) {
        int idx = mergedName.lastIndexOf('$');
        return idx < 0 ? mergedName : mergedName.substring(idx + 1);
    }

    /** True if the given mixin merged at least one member into the target class. */
    public static boolean isMixinApplied(String targetClass, String mixinSimpleName) {
        Set<String> handlerNames = mergedHandlerNames(targetClass, mixinSimpleName);
        return handlerNames != null && !handlerNames.isEmpty();
    }

    /** True if the given handler method was actually merged into the target class. */
    public static boolean isHandlerApplied(String targetClass, String mixinSimpleName, String handlerName) {
        Set<String> handlerNames = mergedHandlerNames(targetClass, mixinSimpleName);
        return handlerNames != null && handlerNames.contains(handlerName);
    }

    private static Set<String> mergedHandlerNames(String targetClass, String mixinSimpleName) {
        Map<String, Set<String>> byMixin = MERGED.get(targetClass);
        return byMixin == null ? null : byMixin.get(mixinSimpleName);
    }

    /** Records that the given target class was offered to the transformer. */
    public static void recordSeen(String targetClass) {
        if (!SEEN_TARGETS.contains(targetClass)) {
            SEEN_TARGETS.add(targetClass);
        }
    }

    /** True if the given target class has ever been seen by the transformer. */
    public static boolean isSeen(String targetClass) {
        return SEEN_TARGETS.contains(targetClass);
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
     * Prints the current injection status for all discovered mixins. This is the
     * entry point wired to {@code GameWindow.enter()}.
     */
    public static void dumpAll() {
        if (dumped) {
            return;
        }
        dumped = true;
        System.out.print(new MixinFormatter(MIXINS, new MixinStatusProvider() {
            @Override
            public boolean isSeen(String targetClass) {
                return MixinDebug.isSeen(targetClass);
            }

            @Override
            public boolean isMixinApplied(String targetClass, String mixinSimpleName) {
                return MixinDebug.isMixinApplied(targetClass, mixinSimpleName);
            }

            @Override
            public boolean isHandlerApplied(String targetClass, String mixinSimpleName, String handlerName) {
                return MixinDebug.isHandlerApplied(targetClass, mixinSimpleName, handlerName);
            }
        }).format());
    }
}
