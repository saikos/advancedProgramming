package gr.uoa.di.retry.runtime;

import java.lang.reflect.Proxy;
import java.util.Objects;

/**
 * Entry point of the runtime layer: wraps objects in JDK dynamic proxies that
 * honour {@link gr.uoa.di.retry.Retry @Retry}.
 *
 * <p>A {@code Retrying} instance holds the configuration (listener and sleeper)
 * shared by every object it wraps:
 *
 * <pre>{@code
 * Api api = Retrying.withDefaults().wrap(Api.class, new ApiImpl());   // production
 * Api api = new Retrying(recorder, fakeSleeper).wrap(Api.class, impl); // tests
 * }</pre>
 *
 * This class is complete. The work is in {@link RetryHandler}.
 */
public final class Retrying {

    private final RetryListener listener;
    private final Sleeper sleeper;

    public Retrying(RetryListener listener, Sleeper sleeper) {
        this.listener = Objects.requireNonNull(listener, "listener");
        this.sleeper = Objects.requireNonNull(sleeper, "sleeper");
    }

    /** No listener, real sleeping. */
    public static Retrying withDefaults() {
        return new Retrying(RetryListener.NONE, Sleeper.REAL);
    }

    /**
     * Returns a proxy implementing {@code iface} that forwards every call to
     * {@code target}, retrying the calls whose method carries {@code @Retry}.
     *
     * @throws IllegalArgumentException if {@code iface} is not an interface
     */
    public <T> T wrap(Class<T> iface, T target) {
        Objects.requireNonNull(iface, "iface");
        Objects.requireNonNull(target, "target");
        if (!iface.isInterface()) {
            throw new IllegalArgumentException(
                    iface.getName() + " is not an interface; JDK dynamic proxies need one");
        }
        Object proxy = Proxy.newProxyInstance(
                iface.getClassLoader(),
                new Class<?>[] { iface },
                new RetryHandler(target, listener, sleeper));
        return iface.cast(proxy);
    }
}
