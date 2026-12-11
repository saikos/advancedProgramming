package gr.uoa.di.retry;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a method that should be called again if it throws, up to a fixed
 * number of attempts. If every attempt fails, the exception from the last
 * attempt is rethrown to the caller.
 *
 * <p>Retention is {@code RUNTIME} because the runtime layer reads the annotation
 * by reflection. {@code @Target(METHOD)} makes javac itself reject the annotation
 * anywhere else, so the processor does not need to check placement.
 */
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface Retry {

    /** Total number of attempts, including the first call. Must be at least 1. */
    int times() default 3;

    /**
     * Exception types that trigger a retry; subtypes count. Any other exception
     * is rethrown immediately. Must not be empty.
     */
    Class<? extends Throwable>[] on() default Exception.class;

    /** Pause between consecutive attempts, in milliseconds. Must be at least 0. */
    long delay() default 250;
}
