package ink.szd.pz_optimize_framework.mixins;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;
import zombie.characters.IsoPlayer;

// IsoPlayer.processWakingUp
// Remove the this.pressedAim() call so that holding the aim key no longer wakes the player up.
@Mixin(IsoPlayer.class)
public class AimAndWakeupMixin {
    @Redirect(method = "processWakingUp", at = @At(value = "INVOKE", target = "Lzombie/characters/IsoPlayer;pressedAim()Z"), remap = false)
    private boolean disableAimWakeup(IsoPlayer instance) {
        return false;
    }
}
