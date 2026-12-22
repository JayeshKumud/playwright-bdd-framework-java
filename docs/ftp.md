# FTP load test

[`FtpUploader`](../src/main/java/com/agenticqa/library/ftp/FtpUploader.java) sends every file of a project folder to
an FTP (or FTPS) server folder, in parallel sets, to put load on whatever picks the files up. Use it from a feature
file, from Java, or on its own from the command line.

## How it sends

1. It takes the files of `ftp.localDir`: not those in its subfolders, nor hidden ones such as `.gitkeep`.
2. With `ftp.repeat` above 1, every file is sent that many times, each copy under its own name: `file_r1.xml`,
   `file_r2.xml`, and so on. A small folder then gives a large load.
3. It deals the files out into `ftp.threads` sets, in turn, so every set gets nearly as many. There are never more
   sets than files.
4. Each set opens **its own connection**, logs in, goes to `ftp.remoteDir` (creating any missing part of it) and
   switches to binary mode.
5. The sets wait until every set has connected, then **all start at the same time**. The times in the summary start
   there, so connecting is not part of them.
6. Each set sends its files one after the other over its connection. A file that fails is recorded and the others
   go on. A connection that drops is opened again; a set that cannot log in at the start does not try again for
   every file, so a wrong password cannot lock the account.

## Settings

In `src/test/resources/common.properties`. An environment file (`-Denv=...`) can set them differently, and `-D` wins for one
run, for example `-Dftp.threads=16`.

| Key | Environment variable | Default | Meaning |
|---|---|---|---|
| `ftp.enabled` | `FTP_ENABLED` | `false` | when false, `@ftp` scenarios are **skipped** |
| `ftp.host` | `FTP_HOST` | (empty) | the server |
| `ftp.port` | `FTP_PORT` | `21` | its port |
| `ftp.username` | `FTP_USERNAME` | (empty) | the user |
| `ftp.password` | `FTP_PASSWORD` | (empty) | the password: keep it in the environment variable, never in a file. It is never logged |
| `ftp.remoteDir` | `FTP_REMOTE_DIR` | `/` | the server folder the files go to |
| `ftp.localDir` | `FTP_LOCAL_DIR` | `src/test/resources/ftp-load` | the project folder whose files are sent, relative to where the run starts |
| `ftp.threads` | | `4` | the number of sets, and so of parallel connections |
| `ftp.repeat` | | `1` | how many times every file is sent |
| `ftp.passiveMode` | | `true` | passive mode, the usual through firewalls; `false` for active |
| `ftp.secure` | | `false` | `true` for FTPS (FTP over TLS, explicit) |
| `ftp.timeoutMs` | | `30000` | connect, reply and data timeout |

`src/test/resources/ftp-load` holds two sample files: replace them with your own.

## In a feature file

```gherkin
@api @ftp @Sequential
Feature: Item files

  @PRGBATR-1021
  Scenario: Send the load test files
    When I upload the FTP load test files
    Then all FTP uploads succeeded
```

| Step | Does |
|---|---|
| `When I upload the FTP load test files` | sends `ftp.localDir` as the settings say |
| `When I upload all files from "<folder>" to FTP in <n> parallel sets` | sends another folder, in `n` sets |
| `Then all FTP uploads succeeded` | fails, with the summary, if any file was not sent |

The steps are in [`FtpSteps`](../src/test/java/com/agenticqa/steps/ftp/FtpSteps.java), the example in
[`features/api/ftp.feature`](../src/test/resources/features/api/ftp.feature). The summary is attached to the
scenario, so Allure, Extent and `cucumber.html` show it.

```bash
FTP_ENABLED=true FTP_HOST=ftp.example.test FTP_USERNAME=user FTP_PASSWORD=... FTP_REMOTE_DIR=/in \
  mvn test -Dcucumber.filter.tags="@ftp" -Dftp.threads=8 -Dftp.repeat=10
```

## On its own

[`FtpUploadMain`](../src/main/java/com/agenticqa/library/ftp/FtpUploadMain.java) sends the files without the test
suite and exits with 1 if any failed, for a pipeline step:

```bash
mvn -q test-compile exec:java -Dexec.classpathScope=test \
  -Dexec.mainClass=com.agenticqa.library.ftp.FtpUploadMain -Dftp.threads=8
```

From a jar: `java -Dftp.threads=8 -cp <jar> com.agenticqa.library.ftp.FtpUploadMain` (the `-D` settings go before `-cp`).

## In Java

```java
FtpUploadResult result = FtpUploader.fromConfig().uploadAll();
result.assertAllSucceeded();

FtpSettings settings = FtpSettings.fromConfig().withLocalDir("testdata/items").withThreads(16).withRepeat(5);
FtpUploadResult other = new FtpUploader(settings).uploadAll();
long p95 = other.percentileMs(95);
```

| `FtpUploadResult` | Gives |
|---|---|
| `summary()` | the run in a few lines (below) |
| `allSucceeded()`, `assertAllSucceeded()` | whether every file was sent; the second fails with the summary |
| `succeeded()`, `failed()` | the files, each with its set, bytes, time and error |
| `bytesSent()`, `filesPerSecond()`, `megabytesPerSecond()` | the totals over the whole run |
| `percentileMs(p)` | the time per file that `p` percent of the sent files took at most |

## The summary

```
FTP upload to ftp://ftp.example.test:21/in: 398 of 400 files sent, 2 failed, in 41.3 s with 8 parallel sets
  195.31 MB, 9.6 files/s, 4.73 MB/s
  time per file: p50 610 ms, p90 1240 ms, p95 1530 ms, max 4020 ms
  slowest: file-17_r3.xml (4020 ms), file-2_r9.xml (3310 ms), ...
  failed:
    file-40_r2.xml (set 3): the server refused it: 452 Insufficient storage space
```

The log has one line per set that cannot connect, and one per failed file. Each file sent is logged at debug level
only, so a run of thousands of files keeps the log short.

## Load test tips

- **Raise the load step by step:** for example 1, 4, 8 and 16 sets, and watch where the time per file or the
  failures go up.
- **The server's own limits** often decide the result: a maximum of logins per user, or of connections per IP
  address. More sets than it allows fail with "cannot connect".
- **Repeat sends copies under new names**, so nothing is overwritten. Clear the server folder between runs if the
  application does not pick the files up.
- **Measure from the same machine every time**: the network between it and the server is part of the times.
