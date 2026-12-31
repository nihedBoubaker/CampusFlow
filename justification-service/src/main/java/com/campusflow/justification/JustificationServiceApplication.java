package com.campusflow.justification;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@SpringBootApplication(scanBasePackages = "com.campusflow")
@ConfigurationPropertiesScan("com.campusflow")
@EntityScan(basePackages = "com.campusflow.justification.entity")
@EnableJpaRepositories(basePackages = "com.campusflow.justification.repository")
@EnableFeignClients(basePackages = "com.campusflow.justification.client")
@EnableDiscoveryClient
public class JustificationServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(JustificationServiceApplication.class, args);
    }
}
