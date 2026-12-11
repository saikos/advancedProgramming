package gr.uoa.di.retry.runtime;

/**
 * Waits between attempts. Production code uses {@link #REAL}; tests inject a
 * sleeper that only records the requested delays, so no test waits for real.
 */
@FunctionalInterface
public interface Sleeper {

    /** Sleeps for real, using {@link Thread#sleep(long)}. */
    Sleeper REAL = Thread::sleep;

    void sleep(long millis) throws InterruptedException;
}
