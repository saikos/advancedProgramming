# @Retry: annotation processing and dynamic proxies

This project builds a `@Retry` annotation for Java: put it on a method, and a call
that fails is tried again, up to a limit. You will implement it using two
different meta-programming mechanisms that work at two different times:

- **Part A, at compile time:** an *annotation processor* that runs inside `javac`
  and rejects or flags wrong uses of `@Retry` before the program ever runs.
- **Part B, at run time:** a *dynamic proxy* that intercepts calls and actually
  performs the retries.

## Why Retry?

Calls to remote services, databases or files fail for reasons
that go away on their own: a timeout, a dropped connection, a briefly overloaded
server. Trying again a moment later often succeeds. Writing the retry loop by hand in
every method mixes this concern with the method's real job and repeats it
everywhere. An annotation lets you *declare* the policy ("try 3 times, wait 250 ms,
only on `IOException`") and keep the code clean.

**Why an annotation is not enough.** An annotation is only data attached to the
code. By itself it does nothing: some other piece of software has to read it and act
on it. Meta-programming is writing that software: programs that inspect or change
other programs.

**Why two mechanisms.** The retry logic itself is small. The point of the project is
to understand what each Java mechanism *can and cannot see/do*:

- The annotation processor sees all the source code, with full type information,
  but it cannot change the code or run it. It can only report problems.
- The dynamic proxy runs with the real program and can change what a call does,
  but it only sees the calls that go through it.

## Requirements

JDK 21 or later.

## Build

```
./gradlew build             # compile everything and run all tests
./gradlew :processor:test   # Part A tests only
./gradlew :runtime:test     # Part B tests only
./gradlew :examples:run     # run the example
```

Most tests fail until you implement the TODOs; that is expected.

## Modules

| Module        | Package                          | Contents                                                                    |
| ------------- | -------------------------------- |-----------------------------------------------------------------------------|
| `annotations` | `gr.uoa.di.retry`                | The declaration of the `@Retry` annotation. Nothing for you to change here.         |
| `processor`   | `gr.uoa.di.retry.processor`      | Part A: compile-time validation.                                            |
| `runtime`     | `gr.uoa.di.retry.runtime`        | Part B: the dynamic-proxy layer.                                            |
| `examples`    | `gr.uoa.di.retry.examples`       | A (flaky) weather client example of `@Retry`. Compiled with the processor enabled. |

## The `@Retry` annotation

`@Retry` marks a method that should be called again if it throws, up to a fixed
number of attempts. If every attempt fails, the exception from the last attempt is
rethrown to the caller.

```java
@Documented
@Retention(RetentionPolicy.RUNTIME)
@Target(ElementType.METHOD)
public @interface Retry {
    int times() default 3;                                     // total attempts, including the first
    Class<? extends Throwable>[] on() default Exception.class;
    long delay() default 250;                                  // milliseconds between attempts
}
```

| Element | Meaning                                                                                                                       | Default           | Valid values |
| ------- | ----------------------------------------------------------------------------------------------------------------------------- | ----------------- | ------------ |
| `times` | Total number of attempts, including the first call. `times = 1` means no retry.                                                | `3`               | ≥ 1          |
| `on`    | Exception types that trigger a retry. Any other exception is rethrown immediately, without further attempts. Subtypes count.   | `Exception.class` | Non-empty    |
| `delay` | Pause between consecutive attempts, in milliseconds. No pause after the last attempt.                                          | `250`             | ≥ 0          |

Why the declaration looks like this:

- **`@Retention(RUNTIME)`**: the runtime layer reads the annotation by reflection
  while the program runs. With the default retention (`CLASS`) the annotation would
  be in the class file but invisible to reflection, and Part B could not work.
- **`@Target(METHOD)`**: retrying only makes sense for methods. With this target,
  `javac` itself rejects `@Retry` anywhere else, so the processor does not need to
  check placement.
- **`Class<? extends Throwable>[] on()`**: the type bound makes `javac` reject
  `on = String.class` for free. The default, `Exception.class`, retries checked and
  unchecked exceptions but not `Error`s, which signal problems (such as running out
  of memory) that trying again will not fix.

Required behaviour, at run time:

- A call that succeeds on attempt *k* returns that result; no further attempts are
  made.
- The caller sees the original exception from the last attempt, never a wrapper such
  as `InvocationTargetException` or `UndeclaredThrowableException`. *Why:* callers
  catch the exceptions the method declares; a wrapper would slip past their `catch`
  blocks.
- `Error`s are not retried unless listed in `on`.
- If the thread is interrupted during a delay, stop retrying, restore the interrupt
  flag and rethrow the last exception. *Why:* an interrupt is a request to stop
  waiting; swallowing it would make the program ignore cancellation.

**Idempotence.** Retrying is only safe for methods whose failed attempts leave no
side effects, or whose side effects can safely be repeated. Retrying a payment that
failed *after* the money moved would pay twice.

## Part A: compile-time layer (annotation processor)

**What an annotation processor is.** `javac` lets you plug in code that runs during
compilation. The compiler finds the processor through
`META-INF/services/javax.annotation.processing.Processor`, calls its `init` method
once, and then calls `process` in one or more *rounds*, giving it the program
elements that carry the annotations it declared interest in. The processor sees
declarations (classes, methods, annotations, types) through the `javax.lang.model`
API: a model of the program, not its text and not running objects. It reports errors
and warnings through a `Messager`; an error makes the compilation fail.

**Reflection at compile time.** Part A and Part B rest on the same idea,
*reflection*: a program inspecting the structure of a program. Part B uses
`java.lang.reflect` on classes loaded in the running JVM; Part A uses
`javax.lang.model` on the program being compiled. The two APIs line up closely:

| At run time (`java.lang.reflect`, Part B)  | At compile time (`javax.lang.model`, Part A)                 |
| ------------------------------------------ | ------------------------------------------------------------ |
| `Class`                                    | `TypeElement` (the declaration) / `TypeMirror` (the type)    |
| `Method`                                   | `ExecutableElement`                                          |
| `method.getAnnotation(Retry.class)`        | `element.getAnnotationMirrors()`                             |
| `Class.getInterfaces()`, `getSuperclass()` | `Types.directSupertypes(...)`                                |
| `Modifier.isStatic(...)`                   | `element.getModifiers().contains(Modifier.STATIC)`           |
| `a.isAssignableFrom(b)`                    | `Types.isSubtype(b, a)`                                      |
| `method.getExceptionTypes()`               | `ExecutableElement.getThrownTypes()`                         |

It is not a one-to-one copy, and the differences explain what the processor can and
cannot do:

- **It describes code that does not exist yet.** The classes are being compiled, not
  loaded, so the model follows a *mirror* design: its objects describe the program
  from the outside instead of being part of it. Annotations, for example, come as
  `AnnotationMirror`s, not live annotation objects; that is why reading `on()`
  directly fails (see the hints below).
- **It separates declarations from types.** An `Element` is a declaration (the
  interface `java.util.Set`); a `TypeMirror` is a type (`Set`, `Set<String>`,
  `Set<T>`). `java.lang.reflect` blurs the two in `Class`. Rules A6 and A7 work with
  elements (`Elements.overrides`); rule A8 works with types (`Types.isSubtype`).
- **It sees declarations only.** Signatures, modifiers, supertypes and annotations
  are visible; method bodies are not. The processor cannot see that `fetch()` calls
  `this.helper()`, so it cannot detect self-invocation.
- **It sees only this compilation.** It sees the sources being compiled and the
  signatures of classes on the classpath, not classes written later elsewhere. A
  subclass that adds an interface in another project is invisible to it.
- **It cannot run anything.** It can inspect and report, nothing more.

Each limit of the processor traces back to one of these points. Likewise, each
limit of the proxy in Part B traces back to what reflection can see at run time:
the same idea, applied at a different time.

**What you implement.** `RetryProcessor.process` in the `processor` module. It must
not generate or modify code: its only output is diagnostics. Some checks are already
done by `javac` through the annotation's declaration (`@Target`, the bound on `on`);
do not duplicate them.

| #  | Rule                                                                                                                                                                                         | Kind    | Why                                                                                                   |
| -- | -------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------------- | ------- | ----------------------------------------------------------------------------------------------------- |
| A1 | `times < 1`                                                                                                                                                                                  | Error   | Not even the first call could happen.                                                                 |
| A2 | `delay < 0`                                                                                                                                                                                  | Error   | A negative pause is meaningless, and `Thread.sleep` would throw at run time.                           |
| A3 | `on` is empty (`on = {}`)                                                                                                                                                                    | Error   | No exception would ever be retried; almost certainly a mistake.                                       |
| A4 | `times = 1`: the annotation never retries                                                                                                                                                    | Warning | Legal, but the annotation does nothing; usually a leftover.                                           |
| A5 | The method is `static`: a proxy can never intercept it                                                                                                                                       | Warning | Proxies only intercept instance methods called through an interface (see Part B).                     |
| A6 | The method is in a class and implements no interface method (this includes private helpers): a proxy can never intercept it                                                                 | Warning | The call never goes through the proxy, so the retry silently never happens.                           |
| A7 | Both the implementing method and the interface method it implements are annotated: the implementation's annotation is ignored                                                               | Warning | One annotation is dead, and a reader may believe its values apply (see the lookup rule in Part B).    |
| A8 | A type in `on` can never be thrown by the method: it is a checked exception that is neither related by subtyping to any type in the `throws` clause nor a supertype of `RuntimeException` or `Error` | Warning | The retry can never trigger for that type; usually the wrong exception was named.                     |

Requirements:

1. Use only the supported APIs: `javax.annotation.processing` and `javax.lang.model`.
   Internal `javac` classes (`com.sun.tools.javac.*`) are not allowed. *Why:* the
   supported APIs are a stable, documented contract; the internals change between
   JDK releases and are closed off by the module system.
2. Attach each diagnostic as precisely as possible: to the annotation value for
   A1–A4 (so the IDE underlines `times = 0` itself), and to the annotation for the
   rest. Use the `Messager.printMessage` overload that takes an `AnnotationMirror` and
   an `AnnotationValue`.
3. Messages must name the method and say why, e.g.
   `@Retry has no effect on Cache.load(): it implements no interface method, so a proxy can never intercept it`.
4. Return `SourceVersion.latestSupported()` and register the processor through
   `META-INF/services/javax.annotation.processing.Processor` (already done in the
   skeleton).

**Where `processingEnv` comes from.** `RetryProcessor` extends `AbstractProcessor`,
which declares a `protected ProcessingEnvironment processingEnv` field. `javac`
fills it in when it calls `init`, so it is available in `process` (but not in a
constructor). It gives you the compiler's services:

| Method              | Used for                                                            |
| ------------------- | ------------------------------------------------------------------- |
| `getMessager()`     | Reporting errors and warnings (all rules)                           |
| `getElementUtils()` | Working with program elements, e.g. `Elements.overrides` (A6, A7)   |
| `getTypeUtils()`    | Working with types, e.g. `Types.isSubtype` (A8)                     |

**Hints.**

- Reading `on()` through `getAnnotation(Retry.class).on()` throws
  `MirroredTypesException` at compile time, because the classes it names may not
  exist yet (they may be compiled in this same run). Read class-valued members through
  `AnnotationMirror.getElementValues()` and work with `TypeMirror`s and
  `Types.isSubtype`.
- `getElementValues()` returns only the values written explicitly; defaults are
  missing. Decide, for each rule, whether a default value should matter.
- For A6 and A7, `Elements.overrides` tells you whether a method implements a given
  interface method; you must collect the interfaces yourself, including those
  inherited through superclasses.

**Testing.** `processor/src/test` uses Google's compile-testing library: a test
compiles a small source file with `RetryProcessor` enabled and asserts on the
diagnostics (`failed()`, `hadErrorContaining(...).inFile(...).onLine(...)`,
`succeededWithoutWarnings()`).

The skeleton already contains the basic tests: for every rule A1–A8, one test
where the rule must fire on the right line, and one where it must not. They check
a keyword of the message (for example `static` for A5), not its exact text, so you
are free to word your messages. *Why they are given:* they fix the specification
where prose could be read in more than one way.

You must add tests for the harder cases, where the reasoning is yours:

- **A6:** the interface is inherited through a superclass, not implemented
  directly; the method should *not* be flagged.
- **A7:** the class inherits the implementing method from a superclass, which is
  the one annotated.
- **A8:** cases that must *not* be flagged: `on` names a supertype of a type in the
  `throws` clause; `on` names a subtype of a declared exception; `on` names
  `Exception` or `Throwable` (supertypes of `RuntimeException`).
- **Defaults:** whether any rule depends on a value that is not written
  explicitly, and a test showing your answer.

**Documentation** (Java SE 21 API):

- [Package `javax.annotation.processing`](https://docs.oracle.com/en/java/javase/21/docs/api/java.compiler/javax/annotation/processing/package-summary.html):
  overview of the annotation processing API, with a link to JSR 269.
- [`Processor`](https://docs.oracle.com/en/java/javase/21/docs/api/java.compiler/javax/annotation/processing/Processor.html):
  how processing rounds work and what `process` must return.
- [`AbstractProcessor`](https://docs.oracle.com/en/java/javase/21/docs/api/java.compiler/javax/annotation/processing/AbstractProcessor.html):
  the superclass of `RetryProcessor`, which provides `processingEnv`.
- [`Messager`](https://docs.oracle.com/en/java/javase/21/docs/api/java.compiler/javax/annotation/processing/Messager.html):
  reporting errors and warnings, including the `printMessage` overload that points at
  an annotation value.
- [`Element`](https://docs.oracle.com/en/java/javase/21/docs/api/java.compiler/javax/lang/model/element/Element.html),
  [`ExecutableElement`](https://docs.oracle.com/en/java/javase/21/docs/api/java.compiler/javax/lang/model/element/ExecutableElement.html)
  and [`AnnotationMirror`](https://docs.oracle.com/en/java/javase/21/docs/api/java.compiler/javax/lang/model/element/AnnotationMirror.html):
  the program elements and annotations the processor inspects.
- [`Elements`](https://docs.oracle.com/en/java/javase/21/docs/api/java.compiler/javax/lang/model/util/Elements.html)
  and [`Types`](https://docs.oracle.com/en/java/javase/21/docs/api/java.compiler/javax/lang/model/util/Types.html):
  utilities, including `Elements.overrides` and `Types.isSubtype`.
- [compile-testing](https://github.com/google/compile-testing): the library used by
  the processor tests.

## Part B: runtime layer (dynamic proxies)

**Why.** The processor can only *report*; it cannot make a method retry. Something
has to stand between the caller and the method at run time and turn one call into
several attempts. A JDK dynamic proxy does exactly that, without changing the
method's code.

**What a dynamic proxy is.** `java.lang.reflect.Proxy` creates, at run time, an
object that implements a given interface. Every call on that object is handed to an
`InvocationHandler`, together with the `Method` that was called and its arguments.
The handler decides what to do: here, call the real object (the *target*), and call
it again if it throws.

```
caller ──▶ proxy (implements WeatherClient) ──▶ RetryHandler.invoke ──▶ target.forecast(...)
                                                     ▲                        │
                                                     └──── retry on failure ──┘
```

**The API.** The skeleton's `Retrying` class is complete: it wraps an object in a
JDK dynamic proxy whose handler, `RetryHandler`, you implement.

```java
public final class Retrying {
    public Retrying(RetryListener listener, Sleeper sleeper);
    public static Retrying withDefaults();           // no listener, real sleeping
    public <T> T wrap(Class<T> iface, T target);
}

public interface RetryListener {         // observability, and what your tests assert on
    RetryListener NONE = new RetryListener() {};
    default void attemptFailed(Method method, int attempt, Throwable error) {}
    default void succeeded(Method method, int attempts) {}
    default void gaveUp(Method method, int attempts, Throwable last) {}
}

@FunctionalInterface
public interface Sleeper {               // lets tests run without real waiting
    Sleeper REAL = Thread::sleep;
    void sleep(long millis) throws InterruptedException;
}
```

Usage:

```java
WeatherClient client = Retrying.withDefaults().wrap(WeatherClient.class, new FlakyWeatherClient());
client.forecast("Athens");   // retried according to the @Retry annotation of
                             // the forecast method in the WeatherClient interface
```

**What you implement.** `RetryHandler.invoke` and `RetryHandler.lookup` in the
`runtime` module.

Requirements:

1. Methods without `@Retry`, and the `Object` methods (`equals`, `hashCode`,
   `toString`), are delegated to the target unchanged.
2. Implement the lookup rule: `@Retry` may be written on the interface method or on
   the implementing method, and if both carry it, the interface annotation wins.
   The handler receives the **interface's** `Method` object, and method annotations
   are never inherited in Java, so `method.getAnnotation(Retry.class)` cannot see an
   annotation written only on the implementation. You must find the implementing
   method yourself. *Why the interface wins:* the interface is the contract callers
   program against, so its annotation is the authoritative one.
3. Unwrap `InvocationTargetException` so callers see the target's real exception.
   (`Method.invoke` wraps whatever the target throws.)
4. Cache the per-method annotation lookup; do not repeat reflection on every call.
   *Why:* reflection is slow compared with a normal call, and the answer for a given
   method never changes.
5. The default `Sleeper` uses `Thread.sleep`; tests inject one that records requested
   delays instead.

**Limitations.** A proxy only sees calls that go *through the proxy*. The retry
silently does not happen in these cases:

- **Self-invocation:** a method of the target that calls another `@Retry` method on
  `this` bypasses the proxy, because `this` is the target, not the proxy.
- **No interface:** a `@Retry` method that implements no interface method can never
  be reached through the proxy, because the proxy only implements the interface.
- **Static and private methods** are never intercepted, for the same reason.

**Testing.** `runtime/src/test` contains the complete tests for Part B; you do not
need to write tests of your own. They use these helpers:

- `Service` and `ScriptedService`: a target that fails according to a script (e.g.
  throws on the first two calls, then succeeds) and counts how often it really ran.
- `RecordingListener`: records every retry event as a readable line.
- `RecordingSleeper`: records requested delays instead of sleeping.
- `RetryingTest`: one or more tests for every requirement above, and one test for
  each limitation (self-invocation, no interface, static, private). The one
  exception is caching (requirement 4): it cannot be observed from outside, so it is
  checked by reading your code.

Your task is to make them pass. Read them: they are also the precise specification
of the behaviour, wherever the text above leaves room for interpretation.

**Documentation** (Java SE 21 API):

- [`Proxy`](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/reflect/Proxy.html)
  and [`InvocationHandler`](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/reflect/InvocationHandler.html):
  creating proxies and handling the calls made on them.
- [`Method`](https://docs.oracle.com/en/java/javase/21/docs/api/java.base/java/lang/reflect/Method.html):
  invoking a method reflectively and reading its annotations.

## Examples

`examples` shows the user's side of the project, a small application that uses `@Retry` the
way a real program would. It contains a `WeatherClient` whose implementation times
out twice before succeeding, wrapped with `Retrying`. Run it with
`./gradlew :examples:run`.

Because the module is compiled with the processor enabled, it is also where you see
Part A at work in a normal build: once your processor is done, try adding a wrong
use of `@Retry` (for example `times = 0`) and watch the build fail.

## Rules

- Java 21 or later, built with Gradle.
- No libraries beyond those already in the build files.
- No internal JDK APIs (`com.sun.tools.javac.*`, `sun.*`).

