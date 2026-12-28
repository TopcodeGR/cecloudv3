package gr.cecloud.config;

import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

/**
 * Serves the Angular app for client-side routes. Static files (with a dot) are served by Spring's resource
 * handler; /api and /actuator are never forwarded. Legacy entry points (/ui, /admin-ui) land on the new app;
 * /public-ui/** stays a real route because printed QR codes point there.
 */
@Controller
public class SpaController {

    @GetMapping({"/", "/login", "/terms", "/app", "/app/**", "/admin", "/admin/**", "/public-ui/**"})
    public String spa() {
        return "forward:/index.html";
    }

    @GetMapping({"/ui", "/ui/**", "/admin-ui", "/admin-ui/**"})
    public String legacyEntry() {
        return "redirect:/";
    }
}
