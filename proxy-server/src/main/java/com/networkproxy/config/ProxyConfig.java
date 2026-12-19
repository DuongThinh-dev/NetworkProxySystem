package com.networkproxy.config;

public class ProxyConfig {

    private final int port;
    private final int maxThreads;
    private final int clientTimeout;
    private final int upstreamConnectTimeout;
    private final boolean httpsEnabled;
    private final boolean httpsAllowPrivateDestinations;
    private final int httpsTunnelTimeout;

    public ProxyConfig(int port, int maxThreads, int clientTimeout) {
        this(port, maxThreads, clientTimeout, 10_000, true, false, 60_000);
    }

    public ProxyConfig(
            int port,
            int maxThreads,
            int clientTimeout,
            int upstreamConnectTimeout,
            boolean httpsEnabled,
            boolean httpsAllowPrivateDestinations,
            int httpsTunnelTimeout
    ) {

        if (port < 1 || port > 65535) {
            throw new IllegalArgumentException("Port khong hop le");
        }

        if (maxThreads < 1) {
            throw new IllegalArgumentException("So luong thread phai lon hon 0");
        }
        if (clientTimeout < 1 || upstreamConnectTimeout < 1 || httpsTunnelTimeout < 1) {
            throw new IllegalArgumentException("Timeout phai lon hon 0");
        }

        this.port = port;
        this.maxThreads = maxThreads;
        this.clientTimeout = clientTimeout;
        this.upstreamConnectTimeout = upstreamConnectTimeout;
        this.httpsEnabled = httpsEnabled;
        this.httpsAllowPrivateDestinations = httpsAllowPrivateDestinations;
        this.httpsTunnelTimeout = httpsTunnelTimeout;
    }

    public int getPort() {
        return port;
    }

    public int getMaxThreads() {
        return maxThreads;
    }

    public int getClientTimeout() {
        return clientTimeout;
    }

    public int getUpstreamConnectTimeout() {
        return upstreamConnectTimeout;
    }

    public boolean isHttpsEnabled() {
        return httpsEnabled;
    }

    public boolean isHttpsAllowPrivateDestinations() {
        return httpsAllowPrivateDestinations;
    }

    public int getHttpsTunnelTimeout() {
        return httpsTunnelTimeout;
    }
}