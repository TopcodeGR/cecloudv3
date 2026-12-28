package gr.cecloud;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/** No in-memory user store: logins are app_user rows (otherwise Boot would print a generated password). */
@SpringBootApplication(exclude = org.springframework.boot.security.autoconfigure.UserDetailsServiceAutoConfiguration.class)
@ConfigurationPropertiesScan
public class CecloudApplication {

    public static void main(String[] args) {
        SpringApplication.run(CecloudApplication.class, args);
    }
}
