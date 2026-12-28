package gr.cecloud.rules;

import gr.cecloud.rules.RuleFiles.SectionDef;

/**
 * A kind of declaration section, one Spring bean per kind, rendering one numbered section of the declaration
 * as XHTML. A new kind = one class + a template version that uses it; the existing templates are untouched.
 */
public interface SectionKind {

    String kind();

    /** Checks a section definition while the rule file loads; throws {@link IllegalStateException} if invalid. */
    default void check(SectionDef section, RuleFiles.DeclarationTemplateFile file) {
    }

    String render(SectionDef section, DeclarationData data);
}
