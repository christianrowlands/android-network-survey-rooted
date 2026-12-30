/* dm_daemon.h
 * Pauses the vendor service that reads the same diagnostic port as shannon_revealer.
 */
#ifndef DM_DAEMON_H
#define DM_DAEMON_H

/* Stops the service if it is running. The port gives each message to only one reader, so while the service runs it
 * takes most of the messages. Does nothing on devices that don't have the service. */
void dm_daemon_pause(void);

/* Starts the service again if dm_daemon_pause stopped it, including a pause by an earlier process that was killed. */
void dm_daemon_restore(void);

#endif
