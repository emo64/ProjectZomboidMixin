package ink.szd.pz_optimize_framework.debug;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A single mixin discovered on the classpath: the mixin's own simple and full
 * names, the target class(es) it declares and, per target, the handler methods
 * referenced by its injection annotations.
 */
public final class MixinInfo {
    public final String mixinSimpleName;
    public final List<String> targetClasses = new ArrayList<>();
    /** map: declared target class -> handler methods declared by this mixin (declaration order) */
    public final Map<String, List<HandlerInfo>> handlers = new LinkedHashMap<>();
    /** False when this mixin is not listed in the config's mixins array. */
    public boolean disabled = false;

    public MixinInfo(String simpleName) {
        this.mixinSimpleName = simpleName;
    }

    /**
     * One injection handler: the handler method's original name (as written in
     * the mixin, which is also the trailing segment of the name it is merged
     * under in the target) plus the target method(s) it references.
     */
    public static final class HandlerInfo {
        public final String handlerName;
        public final List<String> targetMethods;

        public HandlerInfo(String handlerName, List<String> targetMethods) {
            this.handlerName = handlerName;
            this.targetMethods = targetMethods;
        }
    }
}