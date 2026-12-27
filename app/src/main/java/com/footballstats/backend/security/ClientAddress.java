package com.footballstats.backend.security;

import jakarta.servlet.http.HttpServletRequest;
import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

@Component
public class ClientAddress {
    private final Set<String> proxies;

    public ClientAddress(@Value("${APP_TRUSTED_PROXY_IPS:}") String trusted) {
        proxies = Arrays.stream(trusted.split(",")).map(String::trim).filter(ip -> !ip.isBlank())
            .map(ip -> {
                String address = literal(ip);
                if (address == null) throw new IllegalArgumentException("APP_TRUSTED_PROXY_IPS must contain individual IP addresses");
                return address;
            }).collect(Collectors.toUnmodifiableSet());
    }

    public String resolve(HttpServletRequest request) {
        String peer = literal(request.getRemoteAddr());
        if (peer == null) return "unknown";
        // Only an explicitly configured reverse proxy may supply a single overwritten client address.
        if (proxies.contains(peer)) {
            String client = literal(request.getHeader("X-Real-IP"));
            if (client != null) return client;
        }
        return peer;
    }

    private static String literal(String value) {
        if (value == null || value.length() > 45 || !value.matches("[0-9a-fA-F:.]+")) return null;
        if (!value.contains(":") && !value.matches("[0-9]{1,3}([.][0-9]{1,3}){3}")) return null;
        try {
            return InetAddress.getByName(value).getHostAddress();
        } catch (UnknownHostException invalid) {
            return null;
        }
    }
}
