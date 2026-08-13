package ink.szd.pz_optimize_framework.mixins.lua_reload;

import java.util.ArrayList;

import org.spongepowered.asm.mixin.Debug;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

import zombie.GameWindow;
import zombie.ZomboidFileSystem;

/**
 * Restores the last server's mod set at boot.
 *
 * GameWindow.init() loads the player's "default" mod list during startup. When
 * we persisted the server mod list to disk (so a hard crash doesn't lose it),
 * this mixin loads that persisted list instead, so even after a full game
 * restart the reconnect to the same server can skip the redundant ResetLua.
 *
 * This reuses the standard mod-loading pipeline (same as booting with mods in
 * default.txt), so it is safe. If no persisted list exists the original
 * loadMods("default") runs untouched.
 */
@Debug(export = true)
@Mixin(GameWindow.class)
public abstract class GameWindowInitModsRestoreMixin {

    @Redirect(
        method = "init",
        at = @At(value = "INVOKE", target = "Lzombie/ZomboidFileSystem;loadMods(Ljava/lang/String;)V"),
        remap = false
    )
    private static void pzOptRestoreModsOnBoot(ZomboidFileSystem zfs, String activeMods) {
        ArrayList<String> saved = ReloadingLuaKeeper.readFromDisk();
        if (saved != null) {
            ReloadingLuaKeeper.setPersistedMods(saved);
            ReloadingLuaKeeper.writeToDisk();
            ReloadingLuaKeeper.applyLoadedMods(zfs, saved);
            System.out.println("[PZOpt] Boot restored server mods: " + saved.size() + " -> " + saved);
        } else {
            ReloadingLuaKeeper.invalidate();
            zfs.loadMods(activeMods);
            System.out.println("[PZOpt] Boot no persisted mods, original loadMods(" + activeMods + ")");
        }
    }
}
