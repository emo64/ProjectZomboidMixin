package ink.szd.pz_optimize_framework.debug;

import java.util.Map;
import java.util.function.Predicate;

/**
 * Pure presentation concern: turns the collected {@link MixinInfo} data plus an
 * {@code isApplied} predicate into the human-readable tree output. It performs
 * no scanning and holds no mutable state about the runtime.
 */
public final class MixinFormatter {

    /** Soft width limit for a single output line before wrapping. */
    private static final int MAX_WIDTH = 80;

    private static final String MIXIN_PREFIX = "  |-- ";
    private static final String TARGET_FIRST = "  |    |-- ";
    private static final String TARGET_LAST = "  |    --> ";
    private static final String METHOD_FIRST = "  |    ||-- ";
    private static final String METHOD_CONT = "  |    |     ";

    private static final String STATUS_APPLIED = " applied";
    private static final String STATUS_FAILED = " failed, maybe wrong method annotations?";
    private static final String STATUS_NOT_LOADED = " (target not loaded yet)";
    private static final String STATUS_DISABLED = " (disabled)";

    private final Map<String, MixinInfo> mixins;
    private final Predicate<String> isApplied;
    private final Predicate<String> isSeen;

    public MixinFormatter(Map<String, MixinInfo> mixins, Predicate<String> isApplied, Predicate<String> isSeen) {
        this.mixins = mixins;
        this.isApplied = isApplied;
        this.isSeen = isSeen;
    }

    /**
     * Renders the full report (header, per-mixin tree, summary) as a single
     * string. Returns an empty string when there is nothing to report.
     */
    public String format() {
        if (mixins.isEmpty()) {
            return "[MixinDebug] No mixins discovered (package scan found nothing).\n";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("[MixinDebug] Dumping Mixin Debug Info:\n");

        int total = mixins.size();
        int failed = 0;
        int disabled = 0;
        int idx = 0;

        for (Map.Entry<String, MixinInfo> entry : mixins.entrySet()) {
            MixinInfo info = entry.getValue();
            boolean lastMixin = (++idx == total);

            String tag = info.disabled ? " (DISABLED)" : "";
            sb.append(MIXIN_PREFIX).append(info.mixinSimpleName).append(tag).append('\n');

            boolean mixinFailed = false;
            int tCount = info.targetClasses.size();
            for (int ti = 0; ti < tCount; ti++) {
                String target = info.targetClasses.get(ti);
                boolean lastTarget = (ti == tCount - 1);
                sb.append(lastTarget ? TARGET_LAST : TARGET_FIRST).append(target).append('\n');

                String methods = info.targetMethods.getOrDefault(target, "");
                boolean targetApplied = info.disabled || isApplied.test(target);
                boolean targetSeen = info.disabled || isSeen.test(target);
                if (!targetApplied && targetSeen) {
                    mixinFailed = true;
                }
                appendMethods(sb, info.disabled, targetApplied, targetSeen, methods);
            }

            if (info.disabled) {
                disabled++;
            } else if (mixinFailed) {
                failed++;
            }
            if (!lastMixin) {
                sb.append('\n');
            }
        }

        sb.append('\n');
        sb.append(total).append(" Mixins, ").append(failed).append(" Failed, ")
          .append(disabled).append(" Disabled!!!\n");

        return sb.toString();
    }

    private void appendMethods(StringBuilder sb, boolean disabled, boolean applied, boolean seen, String methods) {
        String status;
        if (disabled) {
            status = STATUS_DISABLED;
        } else if (applied) {
            status = STATUS_APPLIED;
        } else if (!seen) {
            status = STATUS_NOT_LOADED;
        } else {
            status = STATUS_FAILED;
        }

        if (methods == null || methods.isEmpty()) {
            sb.append(METHOD_FIRST).append("[???]").append(status).append('\n');
            return;
        }

        String bracket = "[" + methods + "]";
        if (METHOD_FIRST.length() + bracket.length() + status.length() <= MAX_WIDTH) {
            sb.append(METHOD_FIRST).append(bracket).append(status).append('\n');
            return;
        }

        String[] parts = methods.split(":");
        StringBuilder content = new StringBuilder();
        int col = 0;
        int budget = MAX_WIDTH - METHOD_FIRST.length() - status.length() - 1; // reserve ']' + status
        boolean first = true;
        for (String p : parts) {
            int add = p.length() + (first ? 0 : 1);
            if (col + add > budget) {
                content.append('\n');
                col = 0;
                budget = MAX_WIDTH - METHOD_CONT.length();
                first = true;
                add = p.length();
            }
            if (!first) {
                content.append(':');
            }
            content.append(p);
            col += add;
            first = false;
        }

        String[] lines = content.toString().split("\n");
        for (int i = 0; i < lines.length; i++) {
            String prefix = (i == 0) ? METHOD_FIRST : METHOD_CONT;
            if (i == lines.length - 1) {
                sb.append(prefix).append('[').append(lines[i]).append(']').append(status).append('\n');
            } else {
                sb.append(prefix).append(lines[i]).append('\n');
            }
        }
    }
}
