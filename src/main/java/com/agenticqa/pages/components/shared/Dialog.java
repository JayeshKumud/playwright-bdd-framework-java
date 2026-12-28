package com.agenticqa.pages.components.shared;

import com.agenticqa.config.Config;
import com.agenticqa.library.healing.HealingPage;
import com.agenticqa.library.ui.UiAssertions;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

import static com.agenticqa.library.healing.HealingAssertions.assertThat;

/**
 * The dialog that is open in the window, of either kind ({@code role="dialog" data-slot="dialog"}, or the modal box
 * {@code data-testid="modal-box"} while it has the class {@code show}), with a title (h1), a text (p) and buttons: {@code shared().dialog().verifyTitle("Title A").verifyText("Text A").clickContinue()}. Everything is looked
 * for inside the dialog, so a Cancel button of the page behind it is never clicked.
 */
public final class Dialog {

    /** The window; its locators never heal (Continue must never replace Cancel). */
    private final Page plainPage;

    /** Binds the dialog to a window. */
    public Dialog(Page page) {
        this.plainPage = HealingPage.plain(page);
    }

    /** The open dialog, for anything this class does not offer. */
    public Locator root() {
        return plainPage.locator("[role='dialog'][data-slot='dialog'], [data-testid='modal-box'].show");
    }

    /** Waits up to ui.waits.assertionMs for the dialog to appear, else fails naming the window's address. */
    public Dialog waitUntilOpen() {
        return waitUntilOpen(Config.getAssertionMs());
    }

    /** {@link #waitUntilOpen()} with its own wait, for a dialog that takes longer: {@code waitUntilOpen(30_000)}. */
    public Dialog waitUntilOpen(double timeoutMs) {
        UiAssertions.assertVisible(root(), "the dialog", timeoutMs);
        return this;
    }

    /** Waits until the dialog's title, its h1, is exactly this text. */
    public Dialog verifyTitle(String title) {
        assertThat(root().locator("h1")).hasText(title);
        return this;
    }

    /** Waits until the dialog's first paragraph is exactly this text (line breaks and extra spaces aside). */
    public Dialog verifyText(String text) {
        assertThat(root().locator("p").first()).hasText(text);
        return this;
    }

    /** Clicks the button whose data-testid ends in "continue-button", else the one named exactly "Continue". */
    public Dialog clickContinue() {
        return clickAction("continue-button", "Continue");
    }

    /** Clicks the button whose data-testid ends in "cancel-button", else the one named exactly "Cancel". */
    public Dialog clickCancel() {
        return clickAction("cancel-button", "Cancel");
    }

    /** Clicks any button of the dialog, by its exact name. */
    public Dialog click(String button) {
        named(button).click();
        return this;
    }

    /** Clicks a button by the end of its data-testid (it stays the same when the text differs), or by its name. */
    private Dialog clickAction(String testIdEnd, String name) {
        root().locator("button[data-testid$='" + testIdEnd + "']").or(named(name)).click();
        return this;
    }

    /** The dialog's button with exactly this name. */
    private Locator named(String button) {
        return root().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName(button).setExact(true));
    }

    /** Waits until no dialog is open: after {@link #clickContinue()} or {@link #clickCancel()}. */
    public void verifyClosed() {
        assertThat(root()).hasCount(0);
    }
}
