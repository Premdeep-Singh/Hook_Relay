package com.hookrelay.config;

import com.hookrelay.security.HookRelayDnsResolverProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.net.http.HttpClient;
import java.security.Security;
import java.time.Duration;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

@Configuration
public class HttpClientConfig {

    @Bean
    public HttpClient deliveryHttpClient(HookRelayProperties properties) {
        // Ensure DNS cache TTLs and SSRF resolver configuration are applied.
        Security.setProperty("networkaddress.cache.ttl", "5");
        Security.setProperty("networkaddress.cache.negative.ttl", "1");
        HookRelayDnsResolverProvider.setAllowPrivateDestinations(
                properties.getSecurity().isAllowPrivateDestinations());

        AtomicInteger threadCounter = new AtomicInteger(1);
        return HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(properties.getHttp().getConnectTimeoutMs()))
                .followRedirects(HttpClient.Redirect.NEVER)
                .version(HttpClient.Version.HTTP_1_1)
                .executor(Executors.newCachedThreadPool(runnable -> {
                    Thread t = new Thread(runnable, "hookrelay-http-" + threadCounter.getAndIncrement());
                    t.setDaemon(true);
                    return t;
                }))
                .build();
    }
}
