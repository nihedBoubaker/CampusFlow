package com.campusflow.academic;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@SpringBootApplication(scanBasePackages = "com.campusflow")
@ConfigurationPropertiesScan("com.campusflow")
@EntityScan(basePackages = "com.campusflow.academic.entity")
@EnableJpaRepositories(basePackages = "com.campusflow.academic.repository")
@EnableFeignClients(basePackages = "com.campusflow.academic.client")
@EnableDiscoveryClient
public class AcademicServiceApplication {

    public static void main(String[] args) {
        SpringApplication.run(AcademicServiceApplication.class, args);
    }
}
