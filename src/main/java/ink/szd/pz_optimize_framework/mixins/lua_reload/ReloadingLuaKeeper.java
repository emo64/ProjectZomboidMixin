package ink.szd.pz_optimize_framework.mixins.lua_reload;

import java.io.BufferedReader;
import java.io.BufferedWriter;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

import zombie.ZomboidFileSystem;
import zombie.modding.ActiveMods;

/**
 * Shared state for the "keep server mods loaded" optimisation.
 *
 * The game reloads the whole Lua / script environment twice around every
 * server session:
 *   - on connect:  Core.ResetLua("client", "ConnectedToServer")
 *   - on exit:     IngameState.exit() -> ZomboidFileSystem.loadMods("default")
 *
 * This keeper remembers which mod set we intentionally kept loaded, so that
 * - a disconnect / reconnect with an unchanged server mod list can skip the
 *   redundant full ResetLua, and
 * - a full game restart can restore the same mod set from disk (covers crashes,
 *   where the in-memory state dies with the process).
 *
 * `keepServerMods` is only true when the currently loaded mod set is known to be
 * exactly the last server's mods; every other path invalidates it so the game
 * never skips a ResetLua while running with the wrong mod set.
 */
public final class ReloadingLuaKeeper {

    public static boolean keepServerMods = false;
    public static ArrayList<String> persistedMods = null;

    private static final String FILE_NAME = "pz_opt_persisted_mods.txt";

    private ReloadingLuaKeeper() {
    }

    public static void setPersistedMods(List<String> mods) {
        if (mods == null) {
            invalidate();
            return;
        }
        persistedMods = new ArrayList<>(mods);
        keepServerMods = !persistedMods.isEmpty();
    }

    public static void invalidate() {
        keepServerMods = false;
        persistedMods = null;
    }

    /** True only when the persisted mod set equals the newly offered set. */
    public static boolean matches(List<String> newMods) {
        if (!keepServerMods || persistedMods == null || newMods == null || newMods.isEmpty()) {
            return false;
        }
        Set<String> a = new HashSet<>(persistedMods);
        Set<String> b = new HashSet<>(newMods);
        return a.equals(b);
    }

    /** Best-effort disk persistence for crash recovery. Never throws. */
    public static void writeToDisk() {
        if (persistedMods == null || persistedMods.isEmpty()) {
            return;
        }
        try {
            File f = new File(ZomboidFileSystem.instance.getCacheDir(), FILE_NAME);
            try (BufferedWriter w = new BufferedWriter(
                    new OutputStreamWriter(new FileOutputStream(f), StandardCharsets.UTF_8))) {
                for (String mod : persistedMods) {
                    w.write(mod);
                    w.newLine();
                }
            }
        } catch (IOException | RuntimeException e) {
            // best effort only
        }
    }

    /** Reads the persisted mod list, or null when absent / empty / unreadable. */
    public static ArrayList<String> readFromDisk() {
        try {
            File f = new File(ZomboidFileSystem.instance.getCacheDir(), FILE_NAME);
            if (!f.isFile()) {
                return null;
            }
            ArrayList<String> mods = new ArrayList<>();
            try (BufferedReader r = new BufferedReader(
                    new InputStreamReader(new FileInputStream(f), StandardCharsets.UTF_8))) {
                String line;
                while ((line = r.readLine()) != null) {
                    line = line.trim();
                    if (!line.isEmpty()) {
                        mods.add(line);
                    }
                }
            }
            return mods.isEmpty() ? null : mods;
        } catch (IOException | RuntimeException e) {
            return null;
        }
    }

    /**
     * Sets ActiveMods.s_loaded so UI/debug overlays match, then loads the mod
     * list through the ArrayList overload (the String overload would resolve to
     * "default" because GameClient.client is already false at exit time).
     *
     * Lives here (not in a mixin) because Sponge Mixin forbids non-private
     * static methods inside a mixin class, which would fail the whole class.
     */
    public static void applyLoadedMods(ZomboidFileSystem zfs, List<String> mods) {
        ActiveMods am = ActiveMods.getById("pzOptPersisted");
        am.clear();
        for (String id : mods) {
            am.setModActive(id, true);
        }
        ActiveMods.setLoadedMods(am);
        zfs.loadMods(new ArrayList<>(mods));
    }
}
