package dev.hallonia.spike.paper;

/**
 * A program of its own, with no server and no game class: once a second, for so many seconds, one line with the
 * machine's processor load and this program's own. {@code tick_time.py idle} starts it from the plugin's jar and writes
 * down what it says.
 */
final class IdleLoad {
    private static final long A_SECOND_IN_MILLISECONDS = 1000;

    private IdleLoad() {
    }

    public static void main(String[] args) throws InterruptedException {
        int seconds = Integer.parseInt(args[0]);
        ProcessorLoad load = new ProcessorLoad();
        for (int second = 0; second < seconds; second++) {
            Thread.sleep(A_SECOND_IN_MILLISECONDS);
            System.out.println(load.ofTheMachine() + "\t" + load.ofThisProcess());
        }
    }
}
