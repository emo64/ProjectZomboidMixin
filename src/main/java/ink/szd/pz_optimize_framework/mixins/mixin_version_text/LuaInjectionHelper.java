package ink.szd.pz_optimize_framework.mixins.mixin_version_text;

import java.io.IOException;
import java.io.Reader;
import java.io.StringReader;

/**
 * Shared one-shot state + reader wrapping for the Lua injection performed by
 * {@link LuaManagerRunLuaInjectMixin}.
 *
 * <p>Kept out of the mixin class on purpose: Sponge Mixin forbids non-private
 * static members inside a mixin class, and this logic is also reusable from a
 * plain Java unit test.
 *
 * <p>Thread-safety is not required: Lua files are loaded on the game/Lua thread
 * and {@code consumePendingMainScreenInject()} only runs there.
 */
public final class LuaInjectionHelper {

    /** True from the moment we know MainScreen.lua is loading until the reader is wrapped. */
    private static boolean pendingMainScreenInject = false;

    private LuaInjectionHelper() {
    }

    public static synchronized void setPendingMainScreenInject(boolean pending) {
        pendingMainScreenInject = pending;
    }

    /** Returns and clears the pending flag (one-shot). */
    public static synchronized boolean consumePendingMainScreenInject() {
        boolean p = pendingMainScreenInject;
        pendingMainScreenInject = false;
        return p;
    }

    /**
     * Reads {@code original} fully and returns a new Reader whose content is the
     * original Lua source followed by {@link #buildInjectedSnippet()}.
     *
     * <p>Returns {@code null} on any read failure so the caller falls back to the
     * untouched original reader.
     */
    public static Reader wrapWithInjection(Reader original) {
        try {
            StringBuilder sb = new StringBuilder(65536);
            char[] buf = new char[8192];
            int n;
            while ((n = original.read(buf)) != -1) {
                sb.append(buf, 0, n);
            }
            sb.append("\n\n").append(buildInjectedSnippet()).append("\n");
            return new StringReader(sb.toString());
        } catch (IOException e) {
            System.err.println("[PZOpt] failed to wrap MainScreen.lua reader, skipping injection: " + e);
            return null;
        }
    }

    /**
     * The Lua code appended to the end of MainScreen.lua.
     *
     * <p>Appending at the end is safe: MainScreen.lua only defines functions and
     * types; the snippet below defines new locals that are never executed at load
     * time. It wraps {@code MainScreen:instantiate()} so that, after the original
     * runs, a transparent ISRichTextPanel showing the rainbow "Mixin" text is
     * inserted directly above the version button (bottom-right of the screen),
     * where no other UI element overlaps it.
     */
    public static String buildInjectedSnippet() {
        return """
                local _pzOpt_orig_instantiate = MainScreen.instantiate
                function MainScreen:instantiate(...)
                    _pzOpt_orig_instantiate(self, ...)
                    if true then
                        local y = self.versionBtn:getY() - 25
                        local fontH = getTextManager():getFontHeight(UIFont.Medium)
                        local letterGap = 6
                        local prefixGap = 10
                        local prefixW = getTextManager():MeasureStringX(UIFont.Medium, "Injected via ")
                        local letters = {
                            {"M", 1, 0.2, 0.2},
                            {"i", 1, 0.6, 0.1},
                            {"x", 1, 1, 0},
                            {"i", 0.2, 1, 0.2},
                            {"n", 0.2, 0.5, 1},
                        }
                        local rainbowW = 0
                        for _, entry in ipairs(letters) do
                            rainbowW = rainbowW + getTextManager():MeasureStringX(UIFont.Medium, entry[1]) + letterGap
                        end
                        rainbowW = rainbowW - letterGap
                        local totalW = prefixW + prefixGap + rainbowW
                        local startX = self.versionBtn:getX() + self.versionBtn:getWidth() / 2 - totalW / 2

                        if not self.pzOptPrefixLabel then
                            self.pzOptPrefixLabel = ISLabel:new(startX, y, fontH + 2, "Injected via ", 0.6, 0.6, 0.6, 1, UIFont.Medium, true)
                            self.pzOptPrefixLabel:initialise()
                            self:addChild(self.pzOptPrefixLabel)
                            self.pzOptPrefixLabel:setVisible(true)
                        end

                        if not self.pzOptRainbowText then
                            local cx = startX + prefixW + prefixGap
                            local labels = {}
                            for _, entry in ipairs(letters) do
                                local lbl = ISLabel:new(cx, y, fontH + 2, entry[1], entry[2], entry[3], entry[4], 1, UIFont.Medium, true)
                                lbl:initialise()
                                self:addChild(lbl)
                                lbl:setVisible(true)
                                table.insert(labels, lbl)
                                cx = cx + getTextManager():MeasureStringX(UIFont.Medium, entry[1]) + letterGap
                            end
                            self.pzOptRainbowText = labels
                        end
                    end
                end
                """;
    }
}
