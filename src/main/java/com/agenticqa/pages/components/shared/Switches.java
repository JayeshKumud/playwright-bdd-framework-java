package com.agenticqa.pages.components.shared;

import com.agenticqa.config.Config;
import com.agenticqa.library.healing.HealingPage;
import com.agenticqa.library.ui.UiAssertions;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.TimeoutError;
import com.microsoft.playwright.options.WaitForSelectorState;
import lombok.extern.slf4j.Slf4j;

import java.util.List;

import static com.agenticqa.library.healing.HealingAssertions.assertThat;
import static com.agenticqa.pages.components.shared.SharedComponents.quoted;

/**
 * On/off switches (React Aria Switch), found by their {@code data-testid}:
 * {@code shared().switches().turnOff("start-time-toggle-btn")}, {@code turnOn(testId)}, {@code isOn(testId)}. React
 * Aria marks a switch that is on with {@code data-selected="true"} and drops the attribute when it is off; its own
 * input is hidden, so the visible label is clicked. The data-testid may be on the switch or on an element around it.
 * A switch without a data-testid is found by the text beside it: {@code turnOnByLabel("Item A")}.
 */
@Slf4j
public final class Switches {

    /** What a switch that is on shows: a ticked input, or React Aria's or ARIA's mark for on. */
    private static final String ON =
            "input:checked, [data-selected='true'], [aria-checked='true'], [aria-pressed='true']";

    /** Both kinds of open dialog, as in {@link Dialog#root()}; written here so this class needs no Dialog object. */
    private static final String DIALOGS = "[role='dialog'][data-slot='dialog'], [data-testid='modal-box'].show";

    /** How often {@link #turnOnByLabel} and {@link #turnOffByLabel} click at most, when the app ignores a click. */
    private static final int CLICKS = 3;

    /** How long such a click may take to change the switch or open a dialog before the switch is clicked again. */
    private static final int REACTION_MS = 3000;

    /** The window; its locators never heal (a similar switch must not replace another). */
    private final Page plainPage;

    /** Binds the switches to a window. */
    public Switches(Page page) {
        this.plainPage = HealingPage.plain(page);
    }

    /** The switch with this data-testid, or the element around it that has the data-testid. */
    public Locator byTestId(String testId) {
        return plainPage.locator("[data-testid='" + quoted(testId) + "']");
    }

    /** The switch ({@code data-v2="switch"}) with exactly this text beside it. */
    public Locator byLabel(String label) {
        return plainPage.locator("[data-v2='switch']:has([data-slot='label']:text-is('" + quoted(label) + "'))");
    }

    /** Whether the switch is on now, without waiting (it waits for the switch to be there). */
    public boolean isOn(String testId) {
        return isOn(byTestId(testId));
    }

    /** {@link #isOn(String)} for the switch with this text beside it. */
    public boolean isOnByLabel(String label) {
        return isOn(byLabel(label));
    }

    private boolean isOn(Locator toggle) {
        toggle.waitFor(new Locator.WaitForOptions().setState(WaitForSelectorState.ATTACHED));
        return whenOn(toggle).count() > 0;
    }

    /** Waits up to ui.waits.assertionMs until the switch is shown and enabled, else fails naming it. */
    public Switches waitUntilReady(String testId) {
        return waitUntilReady(testId, Config.getAssertionMs());
    }

    /** {@link #waitUntilReady(String)} with its own wait, for a switch that takes longer. */
    public Switches waitUntilReady(String testId, double timeoutMs) {
        waitUntilReady(byTestId(testId), "the switch '" + testId + "'", timeoutMs);
        return this;
    }

    private static void waitUntilReady(Locator toggle, String what, double timeoutMs) {
        long end = System.currentTimeMillis() + (long) timeoutMs;
        UiAssertions.assertVisible(toggle, what, timeoutMs);
        UiAssertions.assertEnabled(clickTarget(toggle), what, Math.max(1, end - System.currentTimeMillis()));
    }

    /** Turns the switch on, and checks it is; nothing is clicked if it is on already. */
    public Switches turnOn(String testId) {
        return turn(testId, true);
    }

    /** Turns the switch off, and checks it is; nothing is clicked if it is off already. */
    public Switches turnOff(String testId) {
        return turn(testId, false);
    }

    /** {@link #turnOn(String)} for a slow switch, waiting up to timeoutMs until it is ready: {@code turnOn("item-toggle", 30_000)}. */
    public Switches turnOn(String testId, double timeoutMs) {
        return waitUntilReady(testId, timeoutMs).turnOn(testId);
    }

    /** {@link #turnOff(String)} for a slow switch, waiting up to timeoutMs until it is ready. */
    public Switches turnOff(String testId, double timeoutMs) {
        return waitUntilReady(testId, timeoutMs).turnOff(testId);
    }

    /**
     * Turns the switch with exactly this text beside it on; nothing is clicked if it is on already. A click the app
     * ignored, because it was not ready yet, is repeated (up to 3 clicks, 3 seconds each). A click that opens a
     * dialog counts as done, as the switch may change only once the dialog is confirmed: check the dialog next, with
     * {@code shared().dialog().waitUntilOpen()}.
     */
    public Switches turnOnByLabel(String label) {
        return turnByLabel(label, true);
    }

    /** {@link #turnOnByLabel} the other way: turns the switch off. */
    public Switches turnOffByLabel(String label) {
        return turnByLabel(label, false);
    }

    /** Clicks until the switch is in the wanted state or a dialog has opened, never when it is so already. */
    private Switches turnByLabel(String label, boolean on) {
        Locator toggle = byLabel(label);
        String state = on ? "on" : "off";
        waitUntilReady(toggle, "the switch '" + label + "'", Config.getAssertionMs());
        if (isOn(toggle) == on) {
            log.info("The switch '{}' is {} already: not clicked", label, state);
            return this;
        }
        int dialogs = openDialogs();
        for (int click = 1; click <= CLICKS; click++) {
            clickTarget(toggle).click();
            try {
                plainPage.waitForCondition(() -> isOn(toggle) == on || openDialogs() > dialogs,
                        new Page.WaitForConditionOptions().setTimeout(REACTION_MS));
                return this;
            } catch (TimeoutError ignoredClick) {
                log.info("The switch '{}' did not react to click {} of {}", label, click, CLICKS);
            }
        }
        throw new AssertionError("Expected the switch '" + label + "' to be " + state + " or to open a dialog, but "
                + CLICKS + " clicks did neither");
    }

    /** How many dialogs show now: the switch may itself be in one. */
    private int openDialogs() {
        return plainPage.locator(DIALOGS).locator("visible=true").count();
    }

    /** Clicks the switch if it is not in the wanted state, then waits until it is. */
    private Switches turn(String testId, boolean on) {
        Locator toggle = byTestId(testId);
        if (isOn(testId) != on) {
            clickTarget(toggle).click();
        }
        try {
            assertThat(whenOn(toggle)).hasCount(on ? 1 : 0);
        } catch (AssertionError otherState) {
            throw new AssertionError("Expected the switch '" + testId + "' to be " + (on ? "on" : "off")
                    + ", but it is still " + (on ? "off" : "on"), otherState);
        }
        return this;
    }

    /** The switch only while it is on: the element itself, or one inside it, says so. */
    private Locator whenOn(Locator toggle) {
        return toggle.and(plainPage.locator(":is(" + ON + "), :has(" + ON + ")"));
    }

    /** The label around the hidden input, or the button; else any label inside; else the switch itself. */
    private static Locator clickTarget(Locator toggle) {
        for (String inside : List.of("label:has(input), button", "label")) {
            Locator target = toggle.locator(inside).first();
            if (target.count() > 0) return target;
        }
        return toggle;
    }
}
