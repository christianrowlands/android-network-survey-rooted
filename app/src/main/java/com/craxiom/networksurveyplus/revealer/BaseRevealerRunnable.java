package com.craxiom.networksurveyplus.revealer;

import android.content.Context;
import android.os.SystemClock;

import com.craxiom.networksurveyplus.CaptureStatus;
import com.craxiom.networksurveyplus.util.RootUtil;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import timber.log.Timber;

/**
 * Runs a native helper as root for as long as the service needs it. The helper reads from the modem and writes to the
 * FIFO named pipe. If the helper exits early it is restarted a limited number of times.
 *
 * @since 0.7.0
 */
public abstract class BaseRevealerRunnable implements Runnable
{
    /**
     * Guards starting and killing helpers, because only one helper can use the modem at a time. A service that is
     * shutting down must not kill the helper that a newer service just started.
     */
    private static final Object HELPER_LOCK = new Object();
    private static BaseRevealerRunnable helperOwner;
    private static final long[] KILL_DELAYS_MS = {0, 500, 1_500};

    protected final Context context;
    protected final String fifoPipeName;
    private final CaptureStatus captureStatus;
    private final String executableName;

    private final CountDownLatch shutdownLatch = new CountDownLatch(1);
    private volatile boolean done = false;
    private volatile Process process;

    /**
     * @param context        The context to use when getting the native lib directory.
     * @param fifoPipeName   The name of the FIFO pipe that the helper writes to.
     * @param captureStatus  Told when the helper starts, or why it can not.
     * @param executableName The file name of the native helper.
     */
    protected BaseRevealerRunnable(Context context, String fifoPipeName, CaptureStatus captureStatus, String executableName)
    {
        this.context = context;
        this.fifoPipeName = fifoPipeName;
        this.captureStatus = captureStatus;
        this.executableName = executableName;
    }

    /**
     * @return The path of the modem device that the helper reads from.
     */
    protected abstract String getDevicePath();

    /**
     * @param executablePath The absolute path to the native helper.
     * @return The shell command, without "su", that runs the helper.
     */
    protected abstract String createHelperCommand(String executablePath);

    @Override
    public void run()
    {
        final RestartPolicy restartPolicy = new RestartPolicy();

        while (!done)
        {
            if (!isDeviceReady()) return;

            final long startTime = SystemClock.elapsedRealtime();
            runHelper();
            if (done) break;

            final long delayMs = restartPolicy.nextDelayMs(SystemClock.elapsedRealtime() - startTime);
            if (delayMs == RestartPolicy.GIVE_UP)
            {
                Timber.e("%s keeps exiting, so it will not be restarted", executableName);
                captureStatus.onProblem(CaptureStatus.State.FAILED);
                break;
            }

            Timber.w("%s exited, restarting it in %d ms", executableName, delayMs);
            if (!waitUnlessShutdown(delayMs)) break;
        }

        killOwnHelper();
    }

    /**
     * Tell this runnable that it needs to wrap up its work and shutdown. This method does not block. The thread that is
     * in {@link #run()} kills the root process after this method returns.
     */
    public void shutdown()
    {
        done = true;
        shutdownLatch.countDown();

        final Process currentProcess = process;
        if (currentProcess != null) currentProcess.destroy();
    }

    private boolean isDeviceReady()
    {
        final RootUtil.DeviceAccess access = RootUtil.checkDeviceAccess(getDevicePath());
        if (access == RootUtil.DeviceAccess.READY) return true;

        Timber.e("Can't read from the modem at %s: %s", getDevicePath(), access);
        captureStatus.onProblem(access == RootUtil.DeviceAccess.NO_ROOT ? CaptureStatus.State.NO_ROOT : CaptureStatus.State.NO_DEVICE);
        return false;
    }

    /**
     * Starts the helper and blocks until it exits.
     */
    private void runHelper()
    {
        final String executablePath = context.getApplicationInfo().nativeLibraryDir + "/" + executableName;

        try
        {
            final Process helperProcess;
            synchronized (HELPER_LOCK)
            {
                if (done) return;

                helperOwner = this;
                RootUtil.killProcesses(executableName);

                helperProcess = new ProcessBuilder("su", "-c", "exec " + createHelperCommand(executablePath))
                        .redirectErrorStream(true)
                        .start();
                process = helperProcess;
                captureStatus.onHelperStarted(SystemClock.elapsedRealtime());
            }

            // The shutdown could have happened before the process was assigned
            if (done) helperProcess.destroy();

            logOutput(helperProcess);
            Timber.i("%s exited with value %d", executableName, helperProcess.waitFor());
        } catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
            done = true;
        } catch (IOException e)
        {
            if (!done) Timber.e(e, "Could not run %s", executableName);
        } finally
        {
            process = null;
        }
    }

    /**
     * Logs each line as it arrives. The output has to be read continuously, otherwise the helper blocks once the pipe
     * is full.
     */
    private void logOutput(Process helperProcess) throws IOException
    {
        try (BufferedReader reader = new BufferedReader(new InputStreamReader(helperProcess.getInputStream())))
        {
            String line;
            while ((line = reader.readLine()) != null) Timber.d("%s: %s", executableName, line);
        } catch (IOException e)
        {
            // Destroying the process closes the stream, which is expected during a shutdown
            if (!done) throw e;
        }
    }

    /**
     * @return True if the full delay passed, or false if this runnable was shut down.
     */
    private boolean waitUnlessShutdown(long delayMs)
    {
        try
        {
            return !shutdownLatch.await(delayMs, TimeUnit.MILLISECONDS);
        } catch (InterruptedException e)
        {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /**
     * Destroying the "su" client does not stop the root process it started, so it has to be killed separately. If the
     * shutdown came right after the start, the root process might not exist yet, so this checks more than once.
     */
    private void killOwnHelper()
    {
        for (long delayMs : KILL_DELAYS_MS)
        {
            SystemClock.sleep(delayMs);

            // The lock is not held while waiting so that a newer service can start its own helper
            synchronized (HELPER_LOCK)
            {
                if (helperOwner != this) return;

                RootUtil.killProcesses(executableName);
            }
        }

        synchronized (HELPER_LOCK)
        {
            if (helperOwner == this) helperOwner = null;
        }
    }
}
