package gr.cecloud.security;

import gr.cecloud.manufacturer.ManufacturerRepository;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.ResponseEntity;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.authentication.session.ChangeSessionIdAuthenticationStrategy;
import org.springframework.security.web.context.SecurityContextRepository;
import org.springframework.security.web.csrf.CookieCsrfTokenRepository;
import org.springframework.security.web.csrf.CsrfAuthenticationStrategy;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/auth")
public class AuthController {

    public record LoginRequest(@NotNull @Size(max = 250) String username, @NotNull @Size(max = 200) String password) {
    }

    public record ManufacturerInfo(Long id, String businessName, String language, boolean termsAccepted) {
    }

    public record Me(Long userId, String username, String role, ManufacturerInfo manufacturer) {
    }

    private final LoginService loginService;
    private final SecurityContextRepository contextRepository;
    private final ManufacturerRepository manufacturers;
    private final MessageSource messages;
    private final ChangeSessionIdAuthenticationStrategy rotateSession = new ChangeSessionIdAuthenticationStrategy();
    private final CsrfAuthenticationStrategy rotateCsrf =
            new CsrfAuthenticationStrategy(CookieCsrfTokenRepository.withHttpOnlyFalse());

    public AuthController(LoginService loginService, SecurityContextRepository contextRepository,
                          ManufacturerRepository manufacturers, MessageSource messages) {
        this.loginService = loginService;
        this.contextRepository = contextRepository;
        this.manufacturers = manufacturers;
        this.messages = messages;
    }

    /** Session login: the session id and the CSRF token are rotated on success. */
    @PostMapping("/login")
    public Me login(@Valid @RequestBody LoginRequest body, HttpServletRequest request, HttpServletResponse response) {
        AppPrincipal principal = loginService.authenticate(body.username(), body.password());
        Authentication auth = UsernamePasswordAuthenticationToken.authenticated(principal, null,
                List.of(new SimpleGrantedAuthority("ROLE_" + principal.role())));
        request.getSession(true);
        rotateSession.onAuthentication(auth, request, response);
        rotateCsrf.onAuthentication(auth, request, response);
        // The rotated token is deferred; load it so the new XSRF-TOKEN cookie goes out with this response.
        var csrf = (org.springframework.security.web.csrf.CsrfToken) request.getAttribute(
                org.springframework.security.web.csrf.CsrfToken.class.getName());
        if (csrf != null) {
            csrf.getToken();
        }
        SecurityContext context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(auth);
        SecurityContextHolder.setContext(context);
        contextRepository.saveContext(context, request, response);
        return me(principal);
    }

    /** The current user, or 204 when nobody is logged in (lets the SPA start without an error). */
    @GetMapping("/me")
    @Transactional(readOnly = true)
    public ResponseEntity<Me> me() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !(auth.getPrincipal() instanceof AppPrincipal p)) {
            return ResponseEntity.noContent().build();
        }
        return ResponseEntity.ok(me(p));
    }

    private Me me(AppPrincipal p) {
        ManufacturerInfo m = p.manufacturerId() == null ? null : manufacturers.findById(p.manufacturerId())
                .map(x -> new ManufacturerInfo(x.getId(), x.getBusinessName(), x.getLanguage(), x.isTermsAccepted()))
                .orElse(null);
        return new Me(p.userId(), p.username(), p.role(), m);
    }

    @ExceptionHandler(BadCredentialsException.class)
    ResponseEntity<ProblemDetail> badCredentials() {
        String detail = messages.getMessage("auth.badCredentials", null, LocaleContextHolder.getLocale());
        return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
                .body(ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, detail));
    }
}
