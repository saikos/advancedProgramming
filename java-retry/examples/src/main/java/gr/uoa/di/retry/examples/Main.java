package gr.uoa.di.retry.examples;

import java.io.IOException;

import gr.uoa.di.retry.runtime.Retrying;

/**
 * Run with: ./gradlew :examples:run
 *
 * A reference example: there is nothing to implement here.
 */
public final class Main {

    public static void main(String[] args) throws IOException {
        WeatherClient client = Retrying.withDefaults().wrap(WeatherClient.class, new FlakyWeatherClient());

        System.out.println("Calling forecast(\"Athens\"):");
        System.out.println(client.forecast("Athens"));
    }
}
