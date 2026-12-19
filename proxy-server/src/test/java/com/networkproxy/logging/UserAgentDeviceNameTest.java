package com.networkproxy.logging;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class UserAgentDeviceNameTest {

    @Test
    void extractsAndroidModelFromDalvikUserAgent() {
        String userAgent = "Dalvik/2.1.0 (Linux; U; Android 15; V2405A Build/AP3A.240905.015.A2)";
        assertEquals("V2405A", UserAgentDeviceName.fromUserAgent(userAgent));
    }

    @Test
    void extractsAndroidModelFromBrowserUserAgentWithBuildSuffix() {
        String userAgent = "Mozilla/5.0 (Linux; Android 14; Pixel 8 Build/AP2A.240805.005) "
                + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36";
        assertEquals("Pixel 8", UserAgentDeviceName.fromUserAgent(userAgent));
    }

    @Test
    void skipsLocaleSegmentBeforeModel() {
        String userAgent = "Mozilla/5.0 (Linux; U; Android 4.4.2; vi-vn; SM-G7102 Build/KOT49H) "
                + "AppleWebKit/534.30 (KHTML, like Gecko) Version/4.0 Mobile Safari/534.30";
        assertEquals("SM-G7102", UserAgentDeviceName.fromUserAgent(userAgent));
    }

    @Test
    void extractsModelWithoutBuildSuffix() {
        String userAgent = "Mozilla/5.0 (Linux; Android 13; Redmi Note 10 Pro) "
                + "AppleWebKit/537.36 (KHTML, like Gecko) Chrome/120.0.0.0 Mobile Safari/537.36";
        assertEquals("Redmi Note 10 Pro", UserAgentDeviceName.fromUserAgent(userAgent));
    }

    @Test
    void ignoresReducedChromeUserAgent() {
        String userAgent = "Mozilla/5.0 (Linux; Android 10; K) AppleWebKit/537.36 "
                + "(KHTML, like Gecko) Chrome/126.0.0.0 Mobile Safari/537.36";
        assertNull(UserAgentDeviceName.fromUserAgent(userAgent));
    }

    @Test
    void ignoresGenericAndNonDeviceUserAgents() {
        assertNull(UserAgentDeviceName.fromUserAgent("okhttp/4.12.0"));
        assertNull(UserAgentDeviceName.fromUserAgent("Dalvik/2.1.0 (Linux; U; Android 15)"));
        assertNull(UserAgentDeviceName.fromUserAgent("Mozilla/5.0 (X11; Linux x86_64)"));
        assertNull(UserAgentDeviceName.fromUserAgent(null));
        assertNull(UserAgentDeviceName.fromUserAgent("   "));
    }

    @Test
    void extractsAppleFamilyAndIosVersion() {
        String iphone = "Mozilla/5.0 (iPhone; CPU iPhone OS 17_5_1 like Mac OS X) "
                + "AppleWebKit/605.1.15 (KHTML, like Gecko) Version/17.5 Mobile/15E148 Safari/604.1";
        assertEquals("iPhone (iOS 17.5.1)", UserAgentDeviceName.fromUserAgent(iphone));

        String ipad = "Mozilla/5.0 (iPad; CPU OS 16_6 like Mac OS X) "
                + "AppleWebKit/605.1.15 (KHTML, like Gecko) Version/16.6 Mobile/15E148 Safari/604.1";
        assertEquals("iPad (iOS 16.6)", UserAgentDeviceName.fromUserAgent(ipad));
    }

    @Test
    void findsUserAgentHeaderInRawHeaderBlock() {
        String headers = "CONNECT example.com:443 HTTP/1.1\r\n"
                + "Host: example.com:443\r\n"
                + "User-Agent: Dalvik/2.1.0 (Linux; U; Android 15; V2405A Build/AP3A)\r\n"
                + "Proxy-Connection: Keep-Alive\r\n\r\n";
        assertEquals("V2405A", UserAgentDeviceName.fromHeaderBlock(headers));
    }

    @Test
    void returnsNullWhenHeaderBlockHasNoUsableUserAgent() {
        String headers = "GET http://example.com/ HTTP/1.1\r\n"
                + "Host: example.com\r\n"
                + "User-Agent: okhttp/4.12.0\r\n\r\n";
        assertNull(UserAgentDeviceName.fromHeaderBlock(headers));
        assertNull(UserAgentDeviceName.fromHeaderBlock(""));
        assertNull(UserAgentDeviceName.fromHeaderBlock(null));
    }
}
