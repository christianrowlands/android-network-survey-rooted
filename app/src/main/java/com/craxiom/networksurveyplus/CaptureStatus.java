package com.craxiom.networksurveyplus;

/**
 * Tracks whether messages are actually arriving from the modem. A modem can accept every command and still send nothing,
 * so only received messages count as success.
 *
 * @since 0.7.0
 */
public class CaptureStatus
{
    /**
     * How long to wait for the first message before reporting that there are none. This includes the time that the user
     * needs to respond to a root prompt.
     */
    static final long START_TIMEOUT_MS = 10_000;

    /**
     * An idle modem still sends measurements every second or so.
     */
    static final long RECEIVE_TIMEOUT_MS = 15_000;

    public enum State
    {
        STARTING,
        RECEIVING,
        NO_MESSAGES,
        NO_ROOT,
        NO_DEVICE,
        /**
         * The native helper kept exiting, so it is not being restarted anymore.
         */
        FAILED
    }

    private State problem;
    private long helperStartTime;
    private long lastMessageTime;
    private boolean hasMessage = false;

    /**
     * @param nowMs The current time from a clock that never goes backwards. All methods must use the same clock.
     */
    public CaptureStatus(long nowMs)
    {
        helperStartTime = nowMs;
    }

    public synchronized void onHelperStarted(long nowMs)
    {
        problem = null;
        hasMessage = false;
        helperStartTime = nowMs;
    }

    public synchronized void onModemMessage(long nowMs)
    {
        hasMessage = true;
        lastMessageTime = nowMs;
    }

    /**
     * @param newProblem The reason that messages can't be received. It is reported until a helper is started again.
     */
    public synchronized void onProblem(State newProblem)
    {
        problem = newProblem;
    }

    public synchronized State getState(long nowMs)
    {
        if (problem != null) return problem;
        if (hasMessage) return nowMs - lastMessageTime < RECEIVE_TIMEOUT_MS ? State.RECEIVING : State.NO_MESSAGES;
        return nowMs - helperStartTime < START_TIMEOUT_MS ? State.STARTING : State.NO_MESSAGES;
    }
}
