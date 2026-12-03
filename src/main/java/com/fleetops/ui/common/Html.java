package com.fleetops.ui.common;

/** Small helper for showing plain text with line wrapping in Swing labels, which wrap only when their text is HTML. */
public final class Html {

    private Html() {
    }

    /** Turns plain text into HTML for a label. */
    public static String body(String text) {
        String escaped = text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
        return "<html>" + escaped.replace("\n", "<br>") + "</html>";
    }
}
