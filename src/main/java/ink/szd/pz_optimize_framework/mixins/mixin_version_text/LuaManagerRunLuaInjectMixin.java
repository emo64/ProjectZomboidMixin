package ink.szd.pz_optimize_framework.mixins.mixin_version_text;

import java.io.Reader;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.Redirect;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import se.krka.kahlua.luaj.compiler.LuaCompiler;
import se.krka.kahlua.vm.KahluaTable;
import se.krka.kahlua.vm.LuaClosure;
import zombie.Lua.LuaManager;

/**
 * Injects a one-shot Lua snippet into {@code media/lua/client/OptionScreens/MainScreen.lua}
 * the very first time the game loads that file, without editing the file on disk.
 *
 * <p><b>Where it hooks</b>: every Lua file (directory scan, require(), Lua
 * hot-reload) funnels through {@link LuaManager#RunLuaInternal}. We
 * <ul>
 *   <li>{@code @Inject HEAD}: cheap gate. Runs on every Lua file load but costs
 *       a single static-boolean read after the first success, then returns
 *       immediately. No string compares in the hot path.</li>
 *   <li>{@code @Redirect} of {@link LuaCompiler#loadis(Reader, String, KahluaTable)}:
 *       when the gate is open <i>and</i> the loaded filename matches MainScreen.lua,
 *       wraps the original reader with one that appends our Lua snippet before the
 *       compiler sees it.</li>
 * </ul>
 *
 * <p><b>Why only once</b>: after {@link #pzOptMainScreenInjected} becomes true the
 * HEAD gate short-circuits, so the snippet can never be appended twice (e.g. via
 * Lua hot-reload) and the per-frame cost is one boolean read.
 */
@Mixin(LuaManager.class)
public abstract class LuaManagerRunLuaInjectMixin {

    /** Target file (normalised to forward slashes, as RunLuaInternal does). */
    private static final String TARGET_LUA = "media/lua/client/OptionScreens/MainScreen.lua";

    /** One-shot gate: set to true as soon as the injection is done. */
    private static boolean pzOptMainScreenInjected = false;

    /**
     * LuaManager.init() is the single funnel for every environment rebuild:
     * first boot (GameWindow.init), ResetLua (mod changes, reconnect), and
     * IngameState.exit. Reset the one-shot gate here so the injection re-arms
     * every time MainScreen.lua is (re)loaded from a fresh environment.
     */
    @Inject(method = "init", at = @At("HEAD"), remap = false)
    private static void pzOptOnLuaInit(CallbackInfo ci) {
        pzOptMainScreenInjected = false;
        LuaInjectionHelper.setPendingMainScreenInject(false);
    }

    /**
     * Cheap gate on every Lua file load. After the first success this does
     * nothing but read and test a static boolean.
     */
    @Inject(method = "RunLuaInternal(Ljava/lang/String;Z)Ljava/lang/Object;", at = @At("HEAD"), remap = false)
    private static void pzOptRunLuaGate(String filename, boolean bRewriteEvents, CallbackInfoReturnable<Object> cir) {
        if (pzOptMainScreenInjected) {
            return;
        }
        pzOptMaybeOpenGate(filename);
    }

    /**
     * Only executed while the gate is still closed. Ends the one-shot as soon as
     * the target file is about to load, and clears the (now redundant) pending flag.
     */
    private static void pzOptMaybeOpenGate(String filename) {
        String normalized = filename == null ? "" : filename.replace('\\', '/');
        if (normalized.endsWith(TARGET_LUA)) {
            pzOptMainScreenInjected = true;
            LuaInjectionHelper.setPendingMainScreenInject(true);
            System.out.println("[PZOpt] MainScreen.lua load detected, Lua injection armed");
        }
    }

    /**
     * Redirects {@code LuaCompiler.loadis(Reader, String, KahluaTable)} so that,
     * exactly once, the reader handed to the compiler has our snippet appended.
     */
    @Redirect(
        method = "RunLuaInternal(Ljava/lang/String;Z)Ljava/lang/Object;",
        at = @At(
            value = "INVOKE",
            target = "Lse/krka/kahlua/luaj/compiler/LuaCompiler;loadis(Ljava/io/Reader;Ljava/lang/String;Lse/krka/kahlua/vm/KahluaTable;)Lse/krka/kahlua/vm/LuaClosure;"
        ),
        remap = false
    )
    private static LuaClosure pzOptInjectLua(
            Reader original,
            String chunkName,
            KahluaTable env) throws java.io.IOException {
        if (LuaInjectionHelper.consumePendingMainScreenInject()) {
            Reader wrapped = LuaInjectionHelper.wrapWithInjection(original);
            if (wrapped != null) {
                return LuaCompiler.loadis(wrapped, chunkName, env);
            }
        }
        return LuaCompiler.loadis(original, chunkName, env);
    }
}
