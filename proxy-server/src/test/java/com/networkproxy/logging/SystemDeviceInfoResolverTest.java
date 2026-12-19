package com.networkproxy.logging;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SystemDeviceInfoResolverTest {

    @Test
    void parsesWindowsArpOutput() {
        String output = """
                Interface: 10.42.0.172 --- 0xc
                  Internet Address      Physical Address      Type
                  10.42.0.121           aa-1d-9b-ed-17-59     dynamic
                  10.42.0.1214          11-22-33-44-55-66     dynamic
                """;

        assertEquals("AA:1D:9B:ED:17:59",
                SystemDeviceInfoResolver.parseArpOutput("10.42.0.121", output));
        assertNull(SystemDeviceInfoResolver.parseArpOutput("10.42.0.12", output));
    }

    @Test
    void parsesLinuxProcNetArpOutput() {
        String output = """
                IP address       HW type     Flags       HW address            Mask     Device
                10.42.0.121      0x1         0x2         aa:1d:9b:ed:17:59     *        wlan0
                """;

        assertEquals("AA:1D:9B:ED:17:59",
                SystemDeviceInfoResolver.parseArpOutput("10.42.0.121", output));
    }

    @Test
    void ignoresIncompleteOrInvalidMacEntries() {
        String output = """
                10.42.0.121      0x1         0x0         00:00:00:00:00:00     *        wlan0
                """;

        assertNull(SystemDeviceInfoResolver.parseArpOutput("10.42.0.121", output));
    }

    @Test
    void normalizesMacAndRejectsNonUnicastValues() {
        assertEquals("AA:1D:9B:ED:17:59",
                SystemDeviceInfoResolver.normalizeMac("aa-1d-9b-ed-17-59"));
        assertNull(SystemDeviceInfoResolver.normalizeMac("ff:ff:ff:ff:ff:ff"));
        assertNull(SystemDeviceInfoResolver.normalizeMac("01:00:5e:00:00:01"));
        assertNull(SystemDeviceInfoResolver.normalizeMac("00:00:00:00:00:00"));
        assertNull(SystemDeviceInfoResolver.normalizeMac("not-a-mac"));
    }

    @Test
    void parsesWindowsNslookupOutput() {
        String output = """
                Server:  sonkk-Dell-G15-5515
                Address:  10.42.0.1

                Name:    iQOO-Z9
                Address:  10.42.0.121
                """;

        assertEquals("iQOO-Z9",
                SystemDeviceInfoResolver.parseNslookupHostname("10.42.0.121", output));
        assertNull(SystemDeviceInfoResolver.parseNslookupHostname(
                "10.42.0.200",
                "*** sonkk-Dell-G15-5515 can't find 10.42.0.200: Non-existent domain"));
    }

    @Test
    void parsesLinuxNslookupOutput() {
        String output = """
                Server:         10.42.0.1
                Address:        10.42.0.1#53

                121.0.42.10.in-addr.arpa       name = iQOO-Z9.
                """;

        assertEquals("iQOO-Z9",
                SystemDeviceInfoResolver.parseNslookupHostname("10.42.0.121", output));
    }

    @Test
    void parsesNetBiosNodeStatusResponseAndSkipsGroupNames() {
        byte[] response = new byte[12 + 2 + 10 + 1 + 18 + 18];
        // Header: answer count = 1, record name is a pointer to offset 0x0C.
        response[7] = 1;
        int offset = 12;
        response[offset++] = (byte) 0xC0;
        response[offset++] = 0x0C;
        response[offset++] = 0x00;
        response[offset++] = 0x21; // NBSTAT
        response[offset++] = 0x00;
        response[offset++] = 0x01; // IN
        offset += 4; // TTL
        int dataLength = 1 + 18 + 18;
        response[offset++] = (byte) (dataLength >> 8);
        response[offset++] = (byte) dataLength;
        response[offset++] = 2; // two names
        writeNetBiosEntry(response, offset, "WORKGROUP", 0, 0x8000);
        offset += 18;
        writeNetBiosEntry(response, offset, "DESKTOP-ABC123", 0, 0x0000);
        offset += 18;

        assertEquals("DESKTOP-ABC123",
                SystemDeviceInfoResolver.parseNetBiosResponse(
                        "192.168.2.230", response, offset));
        assertNull(SystemDeviceInfoResolver.parseNetBiosResponse(
                "192.168.2.230", new byte[4], 4));
    }

    @Test
    void detectsLoopbackAddresses() {
        assertTrue(SystemDeviceInfoResolver.isLoopback("127.0.0.1"));
        assertTrue(SystemDeviceInfoResolver.isLoopback("::1"));
        assertTrue(SystemDeviceInfoResolver.isLoopback("localhost"));
        assertFalse(SystemDeviceInfoResolver.isLoopback("10.42.0.121"));
        assertFalse(SystemDeviceInfoResolver.isLoopback("192.168.1.10"));
    }

    private static void writeNetBiosEntry(
            byte[] data, int offset, String name, int suffix, int flags) {
        byte[] padded = new byte[15];
        java.util.Arrays.fill(padded, (byte) ' ');
        byte[] raw = name.getBytes(java.nio.charset.StandardCharsets.US_ASCII);
        System.arraycopy(raw, 0, padded, 0, Math.min(raw.length, padded.length));
        System.arraycopy(padded, 0, data, offset, 15);
        data[offset + 15] = (byte) suffix;
        data[offset + 16] = (byte) (flags >> 8);
        data[offset + 17] = (byte) flags;
    }
}
