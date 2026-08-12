package ink.szd.pz_optimize_framework.mixins;

import ink.szd.pz_optimize_framework.debug.MixinDebug;
import org.spongepowered.asm.mixin.Debug;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import zombie.GameWindow;

/**
 * Debug aid: once GameWindow.enter() has run (i.e. the engine has reached the
 * in-game boot path and every relevant target class should have been
 * transformed), dump a one-line-per-mixin summary of the current injection
 * status for all discovered mixins.
 *
 * The dump only runs once and is intentionally best-effort: if the scan finds
 * nothing it reports that instead of throwing.
 */
@Debug(export = true)
@Mixin(GameWindow.class)
public abstract class GameWindowEnterMixin {

    @Inject(method = "enter", at = @At("TAIL"), remap = false)
    private static void pzOptDumpMixinStatus(CallbackInfo ci) {
        MixinDebug.scanPackage("ink.szd.pz_optimize_framework.mixins");
        MixinDebug.dumpAll();
    }
}
