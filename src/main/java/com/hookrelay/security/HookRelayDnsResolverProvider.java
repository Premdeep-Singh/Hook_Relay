package com.hookrelay.security;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.net.spi.InetAddressResolver;
import java.net.spi.InetAddressResolverProvider;
import java.util.List;
import java.util.stream.Stream;

/**
 * Java 21 {@link InetAddressResolverProvider} that enforces SSRF IP restrictions at socket
 * resolution time for outbound webhook delivery threads, preventing DNS rebinding TOCTOU bypasses.
 */
public class HookRelayDnsResolverProvider extends InetAddressResolverProvider {

    private static volatile boolean allowPrivateDestinations = false;
    private static final ThreadLocal<Boolean> FORCE_ENFORCEMENT = ThreadLocal.withInitial(() -> Boolean.FALSE);
    private static final ThreadLocal<Boolean> BYPASS_ENFORCEMENT = ThreadLocal.withInitial(() -> Boolean.FALSE);

    public static void setAllowPrivateDestinations(boolean allow) {
        allowPrivateDestinations = allow;
    }

    public static void setForceEnforcementForCurrentThread(boolean enforce) {
        if (enforce) {
            FORCE_ENFORCEMENT.set(Boolean.TRUE);
        } else {
            FORCE_ENFORCEMENT.remove();
        }
    }

    public static void setBypassForCurrentThread(boolean bypass) {
        if (bypass) {
            BYPASS_ENFORCEMENT.set(Boolean.TRUE);
        } else {
            BYPASS_ENFORCEMENT.remove();
        }
    }

    @Override
    public InetAddressResolver get(Configuration configuration) {
        return wrapResolver(configuration.builtinResolver());
    }

    public static InetAddressResolver wrapResolver(InetAddressResolver delegate) {
        return new InetAddressResolver() {
            @Override
            public Stream<InetAddress> lookupByName(String host, LookupPolicy policy) throws UnknownHostException {
                boolean enforce = !allowPrivateDestinations && shouldEnforceForCurrentThread();
                if (enforce && DestinationValidator.isProhibitedHostname(host)) {
                    throw new UnknownHostException("Blocked prohibited destination hostname: " + host);
                }

                List<InetAddress> resolved = delegate.lookupByName(host, policy).toList();
                if (enforce) {
                    for (InetAddress addr : resolved) {
                        if (DestinationValidator.isProhibitedIpAddress(addr)) {
                            throw new UnknownHostException(
                                    "Blocked SSRF DNS resolution to prohibited IP for host: " + host);
                        }
                    }
                }
                return resolved.stream();
            }

            @Override
            public String lookupByAddress(byte[] addr) throws UnknownHostException {
                return delegate.lookupByAddress(addr);
            }
        };
    }

    @Override
    public String name() {
        return "hookrelay-ssrf-dns-resolver";
    }

    private static boolean shouldEnforceForCurrentThread() {
        if (Boolean.TRUE.equals(BYPASS_ENFORCEMENT.get())) {
            return false;
        }
        if (Boolean.TRUE.equals(FORCE_ENFORCEMENT.get())) {
            return true;
        }
        String threadName = Thread.currentThread().getName();
        return threadName.startsWith("hookrelay-http-")
                || threadName.startsWith("hookrelay-delivery-")
                || threadName.startsWith("HttpClient-");
    }
}
