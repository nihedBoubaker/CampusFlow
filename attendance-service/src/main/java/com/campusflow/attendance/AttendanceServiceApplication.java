package com.campusflow.attendance;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.cloud.client.discovery.EnableDiscoveryClient;
import org.springframework.cloud.openfeign.EnableFeignClients;
import org.springframework.data.jpa.repository.config.EnableJpaRepositories;

@SpringBootApplication(scanBasePackages = "com.campusflow")
@ConfigurationPropertiesScan("com.campusflow")
@EntityScan(basePackages = "com.campusflow.attendance.entity")
@EnableJpaRepositories(basePackages = "com.campusflow.attendance.repository")
@EnableFeignClients(basePackages = "com.campusflow.attendance.client")
@EnableDiscoveryClient
public class AttendanceServiceApplication {

    public static void main(String[] args) {

        System.out.println("RABBITMQ_PASSWORD exists: "
                + (System.getenv("RABBITMQ_PASSWORD") != null));

        SpringApplication.run(AttendanceServiceApplication.class, args);
    }
}
