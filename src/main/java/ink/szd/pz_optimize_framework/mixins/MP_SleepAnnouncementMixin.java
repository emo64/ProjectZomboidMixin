package ink.szd.pz_optimize_framework.mixins;

import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Debug;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.LocalCapture;
import zombie.characters.IsoPlayer;
import zombie.chat.ChatManager;

@Debug(export = true)
@Mixin(IsoPlayer.class)
public class MP_SleepAnnouncementMixin {
    @Shadow(remap = false)
    public String getUsername() {
        throw new AssertionError();
    }


    @Inject(method = "processWakingUp", at = @At(value = "FIELD", target = "Lzombie/characters/IsoPlayer;dirtyRecalcGridStackTime:F",
            opcode = Opcodes.PUTFIELD, shift = At.Shift.AFTER
    ), locals = LocalCapture.CAPTURE_FAILHARD, remap = false)
    private void injectWhenWokeUp(CallbackInfo ci, float timeOfDay, float lastTimeOfDay, boolean forceWakeUp) {
        ChatManager.getInstance().showServerChatMessage("Player " + getUsername() + " has woken up");
    }

    @Inject(method = "setAsleeping", at = @At("TAIL"), remap = false)
    public void setAsleep(boolean asleep, CallbackInfo ci) {
        if (asleep) {
            ChatManager.getInstance().showServerChatMessage("Player " + getUsername() + " has fallen asleep");
        }
    }
}
