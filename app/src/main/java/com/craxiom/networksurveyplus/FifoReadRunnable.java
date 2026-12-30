package com.craxiom.networksurveyplus;

import com.craxiom.networksurveyplus.messages.DiagRevealerMessage;
import com.craxiom.networksurveyplus.parser.FrameParser;
import com.craxiom.networksurveyplus.processor.MessageProcessor;
import com.craxiom.networksurveyplus.util.ParserUtils;

import android.os.SystemClock;

import java.io.BufferedInputStream;
import java.io.EOFException;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileNotFoundException;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import timber.log.Timber;

/**
 * A runnable that handles reading from the FIFO queue that the revealer daemon writes to.
 * This runnable handles reading from the queue, stripping off the revealer added headers,
 * and then passing off the bytes to a processor so that the modem messages can be processed.
 *
 * @since 0.1.0
 */
public class FifoReadRunnable implements Runnable
{
    private static final int UNBLOCK_ATTEMPTS = 20;
    private static final long UNBLOCK_INTERVAL_MS = 100;

    private final String fifoPipeName;
    private final FrameParser frameParser;
    private final MessageProcessor messageProcessor;
    private final CaptureStatus captureStatus;

    private final CountDownLatch finishedLatch = new CountDownLatch(1);
    private volatile boolean done = false;

    /**
     * Constructs this runnable object so that it can read from the FIFO queue.
     *
     * @param fifoPipeName     The absolute path to the FIFO named pipe file.
     * @param frameParser      The frame parser that will extract frames from revealer messages.
     * @param messageProcessor The message processor that will convert frames to PCAP messages.
     * @param captureStatus    Told about each message that arrives from the modem.
     */
    public FifoReadRunnable(String fifoPipeName, FrameParser frameParser, MessageProcessor messageProcessor, CaptureStatus captureStatus)
    {
        this.fifoPipeName = fifoPipeName;
        this.frameParser = frameParser;
        this.messageProcessor = messageProcessor;
        this.captureStatus = captureStatus;
    }

    @Override
    public void run()
    {
        try
        {
            // The end of the stream means the revealer exited, so wait for it to be restarted
            while (!done && readUntilRevealerExits()) Timber.i("The revealer closed the FIFO");
        } finally
        {
            finishedLatch.countDown();
        }
    }

    /**
     * Tell this runnable that it needs to wrap up its work and shutdown. This method does not block.
     */
    public void shutdown()
    {
        done = true;

        final Thread unblockThread = new Thread(this::unblockReader, "FifoUnblock");
        unblockThread.setDaemon(true);
        unblockThread.start();
    }

    /**
     * Opens the FIFO, which blocks until a revealer opens the other end, and then processes messages until the revealer
     * closes it.
     *
     * @return True if reading can be tried again, or false if the FIFO can't be used.
     */
    private boolean readUntilRevealerExits()
    {
        Timber.i("Waiting for a revealer to open the FIFO");

        try (final FileInputStream fileInputStream = new FileInputStream(fifoPipeName);
             final BufferedInputStream bufferedInputStream = new BufferedInputStream(fileInputStream))
        {
            while (!done)
            {
                notifyMessageProcessor(ParserUtils.getNextDiagRevealerMessage(bufferedInputStream));
            }
        } catch (EOFException e)
        {
            return true;
        } catch (FileNotFoundException e)
        {
            Timber.e(e, "Could not open the named pipe %s", fifoPipeName);
        } catch (IOException e)
        {
            Timber.e(e, "An IO error occurred when reading from the diag pipe");
        } catch (Exception e)
        {
            Timber.e(e, "Caught an unexpected exception when trying to read from the FIFO diag revealer queue");
        }

        return false;
    }

    /**
     * Opening a FIFO for reading blocks until something opens it for writing. If no revealer is running, the reader
     * would wait forever and then take messages away from the next reader. Briefly opening the FIFO here releases it.
     * This is repeated because the reader might not have reached the open call yet.
     */
    private void unblockReader()
    {
        try
        {
            for (int i = 0; i < UNBLOCK_ATTEMPTS && !finishedLatch.await(UNBLOCK_INTERVAL_MS, TimeUnit.MILLISECONDS); i++)
            {
                if (!new File(fifoPipeName).exists()) return;

                // Opening for reading and writing never blocks, unlike opening for writing only
                new RandomAccessFile(fifoPipeName, "rw").close();
            }
        } catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
        } catch (IOException e)
        {
            Timber.w(e, "Could not unblock the FIFO reader");
        }
    }

    /**
     * If the provided message is not null, the message is processed through the frame parser
     * and then passed to the message processor.
     * <p>
     * Any exceptions that occur during the processing of the message are trapped here.
     *
     * @param message The message to pass along.
     */
    private void notifyMessageProcessor(DiagRevealerMessage message)
    {
        // The messages that mark the start or end of a log file have no payload
        if (message == null || message.payload == null)
        {
            return;
        }

        try
        {
            // Extract frames from the revealer message
            List<byte[]> frames = frameParser.extractFrames(message);

            // Process each validated frame
            for (byte[] frame : frames)
            {
                if (frameParser.validateFrame(frame))
                {
                    if (frameParser.isModemMessage(frame)) captureStatus.onModemMessage(SystemClock.elapsedRealtime());
                    messageProcessor.onFrame(frame);
                } else
                {
                    Timber.w("Frame validation failed, skipping frame");
                }
            }
        } catch (Throwable e)
        {
            Timber.e(e, "Could not process revealer message through frame parser and message processor");
        }
    }
}
