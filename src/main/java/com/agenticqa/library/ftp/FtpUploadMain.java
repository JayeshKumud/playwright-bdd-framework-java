package com.agenticqa.library.ftp;

/**
 * Sends the ftp.localDir files outside the test suite, for a load test run, and exits with 1 if any file failed:
 * {@code mvn -q test-compile exec:java -Dexec.classpathScope=test -Dexec.mainClass=com.agenticqa.library.ftp.FtpUploadMain -Dftp.threads=8}.
 * The ftp.* settings come from common.properties and the environment's file; a -D property wins.
 */
public final class FtpUploadMain {

    private FtpUploadMain() {}

    public static void main(String[] args) {
        FtpUploadResult result = FtpUploader.fromConfig().uploadAll();
        System.out.println(result.summary());
        if (!result.allSucceeded()) System.exit(1);
    }
}
