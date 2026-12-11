package gr.uoa.di.retry.processor;

import java.util.Set;

import javax.annotation.processing.*;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.TypeElement;

/**
 * Compile-time validation of {@code @Retry} (Part A). It only reports
 * diagnostics: it must not generate or modify code.
 *
 * <p>Registered through
 * {@code src/main/resources/META-INF/services/javax.annotation.processing.Processor}.
 */
@SupportedAnnotationTypes("gr.uoa.di.retry.Retry")
public final class RetryProcessor extends AbstractProcessor {

    @Override
    public SourceVersion getSupportedSourceVersion() {
        return SourceVersion.latestSupported();
    }

    @Override
    public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment roundEnv) {
        // TODO (Part A): check every method annotated with @Retry against rules A1-A8
        // of the README, and report each problem through processingEnv.getMessager().
        return false;   // do not claim @Retry: other processors may also want it
    }
}
