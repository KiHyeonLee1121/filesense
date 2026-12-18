package filesense;

import javax.swing.*;
import java.awt.*;
import java.util.*;
import static filesense.Domain.*;
import static filesense.Messages.text;

public final class SettingsDialog {
    private SettingsDialog() {}
    static final class PerformancePanel extends JPanel {
        private static final long serialVersionUID = 1L;
        private Performance selected;
        private final JLabel plan = Style.label("",13,true,Style.BLUE);
        private final JLabel hint = Style.label("",12,false,Style.MUTED);

        PerformancePanel(InferencePlan.Hardware device, Performance initial) {
            super(new GridLayout(0,1,0,3));
            setBorder(section("perf.title"));
            add(Style.label(device.describe(),13,false,Style.INK));
            var group = new ButtonGroup();
            var controls = new JPanel(new GridLayout(1,4,6,0));
            for (Performance mode : Performance.values()) {
                var choice = new JRadioButton(text("perf." + mode),initial == mode);
                choice.addActionListener(e -> select(device,mode));
                group.add(choice);
                controls.add(choice);
            }
            add(controls);
            add(plan);
            add(hint);
            select(device,initial);
            Dimension size = getPreferredSize();
            setPreferredSize(new Dimension(Math.max(508, size.width + 24),size.height));
        }

        private void select(InferencePlan.Hardware device, Performance mode) {
            selected = mode;
            var resolved = device.resolve(mode);
            plan.setText(resolved.describe());
            hint.setText(mode == Performance.AUTO
                ? text(resolved.prefetch() ? "perf.hint.preload" : "perf.hint.AUTO")
                : text("perf.hint." + mode));
            hint.setToolTipText(text("perf.hint." + resolved.mode()));
        }
        Performance selected() { return selected; }
    }

    private static javax.swing.border.Border section(String key) {
        var outline = BorderFactory.createTitledBorder(BorderFactory.createLineBorder(Style.LINE),text(key));
        outline.setTitleFont(Style.font(13,true));
        outline.setTitleColor(Style.INK);
        return BorderFactory.createCompoundBorder(outline,BorderFactory.createEmptyBorder(3,10,6,10));
    }

    static Settings show(Component parent, Settings current, InferencePlan.Hardware device) {
        JPanel purposes = new JPanel(new GridLayout(0, 3, 12, 12));
        Map<String, JCheckBox> checks = new LinkedHashMap<>();
        for (String key : java.util.List.of("web", "games", "documents", "development", "photos", "design", "music", "work", "other")) {
            JCheckBox check = new JCheckBox(text("purpose." + key), current.purposes().contains(key)); checks.put(key, check); purposes.add(check);
        }
        JPanel profile = new JPanel(new BorderLayout(0, 14));
        profile.add(new JLabel(text("tip.settings")), BorderLayout.NORTH);
        profile.add(purposes, BorderLayout.CENTER);
        JPanel preferences = new JPanel(new GridLayout(0, 1, 8, 8)); ButtonGroup group = new ButtonGroup();
        Map<String, JRadioButton> radios = new LinkedHashMap<>();
        for (String key : java.util.List.of("balanced", "large", "uncertain")) {
            JRadioButton radio = new JRadioButton(text("preference." + key), key.equals(current.preference())); group.add(radio); preferences.add(radio); radios.put(key, radio);
        }
        var performance = new PerformancePanel(device,current.performance());
        JPanel body = new JPanel(new BorderLayout(0,10));
        body.setBorder(BorderFactory.createEmptyBorder(8,10,8,10));
        profile.setBorder(section("settings.step1"));
        preferences.setBorder(section("settings.step2"));
        body.add(profile,BorderLayout.NORTH);
        JPanel options = new JPanel(new BorderLayout(0,10));
        options.add(preferences,BorderLayout.NORTH);
        options.add(performance,BorderLayout.CENTER);
        body.add(options,BorderLayout.CENTER);
        body.add(Style.label(text("settings.confirmAlways"),12,false,Style.MUTED),BorderLayout.SOUTH);
        if (JOptionPane.showConfirmDialog(parent,body,text("nav.settings"),
            JOptionPane.OK_CANCEL_OPTION,JOptionPane.PLAIN_MESSAGE) != JOptionPane.OK_OPTION) return null;
        Set<String> selected = new HashSet<>(); checks.forEach((key, check) -> { if (check.isSelected()) selected.add(key); });
        String preference = radios.entrySet().stream().filter(e -> e.getValue().isSelected()).map(Map.Entry::getKey).findFirst().orElse("uncertain");
        return new Settings(selected, preference, true,performance.selected());
    }
}
