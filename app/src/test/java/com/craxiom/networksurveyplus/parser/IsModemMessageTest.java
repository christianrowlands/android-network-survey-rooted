package com.craxiom.networksurveyplus.parser;

import org.junit.Test;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class IsModemMessageTest
{
    @Test
    public void shannonAnswersAreNotModemMessages()
    {
        final ShannonFrameParser parser = new ShannonFrameParser();
        final byte[] frame = new byte[16];

        frame[9] = 0x00;
        assertFalse(parser.isModemMessage(frame));
        frame[9] = 0x20; // The answer for the second SIM
        assertFalse(parser.isModemMessage(frame));
        frame[9] = 0x22; // LTE on the second SIM
        assertTrue(parser.isModemMessage(frame));
    }

    @Test
    public void qualcommAnswersAreNotModemMessages()
    {
        final QcdmFrameParser parser = new QcdmFrameParser();

        assertTrue(parser.isModemMessage(new byte[]{0x10, 0, 0, 0}));
        assertFalse(parser.isModemMessage(new byte[]{0x73, 0, 0, 0}));
        assertTrue(parser.isModemMessage(new byte[]{(byte) 0x98, 1, 0, 0, 1, 0, 0, 0, 0x10, 0, 0, 0}));
        assertFalse(parser.isModemMessage(new byte[]{(byte) 0x98, 1, 0, 0, 1, 0, 0, 0, 0x73, 0, 0, 0}));
    }
}
