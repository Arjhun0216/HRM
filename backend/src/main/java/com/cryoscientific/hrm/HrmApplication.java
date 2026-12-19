package com.cryoscientific.hrm;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.autoconfigure.security.servlet.UserDetailsServiceAutoConfiguration;

// Exclude default generated-password user because we use our own MongoDB + JWT auth
@SpringBootApplication(exclude = UserDetailsServiceAutoConfiguration.class)
public class HrmApplication {

    public static void main(String[] args) {
        SpringApplication.run(HrmApplication.class, args);
    }
}
