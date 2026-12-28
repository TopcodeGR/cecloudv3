package gr.cecloud.security;

import gr.cecloud.manufacturer.ManufacturerRepository;
import gr.cecloud.user.AppUserRepository;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import jakarta.servlet.http.HttpSession;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ProblemDetail;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.json.JsonMapper;

import java.io.IOException;

/**
 * Runs on every authenticated API request:
 * <ol>
 *   <li>a session whose user was deleted or disabled is ended (401);</li>
 *   <li>a manufacturer who has not accepted the terms gets 412 TERMS_NOT_ACCEPTED, except on the auth and terms
 *       endpoints (legacy TermsFilter behaviour).</li>
 * </ol>
 */
@Component
public class SessionGateFilter extends OncePerRequestFilter {

    private final AppUserRepository users;
    private final ManufacturerRepository manufacturers;
    private final MessageSource messages;
    private final JsonMapper json;

    public SessionGateFilter(AppUserRepository users, ManufacturerRepository manufacturers, MessageSource messages,
                             JsonMapper json) {
        this.users = users;
        this.manufacturers = manufacturers;
        this.messages = messages;
        this.json = json;
    }

    @Override
    protected boolean shouldNotFilter(HttpServletRequest request) {
        String path = request.getRequestURI();
        return !path.startsWith("/api/") || path.startsWith("/api/public/") || path.startsWith("/api/external/") || path.equals("/api/auth/login");
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth != null && auth.getPrincipal() instanceof AppPrincipal p) {
            if (!users.existsByIdAndEnabledTrue(p.userId())) {
                HttpSession session = request.getSession(false);
                if (session != null) {
                    session.invalidate();
                }
                SecurityContextHolder.clearContext();
                response.setStatus(HttpStatus.UNAUTHORIZED.value());
                return;
            }
            String path = request.getRequestURI();
            boolean exempt = path.startsWith("/api/auth/") || path.startsWith("/api/terms");
            if (!p.isAdmin() && !exempt && p.manufacturerId() != null
                    && !manufacturers.isTermsAccepted(p.manufacturerId())) {
                ProblemDetail problem = ProblemDetail.forStatusAndDetail(HttpStatus.PRECONDITION_FAILED,
                        messages.getMessage("error.termsNotAccepted", null, LocaleContextHolder.getLocale()));
                problem.setProperty("code", "TERMS_NOT_ACCEPTED");
                response.setStatus(HttpStatus.PRECONDITION_FAILED.value());
                response.setContentType(MediaType.APPLICATION_PROBLEM_JSON_VALUE);
                response.setCharacterEncoding("UTF-8");
                response.getWriter().write(json.writeValueAsString(problem));
                return;
            }
        }
        chain.doFilter(request, response);
    }
}
