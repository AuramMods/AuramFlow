package art.arcane.flowreplay;

import art.arcane.auramflow.Feedback;
import art.arcane.auramflow.Settings;

import java.util.HashMap;
import java.util.Map;

final class Experiments {
    private final Map<String, String> pending = new HashMap<>();
    private final Map<String, String> applied = new HashMap<>();

    void clear() { pending.clear(); }

    void stage(String command) {
        String[] pair = command.split("=", 2);
        if (pair.length != 2) throw new IllegalArgumentException(command);
        switch (pair[0]) {
            case "preset", "target", "debug", "objects", "hands", "portals", "export" -> pending.put(pair[0], pair[1]);
            default -> throw new IllegalArgumentException(command);
        }
    }

    void apply() {
        if (pending.isEmpty() && applied.isEmpty()) return;
        if (pending.containsKey("preset")) {
            applied.remove("objects");
            applied.remove("hands");
            applied.remove("portals");
        }
        boolean record = Boolean.parseBoolean(pending.remove("export"));
        applied.putAll(pending);
        var settings = new Settings(Settings.current().enabled);
        switch (applied.getOrDefault("preset", "BALANCED")) {
            case "PERFORMANCE" -> {
                settings.mode = Settings.Mode.PREDICT;
                settings.objects = settings.repair = false;
            }
            case "QUALITY" -> {
                settings.mode = Settings.Mode.INTERPOLATE;
                settings.spacing = 4;
                settings.passes = 3;
                settings.edge = 2;
            }
            case "BALANCED" -> {}
            default -> throw new IllegalArgumentException(applied.get("preset"));
        }
        settings.target = Integer.parseInt(applied.getOrDefault("target", "0"));
        settings.debug = Settings.Debug.valueOf(applied.getOrDefault("debug", "NORMAL"));
        if (applied.containsKey("objects")) settings.objects = Boolean.parseBoolean(applied.get("objects"));
        settings.hands = Boolean.parseBoolean(applied.getOrDefault("hands", "true"));
        settings.portals = Boolean.parseBoolean(applied.getOrDefault("portals", "true"));
        settings.activate();
        if (record) Feedback.start();
    }
}
