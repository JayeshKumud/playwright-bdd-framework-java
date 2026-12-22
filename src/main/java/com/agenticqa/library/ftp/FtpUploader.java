package com.agenticqa.library.ftp;

import com.agenticqa.library.ftp.FtpUploadResult.FileUpload;
import lombok.extern.slf4j.Slf4j;
import org.apache.commons.net.ftp.FTP;
import org.apache.commons.net.ftp.FTPClient;
import org.apache.commons.net.ftp.FTPReply;
import org.apache.commons.net.ftp.FTPSClient;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.stream.Stream;

/**
 * Sends every file of a local folder to an FTP (or FTPS) folder for load tests: the files are split into
 * {@code threads} sets, and each set is sent over its own connection, all sets at the same time. The sets connect
 * first and then start together, so the times measure the transfers only.
 *
 * <p>A file that fails is recorded and the others go on: check the result, or call
 * {@link FtpUploadResult#assertAllSucceeded()}. A connection that drops is opened again once; a set that cannot log
 * in does not try again for each file, so a wrong password cannot lock the account.
 *
 * <pre>{@code
 * FtpUploadResult result = FtpUploader.fromConfig().uploadAll();
 * log.info(result.summary());
 * result.assertAllSucceeded();
 * }</pre>
 */
@Slf4j
public final class FtpUploader {

    private static final int BUFFER_BYTES = 256 * 1024;

    private final FtpSettings settings;

    public FtpUploader(FtpSettings settings) {
        this.settings = settings;
    }

    public static FtpUploader fromConfig() {
        return new FtpUploader(FtpSettings.fromConfig());
    }

    /** Sends every file of the local folder: see {@link #localFiles()}. */
    public FtpUploadResult uploadAll() {
        return upload(localFiles());
    }

    /**
     * The files of the local folder, by name: not those in its subfolders, nor hidden ones (.gitkeep). Fails if the
     * folder is missing or has none.
     */
    public List<Path> localFiles() {
        Path folder = Paths.get(settings.localDir());
        if (!Files.isDirectory(folder)) {
            throw new IllegalArgumentException("ftp.localDir " + folder.toAbsolutePath() + " is not a folder");
        }
        List<Path> files;
        try (Stream<Path> listed = Files.list(folder)) {
            files = listed.filter(Files::isRegularFile)
                    .filter(file -> !file.getFileName().toString().startsWith("."))
                    .sorted().toList();
        } catch (IOException e) {
            throw new UncheckedIOException("Cannot list " + folder.toAbsolutePath(), e);
        }
        if (files.isEmpty()) {
            throw new IllegalArgumentException("ftp.localDir " + folder.toAbsolutePath() + " has no files to send");
        }
        return files;
    }

    /** Sends these files, each {@code repeat} times, in {@code threads} sets at the same time. */
    public FtpUploadResult upload(List<Path> files) {
        List<List<Job>> sets = sets(jobs(files));
        log.info("Sending {} files to {} in {} parallel sets", sets.stream().mapToInt(List::size).sum(),
                settings.target(), sets.size());
        CountDownLatch connected = new CountDownLatch(sets.size());
        AtomicInteger names = new AtomicInteger();
        ExecutorService pool = Executors.newFixedThreadPool(sets.size(),
                task -> new Thread(task, "ftp-set-" + names.incrementAndGet()));
        try {
            List<Future<List<FileUpload>>> running = new ArrayList<>();
            for (int i = 0; i < sets.size(); i++) {
                int set = i + 1;
                List<Job> jobs = sets.get(i);
                running.add(pool.submit(() -> sendSet(set, jobs, connected)));
            }
            connected.await();
            long start = System.nanoTime();
            List<FileUpload> uploads = new ArrayList<>();
            for (Future<List<FileUpload>> set : running) uploads.addAll(set.get());
            FtpUploadResult result = new FtpUploadResult(settings.target(), sets.size(),
                    (System.nanoTime() - start) / 1_000_000, uploads);
            log.info(result.summary());
            return result;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("Interrupted while sending files to " + settings.target(), e);
        } catch (ExecutionException e) {
            throw new IllegalStateException("A set of files to " + settings.target() + " stopped: " + e.getCause(),
                    e.getCause());
        } finally {
            pool.shutdownNow();
        }
    }

    private record Job(Path file, String remoteName) {}

    /** Every file once per repeat; with repeat above 1 each copy gets its own name: file_r2.xml. */
    private List<Job> jobs(List<Path> files) {
        List<Job> jobs = new ArrayList<>();
        for (int round = 1; round <= settings.repeat(); round++) {
            for (Path file : files) {
                String name = file.getFileName().toString();
                jobs.add(new Job(file, settings.repeat() == 1 ? name : withSuffix(name, "_r" + round)));
            }
        }
        return jobs;
    }

    /** The jobs dealt out in turn, so every set gets nearly as many; never more sets than jobs. */
    private List<List<Job>> sets(List<Job> jobs) {
        int count = Math.min(settings.threads(), jobs.size());
        List<List<Job>> sets = new ArrayList<>();
        for (int i = 0; i < count; i++) sets.add(new ArrayList<>());
        for (int i = 0; i < jobs.size(); i++) sets.get(i % count).add(jobs.get(i));
        return sets;
    }

    /** Connects, waits until every set has, then sends the set's files over the one connection. */
    private List<FileUpload> sendSet(int set, List<Job> jobs, CountDownLatch connected) throws InterruptedException {
        List<FileUpload> uploads = new ArrayList<>();
        FTPClient client = null;
        String cannotConnect = null;
        try {
            client = connect();
        } catch (IOException e) {
            cannotConnect = "cannot connect: " + e.getMessage();
            log.warn("Set {} {}", set, cannotConnect);
        } finally {
            connected.countDown();
        }
        connected.await();
        try {
            for (Job job : jobs) {
                if (cannotConnect == null && !client.isConnected()) {
                    try {
                        log.info("Set {} lost its connection: connecting again", set);
                        client = connect();
                    } catch (IOException e) {
                        cannotConnect = "cannot connect again: " + e.getMessage();
                        log.warn("Set {} {}", set, cannotConnect);
                    }
                }
                uploads.add(cannotConnect == null ? send(client, set, job)
                        : new FileUpload(job.file(), job.remoteName(), set, 0, 0, cannotConnect));
            }
        } finally {
            close(client);
        }
        return uploads;
    }

    private FileUpload send(FTPClient client, int set, Job job) {
        long start = System.nanoTime();
        try (InputStream in = new BufferedInputStream(Files.newInputStream(job.file()), BUFFER_BYTES)) {
            boolean stored = client.storeFile(job.remoteName(), in);
            long millis = (System.nanoTime() - start) / 1_000_000;
            if (stored) {
                log.debug("Set {} sent {} in {} ms", set, job.remoteName(), millis);
                return new FileUpload(job.file(), job.remoteName(), set, Files.size(job.file()), millis, null);
            }
            return failed(set, job, millis, "the server refused it: " + client.getReplyString().strip());
        } catch (IOException e) {
            close(client);
            return failed(set, job, (System.nanoTime() - start) / 1_000_000, e.toString());
        }
    }

    private static FileUpload failed(int set, Job job, long millis, String error) {
        log.warn("Set {} could not send {}: {}", set, job.remoteName(), error);
        return new FileUpload(job.file(), job.remoteName(), set, 0, millis, error);
    }

    /** A logged-in connection in binary mode, in the remote folder (created if missing). */
    private FTPClient connect() throws IOException {
        FTPClient client = settings.secure() ? new FTPSClient(false) : new FTPClient();
        Duration timeout = Duration.ofMillis(settings.timeoutMs());
        client.setConnectTimeout(settings.timeoutMs());
        client.setDefaultTimeout(settings.timeoutMs());
        client.setDataTimeout(timeout);
        client.setBufferSize(BUFFER_BYTES);
        try {
            client.connect(settings.host(), settings.port());
            if (!FTPReply.isPositiveCompletion(client.getReplyCode())) {
                throw new IOException("the server refused the connection: " + client.getReplyString().strip());
            }
            client.setSoTimeout(settings.timeoutMs());
            if (!client.login(settings.username(), settings.password())) {
                throw new IOException("login refused for user " + settings.username() + ": "
                        + client.getReplyString().strip());
            }
            if (client instanceof FTPSClient secure) {
                secure.execPBSZ(0);
                secure.execPROT("P");
            }
            client.setFileType(FTP.BINARY_FILE_TYPE);
            if (settings.passive()) client.enterLocalPassiveMode();
            enterRemoteDir(client);
            return client;
        } catch (IOException e) {
            close(client);
            throw e;
        }
    }

    /** Goes to the remote folder, creating each missing part of it (another set may create it at the same time). */
    private void enterRemoteDir(FTPClient client) throws IOException {
        String dir = settings.remoteDir();
        if (client.changeWorkingDirectory(dir)) return;
        StringBuilder path = new StringBuilder(dir.startsWith("/") ? "/" : "");
        for (String part : dir.split("/")) {
            if (part.isEmpty()) continue;
            path.append(part).append('/');
            client.makeDirectory(path.toString());
        }
        if (!client.changeWorkingDirectory(dir)) {
            throw new IOException("the remote folder " + dir + " is missing and could not be created: "
                    + client.getReplyString().strip());
        }
    }

    private static void close(FTPClient client) {
        if (client == null || !client.isConnected()) return;
        try {
            client.logout();
        } catch (IOException ignored) {
            // disconnected below anyway
        }
        try {
            client.disconnect();
        } catch (IOException ignored) {
            // nothing left to close
        }
    }

    private static String withSuffix(String name, String suffix) {
        int dot = name.lastIndexOf('.');
        return dot > 0 ? name.substring(0, dot) + suffix + name.substring(dot) : name + suffix;
    }
}
