package com.craxiom.networksurveyplus;

import android.app.Notification;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;

import androidx.core.app.NotificationCompat;

import com.craxiom.mqttlibrary.connection.ConnectionState;

/**
 * Builds the notification that is displayed while the {@link QcdmService} is running.
 *
 * @since 0.7.0
 */
final class ServiceNotification
{
    private ServiceNotification()
    {
    }

    /**
     * Creates a new {@link Notification} based on the current state of the service.
     *
     * @param context         The context to use for the resources and for opening the app from the notification.
     * @param logging         True if pcap logging is active, false if disabled.
     * @param connectionState The connection state of the MQTT broker connection.
     * @return A {@link Notification} that represents the current state of the service.
     */
    static Notification build(Context context, boolean logging, ConnectionState connectionState)
    {
        final boolean mqttConnectionActive = connectionState == ConnectionState.CONNECTED || connectionState == ConnectionState.CONNECTING;
        final CharSequence title = context.getText(R.string.network_survey_notification_title);
        final String text = getText(context, logging, mqttConnectionActive, connectionState);

        final Intent notificationIntent = new Intent(context, MainActivity.class);
        final PendingIntent pendingIntent = PendingIntent.getActivity(context, 0, notificationIntent, PendingIntent.FLAG_IMMUTABLE);

        final NotificationCompat.Builder builder = new NotificationCompat.Builder(context, Constants.NOTIFICATION_CHANNEL_ID)
                .setContentTitle(title)
                .setOngoing(true)
                .setSmallIcon(mqttConnectionActive ? R.drawable.ic_cloud_connection : (logging ? R.drawable.ic_logging_thick : R.drawable.ic_plus))
                .setContentIntent(pendingIntent)
                .setTicker(title)
                .setContentText(text)
                .setStyle(new NotificationCompat.BigTextStyle().bigText(text));

        if (connectionState == ConnectionState.CONNECTING)
        {
            builder.setColor(context.getResources().getColor(R.color.connectionStatusConnecting, null));
            builder.setColorized(true);
        }

        return builder.build();
    }

    private static String getText(Context context, boolean logging, boolean mqttConnectionActive, ConnectionState connectionState)
    {
        String text = "";

        if (logging)
        {
            text = String.valueOf(context.getText(R.string.logging_notification_text)) + (mqttConnectionActive ? context.getText(R.string.and) : "");
        }

        switch (connectionState)
        {
            case CONNECTED:
                text += context.getText(R.string.mqtt_connection_notification_text);
                break;
            case CONNECTING:
                text += context.getText(R.string.mqtt_reconnecting_notification_text);
                break;
            default:
        }

        return text;
    }
}
