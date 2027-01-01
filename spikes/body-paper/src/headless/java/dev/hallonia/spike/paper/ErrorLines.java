package dev.hallonia.spike.paper;

import java.util.ArrayList;
import java.util.List;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;
import org.bukkit.plugin.java.JavaPlugin;

/** The known errors' lines the plugin logs as warnings or worse; one logged as information is not here. */
final class ErrorLines extends Handler {
    private final List<String> lines = new ArrayList<>();

    private ErrorLines() {
    }

    /** Those logged while this runs. On the main thread it is one task, so they are no other check's. */
    static List<String> during(Runnable work) {
        ErrorLines reader = new ErrorLines();
        Logger log = JavaPlugin.getPlugin(SpikePlugin.class).getLogger();
        log.addHandler(reader);
        try {
            work.run();
        } finally {
            log.removeHandler(reader);
        }
        return reader.lines;
    }

    @Override
    public void publish(LogRecord entry) {
        if (entry.getLevel().intValue() >= Level.WARNING.intValue()
                && entry.getMessage().startsWith("HALLONIA|error|")) {
            lines.add(entry.getMessage());
        }
    }

    @Override
    public void flush() {
    }

    @Override
    public void close() {
    }
}
