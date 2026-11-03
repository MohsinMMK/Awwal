# Awwal performance benchmarks

Official AndroidX Macrobenchmark and Baseline Profile producer for root app project `:`.

## Generate profiles

```bash
./gradlew generateBaselineProfile
```

Generated app-owned profiles:

```text
src/release/generated/baselineProfiles/baseline-prof.txt
src/release/generated/baselineProfiles/startup-prof.txt
```

## Run benchmarks

Use physical device for representative numbers, as required by Android performance guidance.

```bash
./gradlew :benchmark:connectedBenchmarkReleaseAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.universal.messenger.benchmark.StartupBenchmark

./gradlew :benchmark:connectedBenchmarkReleaseAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.class=com.universal.messenger.benchmark.NavigationFrameBenchmark
```

Emulator runs may suppress `EMULATOR` only for workflow smoke checks. Do not use their numbers as release gates:

```bash
./gradlew :benchmark:connectedBenchmarkReleaseAndroidTest \
  -Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.suppressErrors=EMULATOR
```

Journeys avoid live gateway dependencies: startup, Home/Agents/Settings navigation, explicit shared-text Chat launch, and system Back to the navigation bar.
