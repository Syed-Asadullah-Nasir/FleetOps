package com.fleetops.ui.dispatcher;

import com.fleetops.ui.common.Background;
import com.fleetops.ui.common.ErrorDialogs;
import java.awt.Component;
import java.util.Objects;

final class RecordAction {

    private RecordAction() {
    }

    static void run(Component owner, String what, Runnable work, Runnable onSuccess, Runnable reload, Runnable always) {
        Objects.requireNonNull(work, "work");
        Background.run(() -> {
            work.run();
            return Boolean.TRUE;
        }, done -> {
            always.run();
            onSuccess.run();
        }, error -> {
            always.run();
            if (IncidentText.isStale(error)) {
                ErrorDialogs.showMessage(owner, IncidentText.staleCopy(what));
                reload.run();
            } else {
                ErrorDialogs.show(owner, error);
            }
        });
    }
}
