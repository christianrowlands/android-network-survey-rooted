package com.craxiom.networksurveyplus.vendor;

import android.content.Context;

import com.craxiom.networksurveyplus.CaptureStatus;
import com.craxiom.networksurveyplus.Constants;
import com.craxiom.networksurveyplus.GpsListener;
import com.craxiom.networksurveyplus.parser.FrameParser;
import com.craxiom.networksurveyplus.parser.ShannonFrameParser;
import com.craxiom.networksurveyplus.processor.MessageProcessor;
import com.craxiom.networksurveyplus.processor.ShannonMessageProcessor;
import com.craxiom.networksurveyplus.revealer.BaseRevealerRunnable;
import com.craxiom.networksurveyplus.revealer.ShannonRevealerRunnable;

/**
 * Samsung Shannon modem vendor implementation.
 * Used by Samsung Galaxy S6+ devices and Google Pixel 6+ devices.
 * Uses the /dev/umts_dm0 device and the shannon_revealer binary.
 */
public class ShannonModemVendor extends BaseModemVendor
{
    @Override
    public String getName()
    {
        return "Samsung Shannon";
    }

    @Override
    public String getShortName()
    {
        return "shannon";
    }

    @Override
    public String[] getDevicePaths()
    {
        return new String[]{Constants.SHANNON_DEVICE_PATH};
    }

    @Override
    public BaseRevealerRunnable createDaemonLauncher(Context context, String fifoPath, CaptureStatus captureStatus)
    {
        return new ShannonRevealerRunnable(context, fifoPath, captureStatus);
    }

    @Override
    public FrameParser createFrameParser()
    {
        return new ShannonFrameParser();
    }

    @Override
    public MessageProcessor createMessageProcessor(GpsListener gpsListener)
    {
        return new ShannonMessageProcessor(gpsListener);
    }

    @Override
    public int getMinSdkVersion()
    {
        return 26;  // Android 8.0+
    }
}
