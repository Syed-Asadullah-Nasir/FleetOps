package com.fleetops.ui.common;

/**
 * Small helper for showing plain text with line wrapping in Swing labels and dialogs, which wrap
 * only when their text is HTML.
 */
public final class Html {

    private Html() {
    }

    /**
     * Wraps plain text so that a label or dialog breaks it at the given width. The text is escaped,
     * so characters such as {@code <} are shown as they are; a line feed becomes a line break.
     *
     * @param text the plain text
     * @param widthPx the width at which lines are wrapped, in pixels
     * @return HTML for {@link javax.swing.JLabel#setText(String)} or a message dialog
     */
    public static String wrap(String text, int widthPx) {
        String escaped = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        return "<html><body style='width: " + widthPx + "px'>" + escaped.replace("\n", "<br>") + "</body></html>";
    }
}
