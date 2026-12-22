package com.agenticqa.pages.components.shared;

/**
 * The options of the list a right click on a unit's button opens, by the text they show:
 * {@code shared().dropdowns().selectUnit("Value A", OptionUnit.EDIT)}.
 */
public enum OptionUnit {
    EDIT("Edit"),
    DELETE("Delete"),
    VIEW("View"),
    COPY("Copy");

    private final String text;

    OptionUnit(String text) {
        this.text = text;
    }

    public String text() {
        return text;
    }
}
