package gr.cecloud.common;

import gr.cecloud.common.Errors.BusinessRuleException;
import gr.cecloud.common.Errors.NotFoundException;
import gr.cecloud.common.Errors.TermsNotAcceptedException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.MessageSource;
import org.springframework.context.i18n.LocaleContextHolder;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.LinkedHashMap;
import java.util.Map;

/** Every API error is an RFC 9457 ProblemDetail without stack traces or SQL. */
@RestControllerAdvice
public class ApiExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    private final MessageSource messages;

    public ApiExceptionHandler(MessageSource messages) {
        this.messages = messages;
    }

    @ExceptionHandler(NotFoundException.class)
    ProblemDetail notFound() {
        return problem(HttpStatus.NOT_FOUND, msg("error.notFound"));
    }

    @ExceptionHandler(NoResourceFoundException.class)
    ProblemDetail noResource() {
        return problem(HttpStatus.NOT_FOUND, msg("error.notFound"));
    }

    @ExceptionHandler(BusinessRuleException.class)
    ProblemDetail businessRule(BusinessRuleException e) {
        ProblemDetail p = problem(HttpStatus.UNPROCESSABLE_CONTENT,
                messages.getMessage(e.code(), e.args(), e.code(), LocaleContextHolder.getLocale()));
        p.setProperty("code", e.code());
        return p;
    }

    @ExceptionHandler(TermsNotAcceptedException.class)
    ProblemDetail terms() {
        ProblemDetail p = problem(HttpStatus.PRECONDITION_FAILED, msg("error.termsNotAccepted"));
        p.setProperty("code", "TERMS_NOT_ACCEPTED");
        return p;
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ProblemDetail invalid(MethodArgumentNotValidException e) {
        Map<String, String> fields = new LinkedHashMap<>();
        e.getBindingResult().getFieldErrors().forEach(fe -> fields.putIfAbsent(fe.getField(),
                messages.getMessage(fe, LocaleContextHolder.getLocale())));
        ProblemDetail p = problem(HttpStatus.BAD_REQUEST, msg("error.validation"));
        p.setProperty("fields", fields);
        return p;
    }

    @ExceptionHandler({HandlerMethodValidationException.class, HttpMessageNotReadableException.class,
            MethodArgumentTypeMismatchException.class, MultipartException.class})
    ProblemDetail badRequest(Exception e) {
        if (e instanceof MaxUploadSizeExceededException) {
            return problem(HttpStatus.CONTENT_TOO_LARGE, msg("error.fileTooLarge"));
        }
        log.debug("bad request: {}", e.getMessage());
        return problem(HttpStatus.BAD_REQUEST, msg("error.validation"));
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail conflict(DataIntegrityViolationException e) {
        log.warn("integrity violation: {}", e.getMostSpecificCause().getMessage());
        return problem(HttpStatus.CONFLICT, msg("error.conflict"));
    }

    @ExceptionHandler(AccessDeniedException.class)
    ProblemDetail denied() {
        return problem(HttpStatus.FORBIDDEN, msg("error.forbidden"));
    }

    @ExceptionHandler(Exception.class)
    ProblemDetail unexpected(Exception e) {
        log.error("unexpected error", e);
        return problem(HttpStatus.INTERNAL_SERVER_ERROR, msg("error.unexpected"));
    }

    private String msg(String key) {
        return messages.getMessage(key, null, key, LocaleContextHolder.getLocale());
    }

    private static ProblemDetail problem(HttpStatus status, String detail) {
        return ProblemDetail.forStatusAndDetail(status, detail);
    }
}
