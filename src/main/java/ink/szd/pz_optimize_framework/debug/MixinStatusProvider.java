package ink.szd.pz_optimize_framework.debug;

/**
 * Read-only view of the runtime injection status used by {@link MixinFormatter}.
 * Backed by {@link MixinDebug} but kept as an interface so the formatter stays a
 * pure presentation concern.
 */
public interface MixinStatusProvider {

    /** True if the given target class has ever been offered to the transformer. */
    boolean isSeen(String targetClass);

    /** True if the given mixin merged at least one member into the target class. */
    boolean isMixinApplied(String targetClass, String mixinSimpleName);

    /** True if the given handler method was actually merged into the target class. */
    boolean isHandlerApplied(String targetClass, String mixinSimpleName, String handlerName);
}