package gr.uoa.di.retry.runtime;

import java.util.ArrayList;
import java.util.List;

/** Records requested delays instead of sleeping, so tests run instantly. */
public final class RecordingSleeper implements Sleeper {

    private final List<Long> delays = new ArrayList<>();

    public List<Long> delays() {
        return delays;
    }

    @Override
    public void sleep(long millis) {
        delays.add(millis);
    }
}
