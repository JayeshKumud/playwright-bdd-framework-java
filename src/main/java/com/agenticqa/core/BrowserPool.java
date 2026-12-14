package com.agenticqa.core;

import com.agenticqa.config.Config;
import com.microsoft.playwright.Browser;
import com.microsoft.playwright.BrowserType;
import com.microsoft.playwright.Playwright;
import com.microsoft.playwright.PlaywrightException;
import lombok.extern.slf4j.Slf4j;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * One browser per worker thread, reused by its scenarios (Playwright objects are not thread-safe); each scenario
 * gets its own context. A crashed browser is replaced; all are closed when the JVM exits.
 */
@Slf4j
public final class BrowserPool {

    private static final ThreadLocal<Worker> WORKER = new ThreadLocal<>();
    private static final List<Worker> ALL = new CopyOnWriteArrayList<>();

    static {
        Runtime.getRuntime().addShutdownHook(new Thread(BrowserPool::closeAll, "browser-pool-shutdown"));
    }

    /** Utility class, not instantiable. */
    private BrowserPool() {}

    /** The Playwright instance and browser of one thread; edgeReplaced if Edge was missing and Chromium runs instead. */
    private record Worker(Playwright playwright, Browser browser, boolean edgeReplaced) {}

    /** The calling thread's browser, launched on first use. */
    public static Browser browser() {
        Worker worker = WORKER.get();
        if (worker != null && worker.browser().isConnected()) return worker.browser();
        if (worker != null) close(worker); // crashed or closed: start a new one
        worker = launch();
        WORKER.set(worker);
        ALL.add(worker);
        return worker.browser();
    }

    /**
     * True if ui.ignoreHttpsErrors is on, or if this thread asked for Edge but got bundled Chromium (a CI agent
     * without Edge): that Chromium does not trust the company certificate authority that Edge on Windows trusts,
     * so internal sites would fail with net::ERR_CERT_AUTHORITY_INVALID.
     */
    public static boolean ignoresHttpsErrors() {
        Worker worker = WORKER.get();
        return ignoresHttpsErrors(Config.isIgnoreHttpsErrors(), worker != null && worker.edgeReplaced());
    }

    /** True if ignoring is configured or Edge was replaced by bundled Chromium. */
    public static boolean ignoresHttpsErrors(boolean configured, boolean edgeReplaced) {
        return configured || edgeReplaced;
    }

    /** True if ui.maximize is on and the run is headed (a headless browser has no window to maximize). */
    public static boolean maximized() {
        return maximized(Config.isMaximize(), Config.isHeadless());
    }

    /** True if maximize is on and the run is headed. */
    public static boolean maximized(boolean maximize, boolean headless) {
        return maximize && !headless;
    }

    private static Worker launch() {
        String name = Config.getBrowser().toLowerCase();
        Playwright playwright = Playwright.create();
        BrowserType type = switch (name) {
            case "chromium", "edge" -> playwright.chromium();
            case "firefox" -> playwright.firefox();
            case "webkit" -> playwright.webkit();
            default -> {
                playwright.close();
                throw new IllegalArgumentException("ui.browser=" + name + ": use chromium, edge, firefox or webkit");
            }
        };
        BrowserType.LaunchOptions launch = new BrowserType.LaunchOptions()
                .setHeadless(Config.isHeadless())
                .setSlowMo(Config.getSlowMoMs());
        if (name.equals("chromium") || name.equals("edge")) {
            List<String> args = new ArrayList<>(List.of("--disable-dev-shm-usage")); // needed inside containers
            if (maximized()) args.add("--start-maximized");
            launch.setArgs(args);
        }
        Browser browser = name.equals("edge") ? launchEdge(type, launch) : type.launch(launch);
        boolean edgeReplaced = name.equals("edge") && launch.channel == null; // launchEdge cleared the channel
        System.out.printf("[BROWSER] %s launched for thread %s%n",
                edgeReplaced ? "chromium (in place of edge)" : name, Thread.currentThread().getName());
        return new Worker(playwright, browser, edgeReplaced);
    }

    /**
     * The installed Microsoft Edge. Where Edge is not installed (a Linux CI agent, for example) this falls back to
     * Playwright's bundled Chromium, the same engine, so ui.browser=edge works on every machine.
     */
    private static Browser launchEdge(BrowserType chromium, BrowserType.LaunchOptions launch) {
        try {
            return chromium.launch(launch.setChannel("msedge"));
        } catch (PlaywrightException e) {
            if (!isNotInstalled(e)) throw e;
            log.warn("Microsoft Edge is not installed here, using Playwright's bundled Chromium instead: {}",
                    e.getMessage().lines().findFirst().orElse(""));
            return chromium.launch(launch.setChannel((String) null));
        }
    }

    /** True if Playwright failed because the browser of the requested channel is not installed. */
    public static boolean isNotInstalled(PlaywrightException e) {
        String message = String.valueOf(e.getMessage());
        return message.contains("is not found at") || message.contains("Executable doesn't exist");
    }

    private static void close(Worker worker) {
        ALL.remove(worker);
        try {
            worker.browser().close();
        } catch (RuntimeException ignored) {
            // best effort
        }
        try {
            worker.playwright().close();
        } catch (RuntimeException ignored) {
            // best effort
        }
    }

    /** Closes every browser; runs when the JVM exits, after all scenarios finished. */
    private static void closeAll() {
        for (Worker worker : ALL) close(worker);
    }
}
