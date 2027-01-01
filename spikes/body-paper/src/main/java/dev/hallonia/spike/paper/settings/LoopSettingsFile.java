package dev.hallonia.spike.paper.settings;

import dev.hallonia.spike.core.loop.LoopSettings;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.logging.Logger;
import org.bukkit.configuration.Configuration;
import org.bukkit.configuration.ConfigurationSection;

/**
 * Reads the {@code ai-loop} section of the plugin's settings file into the core's settings record. The plugin writes no
 * default file: a missing file or key gives the defaults, and no line (S0.2.1, criterion 7).
 *
 * @platform.paper ai-loop-settings: JavaPlugin#getConfig loads config.yml from the plugin's data folder; its ai-loop
 *     section's getValues(false) gives the plain map the core reads. saveDefaultConfig is never called. Tested headless
 *     (loop_setting_out_of_range_logged).
 */
public final class LoopSettingsFile {
    private LoopSettingsFile() {
    }

    /** Each line about a refused value, an unknown key or a section that is no mapping goes to {@code log} as a warning. */
    public static LoopSettings read(Configuration config, Logger log) {
        return read(config, log, LoopSettings.DEFAULTS);
    }

    /** As above, with the defaults of the start the plugin is in: the normal start's have the loop off. */
    public static LoopSettings read(Configuration config, Logger log, LoopSettings defaults) {
        return LoopSettings.readSection(plain(config.get(LoopSettings.SECTION)), log::warning, defaults);
    }

    /**
     * The platform's nested sections as plain maps, at every depth, so the core sees only plain Java values. The
     * companion's settings are made plain the same way ({@link CompanionSettingsFile}).
     */
    static Object plain(Object value) {
        if (value instanceof ConfigurationSection section) {
            Map<String, Object> map = new LinkedHashMap<>();
            section.getValues(false).forEach((key, nested) -> map.put(key, plain(nested)));
            return map;
        }
        return value;
    }
}
