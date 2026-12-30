package com.craxiom.networksurveyplus;

import com.craxiom.networksurveyplus.CaptureStatus.State;

import org.junit.Test;

import static org.junit.Assert.assertEquals;

public class CaptureStatusTest
{
    private final CaptureStatus status = new CaptureStatus(0);

    @Test
    public void onlyMessagesCountAsReceiving()
    {
        status.onHelperStarted(100);
        assertEquals(State.STARTING, status.getState(200));
        assertEquals(State.NO_MESSAGES, status.getState(100 + CaptureStatus.START_TIMEOUT_MS));

        status.onModemMessage(20_000);
        assertEquals(State.RECEIVING, status.getState(20_001));
    }

    @Test
    public void goesBackToNoMessagesWhenTheModemIsQuiet()
    {
        status.onHelperStarted(0);
        status.onModemMessage(1_000);
        assertEquals(State.NO_MESSAGES, status.getState(1_000 + CaptureStatus.RECEIVE_TIMEOUT_MS));
    }

    @Test
    public void aProblemIsReportedUntilTheNextStart()
    {
        status.onModemMessage(1_000);
        status.onProblem(State.NO_ROOT);
        assertEquals(State.NO_ROOT, status.getState(1_001));

        status.onHelperStarted(2_000);
        assertEquals(State.STARTING, status.getState(2_001));
    }
}
