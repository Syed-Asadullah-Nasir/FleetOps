package com.fleetops.ui.common;

import java.awt.Color;
import java.awt.Font;
import java.util.Enumeration;
import javax.swing.UIManager;
import javax.swing.UIManager.LookAndFeelInfo;
import javax.swing.plaf.FontUIResource;

/**
 * The look and feel of every FleetOps window (NFR-04): one set of colours, fonts and Nimbus
 * settings, so all screens look alike. The colours follow the UI mockups in {@code docs/mockups}.
 *
 * <p>Call {@link #install()} once, on the Swing thread, before the first window is created.
 */
public final class Theme {

    /** Main accent colour: buttons, headings and the selected tab. */
    public static final Color PRIMARY = new Color(0x1F, 0x5F, 0xA8);

    /** Page background behind the white cards. */
    public static final Color BACKGROUND = new Color(0xE9, 0xEE, 0xF6);

    /** Background of cards and panels. */
    public static final Color SURFACE = Color.WHITE;

    /** Thin lines around cards and fields. */
    public static final Color BORDER = new Color(0xC8, 0xD0, 0xDC);

    /** Normal text. */
    public static final Color TEXT = new Color(0x22, 0x26, 0x2E);

    /** Less important text, such as hints. */
    public static final Color TEXT_MUTED = new Color(0x5F, 0x68, 0x78);

    /** Text and border of an error message. */
    public static final Color ERROR = new Color(0xB3, 0x26, 0x1E);

    /** Background of an error message. */
    public static final Color ERROR_BACKGROUND = new Color(0xFD, 0xEA, 0xEA);

    /** Background of the status bar at the bottom of a window. */
    public static final Color STATUS_BAR = new Color(0xEE, 0xF1, 0xF6);

    /** Name of the font family; Java falls back to its default font if it is missing. */
    public static final String FONT_FAMILY = "Segoe UI";

    /** Size of normal text. */
    public static final int FONT_SIZE = 13;

    private Theme() {
    }

    /**
     * Installs Nimbus with the FleetOps colours and fonts. If Nimbus is not available the
     * default look and feel stays, so the application still starts.
     */
    public static void install() {
        try {
            for (LookAndFeelInfo info : UIManager.getInstalledLookAndFeels()) {
                if ("Nimbus".equals(info.getName())) {
                    UIManager.setLookAndFeel(info.getClassName());
                    break;
                }
            }
        } catch (ReflectiveOperationException | javax.swing.UnsupportedLookAndFeelException e) {
            return;
        }
        UIManager.put("nimbusBase", PRIMARY);
        UIManager.put("nimbusBlueGrey", new Color(0x8A, 0x97, 0xAB));
        UIManager.put("nimbusFocus", PRIMARY);
        UIManager.put("nimbusSelectionBackground", PRIMARY);
        UIManager.put("control", BACKGROUND);
        UIManager.put("text", TEXT);
        UIManager.put("Button.arc", 6);
        applyFont(new FontUIResource(FONT_FAMILY, Font.PLAIN, FONT_SIZE));
    }

    /**
     * Returns the normal font in another style and size.
     *
     * @param style a {@link Font} style such as {@link Font#BOLD}
     * @param size the size in points
     * @return the font
     */
    public static Font font(int style, int size) {
        return new Font(FONT_FAMILY, style, size);
    }

    private static void applyFont(FontUIResource font) {
        Enumeration<Object> keys = UIManager.getDefaults().keys();
        while (keys.hasMoreElements()) {
            Object key = keys.nextElement();
            if (key.toString().endsWith(".font")) {
                UIManager.put(key, font);
            }
        }
        UIManager.put("defaultFont", font);
    }
}
