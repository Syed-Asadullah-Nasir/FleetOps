package com.fleetops.ui.common;

/**
 * Small helper for showing plain text with line wrapping in Swing labels, which wrap only when their
 * text is HTML. Use {@link WrappedLabel} to show the text; it also gets the height of the wrapped text
 * right.
 */
public final class Html {

    private Html() {
    }

    /**
     * Turns plain text into HTML for a label. The text is escaped, so characters such as {@code <} are
     * shown as they are, and a line feed becomes a line break. No width is set here: Swing reads a
     * width in CSS pixels as points and lays the text out wider than the label.
     *
     * @param text the plain text
     * @return HTML for {@link javax.swing.JLabel#setText(String)}
     */
    public static String body(String text) {
        String escaped = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        return "<html>" + escaped.replace("\n", "<br>") + "</html>";
    }
}
