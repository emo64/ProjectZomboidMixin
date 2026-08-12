package ink.szd.pz_optimize_framework.mixins;

import java.io.File;
import java.io.IOException;
import java.io.StringReader;
import java.nio.file.Files;
import java.util.Map;
import java.util.function.Function;

import org.spongepowered.asm.mixin.Debug;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import com.google.gson.stream.JsonReader;
import com.google.gson.stream.JsonToken;

import zombie.core.Core;
import zombie.core.Language;
import zombie.core.Translator;

/**
 * Replaces the slow org.json (JSONObject) parsing in
 * Translator#tryFillMapFromFile with a streaming GSON JsonReader.
 *
 * The original code:
 *   new JSONObject(content, cfg).toMap().forEach(...)
 * builds a full DOM-style object tree via org.json, which is slow for the large
 * translation files that are parsed once per category per language-stack entry.
 *
 * Translation files are flat {@code { "key": "value" }} maps of strings, so a
 * streaming reader that emits key/value pairs directly is semantically
 * identical but much faster and lighter on allocation.
 *
 * Behaviour preserved:
 *   - dev-only cryAboutUnicodeConfusables check for EN files,
 *   - the existing override rule: only overwrite when the key is absent or the
 *     value is non-blank,
 *   - formatFixer applied to each string value.
 *
 * Non-string JSON values (object/array/null) are skipped, matching the fact that
 * real translation files only contain string values.
 */
@Debug(export = true)
@Mixin(Translator.class)
public abstract class TranslatorGsonMixin {

    @Shadow(remap = false)
    private static void cryAboutUnicodeConfusables(String content, File file) {
        throw new UnsupportedOperationException("shadow");
    }

    @Inject(method = "tryFillMapFromFile", at = @At("HEAD"), cancellable = true, remap = false)
    private static void pzOptTryFillMapFromFile(
            String rootDir,
            String fileName,
            Map<String, String> map,
            Language language,
            Function<String, String> formatFixer,
            CallbackInfo ci) {
        File file = new File("%s/media/lua/shared/Translate/%s/%s.json".formatted(rootDir, language, fileName));
        if (!file.exists()) {
            return;
        }

        try {
            String content = Files.readString(file.toPath());
            if (Core.IS_DEV && "EN".equals(language.name()) && !"Mod".equals(fileName)) {
                cryAboutUnicodeConfusables(content, file);
            }

            parseFlatStringMap(content, map, formatFixer);
            ci.cancel();
        } catch (Exception ex) {
            // On any parse error, do NOT cancel: fall back to the original
            // org.json implementation, which owns the final error handling.
        }
    }

    private static void parseFlatStringMap(String content, Map<String, String> map, Function<String, String> formatFixer) throws IOException {
        try (JsonReader reader = new JsonReader(new StringReader(content))) {
            reader.beginObject();
            while (reader.hasNext()) {
                String key = reader.nextName();
                if (reader.peek() == JsonToken.STRING) {
                    String value = reader.nextString();
                    if (!map.containsKey(key) || !zombie.util.StringUtils.isNullOrEmpty(value)) {
                        map.put(key, formatFixer.apply(value));
                    }
                } else {
                    // Skip non-string values (null, object, array, number, boolean),
                    // preserving the practical assumption of flat string maps.
                    reader.skipValue();
                }
            }
            reader.endObject();
        }
    }
}
