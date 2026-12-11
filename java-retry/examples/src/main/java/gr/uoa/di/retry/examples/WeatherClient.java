package gr.uoa.di.retry.examples;

import java.io.IOException;

import gr.uoa.di.retry.Retry;

/** A remote service whose calls sometimes fail. */
public interface WeatherClient {

    @Retry(times = 4, on = IOException.class, delay = 200)
    String forecast(String city) throws IOException;
}
