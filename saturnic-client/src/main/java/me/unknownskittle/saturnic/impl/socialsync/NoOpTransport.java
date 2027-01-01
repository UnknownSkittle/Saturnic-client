package me.unknownskittle.saturnic.impl.socialsync;

import me.unknownskittle.saturnic.api.core.socialsync.SocialSyncTransport;

/**
 * Placeholder transport that does nothing. Swap this for a real WebSocket/HTTP
 * transport later without touching the service or render logic.
 */
public class NoOpTransport implements SocialSyncTransport {

    private boolean active = false;

    @Override
    public void send(String json) {
        // No-op: no network yet.
    }

    @Override
    public void setActive(boolean active) {
        this.active = active;
    }

    @Override
    public boolean isConnected() {
        return active;
    }
}
