package com.agenticqa.library.ftp;

import com.agenticqa.library.ftp.FtpUploadResult.FileUpload;
import org.apache.ftpserver.ConnectionConfigFactory;
import org.apache.ftpserver.FtpServer;
import org.apache.ftpserver.FtpServerFactory;
import org.apache.ftpserver.ftplet.Authority;
import org.apache.ftpserver.ftplet.UserManager;
import org.apache.ftpserver.listener.ListenerFactory;
import org.apache.ftpserver.usermanager.PropertiesUserManagerFactory;
import org.apache.ftpserver.usermanager.impl.BaseUser;
import org.apache.ftpserver.usermanager.impl.ConcurrentLoginPermission;
import org.apache.ftpserver.usermanager.impl.WritePermission;
import org.testng.annotations.AfterClass;
import org.testng.annotations.BeforeClass;
import org.testng.annotations.BeforeMethod;
import org.testng.annotations.Test;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;

import static org.testng.Assert.assertEquals;
import static org.testng.Assert.assertFalse;
import static org.testng.Assert.assertTrue;
import static org.testng.Assert.expectThrows;

/** {@link FtpUploader} against a real FTP server on a free local port, with a home folder of its own. */
public class FtpUploaderTest {

    private static final String USER = "loadtest";
    private static final String PASSWORD = "secret";

    private FtpServer server;
    private int port;
    private Path home;
    private Path local;

    @BeforeClass
    public void startServer() throws Exception {
        home = Files.createTempDirectory("ftp-home");
        FtpServerFactory factory = new FtpServerFactory();
        ListenerFactory listener = new ListenerFactory();
        listener.setPort(0);
        factory.addListener("default", listener.createListener());
        ConnectionConfigFactory connections = new ConnectionConfigFactory();
        connections.setMaxLogins(50);
        connections.setAnonymousLoginEnabled(false);
        factory.setConnectionConfig(connections.createConnectionConfig());
        UserManager users = new PropertiesUserManagerFactory().createUserManager();
        BaseUser user = new BaseUser();
        user.setName(USER);
        user.setPassword(PASSWORD);
        user.setHomeDirectory(home.toString());
        user.setAuthorities(List.<Authority>of(new WritePermission(), new ConcurrentLoginPermission(50, 50)));
        users.save(user);
        factory.setUserManager(users);
        server = factory.createServer();
        server.start();
        port = factory.getListener("default").getPort();
    }

    @AfterClass(alwaysRun = true)
    public void stopServer() throws IOException {
        if (server != null) server.stop();
        delete(home);
    }

    @BeforeMethod
    public void emptyFolders() throws IOException {
        try (Stream<Path> files = Files.list(home)) {
            for (Path file : files.toList()) delete(file);
        }
        if (local != null) delete(local);
        local = Files.createTempDirectory("ftp-local");
    }

    @Test
    public void sendsEveryFileInParallelSetsToTheRemoteFolderCreatingIt() throws IOException {
        for (int i = 1; i <= 10; i++) Files.writeString(local.resolve("file-" + i + ".txt"), "content " + i);
        Files.writeString(local.resolve(".gitkeep"), "");
        Files.createDirectories(local.resolve("sub")).resolve("skipped.txt").toFile().createNewFile();

        FtpUploadResult result = uploader(3, 1, "/in/load").uploadAll().assertAllSucceeded();

        assertEquals(result.uploads().size(), 10);
        assertEquals(result.sets(), 3);
        Map<Integer, Long> perSet = result.uploads().stream()
                .collect(Collectors.groupingBy(FileUpload::set, Collectors.counting()));
        assertEquals(perSet, Map.of(1, 4L, 2, 3L, 3, 3L));
        assertEquals(remoteFiles("in/load"), names("file-%d.txt", 10));
        assertEquals(Files.readString(home.resolve("in/load/file-7.txt")), "content 7");
        assertEquals(result.bytesSent(), result.uploads().stream().mapToLong(FileUpload::bytes).sum());
        assertTrue(result.summary().startsWith("FTP upload to ftp://localhost:" + port
                + "/in/load: 10 of 10 files sent, 0 failed"), result.summary());
    }

    @Test
    public void repeatSendsEachFileAgainUnderItsOwnName() throws IOException {
        Files.writeString(local.resolve("data.xml"), "<a/>");
        Files.writeString(local.resolve("README"), "x");

        FtpUploadResult result = uploader(8, 3, "/").uploadAll().assertAllSucceeded();

        assertEquals(result.sets(), 6, "never more sets than files");
        assertEquals(remoteFiles(""), Set.of("data_r1.xml", "data_r2.xml", "data_r3.xml",
                "README_r1", "README_r2", "README_r3"));
    }

    @Test
    public void aWrongPasswordFailsEveryFileOncePerSetWithoutTryingAgain() throws IOException {
        for (int i = 1; i <= 6; i++) Files.writeString(local.resolve("file-" + i + ".txt"), "x");
        FtpSettings wrong = new FtpSettings("localhost", port, USER, "wrong", "/", local.toString(), 2, 1, true,
                false, 5000);

        FtpUploadResult result = new FtpUploader(wrong).uploadAll();

        assertFalse(result.allSucceeded());
        assertEquals(result.failed().size(), 6);
        assertTrue(result.failed().get(0).error().startsWith("cannot connect: login refused for user loadtest"),
                result.failed().get(0).error());
        AssertionError error = expectThrows(AssertionError.class, result::assertAllSucceeded);
        assertTrue(error.getMessage().contains("0 of 6 files sent, 6 failed"), error.getMessage());
        assertFalse(error.getMessage().contains("wrong"), "the password is never shown");
        assertEquals(remoteFiles(""), Set.of());
    }

    @Test
    public void percentilesUseTheTimesOfTheSentFiles() {
        List<FileUpload> uploads = Stream.of(30L, 10L, 20L, 40L, 1000L)
                .map(ms -> new FileUpload(Path.of("f"), "f", 1, 100, ms, null)).collect(Collectors.toList());
        uploads.add(new FileUpload(Path.of("g"), "g", 1, 0, 99999, "refused"));
        FtpUploadResult result = new FtpUploadResult("ftp://host:21/", 1, 2000, uploads);
        assertEquals(result.percentileMs(50), 30);
        assertEquals(result.percentileMs(80), 40);
        assertEquals(result.percentileMs(100), 1000);
        assertEquals(result.filesPerSecond(), 2.5);
        assertTrue(result.summary().contains("g (set 1): refused"), result.summary());
    }

    @Test
    public void settingsFailClearly() {
        IllegalArgumentException noHost = expectThrows(IllegalArgumentException.class,
                () -> new FtpSettings("", 21, USER, PASSWORD, "/", "x", 4, 1, true, false, 1000));
        assertEquals(noHost.getMessage(), "ftp.host is empty: set the FTP_HOST environment variable, or -Dftp.host=...");
        expectThrows(IllegalArgumentException.class, () -> uploader(0, 1, "/"));
        IllegalArgumentException empty = expectThrows(IllegalArgumentException.class,
                () -> uploader(2, 1, "/").uploadAll());
        assertTrue(empty.getMessage().endsWith("has no files to send"), empty.getMessage());
        assertFalse(settings(2, 1, "/").toString().contains(PASSWORD));
    }

    @Test
    public void settingsComeFromThePropertiesFilesAndDashD() {
        List<String> keys = List.of("ftp.host", "ftp.username", "ftp.threads", "ftp.remoteDir");
        try {
            System.setProperty("ftp.host", "ftp.example.test");
            System.setProperty("ftp.username", USER);
            System.setProperty("ftp.threads", "12");
            System.setProperty("ftp.remoteDir", "/in");
            FtpSettings settings = FtpSettings.fromConfig();
            assertEquals(settings.target(), "ftp://ftp.example.test:21/in");
            assertEquals(settings.threads(), 12);
            assertEquals(settings.repeat(), 1);
            assertEquals(settings.localDir(), "src/test/resources/ftp-load");
            assertTrue(settings.passive());
            assertFalse(settings.secure());
            assertEquals(settings.timeoutMs(), 30000);
        } finally {
            keys.forEach(System::clearProperty);
        }
    }

    private FtpUploader uploader(int threads, int repeat, String remoteDir) {
        return new FtpUploader(settings(threads, repeat, remoteDir));
    }

    private FtpSettings settings(int threads, int repeat, String remoteDir) {
        return new FtpSettings("localhost", port, USER, PASSWORD, remoteDir, local.toString(), threads, repeat, true,
                false, 10000);
    }

    private Set<String> remoteFiles(String dir) throws IOException {
        Path folder = home.resolve(dir);
        if (!Files.isDirectory(folder)) return Set.of();
        try (Stream<Path> files = Files.list(folder)) {
            return files.filter(Files::isRegularFile).map(file -> file.getFileName().toString())
                    .collect(Collectors.toSet());
        }
    }

    private static Set<String> names(String pattern, int count) {
        return Stream.iterate(1, i -> i + 1).limit(count).map(i -> pattern.formatted(i)).collect(Collectors.toSet());
    }

    private static void delete(Path path) throws IOException {
        if (!Files.exists(path)) return;
        try (Stream<Path> all = Files.walk(path)) {
            for (Path file : all.sorted(Comparator.reverseOrder()).toList()) Files.delete(file);
        }
    }
}
