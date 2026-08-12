package ink.szd.pz_optimize_framework.debug;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A single mixin discovered on the classpath: the mixin's own simple name, the
 * target class(es) it declares and, per target, the handler methods referenced
 * by its injection annotations.
 */
public final class MixinInfo {
    public final String mixinSimpleName;
    public final List<String> targetClasses = new ArrayList<>();
    /** map: declared target class -> sorted, ':'-joined list of handler methods */
    public final Map<String, String> targetMethods = new LinkedHashMap<>();
    /** False when this mixin is not listed in the config's mixins array. */
    public boolean disabled = false;

    public MixinInfo(String simpleName) {
        this.mixinSimpleName = simpleName;
    }
}
