package com.craxiom.networksurveyplus;

import com.craxiom.networksurveyplus.messages.DiagRevealerMessage;
import com.craxiom.networksurveyplus.parser.FrameParser;
import com.craxiom.networksurveyplus.processor.MessageProcessor;

import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

import java.io.File;
import java.io.FileOutputStream;
import java.lang.reflect.Proxy;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;

/**
 * Tests the FIFO reader against a real named pipe.
 */
public class FifoReadRunnableTest
{
    @Rule
    public final TemporaryFolder temporaryFolder = new TemporaryFolder();

    private final BlockingQueue<byte[]> frames = new LinkedBlockingQueue<>();
    private File fifo;
    private FifoReadRunnable reader;
    private Thread readerThread;

    @Before
    public void startReader() throws Exception
    {
        fifo = new File(temporaryFolder.getRoot(), "fifo");
        assertEquals(0, new ProcessBuilder("mkfifo", fifo.getPath()).start().waitFor());

        final MessageProcessor processor = (MessageProcessor) Proxy.newProxyInstance(getClass().getClassLoader(),
                new Class<?>[]{MessageProcessor.class}, (proxy, method, args) -> {
                    if (method.getName().equals("onFrame")) frames.add((byte[]) args[0]);
                    return null;
                });

        reader = new FifoReadRunnable(fifo.getPath(), new WholePayloadParser(), processor, new CaptureStatus(0));
        readerThread = new Thread(reader);
        readerThread.setDaemon(true);
        readerThread.start();
    }

    @Test(timeout = 20_000)
    public void keepsReadingAfterTheHelperRestarts() throws Exception
    {
        for (byte run = 1; run <= 3; run++)
        {
            final byte[] payload = {run, run, run, run};
            try (FileOutputStream helper = new FileOutputStream(fifo))
            {
                helper.write(RevealerStreamTest.message(payload));
                // Exiting partway through a message must not affect the next run
                helper.write(new byte[]{1, 0, 50});
            }
            assertArrayEquals(payload, frames.poll(5, TimeUnit.SECONDS));
        }

        assertStops();
    }

    @Test(timeout = 20_000)
    public void stopsWhenNoHelperEverStarted() throws Exception
    {
        Thread.sleep(200);
        assertStops();
    }

    @Test(timeout = 20_000)
    public void stopsRightAfterStarting() throws Exception
    {
        assertStops();
    }

    private void assertStops() throws InterruptedException
    {
        reader.shutdown();
        readerThread.join(5_000);
        assertFalse(readerThread.isAlive());
    }

    private static class WholePayloadParser implements FrameParser
    {
        @Override
        public List<byte[]> extractFrames(DiagRevealerMessage message)
        {
            return Collections.singletonList(message.payload);
        }

        @Override
        public boolean validateFrame(byte[] frame)
        {
            return true;
        }

        @Override
        public boolean isModemMessage(byte[] frame)
        {
            return true;
        }
    }
}
