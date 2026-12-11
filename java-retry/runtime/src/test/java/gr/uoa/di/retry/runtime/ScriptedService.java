package gr.uoa.di.retry.runtime;

import java.util.ArrayDeque;
import java.util.Arrays;
import java.util.Deque;

import gr.uoa.di.retry.Retry;

/**
 * A target that fails according to a script: each call throws the next
 * exception given to the constructor, and once the script is used up every
 * call returns "ok". All methods share the same script and call counter.
 */
public final class ScriptedService implements Service {

    private final Deque<RuntimeException> failures;
    private int calls;

    public ScriptedService(RuntimeException... failures) {
        this.failures = new ArrayDeque<>(Arrays.asList(failures));
    }

    /** How many times any method of this object actually ran. */
    public int calls() {
        return calls;
    }

    private String step() {
        calls++;
        RuntimeException failure = failures.poll();
        if (failure != null) {
            throw failure;
        }
        return "ok";
    }

    @Override public String fetch()                         { return step(); }
    @Override public String fetchOnlyRetryingIllegalState() { return step(); }
    @Override public String fetchWithDelay()                { return step(); }
    @Override public String fetchWithoutRetry()             { return step(); }

    @Override
    @Retry(times = 3)
    public String fetchAnnotatedOnImplementation() {
        return step();
    }

    @Override
    public String fetchThroughSelfCall() {
        return fetch();   // a call on 'this': it never goes through the proxy
    }

    @Override
    @Retry(times = 5)     // ignored: Service.fetchAnnotatedOnBoth is annotated too, and wins
    public String fetchAnnotatedOnBoth() {
        return step();
    }

    @Override
    public String fetchThroughStaticHelper() {
        return staticFetch(this);
    }

    @Override
    public String fetchThroughPrivateHelper() {
        return privateFetch();
    }

    /** A @Retry method in no interface: the proxy cannot expose it. */
    @Retry(times = 3)
    public String fetchNotInAnyInterface() {
        return step();
    }

    @Retry(times = 3)     // never intercepted: static methods are not called through a proxy
    static String staticFetch(ScriptedService service) {
        return service.step();
    }

    @Retry(times = 3)     // never intercepted: private methods are not called through a proxy
    private String privateFetch() {
        return step();
    }
}
