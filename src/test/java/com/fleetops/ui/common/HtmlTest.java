package com.fleetops.ui.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

@Tag("unit")
class HtmlTest {

    @Test
    void wrapsPlainTextAsHtmlWithoutAWidth() {
        assertEquals("<html>Hello</html>", Html.body("Hello"));
    }

    @Test
    void escapesMarkupSoItIsShownAsText() {
        String html = Html.body("a < b & c > d <b>x</b>");

        assertTrue(html.contains("a &lt; b &amp; c &gt; d &lt;b&gt;x&lt;/b&gt;"));
        assertFalse(html.contains("<b>"));
    }

    @Test
    void turnsLineFeedsIntoLineBreaks() {
        assertTrue(Html.body("one\ntwo").contains("one<br>two"));
    }
}
