package com.hookrelay;

import com.hookrelay.config.HookRelayProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableScheduling;

import java.security.Security;

@SpringBootApplication
@EnableScheduling
@EnableConfigurationProperties(HookRelayProperties.class)
public class HookRelayApplication {

    static {
        // Configure short DNS cache TTLs before InetAddress initializes its static cache policy.
        Security.setProperty("networkaddress.cache.ttl", "5");
        Security.setProperty("networkaddress.cache.negative.ttl", "1");
    }

    public static void main(String[] args) {
        SpringApplication.run(HookRelayApplication.class, args);
    }
}
