package ink.szd.pz_optimize_framework.mixins.lua_reload;

import java.io.IOException;
import java.util.ArrayList;

import org.spongepowered.asm.mixin.Debug;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import zombie.core.Core;
import zombie.gameStates.ConnectToServerState;
import zombie.network.GameClient;

/**
 * Skips the full "Reloading Lua" reset when reconnecting to a server whose mod
 * list is identical to the set we deliberately kept loaded.
 *
 * ConnectToServerState.receiveServerOptions() unconditionally calls
 * {@code Core.ResetLua("client", "ConnectedToServer")} once the server options
 * arrive. With the mod set kept loaded after the previous exit, that reset is
 * redundant: the Lua/script environment is already the exact state ResetLua
 * would produce, so we simply keep it and move on to the world loading state.
 *
 * Whenever the mod list actually differs (different server, or the server added
 * / removed a mod) the original ResetLua still runs and this mixin re-seeds the
 * persisted mod set.
 */
@Debug(export = true)
@Mixin(ConnectToServerState.class)
public abstract class ConnectToServerReconnectSkipMixin {

    @Redirect(
        method = "receiveServerOptions",
        at = @At(value = "INVOKE", target = "Lzombie/core/Core;ResetLua(Ljava/lang/String;Ljava/lang/String;)V"),
        remap = false
    )
    private void pzOptSkipRedundantResetLua(Core core, String activeMods, String reason) throws IOException {
        ArrayList<String> newMods = new ArrayList<>(GameClient.instance.serverMods);
        boolean match = ReloadingLuaKeeper.matches(newMods);
        System.out.println("[PZOpt][reconnect] ResetLua(" + activeMods + "," + reason + ")"
                + " keepServerMods=" + ReloadingLuaKeeper.keepServerMods
                + " persisted=" + (ReloadingLuaKeeper.persistedMods == null ? null : ReloadingLuaKeeper.persistedMods.size())
                + " serverMods=" + newMods.size()
                + " match=" + match);
        if (match) {
            // Mod set unchanged: keep the loaded environment, no "Reloading Lua".
            ReloadingLuaKeeper.setPersistedMods(newMods);
            ReloadingLuaKeeper.writeToDisk();
            System.out.println("[PZOpt] Skipped redundant ResetLua on reconnect (mods unchanged).");
            return;
        }
        // Full reset (first connect, different server, or changed mod list).
        core.ResetLua(activeMods, reason);
        ReloadingLuaKeeper.setPersistedMods(newMods);
        ReloadingLuaKeeper.writeToDisk();
    }
}
