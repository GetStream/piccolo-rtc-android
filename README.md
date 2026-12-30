# PiccoloRTC Android

This repository publishes the [PiccoloRTC](https://github.com/GetStream/PiccoloRTC) Android AAR to the [Stream Maven repository](https://browse.stream-io-repo.com/releases/).

PiccoloRTC builds the AAR and attaches it to each of its GitHub releases as `piccolo-<version>.aar`. This repository holds no binaries: the publish workflow downloads the AAR from the upstream release, signs it and publishes it as `io.getstream.piccolo:piccolo-rtc-android`, with the same dependencies as the upstream POM.

## Maven Dependency

Add the Stream Maven repository to your `settings.gradle.kts`:

```kotlin
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        maven("https://stream-io-repo.com")
    }
}
```

Then add the dependency:

```kotlin
dependencies {
    implementation("io.getstream.piccolo:piccolo-rtc-android:2.1.4")
}
```

Snapshots are on `https://snapshots.stream-io-repo.com` as `<version>-SNAPSHOT`.

- **Group ID**: `io.getstream.piccolo`
- **Artifact ID**: `piccolo-rtc-android`
- **Dependency**: `org.jetbrains.kotlin:kotlin-stdlib`, version in `piccoloKotlinStdlibVersion` in [gradle.properties](gradle.properties)
- **Versions**: see the [releases page](https://github.com/GetStream/piccolo-rtc-android/releases)

## Publishing

Run the **Publish from PiccoloRTC** workflow (`.github/workflows/publish-from-piccolo.yml`) with the upstream release URL, for example `https://github.com/GetStream/PiccoloRTC/releases/tag/2.1.4`.

- `pre_release` publishes `<version>-SNAPSHOT` to the snapshots channel and marks the GitHub release as a pre-release.
- `publish-targets` stays on `streamRepo`. Maven Central needs OSSRH secrets that are not granted to this repository.

The `publish` job waits for approval in the `maven-publish` environment, then signs the artifacts and stages a Maven tree. The `upload` job sends the tree to the Stream repository without access to the signing key. The `release` job then creates the GitHub release for the version in this repository.

The workflow uses no GitHub Actions secrets. Each job reads its own from Google Secret Manager with its OIDC token: the signing key is readable only from the `maven-publish` environment, the upload credential only from `stream-repo-upload`.

A version that is already on the Stream repository is skipped. The run fails if the kotlin-stdlib version in the upstream POM differs from `piccoloKotlinStdlibVersion`, so update that property when upstream changes it.

To check the POM locally, download an AAR into `artifacts/` and run:

```sh
gh release download 2.1.4 -R GetStream/PiccoloRTC -p 'piccolo-*.aar' -D artifacts
ORG_GRADLE_PROJECT_version=2.1.4 ./gradlew generatePomFileForPiccoloPublication generateMetadataFileForPiccoloPublication
```

The output is in `build/publications/piccolo/`.

## License

PiccoloRTC is licensed under the Apache License 2.0. See [LICENSE](LICENSE).
