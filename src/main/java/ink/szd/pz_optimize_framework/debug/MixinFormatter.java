package ink.szd.pz_optimize_framework.debug;

import ink.szd.pz_optimize_framework.debug.MixinInfo.HandlerInfo;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Pure presentation concern: turns the collected {@link MixinInfo} data plus a
 * {@link MixinStatusProvider} into the human-readable tree output. It performs
 * no scanning and holds no mutable state about the runtime.
 *
 * The tree is grouped by target class first (each target lists the mixins that
 * apply to it, and each mixin lists its individual handlers), so a class that
 * receives many mixins reads top-down instead of round-tripping through every
 * mixin.
 */
public final class MixinFormatter {

    /** Soft width limit for a single output line before wrapping. */
    private static final int MAX_WIDTH = 100;

    private static final String TARGET_PREFIX = "  |-- ";
    private static final String MIXIN_FIRST = "  |    |-- ";
    private static final String MIXIN_LAST = "  |    --> ";
    private static final String METHOD_FIRST = "  |    |    ||-- ";
    private static final String METHOD_CONT = "  |    |    |     ";

    private static final String STATUS_APPLIED = " applied";
    private static final String STATUS_FAILED = " FAILED, maybe wrong method annotations?";
    private static final String STATUS_NOT_LOADED = " (target not loaded yet)";
    private static final String STATUS_DISABLED = " (disabled)";

    private final Map<String, MixinInfo> mixins;
    private final MixinStatusProvider status;

    public MixinFormatter(Map<String, MixinInfo> mixins, MixinStatusProvider status) {
        this.mixins = mixins;
        this.status = status;
    }

    /**
     * Renders the full report (header, per-target tree, summary) as a single
     * string. Returns an empty string when there is nothing to report.
     */
    public String format() {
        if (mixins.isEmpty()) {
            return "[MixinDebug] No mixins discovered (package scan found nothing).\n";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("[MixinDebug] Dumping Mixin Debug Info:\n");

        Map<String, List<MixinInfo>> byTarget = new LinkedHashMap<>();
        for (MixinInfo info : mixins.values()) {
            for (String target : info.targetClasses) {
                byTarget.computeIfAbsent(target, k -> new ArrayList<>()).add(info);
            }
        }

        int targetCount = byTarget.size();
        int targetIndex = 0;
        for (Map.Entry<String, List<MixinInfo>> entry : byTarget.entrySet()) {
            String target = entry.getKey();
            List<MixinInfo> targetMixins = entry.getValue();
            boolean lastTarget = (++targetIndex == targetCount);
            sb.append(TARGET_PREFIX).append(target).append('\n');

            int mixinCount = targetMixins.size();
            for (int mi = 0; mi < mixinCount; mi++) {
                MixinInfo info = targetMixins.get(mi);
                boolean lastMixin = (mi == mixinCount - 1);
                boolean seen = status.isSeen(target);
                boolean applied = status.isMixinApplied(target, info.mixinSimpleName);

                sb.append(lastMixin ? MIXIN_LAST : MIXIN_FIRST)
                  .append(info.mixinSimpleName)
                  .append(statusText(info.disabled, seen, applied))
                  .append('\n');

                List<HandlerInfo> handlers = info.handlers.get(target);
                if (handlers == null || handlers.isEmpty()) {
                    sb.append(METHOD_FIRST).append("[???]")
                      .append(statusText(info.disabled, seen, applied)).append('\n');
                    continue;
                }
                for (HandlerInfo handler : handlers) {
                    boolean handlerApplied = status.isHandlerApplied(target, info.mixinSimpleName, handler.handlerName);
                    appendHandler(sb, info.disabled, seen, handlerApplied, handler);
                }
            }

            if (!lastTarget) {
                sb.append('\n');
            }
        }

        int failed = 0;
        int disabled = 0;
        for (MixinInfo info : mixins.values()) {
            if (info.disabled) {
                disabled++;
                continue;
            }
            for (String target : info.targetClasses) {
                if (status.isSeen(target) && !status.isMixinApplied(target, info.mixinSimpleName)) {
                    failed++;
                    break;
                }
            }
        }

        sb.append('\n');
        sb.append(targetCount).append(" Target Classes, ").append(mixins.size())
          .append(" Mixins, ").append(failed).append(" Failed, ")
          .append(disabled).append(" Disabled!!!\n");

        return sb.toString();
    }

    private void appendHandler(StringBuilder sb, boolean disabled, boolean seen, boolean applied, HandlerInfo handler) {
        String statusText = statusText(disabled, seen, applied);
        String refs = handler.targetMethods.isEmpty() ? "" : "[" + String.join(":", handler.targetMethods) + "] ";
        String label = refs + handler.handlerName;

        if (METHOD_FIRST.length() + label.length() + statusText.length() <= MAX_WIDTH) {
            sb.append(METHOD_FIRST).append(label).append(statusText).append('\n');
            return;
        }

        int firstCapacity = MAX_WIDTH - METHOD_FIRST.length() - statusText.length();
        int contCapacity = MAX_WIDTH - METHOD_CONT.length();
        List<String> lines = new ArrayList<>();
        StringBuilder cur = null;
        for (String p : label.split(" ")) {
            if (cur == null) {
                cur = new StringBuilder(p);
            } else {
                int cap = lines.isEmpty() ? firstCapacity : contCapacity;
                if (cur.length() + 1 + p.length() <= cap) {
                    cur.append(' ').append(p);
                } else {
                    lines.add(cur.toString());
                    cur = new StringBuilder(p);
                }
            }
        }
        if (cur != null) {
            lines.add(cur.toString());
        }

        for (int i = 0; i < lines.size(); i++) {
            String prefix = (i == 0) ? METHOD_FIRST : METHOD_CONT;
            if (i == lines.size() - 1) {
                sb.append(prefix).append(lines.get(i)).append(statusText).append('\n');
            } else {
                sb.append(prefix).append(lines.get(i)).append('\n');
            }
        }
    }

    private static String statusText(boolean disabled, boolean seen, boolean applied) {
        if (disabled) {
            return STATUS_DISABLED;
        }
        if (!seen) {
            return STATUS_NOT_LOADED;
        }
        return applied ? STATUS_APPLIED : STATUS_FAILED;
    }
}