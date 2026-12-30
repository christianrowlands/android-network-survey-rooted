package com.craxiom.networksurveyplus.revealer;

/**
 * Decides whether to restart a native helper that exited, and how long to wait first. The wait doubles after each quick
 * failure so that a helper that can never work is not restarted forever.
 *
 * @since 0.7.0
 */
class RestartPolicy
{
    static final int MAX_QUICK_FAILURES = 5;
    static final long FIRST_DELAY_MS = 1_000;
    static final long HEALTHY_RUN_MS = 60_000;

    /**
     * Returned by {@link #nextDelayMs(long)} when the helper should not be restarted.
     */
    static final long GIVE_UP = -1;

    private int quickFailures = 0;

    /**
     * @param runTimeMs How long the helper ran before it exited.
     * @return The number of milliseconds to wait before restarting the helper, or {@link #GIVE_UP}.
     */
    long nextDelayMs(long runTimeMs)
    {
        if (runTimeMs >= HEALTHY_RUN_MS) quickFailures = 0;

        if (quickFailures >= MAX_QUICK_FAILURES) return GIVE_UP;

        return FIRST_DELAY_MS << quickFailures++;
    }
}
