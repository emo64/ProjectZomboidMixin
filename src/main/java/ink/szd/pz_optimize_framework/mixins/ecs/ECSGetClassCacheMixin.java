package ink.szd.pz_optimize_framework.mixins.ecs;

import ink.szd.pz_optimize_framework.util.ECSClassCache;
import org.spongepowered.asm.mixin.Debug;
import org.spongepowered.asm.mixin.Mixin;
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
 * served from a {@link java.lang.ClassValue} cache afterwards.
 *
 * The cache itself lives in {@link ECSClassCache} (a plain helper class, NOT a
 * mixin). This is deliberate: if the {@code ClassValue} and its subclass were
 * declared inside this mixin, Mixin would merge them into {@code ECSComponent}
 * as a synthetic inner class (e.g. {@code ECSComponent$PzOptEcsClassValue$...})
 * which is not emitted into the final class, producing a
 * {@code NoClassDefFoundError} at class-init time. Keeping the helper outside
 * the mixin avoids any field/inner-class merging entirely.
 *
 * The injected handler simply forwards to {@link ECSClassCache#getECSClass(Class)}.
 *
 * Semantic notes:
 *  - Results are byte-identical to the original loop.
 *  - {@code clazz == null} or {@code clazz == ECSComponent.class} (which the
 *    original maps to {@code null}) are handled inside the cache and return
 *    {@code null} directly.
 */
@Debug(export = true)
@Mixin(ECSComponent.class)
public abstract class ECSGetClassCacheMixin {

    @Inject(method = "getECSClass(Ljava/lang/Class;)Ljava/lang/Class;", at = @At("HEAD"), cancellable = true, remap = false)
    private static void pzOptGetECSClassCached(
        Class<? extends ECSComponent> clazz,
        CallbackInfoReturnable<Class<? extends ECSComponent>> cir
    ) {
        cir.setReturnValue(ECSClassCache.getECSClass(clazz));
        cir.cancel();
    }
}