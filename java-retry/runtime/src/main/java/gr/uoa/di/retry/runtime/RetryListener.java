package gr.uoa.di.retry.runtime;

import java.lang.reflect.Method;

/**
 * Receives retry events. Used for observability, and by tests to check
 * exactly what happened during a call. All methods default to doing nothing,
 * so an implementation overrides only the events it cares about.
 *
 * <p>The {@code method} argument is the interface method that was called.
 */
public interface RetryListener {

    /** A listener that ignores every event. */
    RetryListener NONE = new RetryListener() {};

    /** Attempt number {@code attempt} (counting from 1) threw {@code error}. */
    default void attemptFailed(Method method, int attempt, Throwable error) {}

    /** The call returned normally after {@code attempts} attempts in total. */
    default void succeeded(Method method, int attempts) {}

    /** The call failed after {@code attempts} attempts; {@code last} is rethrown. */
    default void gaveUp(Method method, int attempts, Throwable last) {}
}
