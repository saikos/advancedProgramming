package gr.uoa.di.retry.examples;

import java.io.IOException;

/** Simulates an unreliable network: the first two calls time out. */
final class FlakyWeatherClient implements WeatherClient {

    private int calls;

    @Override
    public String forecast(String city) throws IOException {
        calls++;
        System.out.println("  attempt " + calls + " ...");
        if (calls <= 2) {
            throw new IOException("connection timed out");
        }
        return "Sunny in " + city;
    }
}
