package dev.hallonia.spike.paper;

import com.sun.management.OperatingSystemMXBean;
import java.lang.management.ManagementFactory;
import java.util.Locale;

/**
 * The processor load of the machine and of this process, in percent of the whole machine, from Java's own operating
 * system bean. The one way the tick time measurement reads it, in its blocks and in its idle reading, so that the two
 * compare. Each answer is for the time since the last one.
 */
final class ProcessorLoad {
    private final OperatingSystemMXBean machine =
            (OperatingSystemMXBean) ManagementFactory.getOperatingSystemMXBean();

    /** The time since the last answer begins here: the first ones the bean gives are thrown away. */
    ProcessorLoad() {
        machine.getCpuLoad();
        machine.getProcessCpuLoad();
    }

    String ofTheMachine() {
        return percent(machine.getCpuLoad());
    }

    String ofThisProcess() {
        return percent(machine.getProcessCpuLoad());
    }

    private static String percent(double load) {
        return String.format(Locale.ROOT, "%.1f", 100 * load);
    }
}
