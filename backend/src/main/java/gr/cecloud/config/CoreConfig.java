package gr.cecloud.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;

import java.time.Clock;
import java.time.ZoneId;

@Configuration
public class CoreConfig {

    /** Dates (issue dates, rule validity) are judged in Greek local time. */
    @Bean
    Clock clock() {
        return Clock.system(ZoneId.of("Europe/Athens"));
    }

    /** BCrypt; also verifies the legacy $2a$/$2y$ hashes imported unchanged. */
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }
}
