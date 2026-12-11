package gr.uoa.di.retry.runtime;

import gr.uoa.di.retry.Retry;

/** The interface the tests wrap. Each method exercises one aspect of @Retry. */
public interface Service {

    @Retry(times = 3)
    String fetch();

    @Retry(times = 3, on = IllegalStateException.class)
    String fetchOnlyRetryingIllegalState();

    @Retry(times = 3, delay = 50)
    String fetchWithDelay();

    /** Not annotated here: ScriptedService annotates its implementation. */
    String fetchAnnotatedOnImplementation();

    /** Not annotated: ScriptedService implements it by calling this.fetch(). */
    String fetchThroughSelfCall();

    /** Not annotated anywhere: must never be retried. */
    String fetchWithoutRetry();

    /** Annotated here with times = 2; ScriptedService annotates it too, with times = 5. */
    @Retry(times = 2)
    String fetchAnnotatedOnBoth();

    /** Not annotated: ScriptedService implements it by calling a static @Retry method. */
    String fetchThroughStaticHelper();

    /** Not annotated: ScriptedService implements it by calling a private @Retry method. */
    String fetchThroughPrivateHelper();
}
