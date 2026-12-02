package com.majnioui.tv.prayer;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.function.Function;

public class RecitationTest {
    private static final ZoneId CHICAGO = ZoneId.of("America/Chicago");
    /** Dhuhr at 13:11 every day. */
    private static final Function<LocalDate, int[]> TIMES = day -> new int[]{391, 460, 791, 981, 1125, 1193};

    @Test
    public void kahfIsTwoHoursBeforeFridayDhuhr() {
        ZonedDateTime sunday = ZonedDateTime.of(2026, 10, 25, 12, 0, 0, 0, CHICAGO);
        assertEquals("2026-10-30T11:11-05:00[America/Chicago]", MorningQuran.nextKahf(TIMES, 120, sunday).toString());
    }

    @Test
    public void kahfOnFridayAfterItsTimeGoesToNextFriday() {
        ZonedDateTime friday = ZonedDateTime.of(2026, 10, 30, 11, 11, 0, 0, CHICAGO);
        assertEquals("2026-11-06T11:11-06:00[America/Chicago]", MorningQuran.nextKahf(TIMES, 120, friday).toString());
        ZonedDateTime early = ZonedDateTime.of(2026, 10, 30, 6, 0, 0, 0, CHICAGO);
        assertEquals("2026-10-30T11:11-05:00[America/Chicago]", MorningQuran.nextKahf(TIMES, 120, early).toString());
    }

    /** Fajr at the given minute of the day, Dhuhr at 13:11. */
    private static Function<LocalDate, int[]> fajrAt(int minute) {
        return day -> new int[]{minute, 460, 791, 981, 1125, 1193};
    }

    private static final boolean[] FAJR_ON = {true, false, false, false, false, false};
    private static final LocalTime SIX = LocalTime.of(6, 0);

    private static ZonedDateTime morning(int fajrMinute, boolean[] on, ZonedDateTime now) {
        return MorningQuran.nextMorning(SIX, fajrAt(fajrMinute), on, now);
    }

    @Test
    public void recitationBeforeFajrStaysPut() {
        ZonedDateTime now = ZonedDateTime.of(2026, 10, 26, 5, 0, 0, 0, CHICAGO);
        assertEquals("2026-10-26T06:00-05:00[America/Chicago]", morning(355, FAJR_ON, now).toString());
    }

    @Test
    public void recitationAtFajrMovesAMinuteAfter() {
        ZonedDateTime now = ZonedDateTime.of(2026, 10, 26, 5, 0, 0, 0, CHICAGO);
        assertEquals("2026-10-26T06:01-05:00[America/Chicago]", morning(360, FAJR_ON, now).toString());
    }

    @Test
    public void recitationAtFajrStaysWhenItsAzanIsOff() {
        ZonedDateTime now = ZonedDateTime.of(2026, 10, 26, 5, 0, 0, 0, CHICAGO);
        boolean[] off = new boolean[6];
        assertEquals("2026-10-26T06:00-05:00[America/Chicago]", morning(360, off, now).toString());
        assertEquals("2026-10-26T06:00-05:00[America/Chicago]", morning(360, null, now).toString());
    }

    @Test
    public void recitationAMinuteAfterFajrIsLeftToThePausePath() {
        ZonedDateTime now = ZonedDateTime.of(2026, 10, 26, 5, 0, 0, 0, CHICAGO);
        assertEquals("2026-10-26T06:00-05:00[America/Chicago]", morning(361, FAJR_ON, now).toString());
    }

    @Test
    public void shiftedRecitationStaysArmedRightAfterTheAzanAlarm() {
        ZonedDateTime afterAzan = ZonedDateTime.of(2026, 10, 26, 6, 0, 1, 0, CHICAGO);
        assertEquals("2026-10-26T06:01-05:00[America/Chicago]", morning(360, FAJR_ON, afterAzan).toString());
        ZonedDateTime afterShifted = ZonedDateTime.of(2026, 10, 26, 6, 1, 30, 0, CHICAGO);
        assertEquals("2026-10-27T06:01-05:00[America/Chicago]", morning(360, FAJR_ON, afterShifted).toString());
    }

    @Test
    public void kahfAtAnAzanMinuteMovesAMinuteAfter() {
        ZonedDateTime sunday = ZonedDateTime.of(2026, 10, 25, 12, 0, 0, 0, CHICAGO);
        boolean[] ishaOn = {false, false, false, false, false, true};
        // Kahf is Dhuhr (13:11) minus 120 = 11:11; Isha is set to that minute.
        Function<LocalDate, int[]> times = day -> new int[]{391, 460, 791, 981, 1125, 671};
        assertEquals("2026-10-30T11:12-05:00[America/Chicago]",
                MorningQuran.nextKahf(times, 120, sunday, ishaOn).toString());
        assertEquals("2026-10-30T11:11-05:00[America/Chicago]",
                MorningQuran.nextKahf(times, 120, sunday, null).toString());
    }

    @Test
    public void ramadan1447IsFebruaryToMarch2026() {
        assertTrue(Hijri.ramadan(LocalDate.of(2026, 3, 1), 0));
        assertFalse(Hijri.ramadan(LocalDate.of(2026, 4, 1), 0));
        assertFalse(Hijri.ramadan(LocalDate.of(2026, 10, 25), 0));
    }

    @Test
    public void offsetMovesTheMonthEdge() {
        LocalDate lastOfShaban = LocalDate.of(2026, 3, 1);
        while (Hijri.ramadan(lastOfShaban, 0)) lastOfShaban = lastOfShaban.minusDays(1);
        assertFalse(Hijri.ramadan(lastOfShaban, 0));
        assertTrue(Hijri.ramadan(lastOfShaban, 1));
    }
}
