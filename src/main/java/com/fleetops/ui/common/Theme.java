package com.fleetops.ui.common;

import java.awt.Color;
import java.awt.Font;
import javax.swing.UIManager;
import javax.swing.UIManager.LookAndFeelInfo;
import javax.swing.plaf.FontUIResource;

/** The shared look and feel of every window (NFR-04). */
public final class Theme {

    public static final Color PRIMARY = new Color(0x1F, 0x5F, 0xA8);
    public static final Color BACKGROUND = new Color(0xE9, 0xEE, 0xF6);
    public static final Color SURFACE = Color.WHITE;
    public static final Color BORDER = new Color(0xC8, 0xD0, 0xDC);
    public static final Color TEXT = new Color(0x22, 0x26, 0x2E);
    public static final Color TEXT_MUTED = new Color(0x5F, 0x68, 0x78);
    public static final Color ERROR = new Color(0xB3, 0x26, 0x1E);
    public static final Color ERROR_BACKGROUND = new Color(0xFD, 0xEA, 0xEA);
    public static final Color STATUS_BAR = new Color(0xEE, 0xF1, 0xF6);
    public static final String FONT_FAMILY = "Segoe UI";
    public static final int FONT_SIZE = 13;

    private Theme() {
    }

    /** Installs Nimbus with the FleetOps colours and fonts. */
    public static void install() {
        UIManager.put("nimbusBase", PRIMARY);
        UIManager.put("nimbusBlueGrey", new Color(0x8A, 0x97, 0xAB));
        UIManager.put("nimbusFocus", PRIMARY);
        UIManager.put("nimbusSelectionBackground", PRIMARY);
        UIManager.put("control", BACKGROUND);
        UIManager.put("text", TEXT);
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
        UIManager.getLookAndFeelDefaults().put("defaultFont", new FontUIResource(FONT_FAMILY, Font.PLAIN, FONT_SIZE));
    }

    /** Returns the normal font in another style and size. */
    public static Font font(int style, int size) {
        return new Font(FONT_FAMILY, style, size);
    }
}
