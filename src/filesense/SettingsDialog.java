package filesense;

import javax.swing.*;
import java.awt.*;
import java.util.*;
import static filesense.Domain.*;
import static filesense.Messages.text;

public final class SettingsDialog {
    private SettingsDialog() {}
    public static Settings show(Component parent, Settings current) {
        JPanel purposes = new JPanel(new GridLayout(0, 3, 12, 12));
        Map<String, JCheckBox> checks = new LinkedHashMap<>();
        for (String key : java.util.List.of("web", "games", "documents", "development", "photos", "design", "music", "work", "other")) {
            JCheckBox check = new JCheckBox(text("purpose." + key), current.purposes().contains(key)); checks.put(key, check); purposes.add(check);
        }
        if (JOptionPane.showConfirmDialog(parent, purposes, text("settings.step1"), JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return null;
        JPanel preferences = new JPanel(new GridLayout(0, 1, 8, 8)); ButtonGroup group = new ButtonGroup();
        Map<String, JRadioButton> radios = new LinkedHashMap<>();
        for (String key : java.util.List.of("balanced", "large", "uncertain")) {
            JRadioButton radio = new JRadioButton(text("preference." + key), key.equals(current.preference())); group.add(radio); preferences.add(radio); radios.put(key, radio);
        }
        preferences.add(new JLabel(text("settings.confirmAlways")));
        if (JOptionPane.showConfirmDialog(parent, preferences, text("settings.step2"), JOptionPane.OK_CANCEL_OPTION, JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return null;
        Set<String> selected = new HashSet<>(); checks.forEach((key, check) -> { if (check.isSelected()) selected.add(key); });
        String preference = radios.entrySet().stream().filter(e -> e.getValue().isSelected()).map(Map.Entry::getKey).findFirst().orElse("uncertain");
        return new Settings(selected, preference, true);
    }
}
