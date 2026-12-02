package io.github.mkhalifa.miracast;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

public class IdlePolicyTest {
    @Test
    public void listeningArmsFifteenMinutes() {
        assertEquals(15 * 60_000L, IdlePolicy.delayMs(true, false, false));
    }

    @Test
    public void afterSessionArmsTwoMinutes() {
        assertEquals(2 * 60_000L, IdlePolicy.delayMs(true, false, true));
    }

    @Test
    public void noTimerWhileSessionLiveOrOff() {
        assertEquals(0, IdlePolicy.delayMs(true, true, false));
        assertEquals(0, IdlePolicy.delayMs(false, false, true));
    }
}
