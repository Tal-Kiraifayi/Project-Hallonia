package dev.hallonia.spike.paper.settings;

import dev.hallonia.spike.core.CompanionSettings;
import java.util.function.Consumer;
import org.bukkit.configuration.Configuration;

/**
 * Reads the {@code companion} section of the plugin's settings file into the core's settings record, the way the AI
 * loop's section is read ({@link LoopSettingsFile}). The plugin writes no default file. A value that is missing, not a
 * whole number or out of range gives the default with one line (the Epic 0 design, decision 38).
 *
 * @platform.paper companion-settings: JavaPlugin#getConfig loads config.yml from the plugin's data folder; its
 *     companion section's getValues(false), made plain as the loop's is, gives the map the core reads. Tested headless
 *     (demo_kept_place_minutes_read_from_the_settings_file).
 * @platform.neoforge companion-settings: A mod's settings come from ModConfigSpec, which checks a value's type and
 *     range itself. Not built.
 */
public final class CompanionSettingsFile {
    private CompanionSettingsFile() {
    }

    /** Each line about a value missing or refused goes to {@code log}; the plugin's start-up gives it its warnings. */
    public static CompanionSettings read(Configuration config, Consumer<String> log) {
        return CompanionSettings.readSection(LoopSettingsFile.plain(config.get(CompanionSettings.SECTION)), log);
    }
}
