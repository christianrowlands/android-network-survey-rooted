/* dm_daemon.c
 * Pauses the vendor service that reads the same diagnostic port as shannon_revealer.
 */
#include "dm_daemon.h"

#include <string.h>
#include <sys/system_properties.h>
#include <unistd.h>

#include <android/log.h>
#define LOG_TAG    "shannon_revealer"
#define LOGW(...)  __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGI(...)  __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

#define SERVICE_NAME "DM-daemon"
#define SERVICE_STATE_PROPERTY "init.svc." SERVICE_NAME

/* Records that the service has to be started again. A property survives this process being killed, and is cleared by a
 * reboot, which also starts the service. */
#define PAUSED_PROPERTY "debug.nsplus.dm_paused"

#define STOP_CHECK_INTERVAL_US 50000
#define STOP_CHECKS 40

static int
property_equals(const char *name, const char *expected)
{
    char value[PROP_VALUE_MAX] = "";
    __system_property_get(name, value);
    return strcmp(value, expected) == 0;
}

void
dm_daemon_pause(void)
{
    if (!property_equals(SERVICE_STATE_PROPERTY, "running")) return;

    // Set the marker first, so that the service is restored even if this process is killed right after stopping it
    if (__system_property_set(PAUSED_PROPERTY, "1") != 0) {
        LOGW("Could not record that %s is paused, so leaving it running", SERVICE_NAME);
        return;
    }
    __system_property_set("ctl.stop", SERVICE_NAME);

    for (int i = 0; i < STOP_CHECKS; i++) {
        if (property_equals(SERVICE_STATE_PROPERTY, "stopped")) {
            LOGI("Paused %s", SERVICE_NAME);
            return;
        }
        usleep(STOP_CHECK_INTERVAL_US);
    }
    LOGW("%s did not stop, so messages will be missing", SERVICE_NAME);
}

void
dm_daemon_restore(void)
{
    if (!property_equals(PAUSED_PROPERTY, "1")) return;

    if (__system_property_set("ctl.start", SERVICE_NAME) != 0) {
        LOGW("Could not restore %s", SERVICE_NAME);
        return;
    }
    __system_property_set(PAUSED_PROPERTY, "0");
    LOGI("Restored %s", SERVICE_NAME);
}
