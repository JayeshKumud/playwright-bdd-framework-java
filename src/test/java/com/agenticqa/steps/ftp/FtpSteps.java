package com.agenticqa.steps.ftp;

import com.agenticqa.config.Config;
import com.agenticqa.library.ftp.FtpSettings;
import com.agenticqa.library.ftp.FtpUploadResult;
import com.agenticqa.library.ftp.FtpUploader;
import io.cucumber.java.Before;
import io.cucumber.java.Scenario;
import io.cucumber.java.en.Then;
import io.cucumber.java.en.When;
import org.testng.SkipException;

/**
 * FTP load test steps on {@link FtpUploader}: send a folder's files in parallel sets, then check them. The summary
 * (throughput, time per file, failures) is attached to the scenario. @ftp scenarios are skipped unless
 * ftp.enabled=true.
 */
public class FtpSteps {

    private Scenario scenario;
    private FtpUploadResult result;

    @Before(value = "@ftp", order = 4)
    public void requireServer(Scenario scenario) {
        this.scenario = scenario;
        if (!Config.getBoolean("ftp.enabled", false)) {
            throw new SkipException("ftp.enabled is false: set FTP_ENABLED=true or -Dftp.enabled=true to run @ftp scenarios");
        }
    }

    /** Sends the ftp.localDir files as the ftp.* settings say: {@code When I upload the FTP load test files}. */
    @When("I upload the FTP load test files")
    public void uploadConfigured() {
        upload(FtpSettings.fromConfig());
    }

    /** {@code When I upload all files from "src/test/resources/ftp-load" to FTP in 8 parallel sets} */
    @When("I upload all files from {string} to FTP in {int} parallel sets")
    public void uploadFolder(String folder, int sets) {
        upload(FtpSettings.fromConfig().withLocalDir(folder).withThreads(sets));
    }

    /** Fails with the summary if any file was not sent: {@code Then all FTP uploads succeeded}. */
    @Then("all FTP uploads succeeded")
    public void allSucceeded() {
        if (result == null) throw new IllegalStateException("No FTP upload step ran before this one");
        result.assertAllSucceeded();
    }

    private void upload(FtpSettings settings) {
        result = new FtpUploader(settings).uploadAll();
        scenario.attach(result.summary(), "text/plain", "FTP upload");
    }
}
