package com.agenticqa.library.ftp;

import com.agenticqa.config.Config;

/**
 * Where and how {@link FtpUploader} sends files: the ftp.* settings ({@link #fromConfig()}), or any values in tests.
 * {@code threads} is both the number of file sets and of parallel connections; {@code repeat} sends every file that
 * many times, each copy under its own name. The password is never part of {@link #toString()}.
 */
public record FtpSettings(String host, int port, String username, String password, String remoteDir, String localDir,
                          int threads, int repeat, boolean passive, boolean secure, int timeoutMs) {

    public FtpSettings {
        requireSet(host, "ftp.host", "FTP_HOST");
        requireSet(username, "ftp.username", "FTP_USERNAME");
        requireSet(localDir, "ftp.localDir", "FTP_LOCAL_DIR");
        if (port < 1 || port > 65535) throw new IllegalArgumentException("ftp.port must be 1 to 65535, not " + port);
        if (threads < 1) throw new IllegalArgumentException("ftp.threads must be 1 or more, not " + threads);
        if (repeat < 1) throw new IllegalArgumentException("ftp.repeat must be 1 or more, not " + repeat);
        if (timeoutMs < 1) throw new IllegalArgumentException("ftp.timeoutMs must be 1 or more, not " + timeoutMs);
        password = password == null ? "" : password;
        remoteDir = remoteDir == null || remoteDir.isBlank() ? "/" : remoteDir.trim();
    }

    /** The ftp.* settings of common.properties and the environment's file; a -D property wins. */
    public static FtpSettings fromConfig() {
        return new FtpSettings(
                Config.get("ftp.host", ""),
                Config.getInt("ftp.port", 21),
                Config.get("ftp.username", ""),
                Config.get("ftp.password", ""),
                Config.get("ftp.remoteDir", "/"),
                Config.get("ftp.localDir", "src/test/resources/ftp-load"),
                Config.getInt("ftp.threads", 4),
                Config.getInt("ftp.repeat", 1),
                Config.getBoolean("ftp.passiveMode", true),
                Config.getBoolean("ftp.secure", false),
                Config.getInt("ftp.timeoutMs", 30000));
    }

    public FtpSettings withLocalDir(String dir) {
        return new FtpSettings(host, port, username, password, remoteDir, dir, threads, repeat, passive, secure, timeoutMs);
    }

    public FtpSettings withRemoteDir(String dir) {
        return new FtpSettings(host, port, username, password, dir, localDir, threads, repeat, passive, secure, timeoutMs);
    }

    public FtpSettings withThreads(int sets) {
        return new FtpSettings(host, port, username, password, remoteDir, localDir, sets, repeat, passive, secure, timeoutMs);
    }

    public FtpSettings withRepeat(int times) {
        return new FtpSettings(host, port, username, password, remoteDir, localDir, threads, times, passive, secure, timeoutMs);
    }

    /** "ftp://host:21/remote/dir" (ftps:// with secure), for messages. */
    public String target() {
        return (secure ? "ftps://" : "ftp://") + host + ":" + port + (remoteDir.startsWith("/") ? "" : "/") + remoteDir;
    }

    @Override
    public String toString() {
        return "FtpSettings[" + target() + ", user " + username + ", from " + localDir + ", " + threads
                + " parallel sets, repeat " + repeat + (passive ? ", passive" : ", active") + ", timeout " + timeoutMs
                + " ms]";
    }

    private static void requireSet(String value, String key, String variable) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(key + " is empty: set the " + variable + " environment variable, or -D"
                    + key + "=...");
        }
    }
}
