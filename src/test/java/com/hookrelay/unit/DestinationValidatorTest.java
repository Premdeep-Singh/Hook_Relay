package com.hookrelay.unit;

import com.hookrelay.config.HookRelayProperties;
import com.hookrelay.exception.BadRequestException;
import com.hookrelay.security.DestinationValidator;
import com.hookrelay.security.HookRelayDnsResolverProvider;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.net.spi.InetAddressResolver;
import java.net.spi.InetAddressResolverProvider;
import java.util.ServiceLoader;
import java.util.stream.Stream;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DestinationValidatorTest {

    private HookRelayProperties properties;
    private DestinationValidator validator;

    @BeforeEach
    void setUp() {
        properties = new HookRelayProperties();
        properties.getSecurity().setAllowPrivateDestinations(false);
        HookRelayDnsResolverProvider.setAllowPrivateDestinations(false);
        validator = new DestinationValidator(properties);
    }

    @AfterEach
    void tearDown() {
        HookRelayDnsResolverProvider.setForceEnforcementForCurrentThread(false);
        HookRelayDnsResolverProvider.setAllowPrivateDestinations(false);
    }

    @Test
    void rejectsInvalidSchemesAndUserInfoAndProhibitedHosts() {
        assertThatThrownBy(() -> validator.validateForConfiguration("ftp://93.184.216.34/hook"))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> validator.validateForConfiguration("https://user:pass@93.184.216.34/hook"))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> validator.validateForConfiguration("http://localhost:8080/hook"))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> validator.validateForConfiguration("http://localhost.:8080/hook"))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> validator.validateForConfiguration("http://metadata.internal/latest"))
                .isInstanceOf(BadRequestException.class);
        assertThatThrownBy(() -> validator.validateForConfiguration("http://metadata.internal./latest"))
                .isInstanceOf(BadRequestException.class);
    }

    @Test
    void blocksPrivateLoopbackLinkLocalAndReservedAddresses() throws Exception {
        assertThat(DestinationValidator.isProhibitedIpAddress(InetAddress.getByAddress(new byte[]{127, 0, 0, 1}))).isTrue();
        assertThat(DestinationValidator.isProhibitedIpAddress(InetAddress.getByAddress(new byte[]{10, 0, 0, 5}))).isTrue();
        assertThat(DestinationValidator.isProhibitedIpAddress(InetAddress.getByAddress(new byte[]{(byte) 172, 16, 0, 1}))).isTrue();
        assertThat(DestinationValidator.isProhibitedIpAddress(InetAddress.getByAddress(new byte[]{(byte) 192, (byte) 168, 1, 10}))).isTrue();
        assertThat(DestinationValidator.isProhibitedIpAddress(InetAddress.getByAddress(new byte[]{(byte) 169, (byte) 254, (byte) 169, (byte) 254}))).isTrue();
        assertThat(DestinationValidator.isProhibitedIpAddress(InetAddress.getByAddress(new byte[]{100, 64, 0, 1}))).isTrue();
        assertThat(DestinationValidator.isProhibitedIpAddress(InetAddress.getByAddress(new byte[]{0, 0, 0, 0}))).isTrue();
        assertThat(DestinationValidator.isProhibitedIpAddress(InetAddress.getByAddress(new byte[]{(byte) 224, 0, 0, 1}))).isTrue();
        assertThat(DestinationValidator.isProhibitedIpAddress(InetAddress.getByName("::1"))).isTrue();
        assertThat(DestinationValidator.isProhibitedIpAddress(InetAddress.getByName("fc00::1"))).isTrue();
        assertThat(DestinationValidator.isProhibitedIpAddress(InetAddress.getByName("fe80::1"))).isTrue();

        assertThat(DestinationValidator.isProhibitedIpAddress(InetAddress.getByAddress(new byte[]{93, (byte) 184, (byte) 216, 34}))).isFalse();
        assertThat(DestinationValidator.isProhibitedIpAddress(InetAddress.getByName("2606:2800:220:1:248:1893:25c8:1946"))).isFalse();
    }

    @Test
    void validateForDeliveryAllowsPublicIpLiteralAndBlocksPrivateIpLiteral() {
        DestinationValidator.DeliveryValidationResult valid =
                validator.validateForDelivery("https://93.184.216.34/webhook");
        assertThat(valid.valid()).isTrue();
        assertThat(valid.prohibited()).isFalse();

        DestinationValidator.DeliveryValidationResult blocked =
                validator.validateForDelivery("http://169.254.169.254/latest/meta-data/");
        assertThat(blocked.valid()).isFalse();
        assertThat(blocked.prohibited()).isTrue();
    }

    @Test
    void java21DnsResolverProviderIsRegisteredAndBlocksReboundPrivateIps() throws Exception {
        boolean registered = ServiceLoader.load(InetAddressResolverProvider.class).stream()
                .anyMatch(p -> p.type().equals(HookRelayDnsResolverProvider.class));
        assertThat(registered).isTrue();

        InetAddressResolver mockBuiltin = new InetAddressResolver() {
            @Override
            public Stream<InetAddress> lookupByName(String host, LookupPolicy policy) throws UnknownHostException {
                if ("rebind.example.com".equals(host)) {
                    return Stream.of(InetAddress.getByAddress(host, new byte[]{(byte) 169, (byte) 254, (byte) 169, (byte) 254}));
                }
                return Stream.of(InetAddress.getByAddress(host, new byte[]{93, (byte) 184, (byte) 216, 34}));
            }

            @Override
            public String lookupByAddress(byte[] addr) {
                return "example.com";
            }
        };
        InetAddressResolver resolver = HookRelayDnsResolverProvider.wrapResolver(mockBuiltin);

        InetAddressResolver.LookupPolicy policy = InetAddressResolver.LookupPolicy.of(
                InetAddressResolver.LookupPolicy.IPV4 | InetAddressResolver.LookupPolicy.IPV6);
        HookRelayDnsResolverProvider.setForceEnforcementForCurrentThread(true);
        assertThatThrownBy(() -> resolver.lookupByName("rebind.example.com", policy))
                .isInstanceOf(UnknownHostException.class)
                .hasMessageContaining("SSRF");

        assertThat(resolver.lookupByName("public.example.com", policy).toList())
                .hasSize(1);

        HookRelayDnsResolverProvider.setAllowPrivateDestinations(true);
        assertThat(resolver.lookupByName("rebind.example.com", policy).toList())
                .hasSize(1);
    }

    @Test
    void enforcesResolverOnHttpClientThreadsAndClassifiesSsrfAsProhibitedOnDeliveryThreads() throws Exception {
        InetAddressResolver mockBuiltin = new InetAddressResolver() {
            @Override
            public Stream<InetAddress> lookupByName(String host, LookupPolicy policy) throws UnknownHostException {
                return Stream.of(InetAddress.getByAddress(host, new byte[]{127, 0, 0, 1}));
            }

            @Override
            public String lookupByAddress(byte[] addr) {
                return "localhost";
            }
        };
        InetAddressResolver resolver = HookRelayDnsResolverProvider.wrapResolver(mockBuiltin);
        InetAddressResolver.LookupPolicy policy = InetAddressResolver.LookupPolicy.of(
                InetAddressResolver.LookupPolicy.IPV4 | InetAddressResolver.LookupPolicy.IPV6);

        String originalName = Thread.currentThread().getName();
        try {
            Thread.currentThread().setName("hookrelay-http-1");
            assertThatThrownBy(() -> resolver.lookupByName("rebind.example.com", policy))
                    .isInstanceOf(UnknownHostException.class)
                    .hasMessageContaining("SSRF");

            Thread.currentThread().setName("hookrelay-delivery-1");
            DestinationValidator.DeliveryValidationResult result =
                    validator.validateForDelivery("http://127.0.0.1:8080/hook");
            assertThat(result.valid()).isFalse();
            assertThat(result.prohibited()).isTrue();

            // Verify bypass allows DestinationValidator to inspect the resolved address directly
            HookRelayDnsResolverProvider.setBypassForCurrentThread(true);
            assertThat(resolver.lookupByName("rebind.example.com", policy).toList()).hasSize(1);
            HookRelayDnsResolverProvider.setBypassForCurrentThread(false);
            assertThatThrownBy(() -> resolver.lookupByName("rebind.example.com", policy))
                    .isInstanceOf(UnknownHostException.class);
        } finally {
            HookRelayDnsResolverProvider.setBypassForCurrentThread(false);
            Thread.currentThread().setName(originalName);
        }
    }
}
