package io.github.mkhalifa.miracast;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

import java.time.DayOfWeek;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class RebootPlanTest {
    private static final ZoneId CHI = ZoneId.of("America/Chicago");

    private static ZonedDateTime at(int y, int mo, int d, int h, int mi) {
        return ZonedDateTime.of(y, mo, d, h, mi, 0, 0, CHI);
    }

    private static void assertWed0330(ZonedDateTime z) {
        assertEquals(DayOfWeek.WEDNESDAY, z.getDayOfWeek());
        assertEquals(3, z.getHour());
        assertEquals(30, z.getMinute());
    }

    @Test
    public void nextFromTuesdayNight() {
        assertEquals(at(2026, 12, 2, 3, 30), RebootPlan.next(at(2026, 12, 1, 23, 0)));
    }

    @Test
    public void nextBeforeWednesdaySlot() {
        assertEquals(at(2026, 12, 2, 3, 30), RebootPlan.next(at(2026, 12, 2, 3, 29)));
    }

    @Test
    public void nextIsStrictlyAfterExactSlot() {
        assertEquals(at(2026, 12, 9, 3, 30), RebootPlan.next(at(2026, 12, 2, 3, 30)));
    }

    @Test
    public void nextAfterSlotGoesToNextWeek() {
        assertEquals(at(2026, 12, 9, 3, 30), RebootPlan.next(at(2026, 12, 2, 3, 31)));
    }

    @Test
    public void nextAcrossSpringForward() {
        ZonedDateTime n = RebootPlan.next(at(2026, 3, 4, 12, 0));
        assertEquals(at(2026, 3, 11, 3, 30), n);
        assertWed0330(n);
        assertWed0330(RebootPlan.next(at(2026, 3, 8, 12, 0)));
    }

    @Test
    public void nextAcrossFallBack() {
        ZonedDateTime n = RebootPlan.next(at(2026, 10, 28, 12, 0));
        assertEquals(at(2026, 11, 4, 3, 30), n);
        assertWed0330(n);
        assertWed0330(RebootPlan.next(at(2026, 11, 1, 12, 0)));
    }

    @Test
    public void retryInsideWindow() {
        ZonedDateTime s = at(2026, 12, 2, 3, 30);
        assertEquals(at(2026, 12, 2, 4, 0), RebootPlan.retry(s, at(2026, 12, 2, 3, 30)));
        assertEquals(at(2026, 12, 2, 4, 30), RebootPlan.retry(s, at(2026, 12, 2, 4, 0)));
    }

    @Test
    public void retryPastWindowIsNull() {
        ZonedDateTime s = at(2026, 12, 2, 3, 30);
        assertNull(RebootPlan.retry(s, at(2026, 12, 2, 4, 33)));
        assertNull(RebootPlan.retry(s, at(2026, 12, 2, 5, 0)));
    }

    @Test
    public void retryStaysOnScheduleSlots() {
        ZonedDateTime s = at(2026, 12, 2, 3, 30);
        assertEquals(at(2026, 12, 2, 4, 0), RebootPlan.retry(s, ZonedDateTime.of(2026, 12, 2, 3, 33, 30, 0, CHI)));
        assertEquals(at(2026, 12, 2, 4, 30), RebootPlan.retry(s, at(2026, 12, 2, 4, 3)));
        assertEquals(at(2026, 12, 2, 4, 30), RebootPlan.retry(s, at(2026, 12, 2, 4, 0)));
    }

    @Test
    public void pendingValidRules() {
        long now = 1_000_000_000L;
        long min = 60_000L;
        assertEquals(true, RebootPlan.pendingValid(now - min, now, 86_400_000L, 90_000L));
        assertEquals(true, RebootPlan.pendingValid(now - 70_000L, now, 100_000L, 110_000L));
        assertEquals(false, RebootPlan.pendingValid(now - min, now, 5_000_000L, 5_060_000L));
        assertEquals(false, RebootPlan.pendingValid(now - 31 * min, now, 5_000_000L, 90_000L));
        assertEquals(false, RebootPlan.pendingValid(0, now, 5_000_000L, 90_000L));
        assertEquals(true, RebootPlan.pendingValid(now - min, now, 0, 5_000_000L));
        assertEquals(false, RebootPlan.pendingValid(now - 31 * min, now, 0, 5_000_000L));
    }

    @Test
    public void homeInFrontChecksPackage() {
        String line = "  mResumedActivity: ActivityRecord{1a2b u0 com.google.android.tvlauncher/.MainActivity t12}";
        List<String> one = Collections.singletonList("com.google.android.tvlauncher");
        assertEquals(true, RebootPlan.homeInFront(line, one));
        assertEquals(true, RebootPlan.homeInFront(line, Arrays.asList("com.gathin.tvhome", "com.google.android.tvlauncher")));
        assertEquals(false, RebootPlan.homeInFront("  mResumedActivity: ActivityRecord{1 u0 com.netflix.ninja/.Main t3}", one));
        assertEquals(false, RebootPlan.homeInFront(line, Collections.singletonList("com.google.android.tv")));
        assertEquals(false, RebootPlan.homeInFront(null, one));
        assertEquals(false, RebootPlan.homeInFront("", one));
        assertEquals(false, RebootPlan.homeInFront(line, null));
        assertEquals(false, RebootPlan.homeInFront(line, Collections.<String>emptyList()));
    }

    private static final List<String> HOME = Collections.singletonList("Home");
    private static final String LABEL = "<node text=\"Allow Home to access all device logs?\" bounds=\"[0,0][10,10]\" />";
    private static final String BUTTON = "<node index=\"0\" text=\"Allow\" resource-id=\"com.android.systemui:id/log_access_dialog_allow_button\" "
            + "class=\"android.widget.Button\" bounds=\"[512,775][1388,871]\" />";

    @Test
    public void allowButtonCenterFound() {
        String xml = "UI hierchary dumped to: /data/local/tmp/x.xml\n<?xml version='1.0'?><hierarchy>"
                + "<node text=\"Deny\" resource-id=\"com.android.systemui:id/log_access_dialog_deny_button\" bounds=\"[0,0][10,10]\" />"
                + LABEL + BUTTON + "</hierarchy>\nexit=0";
        assertArrayEquals(new int[]{950, 823}, RebootPlan.allowButtonCenter(xml, HOME));
    }

    @Test
    public void allowButtonCenterWithReorderedAttributes() {
        String xml = "<hierarchy>" + LABEL + "<node bounds=\"[512,775][1388,871]\" class=\"android.widget.Button\" "
                + "text=\"a > b\" resource-id=\"com.android.systemui:id/log_access_dialog_allow_button\" index=\"0\"></node></hierarchy>";
        assertArrayEquals(new int[]{950, 823}, RebootPlan.allowButtonCenter(xml, HOME));
    }

    @Test
    public void allowButtonAbsent() {
        assertNull(RebootPlan.allowButtonCenter("<hierarchy><node text=\"x\" bounds=\"[0,0][10,10]\" /></hierarchy>", HOME));
    }

    @Test
    public void allowButtonGarbageInput() {
        assertNull(RebootPlan.allowButtonCenter(null, HOME));
        assertNull(RebootPlan.allowButtonCenter("", HOME));
        assertNull(RebootPlan.allowButtonCenter("\u0000<<<node resource-id=\"com.android.systemui:id/log_access_dialog_allow_button\"", HOME));
        assertNull(RebootPlan.allowButtonCenter("<node resource-id=\"com.android.systemui:id/log_access_dialog_allow_button\" bounds=\"[a,b][c,d]\" />" + LABEL, HOME));
    }

    @Test
    public void allowButtonNeedsExpectedLabel() {
        String xml = "<hierarchy>" + LABEL + BUTTON + "</hierarchy>";
        assertArrayEquals(new int[]{950, 823}, RebootPlan.allowButtonCenter(xml, Collections.singletonList("Allow Home to access all device logs?")));
        assertNull(RebootPlan.allowButtonCenter(xml, Collections.singletonList("Launcher")));
        assertNull(RebootPlan.allowButtonCenter("<hierarchy>" + BUTTON + "</hierarchy>", HOME));
        assertNull(RebootPlan.allowButtonCenter(xml, Collections.singletonList("")));
        assertNull(RebootPlan.allowButtonCenter(xml, Collections.<String>emptyList()));
        assertNull(RebootPlan.allowButtonCenter(xml, null));
        assertArrayEquals(new int[]{950, 823}, RebootPlan.allowButtonCenter(xml, Arrays.asList("Launcher", "Home")));
    }

    private static final long H = 3_600_000L;

    @Test
    public void stageASkipUptime() {
        assertEquals(RebootPlan.SKIP_UPTIME, RebootPlan.stageASkip(24 * H - 60_000, false, true, false, false));
        assertNull(RebootPlan.stageASkip(24 * H + 60_000, false, true, false, false));
        assertNull(RebootPlan.stageASkip(60_000, true, true, false, false));
    }

    @Test
    public void stageASkipOtherReasons() {
        assertEquals(RebootPlan.SKIP_TOKEN, RebootPlan.stageASkip(30 * H, false, false, false, false));
        assertEquals(RebootPlan.SKIP_CAST_ON, RebootPlan.stageASkip(30 * H, false, true, true, true));
        assertEquals(RebootPlan.SKIP_TV_IN_USE, RebootPlan.stageASkip(30 * H, false, true, false, true));
    }

    @Test
    public void onlyCastAndTvSkipsRetry() {
        assertEquals(true, RebootPlan.retryable(RebootPlan.SKIP_CAST_ON));
        assertEquals(true, RebootPlan.retryable(RebootPlan.SKIP_TV_IN_USE));
        assertEquals(false, RebootPlan.retryable(RebootPlan.SKIP_UPTIME));
        assertEquals(false, RebootPlan.retryable(RebootPlan.SKIP_TOKEN));
    }
}
