package ink.szd.pz_optimize_framework.mixins;

import org.spongepowered.asm.mixin.Debug;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import zombie.characters.IsoGameCharacter;
import zombie.characters.IsoPlayer;
import zombie.network.GameServer;
import zombie.network.chat.ChatServer;

@Debug(export = true)
@Mixin(IsoGameCharacter.class)
public class MP_SleepAnnouncementMixin {
    @Inject(method = "setAsleep", at = @At("HEAD"), remap = false)
    private void announceSleepState(boolean asleep, CallbackInfo ci) {
        if (!GameServer.server) return;
        if (!((Object) this instanceof IsoPlayer player)) return;
        if (player.isAsleep() == asleep) return;

        String name = player.getUsername();
        ChatServer.getInstance().sendMessageToServerChat(
            "Player " + name + (asleep ? " has fallen asleep" : " has woken up"));
    }
}
