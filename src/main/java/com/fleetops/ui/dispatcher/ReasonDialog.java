package com.fleetops.ui.dispatcher;

import com.fleetops.ui.common.Theme;
import com.fleetops.ui.common.UiKit;
import com.fleetops.ui.common.WrappedLabel;
import java.awt.BorderLayout;
import java.awt.Component;
import java.util.Optional;
import javax.swing.JOptionPane;
import javax.swing.JPanel;
import javax.swing.JScrollPane;
import javax.swing.JTextArea;

/** Asks the Dispatcher for the written reason of an override (FR-29). */
public final class ReasonDialog {

    private ReasonDialog() {
    }

    /** Shows the dialog. */
    public static Optional<String> ask(Component owner, String title, String explanation) {
        JTextArea text = new JTextArea(4, 32);
        text.setLineWrap(true);
        text.setWrapStyleWord(true);
        JPanel content = new JPanel(new BorderLayout(0, 8));
        content.add(new WrappedLabel(explanation, UiKit.TEXT_WIDTH), BorderLayout.NORTH);
        content.add(new JScrollPane(text), BorderLayout.CENTER);
        String hint = " ";
        while (true) {
            WrappedLabel warning = new WrappedLabel(hint, UiKit.TEXT_WIDTH);
            warning.setForeground(Theme.ERROR);
            content.add(warning, BorderLayout.SOUTH);
            Object[] options = {"Override", "Cancel"};
            int answer = JOptionPane.showOptionDialog(owner, content, title, JOptionPane.DEFAULT_OPTION,
                    JOptionPane.WARNING_MESSAGE, null, options, options[1]);
            content.remove(warning);
            if (answer != 0) {
                return Optional.empty();
            }
            if (!text.getText().isBlank()) {
                return Optional.of(text.getText().trim());
            }
            hint = "Please write a reason for the override.";
        }
    }
}
