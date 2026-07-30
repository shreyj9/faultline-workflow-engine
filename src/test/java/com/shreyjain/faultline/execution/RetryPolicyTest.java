package com.shreyjain.faultline.execution;

import com.shreyjain.faultline.config.FaultlineProperties;
import com.shreyjain.faultline.execution.ExecutionEngine.RetryPolicy;
import org.junit.jupiter.api.Test;
import java.time.Duration;
import static org.assertj.core.api.Assertions.assertThat;

class RetryPolicyTest {
    @Test void backsOffExponentiallyAndCapsDelay() {
        RetryPolicy policy = new RetryPolicy(new FaultlineProperties(
                new FaultlineProperties.Scheduler(false, 10, Duration.ofSeconds(1)),
                new FaultlineProperties.Lease(Duration.ofSeconds(30)),
                new FaultlineProperties.Retry(Duration.ofSeconds(1), Duration.ofSeconds(5))));
        assertThat(policy.delay(1)).isEqualTo(Duration.ofSeconds(1));
        assertThat(policy.delay(2)).isEqualTo(Duration.ofSeconds(2));
        assertThat(policy.delay(3)).isEqualTo(Duration.ofSeconds(4));
        assertThat(policy.delay(4)).isEqualTo(Duration.ofSeconds(5));
    }
}
