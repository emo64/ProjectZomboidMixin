package ink.szd.pz_optimize_framework.mixins.lua_reload;

import org.spongepowered.asm.mixin.Debug;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import zombie.core.Core;

/**
 * Keeps ReloadingLuaKeeper in sync with every Core.ResetLua.
 *
 * ResetLua(String,String) fully tears down and rebuilds the Lua / script
 * environment, calling loadMods(activeMods). When activeMods is "default" (or
 * anything other than "client") the environment is rebuilt to a NON-server mod
 * set - e.g. the Mod Manager reloads mods to the player's original default
 * selection on exit, which unloads every server mod.
 *
 * In that situation the keeper's "server mods still loaded" assumption becomes
 * false. If we did not invalidate it, a later reconnect would see a false
 * matches() and skip the mandatory ResetLua, joining the server with no mods -
 * a fatal client error.
 *
 * So: any ResetLua that does not target "client" invalidates the keeper.
 * The "client" reset (first connect / reconnect with changed mods) leaves the
 * keeper untouched; ConnectToServerReconnectSkipMixin re-seeds it afterwards.
 */
@Debug(export = true)
@Mixin(Core.class)
public abstract class CoreResetLuaKeeperSyncMixin {

    @Inject(
        method = "ResetLua(Ljava/lang/String;Ljava/lang/String;)V",
        at = @At("HEAD"),
        remap = false
    )
    private void pzOptSyncKeeperOnReset(String activeMods, String reason, CallbackInfo ci) {
        if (!"client".equalsIgnoreCase(activeMods)) {
            ReloadingLuaKeeper.invalidate();
            System.out.println("[PZOpt][ResetLua] activeMods=" + activeMods + " reason=" + reason
                    + " -> keeper INVALIDATED (mods reloaded to non-server set)");
        } else {
            System.out.println("[PZOpt][ResetLua] activeMods=client reason=" + reason + " -> keeper untouched");
        }
    }
}
