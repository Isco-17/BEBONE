package com.bebone.realtime;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties(prefix = "bebone.realtime")
public class RealtimeProperties {
    private boolean enabled = true;
    private long sseTimeoutMs = 300000;

    public boolean isEnabled() { return enabled; }
    public void setEnabled(boolean enabled) { this.enabled = enabled; }
    public long getSseTimeoutMs() { return sseTimeoutMs; }
    public void setSseTimeoutMs(long sseTimeoutMs) { this.sseTimeoutMs = sseTimeoutMs; }
}
