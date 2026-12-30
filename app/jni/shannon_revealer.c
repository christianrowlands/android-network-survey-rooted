/* shannon_revealer.c
 * Read diagnostic messages from Samsung Shannon modem devices (/dev/umts_dm0).
 * Messages are output using a Linux FIFO pipe in DiagRevealer format.
 *
 * Based on: diag_revealer.c by Jiayao Li, Yuanjie Li, Haotian Deng
 * Protocol: Samsung Shannon Diagnostic Monitor (SDM)
 */

/* This program writes to FIFO using the DiagRevealer packet format:
 *    type: 2-byte integer. Can be one of the following values:
 *      1: LOG
 *      2: START_LOG_FILE, indicating the creation of a new log file.
 *      3: END_LOG_FILE, indicating the end of a log file.
 *    length: 2-byte integer. The total number of bytes in this packet
 *      (excluding the type field).
 * If "type" is LOG, there are two other fields:
 *    timestamp: 8-byte double float number. A POSIX timestamp representing
 *      when this log is received from the device.
 *    payload: byte stream of variable length (Shannon frame with delimiters).
 */

#include <fcntl.h>
#include <stdio.h>
#include <stdlib.h>
#include <signal.h>
#include <unistd.h>
#include <string.h>
#include <errno.h>
#include <time.h>
#include <sys/prctl.h>
#include <sys/time.h>
#include <sys/uio.h>
#include <sys/wait.h>
#include <poll.h>
#include <endian.h>

#include "dm_daemon.h"

#include <android/log.h>
#define LOG_TAG    "shannon_revealer"

#define LOGE(...)  __android_log_print(ANDROID_LOG_ERROR, LOG_TAG, __VA_ARGS__)
#define LOGW(...)  __android_log_print(ANDROID_LOG_WARN, LOG_TAG, __VA_ARGS__)
#define LOGD(...)  __android_log_print(ANDROID_LOG_DEBUG, LOG_TAG, __VA_ARGS__)
#define LOGI(...)  __android_log_print(ANDROID_LOG_INFO, LOG_TAG, __VA_ARGS__)

// Shannon protocol constants
#define SHANNON_START_MARKER 0x7F
#define SHANNON_END_MARKER 0x7E
#define SHANNON_HEADER_SIZE 14
#define SHANNON_MIN_FRAME_SIZE 16  // start + 14-byte header + end

// Buffer sizes
#define BUFFER_SIZE 65536
#define MAX_FRAME_SIZE 8192
#define FIFO_CAPACITY (1024 * 1024)

// How long to wait for the app to open its end of the FIFO
#define FIFO_OPEN_INTERVAL_US 100000
#define FIFO_OPEN_ATTEMPTS 100

// FIFO message types
#define FIFO_MSG_TYPE_LOG 1
#define FIFO_MSG_TYPE_START_LOG_FILE 2
#define FIFO_MSG_TYPE_END_LOG_FILE 3

// Shannon revealer version
#define SHANNON_REVEALER_VERSION "1.1"

// Default device path
#define DEFAULT_DEVICE_PATH "/dev/umts_dm0"

// Shannon SDM protocol constants for initialization
#define SDM_DIRECTION_DM 0xA0

// SDM control command definitions
#define CONTROL_START 0x00
#define CONTROL_STOP 0x02
#define CHANGE_UPDATE_PERIOD_REQUEST 0x06
#define COMMON_ITEM_SELECT_REQUEST 0x10
#define LTE_ITEM_SELECT_REQUEST 0x20
#define EDGE_ITEM_SELECT_REQUEST 0x30
#define HSPA_ITEM_SELECT_REQUEST 0x40
#define CDMA_ITEM_SELECT_REQUEST 0x44
#define LTE_ITEM_REFRESH_REQUEST 0x22

// The modem answers a start command that has any other key, and even reports success, but it never sends any data
static const uint8_t SESSION_KEY[] = {0x34, 0xDC, 0x12, 0xFE, 0x00, 0x00, 0x00, 0xC0};

#define COMMAND_INTERVAL_US 30000
#define START_DELAY_US 100000

#define MAX_SDM_PACKET_SIZE 256

// Read buffer for frame extraction
typedef struct {
    uint8_t data[BUFFER_SIZE];
    size_t len;     // Bytes currently in buffer
    size_t pos;     // Current read position
} ReadBuffer;

static volatile sig_atomic_t g_shutdown = 0;

static void
signal_handler(int signo)
{
    (void) signo;
    g_shutdown = 1;
}

/*
 * Get current POSIX timestamp as double
 */
static double
get_posix_timestamp(void)
{
    struct timeval tv;
    gettimeofday(&tv, NULL);
    return (double)(tv.tv_sec) + (double)(tv.tv_usec) / 1.0e6;
}

/*
 * Generate SDM packet according to Shannon protocol
 *
 * Packet structure:
 *   0x7F                         - Start marker
 *   length1 (uint16_le)          - Total packet length + 3
 *   zero (uint8)                 - Always 0
 *   length2 (uint16_le)          - Payload length + header (length1)
 *   stamp (uint16_le)            - Always 0
 *   direction (uint8)            - 0xA0 for IPC_DM_CMD
 *   group (uint8)                - Command group (0x00 for control)
 *   command (uint8)              - Command ID
 *   timestamp (uint32_le)        - Timestamp (usually 0)
 *   payload (variable)           - Command payload
 *   0x7E                         - End marker
 *
 * Returns: packet length on success, -1 on error
 */
static int
generate_sdm_packet(uint8_t *out_buf, size_t out_buf_size,
                   uint8_t direction, uint8_t group, uint8_t command,
                   const uint8_t *payload, size_t payload_len,
                   uint32_t timestamp)
{
    // Calculate packet length: 2 + 3 + 4 + payload + 2
    // = 14 bytes header + payload + start/end markers
    uint16_t pkt_len = 2 + 3 + 4 + payload_len + 2;
    uint16_t length1 = pkt_len + 3;  // Total length + 3
    uint16_t length2 = pkt_len;      // Inner length

    // Check output buffer size
    size_t total_size = 1 + length1 + 1;  // start + header+payload + end
    if (total_size > out_buf_size) {
        LOGE("SDM packet buffer too small: need %zu, have %zu", total_size, out_buf_size);
        return -1;
    }

    uint8_t *p = out_buf;

    // Start marker
    *p++ = SHANNON_START_MARKER;

    // length1 (little-endian uint16)
    *p++ = (length1 & 0xFF);
    *p++ = (length1 >> 8) & 0xFF;

    // zero byte
    *p++ = 0x00;

    // length2 (little-endian uint16)
    *p++ = (length2 & 0xFF);
    *p++ = (length2 >> 8) & 0xFF;

    // stamp (little-endian uint16)
    *p++ = 0x00;
    *p++ = 0x00;

    // direction
    *p++ = direction;

    // group
    *p++ = group;

    // command
    *p++ = command;

    // timestamp (little-endian uint32)
    *p++ = (timestamp & 0xFF);
    *p++ = (timestamp >> 8) & 0xFF;
    *p++ = (timestamp >> 16) & 0xFF;
    *p++ = (timestamp >> 24) & 0xFF;

    // payload
    if (payload_len > 0 && payload != NULL) {
        memcpy(p, payload, payload_len);
        p += payload_len;
    }

    // End marker
    *p++ = SHANNON_END_MARKER;

    return (int)(p - out_buf);
}

/*
 * Send a Shannon SDM control command
 *
 * @param fd File descriptor for /dev/umts_dm0
 * @param group Command group (typically 0x00 for control)
 * @param command Command ID
 * @param payload Command payload (can be NULL)
 * @param payload_len Payload length
 * @return 0 on success, -1 on error
 */
static int
send_control_command(int fd, uint8_t group, uint8_t command,
                    const uint8_t *payload, size_t payload_len)
{
    uint8_t pkt[MAX_SDM_PACKET_SIZE];
    int pkt_len = generate_sdm_packet(pkt, sizeof(pkt), SDM_DIRECTION_DM, group, command,
                                     payload, payload_len, 0);

    if (pkt_len < 0) {
        LOGE("Failed to generate SDM packet for command 0x%02x", command);
        return -1;
    }

    LOGD("Sending SDM command: group=0x%02x, cmd=0x%02x, len=%d", group, command, pkt_len);

    ssize_t ret = write(fd, pkt, pkt_len);
    if (ret != pkt_len) {
        LOGE("Write failed for command 0x%02x: expected %d, got %zd: %s",
             command, pkt_len, ret, strerror(errno));
        return -1;
    }

    return 0;
}

typedef struct {
    uint8_t command;
    uint8_t value;
} ItemCommand;

/*
 * Start a diagnostic session and ask for the LTE messages.
 *
 * Selections outlive a session, so everything that is not wanted has to be turned off.
 *
 * @param fd File descriptor for /dev/umts_dm0 (must be O_RDWR)
 * @return 0 on success, -1 on error. Success only means that the commands were sent.
 */
static int
start_session(int fd)
{
    static const ItemCommand commands[] = {
        {CHANGE_UPDATE_PERIOD_REQUEST, 0x05},
        {COMMON_ITEM_SELECT_REQUEST, 0x00},
        {LTE_ITEM_SELECT_REQUEST, 0x00},
        {EDGE_ITEM_SELECT_REQUEST, 0x00},
        {HSPA_ITEM_SELECT_REQUEST, 0x00},
        {CDMA_ITEM_SELECT_REQUEST, 0x00},
        {LTE_ITEM_SELECT_REQUEST, 0xFF},
        {LTE_ITEM_REFRESH_REQUEST, 0xFF},
    };

    if (send_control_command(fd, 0x00, CONTROL_START, SESSION_KEY, sizeof(SESSION_KEY)) < 0) return -1;
    usleep(START_DELAY_US);

    for (size_t i = 0; i < sizeof(commands) / sizeof(commands[0]); i++) {
        if (send_control_command(fd, 0x00, commands[i].command, &commands[i].value, 1) < 0) return -1;
        usleep(COMMAND_INTERVAL_US);
    }

    LOGI("Started the diagnostic session");
    return 0;
}

/*
 * Open Shannon modem device
 * Returns file descriptor on success, -1 on failure
 *
 * Note: Device must be opened with O_RDWR to allow writing initialization
 * commands to the modem. Read-only mode will not allow modem configuration.
 */
static int
open_shannon_device(const char *device_path)
{
    LOGI("Opening Shannon device: %s", device_path);

    // Use O_RDWR to allow writing initialization commands
    int fd = open(device_path, O_RDWR | O_NONBLOCK | O_CLOEXEC);
    if (fd < 0) {
        LOGE("Failed to open %s: %s", device_path, strerror(errno));
        return -1;
    }

    LOGI("Shannon device opened successfully (fd=%d, mode=O_RDWR|O_NONBLOCK)", fd);
    return fd;
}

/*
 * Validate Shannon frame structure
 * Returns 0 if valid, negative error code otherwise
 */
static int
validate_shannon_frame(const uint8_t *frame, size_t frame_len)
{
    if (frame_len < SHANNON_MIN_FRAME_SIZE) {
        return -1;  // Too short
    }

    if (frame[0] != SHANNON_START_MARKER) {
        return -2;  // Invalid start marker
    }

    // Parse length1 from header (bytes 1-2, little-endian)
    uint16_t length1 = frame[1] | (frame[2] << 8);

    // Frame size should be length1 + 2 (start + end markers)
    if (frame_len != length1 + 2) {
        return -3;  // Length mismatch
    }

    // Check end marker
    if (frame[frame_len - 1] != SHANNON_END_MARKER) {
        return -4;  // Invalid end marker
    }

    // Parse length2 from header (bytes 4-5, little-endian)
    uint16_t length2 = frame[4] | (frame[5] << 8);

    // Validate length consistency: length2 + 3 should equal length1
    if (length2 + 3 != length1) {
        return -5;  // Inner/outer length mismatch
    }

    // Validate direction field (byte 8)
    uint8_t direction = frame[8];
    if (direction != 0xA0 && direction != 0xA1 && direction != 0xA2) {
        return -6;  // Invalid direction
    }

    return 0;  // Valid frame
}

/*
 * Read from device and buffer the data
 * Returns number of bytes read, 0 if would block, -1 on error
 */
static ssize_t
read_and_buffer(int device_fd, ReadBuffer *rb)
{
    // Shift unconsumed data to beginning of buffer
    if (rb->pos > 0) {
        if (rb->len > rb->pos) {
            memmove(rb->data, rb->data + rb->pos, rb->len - rb->pos);
            rb->len -= rb->pos;
        } else {
            rb->len = 0;
        }
        rb->pos = 0;
    }

    // Check if buffer is full
    if (rb->len >= BUFFER_SIZE) {
        LOGW("Buffer full, discarding oldest data");
        rb->len = BUFFER_SIZE / 2;
        rb->pos = 0;
    }

    // Read new data into buffer
    ssize_t n = read(device_fd, rb->data + rb->len, BUFFER_SIZE - rb->len);

    if (n < 0) {
        if (errno == EAGAIN || errno == EWOULDBLOCK) {
            // No data available, not an error
            return 0;
        }
        if (errno == EINTR) {
            // Interrupted by signal, try again
            return 0;
        }
        LOGE("Read error from device: %s", strerror(errno));
        return -1;
    }

    if (n == 0) {
        // For non-blocking character devices, read() returning 0 means no data available
        // This is not an error, just return 0 to indicate no data read
        return 0;
    }

    rb->len += n;
    return n;
}

/*
 * Extract next complete Shannon frame from buffer
 * Returns 1 if frame extracted, 0 if need more data, -1 on error
 * On success, frame_out contains the complete frame including delimiters
 */
static int
extract_next_frame(ReadBuffer *rb, uint8_t *frame_out, size_t *frame_len_out)
{
    while (rb->pos < rb->len) {
        // Find start marker (0x7F)
        uint8_t *start = memchr(rb->data + rb->pos, SHANNON_START_MARKER,
                                rb->len - rb->pos);

        if (!start) {
            // No start marker found, consume all data
            rb->pos = rb->len;
            return 0;  // Need more data
        }

        size_t frame_start = start - rb->data;

        // Check if we have enough data for minimal frame (start + header + end)
        if (rb->len - frame_start < SHANNON_MIN_FRAME_SIZE) {
            rb->pos = frame_start;
            return 0;  // Need more data
        }

        // Parse length1 from header (bytes 1-2 after start marker)
        uint16_t length1 = start[1] | (start[2] << 8);

        // Validate length (sanity check)
        if (length1 < 11 || length1 > (MAX_FRAME_SIZE - 2)) {
            // Invalid length, skip this byte and continue searching
            rb->pos = frame_start + 1;
            LOGD("Invalid length1=%u at offset %zu, resyncing", length1, frame_start);
            continue;
        }

        // Calculate total frame size (length1 + start + end markers)
        size_t frame_size = length1 + 2;

        // Check if we have complete frame
        if (rb->len - frame_start < frame_size) {
            rb->pos = frame_start;
            return 0;  // Need more data
        }

        // Verify end marker
        if (start[length1 + 1] != SHANNON_END_MARKER) {
            rb->pos = frame_start + 1;
            LOGD("Invalid end marker at offset %zu, resyncing", frame_start);
            continue;
        }

        // Validate header consistency (length2 + 3 should equal length1)
        uint16_t length2 = start[4] | (start[5] << 8);
        if (length2 + 3 != length1) {
            rb->pos = frame_start + 1;
            LOGD("Length mismatch: length2=%u, length1=%u at offset %zu, resyncing",
                 length2, length1, frame_start);
            continue;
        }

        // Frame looks valid, copy it
        memcpy(frame_out, start, frame_size);
        *frame_len_out = frame_size;
        rb->pos = frame_start + frame_size;

        // Final validation
        int validation_result = validate_shannon_frame(frame_out, frame_size);
        if (validation_result != 0) {
            LOGW("Frame validation failed with code %d, skipping", validation_result);
            continue;
        }

        return 1;  // Frame extracted successfully
    }

    return 0;  // Need more data
}

/*
 * Write one message to the FIFO. The message is sent in a single call, which keeps the parts together and is much
 * faster than one call per field.
 *
 * Returns 0 on success, -1 if the app closed its end of the FIFO
 */
static int
write_message(int fifo_fd, uint16_t type, const void *prefix, size_t prefix_len, const void *body, size_t body_len)
{
    uint16_t header[2] = {htole16(type), htole16((uint16_t) (prefix_len + body_len))};
    struct iovec parts[] = {
        {header, sizeof(header)},
        {(void *) prefix, prefix_len},
        {(void *) body, body_len},
    };
    size_t part = 0;

    while (part < 3) {
        ssize_t written = writev(fifo_fd, parts + part, (int) (3 - part));
        if (written < 0) {
            // A shutdown can't be handled here, because stopping partway would leave a broken message in the FIFO
            if (errno == EINTR) continue;
            LOGW("The app closed the FIFO: %s", strerror(errno));
            return -1;
        }

        // A message that is larger than PIPE_BUF can be written in pieces
        while (part < 3 && (size_t) written >= parts[part].iov_len) written -= (ssize_t) parts[part++].iov_len;
        if (part < 3) {
            parts[part].iov_base = (uint8_t *) parts[part].iov_base + written;
            parts[part].iov_len -= (size_t) written;
        }
    }

    return 0;
}

static int
write_frame(int fifo_fd, const uint8_t *frame, size_t frame_len)
{
    double timestamp = get_posix_timestamp();
    return write_message(fifo_fd, FIFO_MSG_TYPE_LOG, &timestamp, sizeof(timestamp), frame, frame_len);
}

/*
 * Open the FIFO for writing. The app might be gone already, so this does not wait forever.
 */
static int
open_fifo(const char *fifo_path)
{
    for (int i = 0; i < FIFO_OPEN_ATTEMPTS && !g_shutdown; i++) {
        int fd = open(fifo_path, O_WRONLY | O_NONBLOCK | O_CLOEXEC);
        if (fd >= 0) {
            // From here on, wait for the app to catch up instead of dropping messages
            fcntl(fd, F_SETFL, 0);
            // A larger FIFO keeps the port drained while the app is busy. The default size also works.
            if (fcntl(fd, F_SETPIPE_SZ, FIFO_CAPACITY) < 0) LOGW("Could not enlarge the FIFO: %s", strerror(errno));
            return fd;
        }
        if (errno != ENXIO) {
            LOGE("Failed to open FIFO %s: %s", fifo_path, strerror(errno));
            return -1;
        }
        usleep(FIFO_OPEN_INTERVAL_US);
    }

    LOGE("The app did not open the FIFO");
    return -1;
}

/*
 * Copy frames from the modem to the FIFO until told to stop, or until the app closes the FIFO.
 */
static int
copy_frames(int device_fd, int fifo_fd)
{
    static ReadBuffer rb;
    static uint8_t frame[MAX_FRAME_SIZE];
    unsigned long frame_count = 0;
    unsigned long skipped_count = 0;
    int last_stamp = -1;
    time_t last_stats_time = time(NULL);
    int ret = 0;

    while (!g_shutdown) {
        // POLLERR is always reported, and on the FIFO it means that the app is gone, even when there is no modem data
        struct pollfd fds[] = {{device_fd, POLLIN, 0}, {fifo_fd, 0, 0}};
        if (poll(fds, 2, 1000) < 0 && errno != EINTR) {
            LOGE("Could not wait for modem data: %s", strerror(errno));
            ret = -1;
            break;
        }
        if (fds[1].revents & (POLLERR | POLLHUP)) {
            LOGI("The app closed the FIFO");
            break;
        }

        ssize_t n = read_and_buffer(device_fd, &rb);
        if (n < 0) {
            ret = -1;
            break;
        }

        size_t frame_len;
        while (!g_shutdown && extract_next_frame(&rb, frame, &frame_len) == 1) {
            // The modem numbers its frames, so a jump shows how many are missing
            int stamp = frame[6] | (frame[7] << 8);
            if (last_stamp >= 0) skipped_count += (unsigned long) ((stamp - last_stamp - 1) & 0xFFFF);
            last_stamp = stamp;
            frame_count++;

            if (write_frame(fifo_fd, frame, frame_len) < 0) return 0;
        }

        time_t now = time(NULL);
        if (now - last_stats_time >= 10) {
            LOGI("Statistics: frames=%lu, skipped=%lu", frame_count, skipped_count);
            last_stats_time = now;
        }

        // The port can report that it is readable and then return nothing
        if (n == 0 && (fds[0].revents & POLLIN)) usleep(2000);
    }

    LOGI("Final statistics: frames=%lu, skipped=%lu", frame_count, skipped_count);
    return ret;
}

/*
 * Run one capture from start to stop. This is the child process.
 */
static int
capture(const char *device_path, int fifo_fd)
{
    int device_fd = open_shannon_device(device_path);
    if (device_fd < 0) return 1;

    int ret = 1;
    if (start_session(device_fd) == 0) ret = copy_frames(device_fd, fifo_fd) == 0 ? 0 : 1;

    // Without this, the modem keeps producing messages that nothing reads
    send_control_command(device_fd, 0x00, CONTROL_STOP, SESSION_KEY, sizeof(SESSION_KEY));
    close(device_fd);
    return ret;
}

/*
 * The capture runs in a child process, so that the vendor service is restored even if the capture crashes.
 */
int
main(int argc, char **argv)
{
    if (argc < 3) {
        printf("Shannon Revealer v%s\n", SHANNON_REVEALER_VERSION);
        printf("Based on diag_revealer by Yuanjie Li, Jiayao Li, Ruihan Li\n\n");
        printf("Usage: %s <config_file> <fifo_path> [device_path]\n", argv[0]);
        printf("  config_file:  Not used, but kept so that the arguments match diag_revealer\n");
        printf("  fifo_path:    FIFO pipe path for output\n");
        printf("  device_path:  Shannon device path (default: %s)\n", DEFAULT_DEVICE_PATH);
        return 0;
    }
    const char *fifo_path = argv[2];
    const char *device_path = argc >= 4 ? argv[3] : DEFAULT_DEVICE_PATH;

    LOGI("Shannon Revealer v%s starting", SHANNON_REVEALER_VERSION);

    // SA_RESTART is left out so that a signal interrupts poll
    struct sigaction action = {.sa_handler = signal_handler};
    sigaction(SIGINT, &action, NULL);
    sigaction(SIGTERM, &action, NULL);
    sigaction(SIGHUP, &action, NULL);
    signal(SIGPIPE, SIG_IGN); // write returns an error instead

    int fifo_fd = open_fifo(fifo_path);
    if (fifo_fd < 0) {
        dm_daemon_restore(); // An earlier process might have been killed before it could do this
        return 1;
    }

    // Hold these signals until sigwaitinfo, so that none is missed between the fork and the wait
    sigset_t signals, original;
    sigemptyset(&signals);
    sigaddset(&signals, SIGINT);
    sigaddset(&signals, SIGTERM);
    sigaddset(&signals, SIGHUP);
    sigaddset(&signals, SIGCHLD);
    sigprocmask(SIG_BLOCK, &signals, &original);

    dm_daemon_pause();

    pid_t parent = getpid();
    pid_t child = fork();
    if (child == 0) {
        // Stop if the parent is killed, and take over restoring the service
        prctl(PR_SET_PDEATHSIG, SIGTERM);
        if (getppid() != parent) g_shutdown = 1;
        sigprocmask(SIG_SETMASK, &original, NULL);

        int ret = capture(device_path, fifo_fd);
        if (getppid() != parent) dm_daemon_restore();
        _exit(ret);
    }

    close(fifo_fd); // Only the child may hold this, otherwise the app does not notice when the child exits

    int status = 0;
    if (child < 0) {
        LOGE("Could not start the capture process: %s", strerror(errno));
        status = 1 << 8;
    } else {
        while (waitpid(child, &status, WNOHANG) == 0) {
            int signo = sigwaitinfo(&signals, NULL);
            if (signo > 0 && signo != SIGCHLD) kill(child, SIGTERM);
        }
    }

    dm_daemon_restore();
    LOGI("Shannon Revealer exiting with status 0x%x", status);
    return WIFEXITED(status) ? WEXITSTATUS(status) : 1;
}
