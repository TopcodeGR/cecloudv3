package gr.cecloud.migration;

import gr.cecloud.common.Errors;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Runs the importers in the background for the admin app, one run at a time. The last run is kept in memory only
 * (the application has exactly one instance); the full report is written by the importer, as with the scripts.
 */
@Service
public class MigrationService {

    public enum Source { V2, OLD }

    public enum State { RUNNING, DONE, FAILED }

    /** PENDING: files the check found and the import will copy. */
    enum Result { ADDED, UPDATED, EXISTING, LEFT_OUT, PENDING }

    public record SourceInfo(Source source, boolean available) {
    }

    public record Row(String entity, long added, long updated, long existing, long leftOut, long pending) {
    }

    public record Run(Source source, boolean dryRun, State state, Instant startedAt, Instant finishedAt,
                      List<Row> rows, List<MigrationReport.Issue> issues) {
    }

    /** @param run the current or last run, null when there was none since the application started */
    public record Status(List<SourceInfo> sources, Run run) {
    }

    private static final Logger log = LoggerFactory.getLogger(MigrationService.class);

    private final LegacyImporter v2;
    private final OldImporter old;
    private final MigrationProperties v2Props;
    private final OldMigrationProperties oldProps;
    private volatile Run run;

    MigrationService(LegacyImporter v2, OldImporter old, MigrationProperties v2Props, OldMigrationProperties oldProps) {
        this.v2 = v2;
        this.old = old;
        this.v2Props = v2Props;
        this.oldProps = oldProps;
    }

    public Status status() {
        return new Status(List.of(new SourceInfo(Source.V2, available(Source.V2)),
                new SourceInfo(Source.OLD, available(Source.OLD))), run);
    }

    public synchronized Status start(Source source, boolean dryRun) {
        if (!available(source)) {
            throw Errors.rule("migration.notConfigured");
        }
        if (run != null && run.state() == State.RUNNING) {
            throw Errors.rule("migration.running");
        }
        Run started = new Run(source, dryRun, State.RUNNING, Instant.now(), null, List.of(), List.of());
        run = started;
        log.info("{} of {} started from the admin app", dryRun ? "check" : "import", source);
        Thread.ofPlatform().name("migration").daemon().start(() -> execute(started));
        return status();
    }

    private void execute(Run started) {
        boolean failed = true;
        List<Row> rows = List.of();
        List<MigrationReport.Issue> issues = List.of();
        try {
            if (started.source() == Source.V2) {
                MigrationReport r = v2.run(started.dryRun());
                rows = new ArrayList<>(summarize(r.rows()));
                rows.addAll(summarize(files(r.files())));
                issues = r.issues();
                failed = r.failed();
            } else {
                OldImportReport r = old.run(started.dryRun());
                rows = summarize(r.outcomes());
                issues = r.issues();
                failed = r.failed();
            }
        } catch (RuntimeException e) {
            log.error("migration failed", e);
        } finally {
            // the text of an exception stays in the server log and report
            run = new Run(started.source(), started.dryRun(), failed ? State.FAILED : State.DONE, started.startedAt(),
                    Instant.now(), rows, issues.stream().filter(i -> !i.reason().startsWith("FAILED: ")).toList());
        }
    }

    private boolean available(Source source) {
        return source == Source.V2 ? set(v2Props.sourceUrl()) && set(v2Props.legacyS3())
                : set(oldProps.sourceUrl()) && set(oldProps.legacyS3());
    }

    private static boolean set(MigrationProperties.LegacyS3 s3) {
        return s3 != null && set(s3.accessKey()) && set(s3.secretKey());
    }

    private static boolean set(String value) {
        return value != null && !value.isBlank();
    }

    /** The v2 report counts document rows and their files separately. */
    private static Map<String, Long> files(Map<String, Long> outcomes) {
        Map<String, Long> renamed = new LinkedHashMap<>();
        outcomes.forEach((k, n) -> renamed.put(k.startsWith("document:") ? k.replaceFirst("document", "file") : k, n));
        return renamed;
    }

    /** One row per entity from the report's outcomes ("unit: added", "unit: deleted in v3, left out"...). */
    static List<Row> summarize(Map<String, Long> outcomes) {
        Map<String, Map<Result, Long>> byEntity = new LinkedHashMap<>();
        outcomes.forEach((outcome, n) -> {
            String[] p = outcome.split(": ", 2);
            byEntity.computeIfAbsent(p[0], e -> new EnumMap<>(Result.class)).merge(result(p[1]), n, Long::sum);
        });
        return byEntity.entrySet().stream().map(e -> new Row(e.getKey(), n(e, Result.ADDED), n(e, Result.UPDATED),
                n(e, Result.EXISTING), n(e, Result.LEFT_OUT), n(e, Result.PENDING))).toList();
    }

    private static long n(Map.Entry<String, Map<Result, Long>> row, Result result) {
        return row.getValue().getOrDefault(result, 0L);
    }

    private static Result result(String text) {
        if (text.equals("added") || text.startsWith("copied")) {
            return Result.ADDED;
        }
        if (text.startsWith("placeholder replaced")) {
            return Result.UPDATED;
        }
        if (text.startsWith("already") || text.equals("unit already has one in v3") || text.equals("v3 has its own")) {
            return Result.EXISTING;
        }
        return text.equals("still to copy") ? Result.PENDING : Result.LEFT_OUT;
    }
}
