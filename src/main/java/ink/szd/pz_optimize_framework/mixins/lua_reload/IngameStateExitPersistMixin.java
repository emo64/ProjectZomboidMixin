package ink.szd.pz_optimize_framework.mixins.lua_reload;

import org.spongepowered.asm.mixin.Debug;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import zombie.GameWindow;
import zombie.ZomboidFileSystem;
import zombie.gameStates.IngameState;
import zombie.network.GameClient;

/**
 * When leaving a server (quit to menu / disconnect), IngameState.exit() tears
 * down the world and rebuilds the Lua environment, ending with
 * {@code ZomboidFileSystem.instance.loadMods("default")} which unloads every
 * server mod and reloads Lua to the player's default mod list.
 *
 * For the common "crash / disconnect and reconnect to my own server" flow this
 * reload-to-empty is pure waste. This mixin changes that single loadMods call
 * to keep the server's mod set loaded when the session that just ended was a
 * multiplayer client, so a later reconnect can skip the redundant ResetLua.
 *
 * Single-player exits keep the original behaviour and invalidate the keeper, so
 * the mod set can never go stale.
 */
@Debug(export = true)
@Mixin(IngameState.class)
public abstract class IngameStateExitPersistMixin {

    /** Captured at exit() HEAD, before IngameState.exit clears it (line ~996). */
    private boolean pzOptWasClient;

    @Inject(method = "exit", at = @At("HEAD"), remap = false)
    private void pzOptCaptureExitContext(CallbackInfo ci) {
        this.pzOptWasClient = GameWindow.loadedAsClient;
        System.out.println("[PZOpt][exit] HEAD: loadedAsClient=" + this.pzOptWasClient
                + " serverMods=" + (GameClient.instance != null ? GameClient.instance.serverMods.size() : -1));
        if (this.pzOptWasClient && GameClient.instance != null) {
            ReloadingLuaKeeper.setPersistedMods(GameClient.instance.serverMods);
            System.out.println("[PZOpt][exit] captured persistedMods=" + ReloadingLuaKeeper.persistedMods);
        }
    }

    @Redirect(
        method = "exit",
        at = @At(value = "INVOKE", target = "Lzombie/ZomboidFileSystem;loadMods(Ljava/lang/String;)V"),
        remap = false
    )
    private void pzOptKeepServerModsOnExit(ZomboidFileSystem zfs, String activeMods) {
        if (this.pzOptWasClient
                && ReloadingLuaKeeper.persistedMods != null
                && !ReloadingLuaKeeper.persistedMods.isEmpty()) {
            // Keep the server mods loaded instead of reloading to default.
            ReloadingLuaKeeper.writeToDisk();
            ReloadingLuaKeeper.applyLoadedMods(zfs, ReloadingLuaKeeper.persistedMods);
            System.out.println("[PZOpt][exit] KEPT server mods: " + ReloadingLuaKeeper.persistedMods.size());
        } else {
            // Single-player exit (or nothing to keep): original behaviour.
            ReloadingLuaKeeper.invalidate();
            zfs.loadMods(activeMods);
            System.out.println("[PZOpt][exit] ORIGINAL loadMods(" + activeMods + ") (wasClient=" + this.pzOptWasClient + ")");
        }
    }
}
