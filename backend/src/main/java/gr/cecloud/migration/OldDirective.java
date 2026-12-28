package gr.cecloud.migration;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The old application kept directives as free text ("2006/42/ΕC , 2014/68/ΕC PE directive"), with Greek and
 * Latin letters mixed. The first act that v3 knows becomes the product's legal act; the rest stays, as typed,
 * as additional legislation.
 *
 * @param actCode     code of the v3 legal act, or null when the text names none that v3 has
 * @param additional  the other legislation, or null
 */
record OldDirective(String actCode, String additional) {

    private static final Map<String, String> ACTS = Map.of(
            "2006/42", "MD_2006_42", "2023/1230", "MR_2023_1230", "2014/35", "LVD_2014_35",
            "2014/30", "EMC_2014_30", "2014/53", "RED_2014_53", "2011/65", "ROHS_2011_65",
            "2009/48", "TSD_2009_48", "2023/988", "GPSR_2023_988", "2025/40", "PPWR_2025_40");
    /** The act number with what belongs to it: "/ΕC", " EK", "(LVD)". */
    private static final Pattern ACT = Pattern.compile(
            "(?<!\\d)(2006/42|2023/1230|2014/35|2014/30|2014/53|2011/65|2009/48|2023/988|2025/40)(?!\\d)"
                    + "(\\s*/?\\s*[EΕ][CUKEΕΚ](?![\\p{L}]))?(\\s*\\([^)]*\\))?");

    static OldDirective parse(String text) {
        if (text == null || text.isBlank()) {
            return new OldDirective("MD_2006_42", null); // what the old declaration printed for an empty field
        }
        Matcher m = ACT.matcher(text);
        if (!m.find()) {
            return new OldDirective(null, null);
        }
        String before = text.substring(0, m.start()).replaceAll("[\\s,·+-]+$", "").strip();
        String after = text.substring(m.end()).replaceAll("^[\\s,·+-]+", "").strip();
        String rest = before.isEmpty() ? after : after.isEmpty() ? before : before + ", " + after;
        // a leftover without a number is only a description of the act itself ("Machine Directive")
        return new OldDirective(ACTS.get(m.group(1)), rest.matches(".*\\d{2,4}/\\d+.*") ? rest : null);
    }
}
