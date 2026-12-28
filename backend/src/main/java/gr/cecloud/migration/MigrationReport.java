package gr.cecloud.migration;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** What the importer read, wrote and skipped. Issues name legacy ids only, never personal data. */
public final class MigrationReport {

    public record Issue(String entity, String legacyId, String reason) {
    }

    /** Per entity: rows in the legacy database and rows imported. */
    public record Count(long source, long imported) {
    }

    final Instant startedAt = Instant.now();
    Instant finishedAt;
    boolean dryRun;
    /** Per entity: what this run added, found or left out. */
    final Map<String, Long> rows = new TreeMap<>();
    boolean failed;
    final Map<String, Count> counts = new LinkedHashMap<>();
    final Map<String, Long> files = new TreeMap<>();
    final List<Issue> issues = new ArrayList<>();

    public boolean failed() {
        return failed;
    }

    public Map<String, Count> counts() {
        return counts;
    }

    public Map<String, Long> rows() {
        return rows;
    }

    /** E.g. {@code row("unit: added")}. */
    public long row(String outcome) {
        return rows.getOrDefault(outcome, 0L);
    }

    void add(String outcome) {
        rows.merge(outcome, 1L, Long::sum);
    }

    public Map<String, Long> files() {
        return files;
    }

    public List<Issue> issues() {
        return issues;
    }

    void issue(String entity, Object legacyId, String reason) {
        issues.add(new Issue(entity, String.valueOf(legacyId), reason));
    }

    void file(String outcome) {
        files.merge(outcome, 1L, Long::sum);
    }

    String markdown() {
        StringBuilder s = new StringBuilder("# CE Cloud v2 → v3 migration report\n\n");
        s.append("- started: ").append(startedAt).append("\n- finished: ").append(finishedAt)
                .append("\n- dry run (nothing saved): ").append(dryRun).append("\n- failed: ").append(failed)
                .append("\n\n## This run\n\n| Outcome | Count |\n| --- | ---: |\n");
        rows.forEach((k, v) -> s.append("| ").append(k).append(" | ").append(v).append(" |\n"));
        s.append("\n## Rows in total\n\n")
                .append("| Entity | Legacy rows | Imported (legacy_id set) | Difference |\n| --- | ---: | ---: | ---: |\n");
        counts.forEach((k, c) -> s.append("| ").append(k).append(" | ").append(c.source()).append(" | ")
                .append(c.imported()).append(" | ").append(c.source() - c.imported()).append(" |\n"));
        s.append("\n## Files\n\n| Outcome | Count |\n| --- | ---: |\n");
        files.forEach((k, v) -> s.append("| ").append(k).append(" | ").append(v).append(" |\n"));
        s.append("\n## Issues (").append(issues.size()).append(")\n\n");
        if (issues.isEmpty()) {
            s.append("None.\n");
        } else {
            s.append("| Entity | Legacy id | Reason |\n| --- | --- | --- |\n");
            issues.forEach(i -> s.append("| ").append(i.entity()).append(" | ").append(i.legacyId()).append(" | ")
                    .append(i.reason().replace("|", "\\|")).append(" |\n"));
        }
        return s.toString();
    }
}
