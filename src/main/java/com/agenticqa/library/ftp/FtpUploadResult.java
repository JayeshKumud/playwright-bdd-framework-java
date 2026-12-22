package com.agenticqa.library.ftp;

import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.stream.Collectors;

/**
 * What {@link FtpUploader} did: every file it sent or failed to send, and the totals of the run. Times start once
 * every set has connected, so connecting is not part of them.
 */
public record FtpUploadResult(String target, int sets, long elapsedMs, List<FileUpload> uploads) {

    private static final int LISTED = 10;

    /** One file sent, or not: by which set, how many bytes, how long the transfer took, and the error if it failed. */
    public record FileUpload(Path file, String remoteName, int set, long bytes, long millis, String error) {

        public boolean succeeded() {
            return error == null;
        }
    }

    public List<FileUpload> succeeded() {
        return uploads.stream().filter(FileUpload::succeeded).toList();
    }

    public List<FileUpload> failed() {
        return uploads.stream().filter(upload -> !upload.succeeded()).toList();
    }

    public boolean allSucceeded() {
        return failed().isEmpty();
    }

    /** Bytes of the files sent. */
    public long bytesSent() {
        return succeeded().stream().mapToLong(FileUpload::bytes).sum();
    }

    /** Files sent per second, over the whole run. */
    public double filesPerSecond() {
        return elapsedMs == 0 ? 0 : succeeded().size() * 1000.0 / elapsedMs;
    }

    /** Megabytes (1024 x 1024 bytes) sent per second, over the whole run. */
    public double megabytesPerSecond() {
        return elapsedMs == 0 ? 0 : bytesSent() / 1048576.0 * 1000.0 / elapsedMs;
    }

    /**
     * The time per file that this percent of the sent files took at most (nearest rank): {@code percentileMs(95)}.
     * 0 if no file was sent.
     */
    public long percentileMs(double percent) {
        if (percent <= 0 || percent > 100) throw new IllegalArgumentException("percent must be above 0 and up to 100");
        long[] times = succeeded().stream().mapToLong(FileUpload::millis).sorted().toArray();
        if (times.length == 0) return 0;
        return times[(int) Math.ceil(percent / 100 * times.length) - 1];
    }

    /** The run in a few lines: totals, throughput, time per file, the slowest files and the first failures. */
    public String summary() {
        List<FileUpload> sent = succeeded();
        List<FileUpload> failed = failed();
        StringBuilder text = new StringBuilder(String.format(Locale.ROOT,
                "FTP upload to %s: %d of %d files sent, %d failed, in %.1f s with %d parallel sets%n"
                        + "  %.2f MB, %.1f files/s, %.2f MB/s%n"
                        + "  time per file: p50 %d ms, p90 %d ms, p95 %d ms, max %d ms",
                target, sent.size(), uploads.size(), failed.size(), elapsedMs / 1000.0, sets,
                bytesSent() / 1048576.0, filesPerSecond(), megabytesPerSecond(),
                percentileMs(50), percentileMs(90), percentileMs(95), percentileMs(100)));
        if (!sent.isEmpty()) {
            text.append(System.lineSeparator()).append("  slowest: ").append(sent.stream()
                    .sorted(Comparator.comparingLong(FileUpload::millis).reversed()).limit(5)
                    .map(upload -> upload.remoteName() + " (" + upload.millis() + " ms)")
                    .collect(Collectors.joining(", ")));
        }
        if (!failed.isEmpty()) {
            text.append(System.lineSeparator()).append("  failed").append(failed.size() > LISTED
                    ? " (first " + LISTED + " of " + failed.size() + ")" : "").append(':');
            failed.stream().limit(LISTED).forEach(upload -> text.append(System.lineSeparator()).append("    ")
                    .append(upload.remoteName()).append(" (set ").append(upload.set()).append("): ")
                    .append(upload.error()));
        }
        return text.toString();
    }

    /** Fails with the {@link #summary()} if any file was not sent. */
    public FtpUploadResult assertAllSucceeded() {
        if (!allSucceeded()) throw new AssertionError(summary());
        return this;
    }
}
