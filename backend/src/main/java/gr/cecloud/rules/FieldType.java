package gr.cecloud.rules;

import gr.cecloud.rules.RuleFiles.FieldDef;

/**
 * A kind of declaration input, one Spring bean per kind. The UI renders an input per declared field from the
 * {@link #type()} name; adding a kind = one class here + a template version that uses it.
 */
public interface FieldType {

    /** The name used in rule files, e.g. {@code TEXT}. */
    String type();

    /** @return null when valid, otherwise a message key (resolved in the caller's language) */
    String validate(String value, FieldDef def);

    /** Text fields: free text up to {@code maxLength} (default 1000). */
    abstract class TextLike implements FieldType {
        @Override
        public String validate(String value, FieldDef def) {
            boolean blank = value == null || value.isBlank();
            if (blank) {
                return def.required() ? "declaration.field.required" : null;
            }
            int max = def.maxLength() == null ? 1000 : def.maxLength();
            return value.length() > max ? "declaration.field.tooLong" : null;
        }
    }

    @org.springframework.stereotype.Component
    class Text extends TextLike {
        @Override
        public String type() {
            return "TEXT";
        }
    }

    @org.springframework.stereotype.Component
    class LongText extends TextLike {
        @Override
        public String type() {
            return "LONG_TEXT";
        }
    }
}
