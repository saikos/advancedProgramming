package gr.uoa.di.retry.runtime;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.util.List;

import org.junit.jupiter.api.Test;

import gr.uoa.di.retry.Retry;

/**
 * Tests for the runtime layer. They fail until RetryHandler is implemented.
 * Together they cover every requirement and every limitation in Part B of the
 * README; you do not need to add tests of your own.
 */
class RetryingTest {

    private final RecordingListener listener = new RecordingListener();
    private final RecordingSleeper sleeper = new RecordingSleeper();
    private final Retrying retrying = new Retrying(listener, sleeper);

    private static IllegalStateException failure(String message) {
        return new IllegalStateException(message);
    }

    // ---- basic behaviour ---------------------------------------------------

    @Test
    void firstAttemptSucceeds() {
        ScriptedService target = new ScriptedService();
        Service service = retrying.wrap(Service.class, target);

        assertEquals("ok", service.fetch());
        assertEquals(1, target.calls());
        assertEquals(List.of("fetch succeeded after 1"), listener.events());
    }

    @Test
    void retriesUntilSuccess() {
        ScriptedService target = new ScriptedService(failure("a"), failure("b"));
        Service service = retrying.wrap(Service.class, target);

        assertEquals("ok", service.fetch());
        assertEquals(3, target.calls());
        assertEquals(List.of(
                "fetch failed #1: a",
                "fetch failed #2: b",
                "fetch succeeded after 3"), listener.events());
    }

    @Test
    void givesUpAfterTimesAttemptsAndRethrowsTheLastException() {
        IllegalStateException last = failure("c");
        ScriptedService target = new ScriptedService(failure("a"), failure("b"), last, failure("never reached"));
        Service service = retrying.wrap(Service.class, target);

        IllegalStateException thrown = assertThrows(IllegalStateException.class, service::fetch);
        assertSame(last, thrown);
        assertEquals(3, target.calls());
        assertEquals("fetch gave up after 3", listener.events().get(listener.events().size() - 1));
    }

    @Test
    void exceptionNotListedInOnIsRethrownImmediately() {
        IllegalArgumentException notRetried = new IllegalArgumentException("x");
        ScriptedService target = new ScriptedService(notRetried);
        Service service = retrying.wrap(Service.class, target);

        assertSame(notRetried, assertThrows(IllegalArgumentException.class,
                service::fetchOnlyRetryingIllegalState));
        assertEquals(1, target.calls());
    }

    @Test
    void sleepsBetweenAttemptsButNotAfterTheLast() {
        ScriptedService target = new ScriptedService(failure("a"), failure("b"), failure("c"));
        Service service = retrying.wrap(Service.class, target);

        assertThrows(IllegalStateException.class, service::fetchWithDelay);
        assertEquals(List.of(50L, 50L), sleeper.delays());
    }

    // ---- errors ------------------------------------------------------------------

    static final class FatalError extends Error {
        private static final long serialVersionUID = 1L;

        FatalError(String message) {
            super(message);
        }
    }

    interface Worker {
        @Retry(times = 3)
        String work();
    }

    interface ErrorTolerantWorker {
        @Retry(times = 3, on = FatalError.class)
        String work();
    }

    @Test
    void errorIsNotRetriedByDefault() {
        int[] calls = {0};
        Worker target = () -> {
            calls[0]++;
            throw new FatalError("boom");
        };
        Worker worker = retrying.wrap(Worker.class, target);

        assertThrows(FatalError.class, worker::work);
        assertEquals(1, calls[0]);
    }

    @Test
    void errorListedInOnIsRetried() {
        int[] calls = {0};
        ErrorTolerantWorker target = () -> {
            calls[0]++;
            if (calls[0] < 3) {
                throw new FatalError("boom");
            }
            return "ok";
        };
        ErrorTolerantWorker worker = retrying.wrap(ErrorTolerantWorker.class, target);

        assertEquals("ok", worker.work());
        assertEquals(3, calls[0]);
    }

    // ---- what the caller sees -----------------------------------------------

    interface Reader {
        @Retry(times = 2, on = IOException.class)
        String read() throws IOException;
    }

    @Test
    void checkedExceptionReachesTheCallerUnwrapped() {
        IOException last = new IOException("disk");
        Reader target = () -> { throw last; };
        Reader reader = retrying.wrap(Reader.class, target);

        assertSame(last, assertThrows(IOException.class, reader::read));
    }

    // ---- lookup rule ------------------------------------------------------------

    @Test
    void annotationOnTheImplementationIsHonoured() {
        ScriptedService target = new ScriptedService(failure("a"), failure("b"));
        Service service = retrying.wrap(Service.class, target);

        assertEquals("ok", service.fetchAnnotatedOnImplementation());
        assertEquals(3, target.calls());
    }

    @Test
    void annotationOnTheInterfaceWinsOverTheImplementation() {
        ScriptedService target = new ScriptedService(failure("a"), failure("b"), failure("c"), failure("d"));
        Service service = retrying.wrap(Service.class, target);

        assertThrows(IllegalStateException.class, service::fetchAnnotatedOnBoth);
        assertEquals(2, target.calls());   // the interface's times = 2, not the implementation's 5
    }

    @Test
    void methodWithoutRetryIsNotRetried() {
        ScriptedService target = new ScriptedService(failure("a"));
        Service service = retrying.wrap(Service.class, target);

        assertThrows(IllegalStateException.class, service::fetchWithoutRetry);
        assertEquals(1, target.calls());
        assertTrue(listener.events().isEmpty());
    }

    @Test
    void objectMethodsAreDelegatedToTheTarget() {
        ScriptedService target = new ScriptedService();
        Service service = retrying.wrap(Service.class, target);

        assertEquals(target.toString(), service.toString());
        assertEquals(target.hashCode(), service.hashCode());
    }

    // ---- interruption -----------------------------------------------------------

    @Test
    void interruptionDuringTheDelayStopsRetrying() {
        IllegalStateException first = failure("a");
        ScriptedService target = new ScriptedService(first, failure("b"));
        Sleeper interrupted = millis -> { throw new InterruptedException(); };
        Service service = new Retrying(listener, interrupted).wrap(Service.class, target);

        try {
            assertSame(first, assertThrows(IllegalStateException.class, service::fetchWithDelay));
            assertEquals(1, target.calls());
            assertTrue(Thread.currentThread().isInterrupted(), "interrupt flag must be restored");
        } finally {
            Thread.interrupted();   // clear the flag so other tests are unaffected
        }
    }

    // ---- known limitations (these document what the proxy CANNOT do) -----------

    @Test
    void limitation_selfInvocationBypassesTheProxy() {
        ScriptedService target = new ScriptedService(failure("a"));
        Service service = retrying.wrap(Service.class, target);

        // fetch() carries @Retry(times = 3), but the target calls it on 'this',
        // not on the proxy, so the failure is not retried.
        assertThrows(IllegalStateException.class, service::fetchThroughSelfCall);
        assertEquals(1, target.calls());
    }

    @Test
    void limitation_methodInNoInterfaceIsNotOnTheProxy() {
        ScriptedService target = new ScriptedService(failure("a"));
        Service service = retrying.wrap(Service.class, target);

        // The proxy implements only Service, so it has no fetchNotInAnyInterface()...
        assertThrows(NoSuchMethodException.class,
                () -> service.getClass().getMethod("fetchNotInAnyInterface"));
        // ...and the only way to call it is on the target itself, where nothing is retried.
        assertThrows(IllegalStateException.class, target::fetchNotInAnyInterface);
        assertEquals(1, target.calls());
    }

    @Test
    void limitation_staticMethodIsNeverIntercepted() {
        ScriptedService target = new ScriptedService(failure("a"));
        Service service = retrying.wrap(Service.class, target);

        // staticFetch carries @Retry(times = 3), but a static call never reaches the proxy.
        assertThrows(IllegalStateException.class, service::fetchThroughStaticHelper);
        assertEquals(1, target.calls());
    }

    @Test
    void limitation_privateMethodIsNeverIntercepted() {
        ScriptedService target = new ScriptedService(failure("a"));
        Service service = retrying.wrap(Service.class, target);

        // privateFetch carries @Retry(times = 3), but a private call never reaches the proxy.
        assertThrows(IllegalStateException.class, service::fetchThroughPrivateHelper);
        assertEquals(1, target.calls());
    }
}
