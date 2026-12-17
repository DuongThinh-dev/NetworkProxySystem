package com.networkproxy.logging;

@FunctionalInterface
public interface DeviceInfoResolver {

    DeviceInfoResolver NOOP = clientIp -> ClientDeviceInfo.EMPTY;

    ClientDeviceInfo resolve(String clientIp);
}
