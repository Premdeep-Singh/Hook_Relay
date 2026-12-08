package com.hookrelay.config;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

@Validated
@ConfigurationProperties(prefix = "hookrelay")
public class HookRelayProperties {

    private Admin admin = new Admin();
    private Worker worker = new Worker();
    private Http http = new Http();
    private Queue queue = new Queue();
    private Retry retry = new Retry();
    private Retention retention = new Retention();
    private Security security = new Security();
    private Demo demo = new Demo();

    public Admin getAdmin() {
        return admin;
    }

    public void setAdmin(Admin admin) {
        this.admin = admin;
    }

    public Worker getWorker() {
        return worker;
    }

    public void setWorker(Worker worker) {
        this.worker = worker;
    }

    public Http getHttp() {
        return http;
    }

    public void setHttp(Http http) {
        this.http = http;
    }

    public Queue getQueue() {
        return queue;
    }

    public void setQueue(Queue queue) {
        this.queue = queue;
    }

    public Retry getRetry() {
        return retry;
    }

    public void setRetry(Retry retry) {
        this.retry = retry;
    }

    public Retention getRetention() {
        return retention;
    }

    public void setRetention(Retention retention) {
        this.retention = retention;
    }

    public Security getSecurity() {
        return security;
    }

    public void setSecurity(Security security) {
        this.security = security;
    }

    public Demo getDemo() {
        return demo;
    }

    public void setDemo(Demo demo) {
        this.demo = demo;
    }

    public static class Admin {
        @NotBlank
        private String username = "admin";
        @NotBlank
        private String password = "admin";

        public String getUsername() {
            return username;
        }

        public void setUsername(String username) {
            this.username = username;
        }

        public String getPassword() {
            return password;
        }

        public void setPassword(String password) {
            this.password = password;
        }
    }

    public static class Worker {
        @Min(1)
        private int count = 10;
        @Min(100)
        private long pollIntervalMs = 1000L;
        @Min(5)
        private int leaseSeconds = 60;
        @Min(1000)
        private long recoveryIntervalMs = 15000L;
        @Min(5000)
        private long cleanupIntervalMs = 3600000L;
        @Min(1)
        private int shutdownAwaitSeconds = 25;

        public int getCount() {
            return count;
        }

        public void setCount(int count) {
            this.count = count;
        }

        public long getPollIntervalMs() {
            return pollIntervalMs;
        }

        public void setPollIntervalMs(long pollIntervalMs) {
            this.pollIntervalMs = pollIntervalMs;
        }

        public int getLeaseSeconds() {
            return leaseSeconds;
        }

        public void setLeaseSeconds(int leaseSeconds) {
            this.leaseSeconds = leaseSeconds;
        }

        public long getRecoveryIntervalMs() {
            return recoveryIntervalMs;
        }

        public void setRecoveryIntervalMs(long recoveryIntervalMs) {
            this.recoveryIntervalMs = recoveryIntervalMs;
        }

        public long getCleanupIntervalMs() {
            return cleanupIntervalMs;
        }

        public void setCleanupIntervalMs(long cleanupIntervalMs) {
            this.cleanupIntervalMs = cleanupIntervalMs;
        }

        public int getShutdownAwaitSeconds() {
            return shutdownAwaitSeconds;
        }

        public void setShutdownAwaitSeconds(int shutdownAwaitSeconds) {
            this.shutdownAwaitSeconds = shutdownAwaitSeconds;
        }
    }

    public static class Http {
        @Min(100)
        private long connectTimeoutMs = 5000L;
        @Min(100)
        private long requestTimeoutMs = 10000L;

        public long getConnectTimeoutMs() {
            return connectTimeoutMs;
        }

        public void setConnectTimeoutMs(long connectTimeoutMs) {
            this.connectTimeoutMs = connectTimeoutMs;
        }

        public long getRequestTimeoutMs() {
            return requestTimeoutMs;
        }

        public void setRequestTimeoutMs(long requestTimeoutMs) {
            this.requestTimeoutMs = requestTimeoutMs;
        }
    }

    public static class Queue {
        @Min(1)
        private long maxSize = 100000L;
        @Min(1024)
        private int maxPayloadBytes = 1048576;

        public long getMaxSize() {
            return maxSize;
        }

        public void setMaxSize(long maxSize) {
            this.maxSize = maxSize;
        }

        public int getMaxPayloadBytes() {
            return maxPayloadBytes;
        }

        public void setMaxPayloadBytes(int maxPayloadBytes) {
            this.maxPayloadBytes = maxPayloadBytes;
        }
    }

    public static class Retry {
        @Min(1)
        private int defaultMaxAttempts = 5;
        @Min(100)
        private long defaultInitialDelayMs = 10000L;
        @Min(1000)
        private long defaultMaxDelayMs = 1800000L;
        @DecimalMin("1.0")
        private double backoffMultiplier = 2.0;
        @DecimalMin("0.0")
        @DecimalMax("0.5")
        private double jitterFactor = 0.2;

        public int getDefaultMaxAttempts() {
            return defaultMaxAttempts;
        }

        public void setDefaultMaxAttempts(int defaultMaxAttempts) {
            this.defaultMaxAttempts = defaultMaxAttempts;
        }

        public long getDefaultInitialDelayMs() {
            return defaultInitialDelayMs;
        }

        public void setDefaultInitialDelayMs(long defaultInitialDelayMs) {
            this.defaultInitialDelayMs = defaultInitialDelayMs;
        }

        public long getDefaultMaxDelayMs() {
            return defaultMaxDelayMs;
        }

        public void setDefaultMaxDelayMs(long defaultMaxDelayMs) {
            this.defaultMaxDelayMs = defaultMaxDelayMs;
        }

        public double getBackoffMultiplier() {
            return backoffMultiplier;
        }

        public void setBackoffMultiplier(double backoffMultiplier) {
            this.backoffMultiplier = backoffMultiplier;
        }

        public double getJitterFactor() {
            return jitterFactor;
        }

        public void setJitterFactor(double jitterFactor) {
            this.jitterFactor = jitterFactor;
        }
    }

    public static class Retention {
        @Min(60)
        private long defaultPendingSeconds = 86400L;
        @Min(1)
        private int completedDays = 7;
        @Min(1)
        private int deadLetterDays = 30;

        public long getDefaultPendingSeconds() {
            return defaultPendingSeconds;
        }

        public void setDefaultPendingSeconds(long defaultPendingSeconds) {
            this.defaultPendingSeconds = defaultPendingSeconds;
        }

        public int getCompletedDays() {
            return completedDays;
        }

        public void setCompletedDays(int completedDays) {
            this.completedDays = completedDays;
        }

        public int getDeadLetterDays() {
            return deadLetterDays;
        }

        public void setDeadLetterDays(int deadLetterDays) {
            this.deadLetterDays = deadLetterDays;
        }
    }

    public static class Security {
        private boolean allowPrivateDestinations = false;
        @Min(1)
        private int rateLimitRequestsPerSecond = 100;
        @Min(1)
        private int rateLimitBurst = 200;
        @Min(0)
        private long maxClockSkewSeconds = 300L;

        public boolean isAllowPrivateDestinations() {
            return allowPrivateDestinations;
        }

        public void setAllowPrivateDestinations(boolean allowPrivateDestinations) {
            this.allowPrivateDestinations = allowPrivateDestinations;
        }

        public int getRateLimitRequestsPerSecond() {
            return rateLimitRequestsPerSecond;
        }

        public void setRateLimitRequestsPerSecond(int rateLimitRequestsPerSecond) {
            this.rateLimitRequestsPerSecond = rateLimitRequestsPerSecond;
        }

        public int getRateLimitBurst() {
            return rateLimitBurst;
        }

        public void setRateLimitBurst(int rateLimitBurst) {
            this.rateLimitBurst = rateLimitBurst;
        }

        public long getMaxClockSkewSeconds() {
            return maxClockSkewSeconds;
        }

        public void setMaxClockSkewSeconds(long maxClockSkewSeconds) {
            this.maxClockSkewSeconds = maxClockSkewSeconds;
        }
    }

    public static class Demo {
        private boolean enabled = true;
        @Min(1)
        private int localPort = 8080;

        public boolean isEnabled() {
            return enabled;
        }

        public void setEnabled(boolean enabled) {
            this.enabled = enabled;
        }

        public int getLocalPort() {
            return localPort;
        }

        public void setLocalPort(int localPort) {
            this.localPort = localPort;
        }
    }
}
