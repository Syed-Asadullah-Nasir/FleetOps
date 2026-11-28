package com.fleetops.ui.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.GraphicsEnvironment;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("ui")
class WrappedLabelTest {

    private static final String LONG = "This account is blocked after too many failed logins. Please try again in 5 minutes.";

    @Test
    void widthIsFixedAndALongTextNeedsMoreHeightThanAShortOne() {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "needs fonts and a display");
        WrappedLabel shortLabel = new WrappedLabel("Hello", 200);
        WrappedLabel longLabel = new WrappedLabel(LONG, 200);

        assertEquals(200, shortLabel.getPreferredSize().width);
        assertEquals(200, longLabel.getPreferredSize().width);
        assertTrue(longLabel.getPreferredSize().height > shortLabel.getPreferredSize().height * 2,
                "a text that wraps onto several lines is taller");
    }

    @Test
    void narrowerLabelWrapsOntoMoreLines() {
        Assumptions.assumeFalse(GraphicsEnvironment.isHeadless(), "needs fonts and a display");

        assertTrue(new WrappedLabel(LONG, 150).getPreferredSize().height
                > new WrappedLabel(LONG, 400).getPreferredSize().height);
    }

    @Test
    void textIsShownAsTextAndNotReadAsHtml() {
        WrappedLabel label = new WrappedLabel("<b>bold</b>", 200);

        assertTrue(label.getText().contains("&lt;b&gt;bold&lt;/b&gt;"));
    }

    @Test
    void setPlainTextReplacesTheText() {
        WrappedLabel label = new WrappedLabel("one", 200);

        label.setPlainText("two");

        assertTrue(label.getText().contains("two"));
    }
}
