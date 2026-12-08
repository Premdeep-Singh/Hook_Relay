package com.hookrelay.security;

import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.exception.BadRequestException;
import org.springframework.stereotype.Component;

import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.URISyntaxException;
import java.net.UnknownHostException;
import java.util.Locale;

@Component
public class DestinationValidator {

    private final HookRelayProperties properties;

    public DestinationValidator(HookRelayProperties properties) {
        this.properties = properties;
    }

    public void validateForConfiguration(String destinationUrl) {
        URI uri = parseAndValidateSyntax(destinationUrl);
        if (isAllowedDemoSinkUri(uri)) {
            return;
        }
        if (!properties.getSecurity().isAllowPrivateDestinations()) {
            validateHostName(uri.getHost());
            try {
                InetAddress[] resolved = InetAddress.getAllByName(uri.getHost());
                if (resolved.length == 0) {
                    throw new BadRequestException("Destination host could not be resolved");
                }
                for (InetAddress address : resolved) {
                    if (isProhibitedIpAddress(address)) {
                        throw new BadRequestException("Destination resolves to a prohibited private or reserved network address");
                    }
                }
            } catch (UnknownHostException ex) {
                throw new BadRequestException("Destination host could not be resolved: " + uri.getHost());
            }
        }
    }

    public DeliveryValidationResult validateForDelivery(String destinationUrl) {
        URI uri;
        try {
            uri = parseAndValidateSyntax(destinationUrl);
        } catch (BadRequestException ex) {
            return DeliveryValidationResult.prohibited(ex.getMessage());
        }

        if (properties.getSecurity().isAllowPrivateDestinations() || isAllowedDemoSinkUri(uri)) {
            return DeliveryValidationResult.valid(uri);
        }

        try {
            validateHostName(uri.getHost());
            // Bypass thread-scoped resolver enforcement so validateForDelivery classifies prohibited IPs accurately.
            HookRelayDnsResolverProvider.setBypassForCurrentThread(true);
            InetAddress[] resolved;
            try {
                resolved = InetAddress.getAllByName(uri.getHost());
            } finally {
                HookRelayDnsResolverProvider.setBypassForCurrentThread(false);
            }
            if (resolved.length == 0) {
                return DeliveryValidationResult.dnsFailure("DNS resolution returned no addresses for " + uri.getHost());
            }
            for (InetAddress address : resolved) {
                if (isProhibitedIpAddress(address)) {
                    return DeliveryValidationResult.prohibited(
                            "Blocked SSRF attempt: destination resolved to prohibited IP range");
                }
            }
            return DeliveryValidationResult.valid(uri);
        } catch (BadRequestException ex) {
            return DeliveryValidationResult.prohibited(ex.getMessage());
        } catch (UnknownHostException ex) {
            return DeliveryValidationResult.dnsFailure("DNS resolution failed for host: " + uri.getHost());
        }
    }

    private URI parseAndValidateSyntax(String destinationUrl) {
        if (destinationUrl == null || destinationUrl.isBlank()) {
            throw new BadRequestException("Destination URL must not be blank");
        }
        URI uri;
        try {
            uri = new URI(destinationUrl.trim());
        } catch (URISyntaxException ex) {
            throw new BadRequestException("Invalid destination URL syntax");
        }
        String scheme = uri.getScheme();
        if (scheme == null || (!scheme.equalsIgnoreCase("http") && !scheme.equalsIgnoreCase("https"))) {
            throw new BadRequestException("Destination URL scheme must be http or https");
        }
        if (uri.getUserInfo() != null && !uri.getUserInfo().isBlank()) {
            throw new BadRequestException("Destination URL must not contain userinfo credentials");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new BadRequestException("Destination URL must include a valid host");
        }
        int port = uri.getPort();
        if (port != -1 && (port < 1 || port > 65535)) {
            throw new BadRequestException("Destination URL port is out of range");
        }
        return uri;
    }

    private boolean isAllowedDemoSinkUri(URI uri) {
        if (!properties.getDemo().isEnabled()) {
            return false;
        }
        String path = uri.getRawPath();
        return "http".equalsIgnoreCase(uri.getScheme())
                && "127.0.0.1".equals(uri.getHost())
                && uri.getPort() == properties.getDemo().getLocalPort()
                && uri.getRawUserInfo() == null
                && path != null
                && path.startsWith("/demo-sink/")
                && !path.contains("..");
    }

    private void validateHostName(String host) {
        if (isProhibitedHostname(host)) {
            throw new BadRequestException("Destination hostname is prohibited: " + host);
        }
    }

    public static boolean isProhibitedHostname(String host) {
        if (host == null || host.isBlank()) {
            return true;
        }
        String lower = host.toLowerCase(Locale.ROOT).trim();
        while (lower.endsWith(".")) {
            lower = lower.substring(0, lower.length() - 1);
        }
        if (lower.isEmpty()) {
            return true;
        }
        return lower.equals("localhost")
                || lower.endsWith(".localhost")
                || lower.endsWith(".local")
                || lower.endsWith(".internal")
                || lower.endsWith(".arpa");
    }

    public static boolean isProhibitedIpAddress(InetAddress address) {
        if (address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }

        byte[] raw = address.getAddress();
        if (address instanceof Inet4Address && raw.length == 4) {
            int b0 = raw[0] & 0xFF;
            int b1 = raw[1] & 0xFF;
            int b2 = raw[2] & 0xFF;

            // 0.0.0.0/8 ("this" network)
            if (b0 == 0) {
                return true;
            }
            // 10.0.0.0/8
            if (b0 == 10) {
                return true;
            }
            // 100.64.0.0/10 (Carrier-Grade NAT)
            if (b0 == 100 && b1 >= 64 && b1 <= 127) {
                return true;
            }
            // 127.0.0.0/8
            if (b0 == 127) {
                return true;
            }
            // 169.254.0.0/16 (Link-local / cloud metadata)
            if (b0 == 169 && b1 == 254) {
                return true;
            }
            // 172.16.0.0/12
            if (b0 == 172 && b1 >= 16 && b1 <= 31) {
                return true;
            }
            // 192.0.0.0/24 (IETF protocol assignments)
            if (b0 == 192 && b1 == 0 && b2 == 0) {
                return true;
            }
            // 192.0.2.0/24 (TEST-NET-1)
            if (b0 == 192 && b1 == 0 && b2 == 2) {
                return true;
            }
            // 192.168.0.0/16
            if (b0 == 192 && b1 == 168) {
                return true;
            }
            // 198.18.0.0/15 (Benchmarking)
            if (b0 == 198 && (b1 == 18 || b1 == 19)) {
                return true;
            }
            // 198.51.100.0/24 (TEST-NET-2)
            if (b0 == 198 && b1 == 51 && b2 == 100) {
                return true;
            }
            // 203.0.113.0/24 (TEST-NET-3)
            if (b0 == 203 && b1 == 0 && b2 == 113) {
                return true;
            }
            // 224.0.0.0/4 (Multicast) and 240.0.0.0/4 (Reserved / Broadcast)
            if (b0 >= 224) {
                return true;
            }
        } else if (address instanceof Inet6Address && raw.length == 16) {
            int first = raw[0] & 0xFF;
            int second = raw[1] & 0xFF;
            // fc00::/7 Unique Local Addresses
            if ((first & 0xFE) == 0xFC) {
                return true;
            }
            // fe80::/10 Link-local
            if (first == 0xFE && (second & 0xC0) == 0x80) {
                return true;
            }
            // 2001:db8::/32 Documentation
            if (first == 0x20 && second == 0x01 && (raw[2] & 0xFF) == 0x0D && (raw[3] & 0xFF) == 0xB8) {
                return true;
            }
        }
        return false;
    }

    public record DeliveryValidationResult(
            boolean valid,
            boolean prohibited,
            URI uri,
            String reason
    ) {
        public static DeliveryValidationResult valid(URI uri) {
            return new DeliveryValidationResult(true, false, uri, null);
        }

        public static DeliveryValidationResult prohibited(String reason) {
            return new DeliveryValidationResult(false, true, null, reason);
        }

        public static DeliveryValidationResult dnsFailure(String reason) {
            return new DeliveryValidationResult(false, false, null, reason);
        }
    }
}
