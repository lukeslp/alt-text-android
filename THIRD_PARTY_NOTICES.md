# Android third-party notices

Alt Text Intelligence for Android is MIT-licensed (see [`LICENSE`](LICENSE)).
The Gradle build in [`app/build.gradle.kts`](app/build.gradle.kts) and
[`build.gradle.kts`](build.gradle.kts) pulls in the libraries below. None of
their source is copied into this repository; Gradle downloads them at build
time, and a built APK or AAB contains them. Each keeps its own license, and
the MIT license on this repository does not relicense them.

The license column is the `<licenses>` entry each library publishes in its
Maven POM on Google Maven or Maven Central, read on 2026-11-10 for the exact
version shown. Versions marked "BOM" are resolved by
`androidx.compose:compose-bom:2026.06.00`. Transitive dependencies are not
listed one by one; for a release, generate the full list from the resolved
`releaseRuntimeClasspath`.

## Shipped in the app

| Library | Version | Published license |
|---|---|---|
| `com.google.ai.edge.litertlm:litertlm-android` (LiteRT-LM) | 0.14.0 | Apache License 2.0 |
| `androidx.activity:activity-compose` | 1.13.0 | Apache License 2.0 |
| `androidx.core:core-ktx` | 1.18.0 | Apache License 2.0 |
| `androidx.compose.material3:material3` | 1.4.0 (BOM) | Apache License 2.0 |
| `androidx.compose.material:material-icons-extended` | 1.7.8 (BOM) | Apache License 2.0 |
| `androidx.compose.ui:ui` | 1.11.3 (BOM) | Apache License 2.0 |
| `androidx.compose.ui:ui-tooling-preview` | 1.11.3 (BOM) | Apache License 2.0 |
| `androidx.lifecycle:lifecycle-runtime-compose` | 2.10.0 | Apache License 2.0 |
| `androidx.lifecycle:lifecycle-viewmodel-compose` | 2.10.0 | Apache License 2.0 |
| `androidx.lifecycle:lifecycle-runtime-ktx` | 2.10.0 | Apache License 2.0 |
| `androidx.navigation:navigation-compose` | 2.9.0 | Apache License 2.0 |
| `androidx.datastore:datastore-preferences` | 1.1.7 | Apache License 2.0 |
| `androidx.exifinterface:exifinterface` | 1.4.1 | Apache License 2.0 |
| `androidx.room:room-runtime` | 2.8.4 | Apache License 2.0 |
| `androidx.room:room-ktx` | 2.8.4 | Apache License 2.0 |
| `org.jetbrains.kotlinx:kotlinx-coroutines-android` | 1.10.2 | Apache License 2.0 |
| `org.jetbrains.kotlin:kotlin-stdlib` (via the Kotlin plugin) | 2.2.21 | Apache License 2.0 |

LiteRT-LM is Apache-2.0 open source, but the Maven artifact this build uses
ships a prebuilt native library (`liblitertlm_jni.so`) rather than building it
from source. That library bundles third-party components with notices of their
own, which Google publishes as `THIRD_PARTY_NOTICE.txt` in the litertlm-android
0.14.0 AAR. Android builds don't package that file, so the APK carries a copy at
`app/src/main/assets/litertlm-0.14.0-THIRD_PARTY_NOTICE.txt`. The other bundled
libraries' license texts are in `app/src/main/assets/third-party-notices.txt`.

## Build, debug, and test only

These are used to build or test the app and are not part of a release APK.

| Library | Version | Published license |
|---|---|---|
| Android Gradle Plugin (`com.android.application`) | 8.13.2 | Apache License 2.0 |
| Kotlin Gradle and Compose compiler plugins | 2.2.21 | Apache License 2.0 |
| KSP (`com.google.devtools.ksp`) | 2.2.21-2.0.4 | Apache License 2.0 |
| `androidx.room:room-compiler` and the `androidx.room` plugin | 2.8.4 | Apache License 2.0 |
| `androidx.compose.ui:ui-tooling` (debug) | 1.11.3 (BOM) | Apache License 2.0 |
| `androidx.compose.ui:ui-test-manifest` (debug) | 1.11.3 (BOM) | Apache License 2.0 |
| `androidx.compose.ui:ui-test-junit4` (instrumented tests) | 1.11.3 (BOM) | Apache License 2.0 |
| `androidx.test.ext:junit` (instrumented tests) | 1.3.0 | Apache License 2.0 |
| `androidx.test.espresso:espresso-core` (instrumented tests) | 3.7.0 | Apache License 2.0 |
| `org.jetbrains.kotlinx:kotlinx-coroutines-test` (unit tests) | 1.10.2 | Apache License 2.0 |
| `junit:junit` (unit tests) | 4.13.2 | Eclipse Public License 1.0 |

The Gradle wrapper (`gradle/wrapper/gradle-wrapper.jar`, `gradlew`,
`gradlew.bat`) is checked in and is part of Gradle, which is distributed under
the Apache License 2.0.

## Model weights

The optional Gemma path downloads `gemma-4-E2B-it.litertlm` from the
`litert-community/gemma-4-E2B-it-litert-lm` repository on Hugging Face at a
pinned revision, or imports that exact file. The weights are not in this
repository or in the APK. The model repository's published metadata lists the
license as Apache-2.0. See
[GemmaModelStore.kt](app/src/main/java/app/alttextstudio/android/core/pipeline/GemmaModelStore.kt) for the
pinned revision and checksum.

## License texts

- Apache License 2.0: <https://www.apache.org/licenses/LICENSE-2.0.txt>
- Eclipse Public License 1.0: <https://www.eclipse.org/legal/epl-v10.html>
