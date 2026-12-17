package com.agenticqa.steps.common;

import com.agenticqa.pages.femodule.HomePage;
import com.agenticqa.pages.window.Window;
import com.agenticqa.pages.components.shared.SharedComponents;
import com.agenticqa.pages.window.WindowNavigator;
import io.cucumber.java.en.When;

/**
 * Steps for the shared buttons ({@link SharedComponents}), on the current window; log out goes to the home window first.
 */
public class CommonSteps {

    private final WindowNavigator windows;

    /** Pico injects the window navigator. */
    public CommonSteps(WindowNavigator windows) {
        this.windows = windows;
    }

    /**
     * Opens help from the current window, checks that its h1 shows "{name} - Help Guide" (waiting until it does) and
     * closes the help page: {@code When I open help page for "Price"}. The scenario stays put.
     */
    @When("I open help page for {string}")
    public void openHelpPageFor(String pageName) {
        windows.current().shared().buttons().verifyHelp(pageName + " - Help Guide");
    }

    /** Goes to the home window (the only one with log out), logs out and checks the login page. */
    @When("I log out")
    public void logout() {
        HomePage home = windows.switchToWindow(Window.HOME);
        home.shared().buttons().logout().verifyDisplayed();
    }

    /** Clicks the app's Back button on the current window and waits until it has loaded: {@code When I click the back button}. */
    @When("I click the back button")
    public void clickBack() {
        windows.current().shared().buttons().goBack();
    }

    /** Clicks the keyboard shortcuts button of the current window: {@code When I open the keyboard shortcuts}. */
    @When("I open the keyboard shortcuts")
    public void openKeyboardShortcuts() {
        windows.current().shared().buttons().openKeyboardShortcuts();
    }
}
