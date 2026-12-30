package com.craxiom.networksurveyplus;

import com.craxiom.networksurveyplus.messages.DiagRevealerMessage;
import com.craxiom.networksurveyplus.util.ParserUtils;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.EOFException;
import java.io.IOException;
import java.io.InputStream;
import java.io.SequenceInputStream;
import java.util.Arrays;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertThrows;

/**
 * Tests that messages from the native helpers survive however the pipe happens to split them.
 */
public class RevealerStreamTest
{
    private static final byte[] FIRST = payload(40, 1);
    private static final byte[] SECOND = payload(300, 2);

    @Test
    public void splitAtEveryByte() throws IOException
    {
        final byte[] stream = concat(message(FIRST), message(SECOND));

        for (int split = 0; split <= stream.length; split++)
        {
            // A SequenceInputStream returns a short read at the boundary, which is what a pipe does
            final InputStream inputStream = new SequenceInputStream(
                    new ByteArrayInputStream(stream, 0, split),
                    new ByteArrayInputStream(stream, split, stream.length - split));

            assertPayload(FIRST, ParserUtils.getNextDiagRevealerMessage(inputStream));
            assertPayload(SECOND, ParserUtils.getNextDiagRevealerMessage(inputStream));
            assertThrows(EOFException.class, () -> ParserUtils.getNextDiagRevealerMessage(inputStream));
        }
    }

    @Test
    public void truncatedStreamEndsInsteadOfReturningNull()
    {
        final byte[] stream = message(FIRST);

        for (int length = 0; length < stream.length; length++)
        {
            final InputStream inputStream = new ByteArrayInputStream(stream, 0, length);
            assertThrows(EOFException.class, () -> ParserUtils.getNextDiagRevealerMessage(inputStream));
        }
    }

    @Test
    public void malformedMessageDoesNotEndTheStream() throws IOException
    {
        // Too short to hold a timestamp and a payload
        final byte[] tooShort = {1, 0, 2, 0, 0, 0};
        final InputStream inputStream = new ByteArrayInputStream(concat(tooShort, message(FIRST)));

        assertNull(ParserUtils.getNextDiagRevealerMessage(inputStream));
        assertPayload(FIRST, ParserUtils.getNextDiagRevealerMessage(inputStream));
    }

    @Test
    public void lengthOver32KbIsNotNegative() throws IOException
    {
        final byte[] large = payload(40_000, 3);

        assertPayload(large, ParserUtils.getNextDiagRevealerMessage(new ByteArrayInputStream(message(large))));
    }

    private static void assertPayload(byte[] expected, DiagRevealerMessage actual)
    {
        assertNotNull(actual);
        assertArrayEquals(expected, actual.payload);
    }

    private static byte[] payload(int length, int value)
    {
        final byte[] payload = new byte[length];
        Arrays.fill(payload, (byte) value);
        return payload;
    }

    /**
     * Wraps the payload in the header and timestamp that the native helpers add.
     */
    static byte[] message(byte[] payload)
    {
        final int length = payload.length + 8;
        return concat(new byte[]{1, 0, (byte) length, (byte) (length >> 8), 0, 0, 0, 0, 0, 0, 0, 0}, payload);
    }

    private static byte[] concat(byte[] first, byte[] second)
    {
        final ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
        outputStream.write(first, 0, first.length);
        outputStream.write(second, 0, second.length);
        return outputStream.toByteArray();
    }
}
