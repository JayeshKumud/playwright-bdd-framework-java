package com.agenticqa.pages.components.shared;

import com.agenticqa.library.healing.HealingPage;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import com.microsoft.playwright.options.AriaRole;

import static com.agenticqa.library.healing.HealingAssertions.assertThat;

/**
 * The dialog that is open in the window ({@code role="dialog" data-slot="dialog"}), with a title (h1), a text (p) and
 * buttons: {@code shared().dialog().verifyTitle("Title A").verifyText("Text A").clickContinue()}. Everything is looked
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
        return plainPage.locator("[role='dialog'][data-slot='dialog']");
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

    /** Clicks the dialog's Continue button. */
    public Dialog clickContinue() {
        return click("Continue");
    }

    /** Clicks the dialog's Cancel button. */
    public Dialog clickCancel() {
        return click("Cancel");
    }

    /** Clicks any button of the dialog, by its exact name. */
    public Dialog click(String button) {
        root().getByRole(AriaRole.BUTTON, new Locator.GetByRoleOptions().setName(button).setExact(true)).click();
        return this;
    }

    /** Waits until no dialog is open: after {@link #clickContinue()} or {@link #clickCancel()}. */
    public void verifyClosed() {
        assertThat(root()).hasCount(0);
    }
}
