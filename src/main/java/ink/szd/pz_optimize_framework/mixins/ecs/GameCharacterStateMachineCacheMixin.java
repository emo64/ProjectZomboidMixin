package ink.szd.pz_optimize_framework.mixins.ecs;

import org.spongepowered.asm.mixin.Debug;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import zombie.characters.IsoGameCharacter;
import zombie.characters.component.StateMachineComponent;

/**
 * Field-caches {@code IsoGameCharacter.getStateMachineComponent()}.
 *
 * The stock implementation routes through the per-entity ECS component map on
 * every call:
 *
 * <pre>
 *   public final StateMachineComponent getStateMachineComponent() {
 *       return this.getECSComponent(StateMachineComponent.class);
 *   }
 * </pre>
 *
 * which re-does the class-hierarchy walk (see {@link ECSGetClassCacheMixin})
 * and a {@code HashMap.get} on every invocation. In the JFR profile this single
 * accessor is the most-cited entry point into the ECS map ({@code
 * getStateMachineComponent} appears under ~209 {@code HashMap.getNode} samples,
 * inclusive 322), because it drives AI state, action context and animation
 * queries many times per character per frame.
 *
 * {@code StateMachineComponent} is registered exactly once per character during
 * construction (in {@code registerECSComponents()}, IsoGameCharacter.java:841)
 * and is never removed or replaced afterwards, so a per-instance cache is safe.
 *
 * The cache is primed lazily:
 *  - HEAD: if the field is already populated, return it directly and skip the
 *    map lookup entirely.
 *  - RETURN: after the first successful lookup, store the result so subsequent
 *    calls take the fast path. This also means characters whose component map is
 *    somehow not yet populated (or was restored without the field) self-heal on
 *    the first call, keeping semantics identical to the original.
 *  - If the component map returns null the field is not cached (original
 *    {@code getECSComponent} would throw anyway).
 */
@Debug(export = true)
@Mixin(IsoGameCharacter.class)
public abstract class GameCharacterStateMachineCacheMixin {

    /**
     * Lazily cached StateMachineComponent. Added to {@code IsoGameCharacter} as
     * an instance field by the mixin.
     */
    @Unique
    private StateMachineComponent pzOptStateMachineComponent;

    @Inject(method = "getStateMachineComponent", at = @At("HEAD"), cancellable = true, remap = false)
    private void pzOptGetStateMachineComponentCached(CallbackInfoReturnable<StateMachineComponent> cir) {
        StateMachineComponent cached = this.pzOptStateMachineComponent;
        if (cached != null) {
            cir.setReturnValue(cached);
            cir.cancel();
        }
    }

    @Inject(method = "getStateMachineComponent", at = @At("RETURN"), remap = false)
    private void pzOptCacheStateMachineComponent(CallbackInfoReturnable<StateMachineComponent> cir) {
        if (this.pzOptStateMachineComponent == null && cir.getReturnValue() != null) {
            this.pzOptStateMachineComponent = cir.getReturnValue();
        }
    }
}