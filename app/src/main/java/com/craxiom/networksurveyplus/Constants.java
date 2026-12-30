package com.craxiom.networksurveyplus;

public class Constants
{
    private Constants()
    {
    }

    /**
     * Versions before 0.7.0 created "diag_revealer_fifo" as root. SELinux does not let this app write to that pipe or
     * delete it, so don't reuse the name.
     */
    public static final String FIFO_PIPE = "revealer_fifo";
    public static final String DIAG_REVEALER_NAME = "libdiag_revealer";
    public static final String LIB_DIAG_REVEALER_NAME = DIAG_REVEALER_NAME + ".so";

    public static final String QUALCOMM_DEVICE_PATH = "/dev/diag";

    // Shannon revealer constants
    public static final String SHANNON_REVEALER_NAME = "libshannon_revealer";
    public static final String LIB_SHANNON_REVEALER_NAME = SHANNON_REVEALER_NAME + ".so";
    public static final String SHANNON_DEVICE_PATH = "/dev/umts_dm0";

    public static final String NOTIFICATION_CHANNEL_ID = "network_survey_plus_notification";
    public static final int LOGGING_NOTIFICATION_ID = 1;

    public static final String PCAP_FILE_NAME_PREFIX = "nsp-";

    /**
     * The key for the Intent extra that indicates the {@link QcdmService} is being started at boot.
     */
    public static final String EXTRA_STARTED_AT_BOOT = "com.craxiom.networksurveyplus.extra.STARTED_AT_BOOT";

    /**
     * The key for the Intent extra that asks the {@link QcdmService} to stop unless something still needs it.
     */
    public static final String EXTRA_STOP_IF_UNUSED = "com.craxiom.networksurveyplus.extra.STOP_IF_UNUSED";

    public static final int DEFAULT_LOG_ROLLOVER_SIZE_MB = 5;

    // Preferences
    public static final String PROPERTY_MDM_OVERRIDE_KEY = "mdm_override";
    public static final String PROPERTY_LOCATION_REFRESH_RATE_MS = "location_refresh_rate_ms";
    // the following need to match the keys of preference items within network_survey_settings.xml
    // or more specifically in strings.xml
    public static final String PROPERTY_AUTO_START_PCAP_LOGGING = "auto_start_logging";
    public static final String PROPERTY_LOG_ROLLOVER_SIZE_MB = "log_rollover_size";

    // The following key is used in the app_restrictions.xml file and in the app's shared preferences
    public static final String PROPERTY_MQTT_START_ON_BOOT = "mqtt_start_on_boot";
    public static final String PROPERTY_MQTT_CONNECTION_CONFIG_CATEGORY = "mqtt_connection_config";
}
