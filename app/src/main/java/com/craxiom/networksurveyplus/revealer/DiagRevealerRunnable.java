package com.craxiom.networksurveyplus.revealer;

import android.content.Context;

import com.craxiom.networksurveyplus.CaptureStatus;
import com.craxiom.networksurveyplus.Constants;
import com.craxiom.networksurveyplus.R;

/**
 * Runs the diag_revealer native helper so that QCDM output from the /dev/diag device is written to the FIFO named pipe.
 * <p>
 * The diag_revealer application write a custom format header before each QCDM message. See
 * {@link com.craxiom.networksurveyplus.messages.DiagRevealerMessageHeader} and
 * {@link com.craxiom.networksurveyplus.messages.DiagRevealerMessage} for more details.
 *
 * @since 0.1.0
 */
public class DiagRevealerRunnable extends BaseRevealerRunnable
{
    /**
     * @param context      The context to use when getting the native lib directory.
     * @param fifoPipeName The name of the FIFO pipe to write the QCDM output to.
     * @param captureStatus Told when the helper starts, or why it can not.
     */
    public DiagRevealerRunnable(Context context, String fifoPipeName, CaptureStatus captureStatus)
    {
        super(context, fifoPipeName, captureStatus, Constants.LIB_DIAG_REVEALER_NAME);
    }

    @Override
    protected String getDevicePath()
    {
        return Constants.QUALCOMM_DEVICE_PATH;
    }

    @Override
    protected String createHelperCommand(String executablePath)
    {
        final String configFile = context.getFilesDir() + "/" + context.getResources().getResourceEntryName(R.raw.ns_plus_diag);
        return executablePath + " " + configFile + " " + fifoPipeName;
    }
}
