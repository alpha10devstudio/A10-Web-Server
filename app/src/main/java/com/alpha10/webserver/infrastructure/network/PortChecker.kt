package com.alpha10.webserver.infrastructure.network

import com.alpha10.webserver.infrastructure.nativebridge.NativeProcessSupervisor
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket

object PortChecker {

    fun isPortAvailable(host: String, port: Int): Boolean {
        if (port < 1024 || port > 65535) return false
        if (NativeProcessSupervisor.isNativeLibraryLoaded()) {
            return NativeProcessSupervisor.nativeIsPortAvailable(host, port)
        }
        return runCatching {
            ServerSocket(port, 1, InetAddress.getByName(host)).use { true }
        }.getOrDefault(false)
    }

    fun getLocalLanIpv4Addresses(): List<String> {
        return runCatching {
            NetworkInterface.getNetworkInterfaces()
                ?.toList()
                ?.filter { it.isUp && !it.isLoopback }
                ?.flatMap { it.inetAddresses.toList() }
                ?.filterIsInstance<Inet4Address>()
                ?.mapNotNull { it.hostAddress }
                ?.distinct()
                ?: emptyList()
        }.getOrDefault(emptyList())
    }
}
