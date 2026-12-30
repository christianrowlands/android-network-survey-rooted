package com.craxiom.networksurveyplus.ui.home;

import android.location.Location;

import androidx.lifecycle.LiveData;
import androidx.lifecycle.MutableLiveData;
import androidx.lifecycle.ViewModel;

import com.craxiom.networksurveyplus.CaptureStatus;
import com.craxiom.networksurveyplus.IServiceStatusListener;
import com.craxiom.networksurveyplus.ServiceStatusMessage;

import timber.log.Timber;

/**
 * View model for notifying the {@link HomeFragment} of any service message data updates, i.e.
 * location updates as well as record count updates.
 */
public class HomeViewModel extends ViewModel implements IServiceStatusListener
{
    private final MutableLiveData<Location> location = new MutableLiveData<>();
    private final MutableLiveData<Integer> recordCount = new MutableLiveData<>(0);
    private final MutableLiveData<ServiceStatusMessage.LocationProviderStatus> providerStatus = new MutableLiveData<>();
    private final MutableLiveData<CaptureStatus.State> captureState = new MutableLiveData<>();
    private final MutableLiveData<String> appVersion = new MutableLiveData<>();

    public LiveData<Location> getLocation()
    {
        return location;
    }

    public LiveData<CaptureStatus.State> getCaptureState()
    {
        return captureState;
    }

    public LiveData<Integer> getRecordCount()
    {
        return recordCount;
    }

    public MutableLiveData<ServiceStatusMessage.LocationProviderStatus> getProviderStatus()
    {
        return providerStatus;
    }

    @Override
    public void onServiceStatusMessage(ServiceStatusMessage serviceMessage)
    {
        switch (serviceMessage.what)
        {
            case ServiceStatusMessage.SERVICE_LOCATION_MESSAGE:
                location.postValue((Location) serviceMessage.data);
                break;

            case ServiceStatusMessage.SERVICE_RECORD_LOGGED_MESSAGE:
                recordCount.postValue((Integer) serviceMessage.data);
                break;

            case ServiceStatusMessage.SERVICE_GPS_LOCATION_PROVIDER_STATUS:
                providerStatus.postValue((ServiceStatusMessage.LocationProviderStatus) serviceMessage.data);
                break;

            case ServiceStatusMessage.SERVICE_CAPTURE_STATE:
                captureState.postValue((CaptureStatus.State) serviceMessage.data);
                break;

            default:
                Timber.e("Unrecognized service message type: %s", serviceMessage.what);
                break;
        }
    }

    public LiveData<String> getAppVersion()
    {
        return appVersion;
    }

    public void setAppVersion(String version)
    {
        appVersion.postValue(version);
    }
}