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
    void detectsLoopbackAddresses() {
        assertTrue(SystemDeviceInfoResolver.isLoopback("127.0.0.1"));
        assertTrue(SystemDeviceInfoResolver.isLoopback("::1"));
        assertTrue(SystemDeviceInfoResolver.isLoopback("localhost"));
        assertFalse(SystemDeviceInfoResolver.isLoopback("10.42.0.121"));
        assertFalse(SystemDeviceInfoResolver.isLoopback("192.168.1.10"));
    }
}
