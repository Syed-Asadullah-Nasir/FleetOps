package com.fleetops.ui.dispatcher;

import com.fleetops.domain.model.Vessel;
import com.fleetops.ui.map.MapFormat;
import java.util.ArrayList;
import java.util.List;

/** One entry of a filter combo box: the text shown and the value given to the service, null for "All". */
public record Choice<T>(String label, T value) {

    /** Lists "All" and one entry per enum constant, named in words. */
    @SafeVarargs
    public static <E extends Enum<E>> List<Choice<E>> ofEnum(String all, E... values) {
        List<Choice<E>> list = new ArrayList<>();
        list.add(new Choice<>(all, null));
        for (E value : values) {
            list.add(new Choice<>(MapFormat.words(value), value));
        }
        return List.copyOf(list);
    }

    /** Lists "All vessels" and one entry per vessel, by vessel id. */
    public static List<Choice<Integer>> ofVessels(List<Vessel> vessels) {
        List<Choice<Integer>> list = new ArrayList<>();
        list.add(new Choice<>("All vessels", null));
        for (Vessel vessel : vessels) {
            list.add(new Choice<>(DispatcherText.vessel(vessel), vessel.getVesselId()));
        }
        return List.copyOf(list);
    }

    @Override
    public String toString() {
        return label;
    }
}
