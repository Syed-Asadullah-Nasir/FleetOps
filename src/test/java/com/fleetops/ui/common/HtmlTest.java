package com.fleetops.ui.common;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class HtmlTest {

    @Test
    void wrapsTextAtTheGivenWidth() {
        assertEquals("<html><body style='width: 300px'>Hello</body></html>", Html.wrap("Hello", 300));
    }

    @Test
    void escapesMarkupSoItIsShownAsText() {
        String html = Html.wrap("a < b & c > d <b>x</b>", 100);

        assertTrue(html.contains("a &lt; b &amp; c &gt; d &lt;b&gt;x&lt;/b&gt;"));
        assertFalse(html.contains("<b>"));
    }

    @Test
    void turnsLineFeedsIntoLineBreaks() {
        assertTrue(Html.wrap("one\ntwo", 100).contains("one<br>two"));
    }
}
