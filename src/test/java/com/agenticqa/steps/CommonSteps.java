package com.agenticqa.steps;

import com.agenticqa.pages.shared.CommonActions;
import com.agenticqa.pages.femodule.HomePage;
import com.agenticqa.pages.PageComponent;
import com.agenticqa.pages.Pages;
import com.agenticqa.pages.Window;
import com.agenticqa.pages.shared.WindowNavigator;
import io.cucumber.java.en.When;

/**
 * Steps for the shared buttons ({@link CommonActions}), on the current window; log out goes to the home window first.
 */
public class CommonSteps {

    private final WindowNavigator windows;
    private final Pages pages;

    /** Pico injects the window navigator and the scenario's page objects. */
    public CommonSteps(WindowNavigator windows, Pages pages) {
        this.windows = windows;
        this.pages = pages;
    }

    /**
     * Opens help from the current window, checks that its h1 shows "{name} - Help Guide" (waiting until it does) and
     * closes the help page: {@code When I open help page for "Price"}. The scenario stays put.
     */
    @When("I open help page for {string}")
    public void openHelpPageFor(String pageName) {
        PageComponent current = windows.current();
        CommonActions.verifyHelpPage(current.window(), current.healer(), pageName + " - Help Guide");
    }

    /** Goes to the home window (the only one with log out), logs out and checks the login page. */
    @When("I log out")
    public void logout() {
        HomePage home = windows.switchToWindow(Window.HOME);
        CommonActions.logout(home);
        pages.login().verifyDisplayed();
    }

    /** Clicks the keyboard shortcuts button of the current window: {@code When I open the keyboard shortcuts}. */
    @When("I open the keyboard shortcuts")
    public void openKeyboardShortcuts() {
        PageComponent current = windows.current();
        CommonActions.openKeyboardShortcuts(current.window(), current.healer());
    }
}
