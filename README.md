# Network Survey Plus Android App

[![IzzyOnDroid](https://img.shields.io/endpoint?url=https://apt.izzysoft.de/fdroid/api/v1/shield/com.craxiom.networksurveyplus&label=IzzyOnDroid)](https://apt.izzysoft.de/packages/com.craxiom.networksurveyplus)
[![License](https://img.shields.io/badge/license-Apache%202-green.svg?style=flat)](https://github.com/christianrowlands/android-network-survey-rooted/blob/develop/LICENSE)

[<img src="https://gitlab.com/IzzyOnDroid/repo/-/raw/master/assets/IzzyOnDroidButtonGreyBorder_nofont.png" height="80" alt="Get it on IzzyOnDroid">](https://apt.izzysoft.de/packages/com.craxiom.networksurveyplus)

## What is it?

Network Survey+ is the Rooted version of the [Network Survey Android App](https://github.com/christianrowlands/android-network-survey).


## Why?

Why do we need a rooted version of the Network Survey Android app? Well, the unrooted version can only get
access to a limited set of cellular details. With root access on certain devices with the right Qualcomm
chipset, this app can get access to detailed cellular network messages via Qualcomm Diagnostic Monitor (QCDM).

This app logs several messages coming from QCDM to a pcap file for follow on processing.


## Supported Devices

In theory, any Android device with a Qualcomm chip should work, but it seems that only certain devices work as expected.
The following is a list of devices that have been confirmed to work with this Network Survey+ app.

| Device        | Comments      |
| ------------- | ------------- |
| Nexus 5X      | Android 8.1   |
| Pixel 3a      |               |
| Xiaomi 9T     | Android 11    |

#### Experimental: Samsung Shannon modems (Pixel 6 and newer)

Version 0.6.0 includes experimental support for the Samsung Shannon modem found in the Pixel 6 and newer. This support
is not reliable yet. In testing, the modem only sent diagnostic messages after another app (such as Network Signal Guru)
had first been used to initialize the modem's diagnostic logging.

#### Google Play vs GitHub / IzzyOnDroid builds

The Google Play build does not support starting at boot, so it does not request the background location permission.
The GitHub and IzzyOnDroid builds support starting pcap logging or the MQTT connection when the phone boots.
The Google Play build includes Firebase Crashlytics and Analytics for crash reports and basic usage stats. The GitHub and
IzzyOnDroid builds do not include Firebase or any other tracking libraries.

To build the Google Play version with Firebase, place a `google-services.json` file in the `app` directory. Without that file,
or for debug builds, the Firebase Gradle plugins are not applied.


## Build and development instructions
#### Basic Instructions

To build and install the project follow the steps below:

    1) Clone the repo.
    2) Open Android Studio, and then open the root directory of the cloned repo.
    3) Connect an Android Phone (make sure debugging is enabled on the device).
    4) Install and run the app by clicking the "Play" button in Android Studio.

#### Detailed Instructions

This app included a native application written in C (called Diag Revealer) that is used to initialize the /dev/diag 
QCDM device on the phone, and stream the output from the /dev/diag device to the a FIFO named pipe. The Java portion of 
this app reads from that FIFO queue and consumes the QCDM messages.

The Diag Revealer application source code was pulled from the MobileInsight Android app source code.

Phones with a Samsung Shannon modem (such as the Pixel 6) use a second native application, Shannon Revealer 
(`app/jni/shannon_revealer.c`), which reads from `/dev/umts_dm0` instead. Gradle compiles it with CMake as part of the 
normal build, so the only requirement is to have the NDK and CMake versions from `app/build.gradle` installed (the 
Android Gradle Plugin installs them automatically if the SDK licenses are accepted).

The Diag Revealer source is also compiled during the build to make sure that it still builds, but the app ships the 
binary that is included in this repo at `app/libs/arm64-v8a/libdiag_revealer.so`. If you change `app/jni/diag_revealer.c`, 
that file needs to be replaced with a new build.

The reason the files have the `.so` extension is that Android only unpacks a native application if it looks like a 
shared library instead of just a regular executable.


### Prerequisites

Install Android Studio to work on this code.


## Related Projects

This project is not alone in trying to leverage QCDM to get access to low level cellular messages. Following
are a list of other projects that might be of interest to you.
 * [QCSuper](https://github.com/P1sec/QCSuper)
 * [SnoopSnitch](https://opensource.srlabs.de/projects/snoopsnitch)
 * [Mobile Sentinel](https://github.com/RUB-SysSec/mobile_sentinel)
 * [MobileInsight](https://github.com/mobile-insight/mobileinsight-mobile)


## Changelog

##### [0.6.0](https://github.com/christianrowlands/android-network-survey-rooted/releases/tag/v0.6.0) - 2026-10-14
 * Updated to target Android 16 (API 36).
 * Fixed a crash on Android 14 and newer when the app was opened before the location permission was granted.
 * Request the notification permission on Android 13 and newer so the service notification is shown.
 * The storage permission is now only requested on Android 10 and lower (it is not needed on newer versions).
 * Fixed location updates not starting until the app was restarted after granting the location permission.
 * Stopped processing modem messages when pcap logging and MQTT streaming are both off.
 * Added parsing of the LTE MIB message.
 * Added support for the Xiaomi 9T on Android 11.
 * Added experimental support for Samsung Shannon modems (Pixel 6 and newer).
 * Removed the Google dependency info block from the APK.
 * The Google Play build no longer supports starting at boot, and no longer requests the background location permission.
 * The Google Play build includes Firebase Crashlytics and Analytics. The GitHub and IzzyOnDroid builds do not.

##### [0.5.0](https://github.com/christianrowlands/android-network-survey-rooted/releases/tag/v0.5.0) - 2021-09-11
 * MQTT streaming now sends the entire pcap record in the JSON message.
 * Switched to send the MQTT messages to the `cellular_ota_message` topic.
 * Added support for streaming UMTS and GSM messages over MQTT.

##### [0.4.0](https://github.com/christianrowlands/android-network-survey-rooted/releases/tag/v0.4.0) - 2021-08-04
 * Added support for logging GSM RR Signaling messages to pcap records.
 * Added the version number to the home screen.

##### [0.3.0](https://github.com/christianrowlands/android-network-survey-rooted/releases/tag/v0.3.0) - 2021-07-12
 * Added support for logging UMTS NAS and WCDMA RRC messages to pcap records.

##### [0.2.0](https://github.com/christianrowlands/android-network-survey-rooted/releases/tag/v0.2.0) - 2021-01-29
 * Added support for streaming LTE OTA messages over an MQTT connection.
 * LTE NAS messages are now logged to the pcap file and streamed over MQTT.

##### [0.1.2](https://github.com/christianrowlands/android-network-survey-rooted/releases/tag/v0.1.2) - 2020-11-02
 * Fixed a bug where the diag_revealer.so file was not being unpacked.

##### [0.1.0](https://github.com/christianrowlands/android-network-survey-rooted/releases/tag/v0.1.0) - 2020-10-28
 * Initial Release of Network Survey Plus.


## Contact

* **Christian Rowlands** - [Craxiom](https://github.com/christianrowlands)
