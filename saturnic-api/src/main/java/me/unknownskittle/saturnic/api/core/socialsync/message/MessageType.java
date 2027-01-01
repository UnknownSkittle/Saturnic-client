package me.unknownskittle.saturnic.api.core.socialsync.message;

/** Social Sync message types. */
public enum MessageType {
    COORD,        // live coordinate share
    HEAT_DELTA,   // heatmap delta sync
    ACK,          // acknowledgment
    PING,         // connectivity probe
    UNKNOWN
}
