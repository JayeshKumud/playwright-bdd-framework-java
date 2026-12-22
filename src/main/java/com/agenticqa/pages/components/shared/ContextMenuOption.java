package com.agenticqa.pages.components.shared;

/**
 * The options of a button's right-click list, by the text they show:
 * {@code shared().buttons().rightClickAndSelect("Value A", ContextMenuOption.EDIT)}.
 */
public enum ContextMenuOption {
    EDIT("Edit"),
    DELETE("Delete"),
    VIEW("View"),
    COPY("Copy");

    private final String text;

    ContextMenuOption(String text) {
        this.text = text;
    }

    public String text() {
        return text;
    }
}
