# Android builds and screenshots

Gradle runs from `app/`. The included `build-logic` build consumes a
separate Kotlin plugin dependency. Keep `kotlinGradlePlugin` aligned with
Kotlin and serialization in the version catalogue. When changing AGP or
Kotlin, exercise both flavours' debug screenshot config generation as well
as compilation and unit tests. Missing merged-manifest wiring previously
surfaced only in screenshot tasks. Missing reference PNGs are a separate
failure.

The profileable `benchmark` variant uses release library variants but skips
R8 and resource shrinking for iteration. Verify optimisation-sensitive
results on a minified build.

## Time zone rules

Android’s `java.time` uses the device’s time zone rules. JVM tests use the
host JDK’s rules, so check the APK against the device clock when diagnosing
offsets such as [Vancouver in 2026](https://github.com/SamAmco/track-and-graph/issues/403).
Older devices can have stale rules. Existing data points keep their recorded
UTC offset, which the histogram uses to preserve the original local hour.

## Which images belong in source control?

- Graph regression references under the FOSS debug screenshot tests are
  durable test inputs. `make graph-screenshots-validate` must work alone.
  Set the fixture time zone to UTC, fix the card width and let
  production content determine its height.
- Play Store wrappers are generated per locale. Keep English framed listing
  images because external documentation embeds them. Raw images, temporary
  references and non-English framed images are generated. A framing failure
  can be retried from the raw set. Check fontconfig coverage for the locale.
- `scripts/tutorial-record.sh` also uses preview output to populate drawable
  density buckets. Don't confuse those app assets with listing images.

The screenshot renderer doesn't reproduce Studio's system UI or reliably
provide system bar insets. Keep status bars and overlay offsets in the store
preview frame. Pin the current time as well as the sample timestamps for
elapsed-time text. See [Compose previews](compose.md).

Play screenshot uploads use complete eight-image sets. Resume at the start
of a failed batch with `FROM_LANGUAGE` to avoid repeating committed batches
and spending the daily save quota. See [distribution](../distribution.md).
