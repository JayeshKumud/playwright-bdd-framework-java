package com.agenticqa.pages.femodule;

import com.agenticqa.pages.PageComponent;
import com.agenticqa.library.ui.UiAssertions;
import com.agenticqa.library.healing.Healer;
import com.agenticqa.library.healing.HealingLocator;
import com.agenticqa.library.healing.HealingPage;
import com.microsoft.playwright.Locator;
import com.microsoft.playwright.Page;
import lombok.extern.slf4j.Slf4j;

/**
 * Page object of the home page, the first window after sign in. Locators are fields on a self-healing page;
 * may-be-missing elements are on {@code plainPage}.
 */
@Slf4j
public class HomePage implements PageComponent {

    /** The browser page title (the tab) of the home page. DUMMY: replace with the real title. */
    public static final String PAGE_TITLE = "Open Platform";

    /** The role grid's column that shows the role; it also tells that grid from the page's other grids. */
    public static final String ROLE_HEADER = RolePage.ROLE_HEADER;

    /** The window; its locators heal. */
    private final Page page;

    /** The same window; its locators never heal. */
    private final Page plainPage;

    private final Healer healer;

    /** The add tool button. */
    public final Locator addToolButton;

    /** The save layout button. */
    public final Locator saveLayoutButton;

    /** The load layout button. */
    public final Locator loadLayoutButton;

    /** The banner shown after a layout is saved; never healed. */
    public final Locator layoutSavedBanner;

    /** The change role title. */
    public final Locator roleTitle;

    /** The log out button. */
    public final Locator logOutButton;

    /** The open modal dialog; never healed. */
    public final Locator modalBox;

    /** The table body rows; never healed. */
    public final Locator tableRows;

    /** The first notification row; never healed. */
    public final Locator firstNotification;

    /** Wraps the scenario's browser page. */
    public HomePage(Page page, Healer healer) {
        this.page = HealingPage.of(page, healer, this);
        this.plainPage = HealingPage.plain(page);
        this.healer = healer;
        this.addToolButton = this.page.locator(".add-tool-button-wrapper");
        this.saveLayoutButton = this.page.getByText("Save Layout");
        this.loadLayoutButton = this.page.getByText("Load Layout");
        this.layoutSavedBanner = this.plainPage.getByText("Layout saved");
        this.roleTitle = this.page.getByTestId("change-role");
        this.logOutButton = this.page.getByText("Log out");
        this.modalBox = this.plainPage.getByTestId("modal-box");
        this.tableRows = this.plainPage.locator("tbody tr");
        this.firstNotification = this.plainPage.locator("[row-index='0']");
    }

    @Override
    public Page window() {
        return plainPage;
    }

    @Override
    public Healer healer() {
        return healer;
    }

    /** A notifications table cell (column: severity, time, title or description; 0-based row); never healed. */
    public Locator notificationCell(String column, int row) {
        return plainPage.locator("[row-index='" + row + "'] div[col-id='" + column + "']");
    }

    /**
     * The Select button in the row of the role grid whose {@value #ROLE_HEADER} column shows {@code role}; fails if no
     * row does. Never healed: another row's Select button would select another role.
     */
    public Locator selectRoleButton(String role) {
        return rolePage().selectRoleButton(role);
    }

    /** The Select button of the row whose Name column is {@code name}. */
    public Locator selectButtonByName(String name) {
        return page.locator("button.button-small.button-kkk.role_login_" + name);
    }

    /** Checks the home page is shown and ready: title {@value #PAGE_TITLE}, the dropdown button, then the window. */
    @Override
    public HomePage verifyDisplayed() {
        UiAssertions.assertTitle(page, PAGE_TITLE);
        UiAssertions.assertVisible(shared().dropdowns().menuButton, "the home page's dropdown button");
        shared().pageLoad().waitUntilReady();
        return this;
    }

    /**
     * Opens the app and returns the page it shows: the {@link LoginPage}, or the {@link RolePage} when the app goes
     * straight to it (the login server still has a session). Waits for whichever comes first, up to ui.waits.actionMs.
     * Use {@link #open(String, String)} when the test just needs the role page.
     */
    public PageComponent open() {
        page.navigate("/");
        LoginPage login = new LoginPage(window(), healer);
        RolePage role = rolePage();
        Locator signIn = HealingLocator.plain(login.signInButton());
        signIn.or(HealingLocator.plain(role.roleGrid())).first().waitFor();
        return signIn.isVisible() ? login : role;
    }

    /** Opens the app, signs in only if the login page appears, and returns the role page once it is shown. */
    public RolePage open(String username, String password) {
        if (open() instanceof LoginPage login) {
            log.info("Login page shown: signing in");
            login.signIn(username, password);
        } else {
            log.info("Already signed in: the role page is shown");
        }
        return rolePage().verifyDisplayed();
    }

    private RolePage rolePage() {
        return new RolePage(window(), healer);
    }

    /** Clicks Select in the role's row of the role grid and checks the page now shows that role's button. */
    public HomePage selectRole(String role) {
        clickAndWait(selectRoleButton(role));
        UiAssertions.assertVisible(shared().buttons().role(role), "the '" + role + "' role button");
        return this;
    }

    /** Clicks the Select button of the row whose Name column is {@code name}. */
    public HomePage selectByName(String name) {
        clickAndWait(selectButtonByName(name));
        return this;
    }

    /** Clicks an element that loads a new page and waits until that page has loaded. */
    private void clickAndWait(Locator element) {
        element.click();
        page.waitForLoadState();
    }
}
