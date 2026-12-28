package gr.cecloud.common;

/** Domain exceptions mapped to HTTP status codes by {@link ApiExceptionHandler}. */
public final class Errors {

    private Errors() {
    }

    /** 404. Also used when a record exists but belongs to another tenant, so existence is not revealed. */
    public static class NotFoundException extends RuntimeException {
        public NotFoundException() {
            super("not found");
        }
    }

    /**
     * 422. {@code code} is a message key in {@code i18n/messages*.properties}; the handler resolves it in the
     * caller's language and the UI shows it as-is.
     */
    public static class BusinessRuleException extends RuntimeException {
        private final transient Object[] args;

        public BusinessRuleException(String code, Object... args) {
            super(code);
            this.args = args;
        }

        public String code() {
            return getMessage();
        }

        public Object[] args() {
            return args;
        }
    }

    /** 412: a manufacturer must accept the terms of use before using the app (legacy TERMS_NOT_ACCEPTED). */
    public static class TermsNotAcceptedException extends RuntimeException {
        public TermsNotAcceptedException() {
            super("TERMS_NOT_ACCEPTED");
        }
    }

    public static NotFoundException notFound() {
        return new NotFoundException();
    }

    public static BusinessRuleException rule(String code, Object... args) {
        return new BusinessRuleException(code, args);
    }
}
