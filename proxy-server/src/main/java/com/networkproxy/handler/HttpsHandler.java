package com.networkproxy.handler;

import com.networkproxy.https.ConnectRequest;
import com.networkproxy.https.ConnectRequestParser;
import com.networkproxy.https.HttpsException;
import com.networkproxy.https.HttpsTunnelManager;
import com.networkproxy.logging.ConnectionLog;
import com.networkproxy.logging.ConnectionLogger;
import com.networkproxy.logging.UserAgentDeviceName;
import com.networkproxy.security.AccessControlService;
import com.networkproxy.security.AccessRule;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

public class HttpsHandler implements ProtocolHandler {

    private static final int MAX_HEADER_SIZE = 64 * 1024;
    private final ConnectRequestParser parser;
    private final HttpsTunnelManager tunnelManager;
    private final boolean enabled;
    private final AccessControlService accessControlService;
    private final ConnectionLogger connectionLogger;

    public HttpsHandler(ConnectRequestParser parser,
                        HttpsTunnelManager tunnelManager,
                        boolean enabled) {
        this(parser, tunnelManager, enabled, null, null);
    }

    public HttpsHandler(ConnectRequestParser parser,
                        HttpsTunnelManager tunnelManager,
                        boolean enabled,
                        AccessControlService accessControlService,
                        ConnectionLogger connectionLogger) {
        this.parser = parser;
        this.tunnelManager = tunnelManager;
        this.enabled = enabled;
        this.accessControlService = accessControlService;
        this.connectionLogger = connectionLogger;
    }

    @Override
    public void handle(Socket clientSocket) throws IOException {
        handle(clientSocket,
                new BufferedInputStream(clientSocket.getInputStream()));
    }

    @Override
    public void handle(Socket clientSocket, BufferedInputStream input)
            throws IOException {
        String clientAddress = clientSocket.getInetAddress().getHostAddress();
        OutputStream output = clientSocket.getOutputStream();
        try {
            System.out.println("[HTTPS] Processing CONNECT from " + clientAddress);
            if (!enabled) {
                System.out.println("[HTTPS] HTTPS disabled - sending 403");
                sendError(output, 403, "HTTPS proxy is disabled");
                return;
            }
            byte[] headerBytes = readHeaders(input);
            if (headerBytes == null) {
                System.out.println("[HTTPS] No headers received");
                return;
            }
            String headerBlock =
                    new String(headerBytes, StandardCharsets.ISO_8859_1);
            String deviceNameHint = UserAgentDeviceName.fromHeaderBlock(headerBlock);
            String[] lines = headerBlock.split("\r\n", -1);
            if (lines.length == 0 || lines[0].isBlank()) {
                throw new HttpsException(400, "Invalid CONNECT request");
            }
            ConnectRequest request = parser.parse(lines[0]);
            System.out.println("[HTTPS] Target: " + request.host() + ":" + request.port());
            AccessControlService.AccessRequest accessRequest = null;
            AccessControlService.AccessDecision decision = null;
            if (accessControlService != null) {
                accessRequest = new AccessControlService.AccessRequest(
                        clientSocket.getInetAddress().getHostAddress(),
                        request.host(),
                        isIpLiteral(request.host()) ? request.host() : null,
                        request.port(),
                        "HTTPS");
                decision = accessControlService.decide(accessRequest);
                Long ruleId = decision.matchedRule() != null ? decision.matchedRule().id() : null;
                System.out.println("[HTTPS] Access decision: " + decision.action() + " (rule " + ruleId + ")");
                if (decision.action() == AccessRule.Action.BLOCK) {
                    System.out.println("[HTTPS] BLOCKED by rule - sending 403");
                    if (connectionLogger != null) {
                        connectionLogger.log(
                                accessRequest,
                                decision,
                                ConnectionLog.ExecutionStatus.BLOCKED,
                                null,
                                deviceNameHint);
                    }
                    sendError(output, 403, "Forbidden");
                    return;
                }
            }
            System.out.println("[HTTPS] Connecting to upstream...");
            Socket upstream;
            try {
                upstream = tunnelManager.connect(request);
                System.out.println("[HTTPS] Connected to upstream successfully");
            } catch (HttpsException e) {
                System.err.println("[HTTPS] HttpsException: " + e.getMessage());
                logError(accessRequest, decision, "HTTPS tunnel setup failed", deviceNameHint);
                throw e;
            } catch (IOException e) {
                System.err.println("[HTTPS] IOException: " + e.getMessage());
                e.printStackTrace();
                logError(accessRequest, decision, "HTTPS tunnel setup failed", deviceNameHint);
                sendError(output, 502, "Unable to connect to destination");
                return;
            }
            try (upstream) {
                writeEstablished(output);
                System.out.println("[HTTPS] Sent 200 Connection Established");
                if (accessControlService != null && connectionLogger != null) {
                    connectionLogger.log(
                            accessRequest,
                            decision,
                            ConnectionLog.ExecutionStatus.CONNECTED,
                            null,
                            deviceNameHint);
                }
                System.out.println("[HTTPS] Starting relay...");
                try {
                    tunnelManager.relay(clientSocket, upstream);
                    System.out.println("[HTTPS] Relay completed");
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException("HTTPS tunnel interrupted", e);
                }
            }
        } catch (HttpsException e) {
            System.err.println("[HTTPS] HttpsException: " + e.getStatusCode() + " " + e.getMessage());
            sendError(output, e.getStatusCode(), e.getMessage());
        } catch (IllegalArgumentException e) {
            System.err.println("[HTTPS] IllegalArgumentException: " + e.getMessage());
            sendError(output, 400, e.getMessage());
        } catch (IOException e) {
            System.err.println("[HTTPS] IOException: " + e.getMessage());
            e.printStackTrace();
            sendError(output, 502, "Unable to connect to destination");
        }
    }

    private byte[] readHeaders(BufferedInputStream input) throws IOException {
        ByteArrayOutputStream headers = new ByteArrayOutputStream();
        int previous = -1;
        int current;
        while ((current = input.read()) != -1) {
            headers.write(current);
            if (headers.size() > MAX_HEADER_SIZE) {
                throw new HttpsException(400, "Headers are too large");
            }
            if (previous == '\r' && current == '\n') {
                byte[] data = headers.toByteArray();
                int length = data.length;
                if (length >= 4
                        && data[length - 4] == '\r'
                        && data[length - 3] == '\n'
                        && data[length - 2] == '\r'
                        && data[length - 1] == '\n') {
                    return data;
                }
            }
            previous = current;
        }
        return headers.size() == 0 ? null : headers.toByteArray();
    }

    private void writeEstablished(OutputStream output) throws IOException {
        output.write(("HTTP/1.1 200 Connection Established\r\n"
                + "Proxy-Agent: NetworkProxySystem\r\n\r\n")
                .getBytes(StandardCharsets.ISO_8859_1));
        output.flush();
    }

    private void logError(
            AccessControlService.AccessRequest request,
            AccessControlService.AccessDecision decision,
            String errorMessage,
            String deviceNameHint
    ) {
        if (connectionLogger != null && request != null && decision != null) {
            connectionLogger.log(
                    request,
                    decision,
                    ConnectionLog.ExecutionStatus.ERROR,
                    errorMessage,
                    deviceNameHint);
        }
    }

    private boolean isIpLiteral(String host) {
        if (host == null) {
            return false;
        }
        if (host.indexOf(':') >= 0) {
            return true;
        }
        String[] parts = host.split("\\.", -1);
        if (parts.length != 4) {
            return false;
        }
        try {
            for (String part : parts) {
                int value = Integer.parseInt(part);
                if (value < 0 || value > 255) {
                    return false;
                }
            }
            return true;
        } catch (NumberFormatException e) {
            return false;
        }
    }

    private void sendError(OutputStream output, int status, String message)
            throws IOException {
        byte[] body = (status + " " + message + "\r\n")
                .getBytes(StandardCharsets.ISO_8859_1);
        String response = "HTTP/1.1 " + status + " " + message + "\r\n"
                + "Content-Length: " + body.length + "\r\n"
                + "Connection: close\r\n\r\n";
        output.write(response.getBytes(StandardCharsets.ISO_8859_1));
        output.write(body);
        output.flush();
    }
}
