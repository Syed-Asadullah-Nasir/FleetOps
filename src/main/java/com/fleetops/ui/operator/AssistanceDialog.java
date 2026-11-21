package com.fleetops.ui.operator;

import com.fleetops.domain.model.AssistanceRequest;
import com.fleetops.domain.model.Incident;
import com.fleetops.service.alert.ChatService;
import com.fleetops.service.alert.IncidentService;
import com.fleetops.ui.common.Theme;
import java.awt.Component;
import java.util.List;
import java.util.function.Consumer;
import javax.swing.JDialog;
import javax.swing.SwingUtilities;

/**
 * The window around the {@link AssistanceForm}: a modal dialog centred on the Operator screen that closes after
 * the request was sent or cancelled. It holds no logic.
 */
final class AssistanceDialog {

    private AssistanceDialog() {
    }

    /**
     * Opens the help request form.
     *
     * @param owner the component the dialog belongs to
     * @param incidents the incident service
     * @param chat the chat service
     * @param ownIncidents the incidents of the operator's vessel
     * @param onSent called on the Swing thread with the saved request, after the dialog closed
     * @return the dialog, already shown
     */
    static JDialog show(Component owner, IncidentService incidents, ChatService chat, List<Incident> ownIncidents,
            Consumer<AssistanceRequest> onSent) {
        JDialog dialog = new JDialog(SwingUtilities.getWindowAncestor(owner), "Request assistance",
                JDialog.DEFAULT_MODALITY_TYPE);
        AssistanceForm form = new AssistanceForm(incidents, chat, ownIncidents, saved -> {
            dialog.dispose();
            onSent.accept(saved);
        }, dialog::dispose);
        dialog.setContentPane(form);
        dialog.getContentPane().setBackground(Theme.SURFACE);
        dialog.pack();
        dialog.setLocationRelativeTo(owner);
        dialog.setVisible(true);
        return dialog;
    }
}
