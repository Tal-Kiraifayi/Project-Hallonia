package dev.hallonia.spike.paper;

import dev.hallonia.spike.core.loop.LoopSettings;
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
final class LoopSettingsFile {
    static final String SECTION = "ai-loop";

    private LoopSettingsFile() {
    }

    /** Each line about a refused value or an unknown key goes to {@code log} as a warning. */
    static LoopSettings read(Configuration config, Logger log) {
        ConfigurationSection section = config.getConfigurationSection(SECTION);
        Map<String, Object> values = section == null ? Map.of() : section.getValues(false);
        return LoopSettings.read(values, log::warning);
    }
}
