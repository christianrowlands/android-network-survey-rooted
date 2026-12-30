package com.craxiom.networksurveyplus.revealer;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class RestartPolicyTest
{
    @Test
    public void waitsLongerAfterEachQuickFailureAndThenGivesUp()
    {
        final RestartPolicy policy = new RestartPolicy();

        for (long expected : new long[]{1_000, 2_000, 4_000, 8_000, 16_000, RestartPolicy.GIVE_UP, RestartPolicy.GIVE_UP})
        {
            assertEquals(expected, policy.nextDelayMs(10));
        }
    }

    @Test
    public void aHealthyRunResetsTheCount()
    {
        final RestartPolicy policy = new RestartPolicy();
        for (int i = 0; i < 4; i++) policy.nextDelayMs(10);

        assertEquals(1_000, policy.nextDelayMs(RestartPolicy.HEALTHY_RUN_MS));
        assertEquals(2_000, policy.nextDelayMs(10));
    }
}
