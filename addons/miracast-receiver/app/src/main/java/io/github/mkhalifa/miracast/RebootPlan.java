package io.github.mkhalifa.miracast;

import java.time.DayOfWeek;
import java.time.LocalTime;
import java.time.ZonedDateTime;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Pure rules for the weekly maintenance reboot: when it runs, when it retries, where the post-boot dialog's button is. */
final class RebootPlan {
    static final DayOfWeek DAY = DayOfWeek.WEDNESDAY;
    static final LocalTime TIME = LocalTime.of(3, 30);
    static final long RETRY_MINUTES = 30;
    static final LocalTime RETRY_LIMIT = LocalTime.of(4, 30);
    private static final String ALLOW_ID = "com.android.systemui:id/log_access_dialog_allow_button";
    private static final Pattern NODE = Pattern.compile("<node\\b(?:\"[^\"]*\"|[^\">])*>");
    private static final Pattern BOUNDS = Pattern.compile("\\bbounds=\"\\[(\\d+),(\\d+)\\]\\[(\\d+),(\\d+)\\]\"");

    private RebootPlan() {
    }

    /** Next Wednesday 03:30 strictly after {@code now}, in now's zone. */
    static ZonedDateTime next(ZonedDateTime now) {
        for (int d = 0; d <= 7; d++) {
            ZonedDateTime c = ZonedDateTime.of(now.toLocalDate().plusDays(d), TIME, now.getZone());
            if (c.getDayOfWeek() == DAY && c.isAfter(now)) return c;
        }
        throw new IllegalStateException("no next " + DAY + " after " + now);
    }

    /** now + 30 min when that is still within the scheduled day's 04:30 window, else null (wait for next week). */
    static ZonedDateTime retry(ZonedDateTime scheduled, ZonedDateTime now) {
        ZonedDateTime limit = ZonedDateTime.of(scheduled.toLocalDate(), RETRY_LIMIT, scheduled.getZone());
        ZonedDateTime at = now.plusMinutes(RETRY_MINUTES);
        return at.isAfter(limit) ? null : at;
    }

    static final String SKIP_UPTIME = "uptime under 24 h";
    static final String SKIP_TOKEN = "Shizuku token missing";
    static final String SKIP_CAST_ON = "cast on";
    static final String SKIP_TV_IN_USE = "TV in use";
    static final long MIN_UPTIME_MS = 24 * 3_600_000L;

    /** Why stage A must not reboot, or null. Only the last two reasons are worth a retry. */
    static String stageASkip(long uptimeMs, boolean skipUptime, boolean tokenPresent, boolean castOn,
                             boolean interactive) {
        if (!skipUptime && uptimeMs < MIN_UPTIME_MS) return SKIP_UPTIME;
        if (!tokenPresent) return SKIP_TOKEN;
        if (castOn) return SKIP_CAST_ON;
        if (interactive) return SKIP_TV_IN_USE;
        return null;
    }

    static boolean retryable(String skip) {
        return SKIP_CAST_ON.equals(skip) || SKIP_TV_IN_USE.equals(skip);
    }

    /** Centre {x, y} of the log-access "allow" button in a uiautomator dump, or null when absent or unparsable. */
    static int[] allowButtonCenter(String xml) {
        if (xml == null) return null;
        Matcher n = NODE.matcher(xml);
        while (n.find()) {
            String node = n.group();
            if (!node.contains("resource-id=\"" + ALLOW_ID + "\"")) continue;
            Matcher b = BOUNDS.matcher(node);
            if (!b.find()) continue;
            try {
                int l = Integer.parseInt(b.group(1));
                int t = Integer.parseInt(b.group(2));
                int r = Integer.parseInt(b.group(3));
                int bt = Integer.parseInt(b.group(4));
                return new int[]{(l + r) / 2, (t + bt) / 2};
            } catch (NumberFormatException e) {
                return null;
            }
        }
        return null;
    }
}
