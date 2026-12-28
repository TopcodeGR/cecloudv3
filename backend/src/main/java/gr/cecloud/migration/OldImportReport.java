package gr.cecloud.migration;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** What one run of {@link OldImporter} added and left out. Names old ids only, never personal data. */
public final class OldImportReport {

    final Instant startedAt = Instant.now();
    final boolean dryRun;
    boolean failed;
    private final Map<String, Long> outcomes = new TreeMap<>();
    private final List<MigrationReport.Issue> issues = new ArrayList<>();

    OldImportReport(boolean dryRun) {
        this.dryRun = dryRun;
    }

    public boolean failed() {
        return failed;
    }

    /** E.g. {@code count("unit: added")}. */
    public synchronized long count(String outcome) {
        return outcomes.getOrDefault(outcome, 0L);
    }

    public synchronized Map<String, Long> outcomes() {
        return new TreeMap<>(outcomes);
    }

    public synchronized List<MigrationReport.Issue> issues() {
        return Collections.unmodifiableList(new ArrayList<>(issues));
    }

    synchronized void add(String outcome, long n) {
        if (n > 0) {
            outcomes.merge(outcome, n, Long::sum);
        }
    }

    void add(String outcome) {
        add(outcome, 1);
    }

    synchronized void issue(String entity, String oldId, String reason) {
        issues.add(new MigrationReport.Issue(entity, oldId, reason));
    }

    synchronized String summary() {
        StringBuilder s = new StringBuilder("# Oldest CE Cloud → v3 import report\n\n- started: ").append(startedAt)
                .append("\n- finished: ").append(Instant.now())
                .append("\n- dry run (nothing saved): ").append(dryRun)
                .append("\n- failed: ").append(failed)
                .append("\n\n| Outcome | Count |\n| --- | ---: |\n");
        outcomes.forEach((k, v) -> s.append("| ").append(k).append(" | ").append(v).append(" |\n"));
        return s.toString();
    }

    synchronized String markdown() {
        StringBuilder s = new StringBuilder(summary()).append("\n## Issues (").append(issues.size()).append(")\n\n");
        s.append("| Entity | Old id | Reason |\n| --- | --- | --- |\n");
        issues.forEach(i -> s.append("| ").append(i.entity()).append(" | ").append(i.legacyId()).append(" | ")
                .append(i.reason().replace("|", "\\|")).append(" |\n"));
        return s.toString();
    }
}
