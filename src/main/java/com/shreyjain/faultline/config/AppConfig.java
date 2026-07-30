package com.shreyjain.faultline.config;

import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.concurrent.Executor;

@Configuration
public class AppConfig {
    @Bean(name = "faultlineTaskExecutor")
    public Executor faultlineTaskExecutor() {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(4);
        executor.setMaxPoolSize(16);
        executor.setQueueCapacity(500);
        executor.setThreadNamePrefix("faultline-worker-");
        executor.initialize();
        return executor;
    }

    @Bean
    public OpenAPI faultlineOpenApi() {
        return new OpenAPI().info(new Info()
                .title("FaultLine Workflow Engine API")
                .version("0.1.0")
                .description("Submit DAG workflows, execute tasks, inspect events, and replay failures."));
    }
}
