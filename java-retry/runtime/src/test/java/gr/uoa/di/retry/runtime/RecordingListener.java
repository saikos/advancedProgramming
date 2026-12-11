package gr.uoa.di.retry.runtime;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;

/** Records every event as a short readable line, for assertions. */
public final class RecordingListener implements RetryListener {

    private final List<String> events = new ArrayList<>();

    public List<String> events() {
        return events;
    }

    @Override
    public void attemptFailed(Method method, int attempt, Throwable error) {
        events.add(method.getName() + " failed #" + attempt + ": " + error.getMessage());
    }

    @Override
    public void succeeded(Method method, int attempts) {
        events.add(method.getName() + " succeeded after " + attempts);
    }

    @Override
    public void gaveUp(Method method, int attempts, Throwable last) {
        events.add(method.getName() + " gave up after " + attempts);
    }
}
