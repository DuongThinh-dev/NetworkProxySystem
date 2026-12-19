package com.networkproxy.logging;

import java.io.IOException;
import java.net.DatagramPacket;
import java.net.DatagramSocket;
import java.net.InetAddress;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Resolves client device name via reverse DNS (PTR) and MAC address from the
 * operating system ARP/neighbor table. Results are cached per client IP.
 */
public final class SystemDeviceInfoResolver implements DeviceInfoResolver {

    private static final long DEFAULT_CACHE_TTL_MILLIS = 60_000L;
    private static final long DEFAULT_DNS_TIMEOUT_MILLIS = 1_500L;
    private static final long DEFAULT_ARP_TIMEOUT_MILLIS = 800L;
    private static final long DEFAULT_NETBIOS_TIMEOUT_MILLIS = 700L;
    private static final int MAX_CACHE_ENTRIES = 256;

    private static final boolean WINDOWS = System.getProperty("os.name", "")
            .toLowerCase(Locale.ROOT)
            .contains("win");
    private static final Path PROC_NET_ARP = Path.of("/proc/net/arp");
    private static final ExecutorService DNS_EXECUTOR = Executors.newCachedThreadPool(runnable -> {
        Thread thread = new Thread(runnable, "device-info-dns");
        thread.setDaemon(true);
        return thread;
    });
    private static final Pattern MAC_PATTERN = Pattern.compile(
            "(?i)(?<![0-9a-f])(?:[0-9a-f]{2}[-:]){5}[0-9a-f]{2}(?![0-9a-f])");
    private static final byte[] NETBIOS_STATUS_QUERY = buildNetBiosStatusQuery();

    private final ConcurrentMap<String, CachedInfo> cache = new ConcurrentHashMap<>();
    private final long cacheTtlMillis;
    private final long dnsTimeoutMillis;
    private final long arpTimeoutMillis;
    private final long netbiosTimeoutMillis;

    public SystemDeviceInfoResolver() {
        this(DEFAULT_CACHE_TTL_MILLIS,
                DEFAULT_DNS_TIMEOUT_MILLIS,
                DEFAULT_ARP_TIMEOUT_MILLIS,
                DEFAULT_NETBIOS_TIMEOUT_MILLIS);
    }

    SystemDeviceInfoResolver(long cacheTtlMillis,
                             long dnsTimeoutMillis,
                             long arpTimeoutMillis) {
        this(cacheTtlMillis, dnsTimeoutMillis, arpTimeoutMillis,
                DEFAULT_NETBIOS_TIMEOUT_MILLIS);
    }

    SystemDeviceInfoResolver(long cacheTtlMillis,
                             long dnsTimeoutMillis,
                             long arpTimeoutMillis,
                             long netbiosTimeoutMillis) {
        this.cacheTtlMillis = cacheTtlMillis;
        this.dnsTimeoutMillis = dnsTimeoutMillis;
        this.arpTimeoutMillis = arpTimeoutMillis;
        this.netbiosTimeoutMillis = netbiosTimeoutMillis;
    }

    @Override
    public ClientDeviceInfo resolve(String clientIp) {
        if (clientIp == null) {
            return ClientDeviceInfo.EMPTY;
        }
        String ip = clientIp.trim();
        if (ip.isEmpty() || isLoopback(ip)) {
            return ClientDeviceInfo.EMPTY;
        }

        long now = System.currentTimeMillis();
        CachedInfo cached = cache.get(ip);
        if (cached != null && cached.expiresAtMillis() > now) {
            return cached.info();
        }

        ClientDeviceInfo resolved;
        try {
            String macAddress = resolveMacAddress(ip);
            String deviceName = resolveDeviceName(ip);
            resolved = new ClientDeviceInfo(deviceName, macAddress);
        } catch (RuntimeException exception) {
            resolved = ClientDeviceInfo.EMPTY;
        }

        if (cache.size() >= MAX_CACHE_ENTRIES && !cache.containsKey(ip)) {
            cache.clear();
        }
        cache.put(ip, new CachedInfo(resolved, now + cacheTtlMillis));
        return resolved;
    }

    private String resolveMacAddress(String ip) {
        if (ip.indexOf(':') >= 0) {
            return null;
        }
        if (!WINDOWS && Files.isReadable(PROC_NET_ARP)) {
            try {
                String output = Files.readString(PROC_NET_ARP, StandardCharsets.UTF_8);
                String mac = parseArpOutput(ip, output);
                if (mac != null) {
                    return mac;
                }
            } catch (IOException ignored) {
                // Fall through to the arp command.
            }
        }

        String command = WINDOWS ? "arp.exe" : "arp";
        String flag = WINDOWS ? "-a" : "-n";
        Process process = null;
        try {
            process = new ProcessBuilder(command, flag, ip)
                    .redirectErrorStream(true)
                    .start();
            boolean finished = process.waitFor(arpTimeoutMillis, TimeUnit.MILLISECONDS);
            if (!finished) {
                process.destroyForcibly();
                return null;
            }
            String output = new String(
                    process.getInputStream().readAllBytes(),
                    StandardCharsets.UTF_8);
            return parseArpOutput(ip, output);
        } catch (IOException exception) {
            return null;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return null;
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }

    private String resolveDeviceName(String ip) {
        NslookupResult nslookup = lookupHostNameWithNslookup(ip);
        if (nslookup.hostname() != null) {
            return nslookup.hostname();
        }
        String netbiosName = lookupNetBiosName(ip);
        if (netbiosName != null) {
            return netbiosName;
        }
        if (nslookup.commandCompleted()) {
            // nslookup queried the OS-configured DNS server and found no PTR
            // record; avoid waiting for InetAddress fallback timeouts.
            return null;
        }
        Future<String> future = DNS_EXECUTOR.submit(() -> lookupHostName(ip));
        try {
            return future.get(dnsTimeoutMillis, TimeUnit.MILLISECONDS);
        } catch (TimeoutException exception) {
            future.cancel(true);
            return null;
        } catch (InterruptedException exception) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            return null;
        } catch (ExecutionException | RuntimeException exception) {
            return null;
        }
    }

    private String lookupNetBiosName(String ip) {
        if (ip.indexOf(':') >= 0) {
            return null;
        }
        try (DatagramSocket socket = new DatagramSocket()) {
            int timeout = (int) Math.min(Integer.MAX_VALUE,
                    Math.max(1L, netbiosTimeoutMillis));
            socket.setSoTimeout(timeout);
            socket.connect(InetAddress.getByName(ip), 137);
            socket.send(new DatagramPacket(
                    NETBIOS_STATUS_QUERY, NETBIOS_STATUS_QUERY.length));
            byte[] buffer = new byte[1024];
            DatagramPacket response = new DatagramPacket(buffer, buffer.length);
            socket.receive(response);
            return parseNetBiosResponse(ip, buffer, response.getLength());
        } catch (SocketTimeoutException exception) {
            return null;
        } catch (IOException | RuntimeException exception) {
            return null;
        }
    }

    private static byte[] buildNetBiosStatusQuery() {
        byte[] query = new byte[50];
        query[5] = 1; // QDCOUNT = 1
        query[12] = 0x20; // 32-byte NetBIOS name
        query[13] = 0x43; // '*' high nibble
        query[14] = 0x4B; // '*' low nibble
        for (int i = 15; i < 45; i++) {
            query[i] = 0x41; // second byte of each encoded padding nibble
        }
        query[46] = 0x00;
        query[47] = 0x21; // NBSTAT
        query[49] = 0x01; // IN
        return query;
    }

    static String parseNetBiosResponse(String ip, byte[] data, int length) {
        if (ip == null || data == null || length < 12 || length > data.length) {
            return null;
        }
        String trimmedIp = ip.trim();
        if (trimmedIp.isEmpty()) {
            return null;
        }
        int questionCount = readUnsignedShort(data, 4);
        int answerCount = readUnsignedShort(data, 6);
        int authorityCount = readUnsignedShort(data, 8);
        int additionalCount = readUnsignedShort(data, 10);
        int offset = 12;
        for (int i = 0; i < questionCount; i++) {
            offset = skipDnsName(data, length, offset);
            if (offset < 0 || offset + 4 > length) {
                return null;
            }
            offset += 4;
        }
        int recordCount = answerCount + authorityCount + additionalCount;
        for (int i = 0; i < recordCount; i++) {
            offset = skipDnsName(data, length, offset);
            if (offset < 0 || offset + 10 > length) {
                return null;
            }
            int type = readUnsignedShort(data, offset);
            int dataLength = readUnsignedShort(data, offset + 8);
            offset += 10;
            if (offset + dataLength > length) {
                return null;
            }
            if (type == 0x0021 && dataLength >= 1) {
                String hostname = parseNetBiosNameTable(
                        trimmedIp, data, offset, dataLength);
                if (hostname != null) {
                    return hostname;
                }
            }
            offset += dataLength;
        }
        return null;
    }

    private static String parseNetBiosNameTable(
            String ip, byte[] data, int offset, int length) {
        int nameCount = data[offset] & 0xFF;
        int position = offset + 1;
        int end = offset + length;
        for (int i = 0; i < nameCount && position + 18 <= end; i++) {
            String rawName = new String(
                    data, position, 15, StandardCharsets.US_ASCII);
            int suffix = data[position + 15] & 0xFF;
            int flags = readUnsignedShort(data, position + 16);
            position += 18;
            if (suffix != 0 || (flags & 0x8000) != 0) {
                continue;
            }
            String hostname = cleanHostname(rawName.trim(), ip);
            if (hostname != null
                    && !hostname.startsWith("*")
                    && !hostname.equalsIgnoreCase("__MSBROWSE__")) {
                return hostname;
            }
        }
        return null;
    }

    private static int skipDnsName(byte[] data, int length, int offset) {
        int position = offset;
        while (position < length) {
            int labelLength = data[position] & 0xFF;
            if (labelLength == 0) {
                return position + 1;
            }
            if ((labelLength & 0xC0) == 0xC0) {
                return position + 2 <= length ? position + 2 : -1;
            }
            if ((labelLength & 0xC0) != 0
                    || position + 1 + labelLength > length) {
                return -1;
            }
            position += 1 + labelLength;
        }
        return -1;
    }

    private static int readUnsignedShort(byte[] data, int offset) {
        return ((data[offset] & 0xFF) << 8) | (data[offset + 1] & 0xFF);
    }

    private NslookupResult lookupHostNameWithNslookup(String ip) {
        String command = WINDOWS ? "nslookup.exe" : "nslookup";
        Process process = null;
        try {
            process = new ProcessBuilder(command, ip)
                    .redirectErrorStream(true)
                    .start();
            boolean finished = process.waitFor(dnsTimeoutMillis, TimeUnit.MILLISECONDS);
            if (!finished) {
                process.destroyForcibly();
                return NslookupResult.UNAVAILABLE;
            }
            String output = new String(
                    process.getInputStream().readAllBytes(),
                    StandardCharsets.UTF_8);
            return new NslookupResult(parseNslookupHostname(ip, output), true);
        } catch (IOException exception) {
            return NslookupResult.UNAVAILABLE;
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
            return NslookupResult.UNAVAILABLE;
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
        }
    }

    static String parseNslookupHostname(String ip, String output) {
        if (ip == null || output == null) {
            return null;
        }
        String trimmedIp = ip.trim();
        if (trimmedIp.isEmpty()) {
            return null;
        }

        // BIND/Linux nslookup prints: "<reverse-name> name = host.example."
        Matcher namedMatcher = Pattern.compile("(?im)(?:^|\\s)name\\s*=\\s*(\\S+)")
                .matcher(output);
        while (namedMatcher.find()) {
            String hostname = cleanHostname(namedMatcher.group(1), trimmedIp);
            if (hostname != null) {
                return hostname;
            }
        }

        // Windows nslookup prints:
        // Name:    iQOO-Z9
        // Address:  10.42.0.121
        String[] lines = output.split("\\R");
        Pattern ipLine = Pattern.compile(
                "(?<![0-9a-fA-F:.])" + Pattern.quote(trimmedIp) + "(?![0-9a-fA-F:.])");
        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].trim();
            if (!ipLine.matcher(line).find()) {
                continue;
            }
            for (int j = i - 1; j >= 0 && j >= i - 3; j--) {
                String previous = lines[j].trim();
                if (previous.isEmpty()) {
                    continue;
                }
                int colon = previous.indexOf(':');
                if (colon > 0) {
                    String hostname = cleanHostname(
                            previous.substring(colon + 1).trim(), trimmedIp);
                    if (hostname != null) {
                        return hostname;
                    }
                }
                break;
            }
        }
        return null;
    }

    private static String cleanHostname(String value, String ip) {
        if (value == null) {
            return null;
        }
        String hostname = value.trim();
        while (hostname.endsWith(".")) {
            hostname = hostname.substring(0, hostname.length() - 1);
        }
        if (hostname.isEmpty() || hostname.equalsIgnoreCase(ip)) {
            return null;
        }
        if (hostname.matches("\\d{1,3}(?:\\.\\d{1,3}){3}")
                || hostname.indexOf(':') >= 0
                || hostname.indexOf(' ') >= 0
                || hostname.indexOf('\t') >= 0) {
            return null;
        }
        return hostname;
    }

    private static String lookupHostName(String ip) {
        try {
            InetAddress address = InetAddress.getByName(ip);
            String hostName = address.getHostName();
            if (hostName == null) {
                return null;
            }
            String trimmed = hostName.trim();
            while (trimmed.endsWith(".")) {
                trimmed = trimmed.substring(0, trimmed.length() - 1);
            }
            if (trimmed.isEmpty() || trimmed.equals(ip)
                    || trimmed.equals(address.getHostAddress())) {
                return null;
            }
            return trimmed;
        } catch (IOException exception) {
            return null;
        }
    }

    static boolean isLoopback(String ip) {
        return "localhost".equalsIgnoreCase(ip)
                || "::1".equals(ip)
                || "0:0:0:0:0:0:0:1".equals(ip)
                || ip.startsWith("127.")
                || ip.startsWith("::ffff:127.");
    }

    static String parseArpOutput(String ip, String output) {
        if (ip == null || output == null) {
            return null;
        }
        String trimmedIp = ip.trim();
        if (trimmedIp.isEmpty()) {
            return null;
        }
        Pattern ipPattern = Pattern.compile(
                "(?<![0-9a-fA-F:.])" + Pattern.quote(trimmedIp) + "(?![0-9a-fA-F:.])");
        for (String line : output.split("\\R")) {
            if (!ipPattern.matcher(line).find()) {
                continue;
            }
            Matcher macMatcher = MAC_PATTERN.matcher(line);
            while (macMatcher.find()) {
                String normalized = normalizeMac(macMatcher.group());
                if (normalized != null) {
                    return normalized;
                }
            }
        }
        return null;
    }

    static String normalizeMac(String raw) {
        if (raw == null) {
            return null;
        }
        String normalized = raw.trim()
                .replace('-', ':')
                .toUpperCase(Locale.ROOT);
        if (!normalized.matches("(?:[0-9A-F]{2}:){5}[0-9A-F]{2}")) {
            return null;
        }
        if ("00:00:00:00:00:00".equals(normalized)) {
            return null;
        }
        int firstOctet = Integer.parseInt(normalized.substring(0, 2), 16);
        if ((firstOctet & 0x01) != 0) {
            return null;
        }
        return normalized;
    }

    private record CachedInfo(ClientDeviceInfo info, long expiresAtMillis) {
    }

    private record NslookupResult(String hostname, boolean commandCompleted) {
        private static final NslookupResult UNAVAILABLE =
                new NslookupResult(null, false);
    }
}
