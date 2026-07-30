package com.shreyjain.faultline.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

import java.time.Duration;

@ConfigurationProperties(prefix = "faultline")
public record FaultlineProperties(Scheduler scheduler, Lease lease, Retry retry) {
    public FaultlineProperties {
        scheduler = scheduler == null ? new Scheduler(true, 100, Duration.ofSeconds(1)) : scheduler;
        lease = lease == null ? new Lease(Duration.ofSeconds(30)) : lease;
        retry = retry == null ? new Retry(Duration.ofSeconds(1), Duration.ofMinutes(5)) : retry;
    }

    public record Scheduler(boolean enabled, int batchSize, Duration fixedDelay) {
        public Scheduler {
            batchSize = batchSize < 1 ? 100 : batchSize;
            fixedDelay = fixedDelay == null ? Duration.ofSeconds(1) : fixedDelay;
        }
    }

    public record Lease(Duration duration) {
        public Lease {
            duration = duration == null ? Duration.ofSeconds(30) : duration;
        }
    }

    public record Retry(Duration baseDelay, Duration maxDelay) {
        public Retry {
            baseDelay = baseDelay == null ? Duration.ofSeconds(1) : baseDelay;
            maxDelay = maxDelay == null ? Duration.ofMinutes(5) : maxDelay;
        }
    }
}
