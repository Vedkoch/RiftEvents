package dev.riftevents.config;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Logger;

/** Collects configuration errors (block loading) and warnings (informational). */
public final class ConfigIssues {
    private final List<String> errors = new ArrayList<>();
    private final List<String> warnings = new ArrayList<>();

    public void error(String path, String message) {
        errors.add(path + ": " + message);
    }

    public void warn(String path, String message) {
        warnings.add(path + ": " + message);
    }

    public boolean hasErrors() {
        return !errors.isEmpty();
    }

    public List<String> errors() {
        return List.copyOf(errors);
    }

    public List<String> warnings() {
        return List.copyOf(warnings);
    }

    public void report(Logger log) {
        for (String w : warnings) log.warning("[config] " + w);
        for (String e : errors) log.severe("[config] " + e);
    }
}
