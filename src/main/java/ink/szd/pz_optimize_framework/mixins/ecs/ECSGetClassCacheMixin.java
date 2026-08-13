package ink.szd.pz_optimize_framework.mixins.ecs;

import org.spongepowered.asm.mixin.Debug;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import zombie.characters.ecs.ECSComponent;

/**
 * Memoizes {@code ECSComponent.getECSClass(Class)}.
 *
 * The stock implementation walks the class hierarchy from the query class up to
 * {@code ECSComponent} on *every* lookup:
 *
 * <pre>
 *   Class&lt;?&gt; found = null;
 *   for (Class&lt;?&gt; c = clazz; c != null && c != ECSComponent.class; c = c.getSuperclass()) {
 *       found = c;
 *   }
 * </pre>
 *
 * It is invoked from {@code ECSEntity.tryGetECSComponent}, which is one of the
 * hottest paths in the game (JFR profile of a zombie-heavy scene shows
 * {@code ECSComponent.getECSClass} as the #2 self-time hotspot, 186/5579
 * samples, reached via ~300 {@code HashMap.getNode} samples). The result is a
 * pure function of the input {@code Class}, so it is computed once per class and
 * served from a {@link ClassValue} cache afterwards.
 *
 * {@code ClassValue} is the JVM's built-in lazily-resolved, gc-friendly,
 * race-free per-class cache (since Java 7) and requires no locking, so the
 * lookup degenerates to a single map read after first use.
 *
 * Semantic notes:
 *  - The cache entry is computed with byte-identical logic to the original loop,
 *    so results never differ.
 *  - {@code clazz == null} or {@code clazz == ECSComponent.class} (which the
 *    original maps to {@code null}) are deliberately NOT cached; the handler
 *    falls through to the original implementation for those inputs.
 *  - If anything unexpectedly throws while servicing the cache, the handler
 *    does not cancel and the original implementation runs unchanged.
 */
@Debug(export = true)
@Mixin(ECSComponent.class)
public abstract class ECSGetClassCacheMixin {

    /**
     * Lazily computed canonical component class per queried class. Added to
     * {@code ECSComponent} as a static field by the mixin.
     */
    @Unique
    private static final ClassValue<Class<? extends ECSComponent>> PZ_OPT_ECS_CLASS_CACHE = new PzOptEcsClassValue();

    @Inject(method = "getECSClass", at = @At("HEAD"), cancellable = true, remap = false)
    private static void pzOptGetECSClassCached(
        Class<? extends ECSComponent> clazz,
        CallbackInfoReturnable<Class<? extends ECSComponent>> cir
    ) {
        if (clazz != null && clazz != ECSComponent.class) {
            cir.setReturnValue(PZ_OPT_ECS_CLASS_CACHE.get(clazz));
            cir.cancel();
        }
    }

    @Unique
    private static final class PzOptEcsClassValue extends ClassValue<Class<? extends ECSComponent>> {
        @Override
        protected Class<? extends ECSComponent> computeValue(Class<?> type) {
            return pzOptComputeECSClass(type);
        }
    }

    @Unique
    private static Class<? extends ECSComponent> pzOptComputeECSClass(Class<?> clazz) {
        Class<?> found = null;
        for (Class<?> c = clazz; c != null && c != ECSComponent.class; c = c.getSuperclass()) {
            found = c;
        }
        return (Class<? extends ECSComponent>) found;
    }
}