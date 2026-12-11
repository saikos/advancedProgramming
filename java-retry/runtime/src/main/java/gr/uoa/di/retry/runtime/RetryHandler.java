package gr.uoa.di.retry.runtime;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

import gr.uoa.di.retry.Retry;

/**
 * The proxy's invocation handler: this is where the retry logic lives.
 *
 * <p>TODO (Part B): implement {@link #invoke} and {@link #lookup}. Add private
 * helper methods as you see fit; keep the constructor's signature, since
 * {@link Retrying} calls it.
 */
final class RetryHandler implements InvocationHandler {

    private final Object target;
    private final RetryListener listener;
    private final Sleeper sleeper;

    /** Cache of {@link #lookup} results, one entry per interface method. */
    private final ConcurrentMap<Method, Optional<Retry>> annotations = new ConcurrentHashMap<>();

    RetryHandler(Object target, RetryListener listener, Sleeper sleeper) {
        this.target = target;
        this.listener = listener;
        this.sleeper = sleeper;
    }

    /**
     * Called by the proxy for every method invoked on it.
     *
     * @param proxy  the proxy instance (do not call methods on it: they come back here)
     * @param method the INTERFACE method that was called
     * @param args   the arguments, or {@code null} for a method without parameters
     */
    @Override
    public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
        // TODO:
        //  1. Find the @Retry that applies (use the cache and lookup()).
        //     No annotation, or a method declared by Object (equals, hashCode,
        //     toString): delegate to the target unchanged.
        //  2. Otherwise call the target up to times() times:
        //     - return the result of the first successful attempt;
        //     - an exception not covered by on() is rethrown at once;
        //     - sleep delay() ms between attempts, never after the last one;
        //     - if interrupted while sleeping: restore the interrupt flag,
        //       stop, and rethrow the last exception.
        //  3. Callers must see the target's own exception, never
        //     InvocationTargetException.
        //  4. Report every event to the listener.
        throw new UnsupportedOperationException("TODO: RetryHandler.invoke");
    }

    /**
     * The lookup rule: the annotation on the interface method if present,
     * otherwise the annotation on the target's implementing method, if any.
     *
     * <p>Note: {@code ifaceMethod.getAnnotation(Retry.class)} sees only what is
     * written on the interface. Method annotations are never inherited, so you
     * must find the implementing method on the target's class yourself.
     */
    Optional<Retry> lookup(Method ifaceMethod) {
        // TODO
        throw new UnsupportedOperationException("TODO: RetryHandler.lookup");
    }
}
