package com.shreyjain.faultline;

import com.shreyjain.faultline.config.FaultlineProperties;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;

@SpringBootApplication
@EnableAsync
@EnableScheduling
@EnableConfigurationProperties(FaultlineProperties.class)
public class FaultlineApplication {
    public static void main(String[] args) {
        SpringApplication.run(FaultlineApplication.class, args);
    }
}
