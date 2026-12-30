package com.craxiom.networksurveyplus.revealer;

import android.content.Context;

import com.craxiom.networksurveyplus.CaptureStatus;
import com.craxiom.networksurveyplus.Constants;
import com.craxiom.networksurveyplus.FifoReadRunnable;

/**
 * Runs the shannon_revealer native helper so that Samsung Shannon modem diagnostic output from the /dev/umts_dm0 device
 * is written to the FIFO named pipe.
 * <p>
 * The helper writes the same header before each message as the diag_revealer helper, which allows the existing
 * {@link FifoReadRunnable} to read the messages. See
 * {@link com.craxiom.networksurveyplus.messages.DiagRevealerMessageHeader} and
 * {@link com.craxiom.networksurveyplus.messages.DiagRevealerMessage} for more details.
 */
public class ShannonRevealerRunnable extends BaseRevealerRunnable
{
    /**
     * @param context      The context to use when getting the native lib directory.
     * @param fifoPipeName The name of the FIFO pipe to write the Shannon diagnostic output to.
     * @param captureStatus Told when the helper starts, or why it can not.
     */
    public ShannonRevealerRunnable(Context context, String fifoPipeName, CaptureStatus captureStatus)
    {
        super(context, fifoPipeName, captureStatus, Constants.LIB_SHANNON_REVEALER_NAME);
    }

    @Override
    protected String getDevicePath()
    {
        return Constants.SHANNON_DEVICE_PATH;
    }

    @Override
    protected String createHelperCommand(String executablePath)
    {
        // The first argument is a config file, which the helper requires but does not use
        return executablePath + " /dev/null " + fifoPipeName + " " + Constants.SHANNON_DEVICE_PATH;
    }
}
