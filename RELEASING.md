# Android release guide

The [LemuroidX 3 source](https://github.com/JohnVonDrashek/LemuroidX/tree/lemuroidx-v3) builds the released host. The [previous release](https://github.com/JohnVonDrashek/LemuroidX/releases/tag/plugins-v2) provides the unchanged 1.1 plugin APKs. Use the Gradle wrapper, JDK 17, SDK 35 and Build Tools 34.0.0. See [README](README.md) for the build command. The release uses dynamic cores. The emulator downloads selected cores separately from the upstream project.

## Build and sign

Build the plugin modules first. The unsigned files are under each module's build/outputs/apk/release directory. Keep every keystore and catalog private key outside the repository. The following example assumes the Android build tools are on PATH and the keystore already exists.

```sh
./gradlew :walker-plugin:assembleRelease :plugin-starter:assembleRelease :walker-plugin:testDebugUnitTest --no-configuration-cache
apksigner sign --ks ../plugins.p12 --out Walker.apk walker-plugin/build/outputs/apk/release/walker-plugin-release-unsigned.apk
apksigner sign --ks ../plugins.p12 --out Details.apk plugin-starter/build/outputs/apk/release/plugin-starter-release-unsigned.apk
apksigner verify --verbose --print-certs Walker.apk
apksigner verify --verbose --print-certs Details.apk
shasum -a 256 Walker.apk Details.apk
```

Host the signed APKs at versioned HTTPS URLs. In a separate copy of the [catalog](https://github.com/JohnVonDrashek/LemuroidX-Plugins), edit index.json. Match the package, version code, permissions, APK SHA-256 and signing certificate SHA-256. Increase the index revision. Sign it using the catalog project's sign-index.py utility.

For a new default source, change the URL and pinned public-key fingerprint in [Catalog.kt](lemuroid-app/src/main/java/com/swordfish/lemuroid/app/mobile/feature/plugins/Catalog.kt) and put the matching signed catalog.json under lemuroid-app/src/main/assets/plugins. For an additional source, use the in-app source manager. Refreshing the catalog only sends a request for the static index.

```sh
./gradlew :lemuroid-app:assembleFreeDynamicRelease --no-configuration-cache
apksigner sign --ks ../host.p12 --out Host.apk lemuroid-app/build/outputs/apk/freeDynamic/release/lemuroid-app-free-dynamic-release-unsigned.apk
apksigner verify --verbose --print-certs Host.apk
```

For an existing publication, preserve its package IDs and signing identities. The host retains the Android signing lineage introduced in the previous release. Independent builds use their own keys and cannot replace the published app in place. Change the host ID and GameLink.HOST together if you distribute a separate fork, and update the SDK's package visibility declaration.

## Corresponding source

The app code, manifests, resources, build logic and Gradle wrapper are in this source tree. The release also provides a source ZIP. The [dependency inventory](plugin-api/src/main/assets/open-source/runtime-dependencies.tsv) identifies the exact runtime modules. See [notices](plugin-api/src/main/assets/open-source/NOTICE.txt) for the metadata license and native dependencies.

The included native emulator bridge comes from [LibretroDroid 0.14.0](https://github.com/Swordfish90/LibretroDroid/tree/8835c3098514390a271e36983957f7bb5f40abf1). To retrieve that exact revision with its pinned libretro-common and Oboe submodules, run

```sh
git clone --branch 0.14.0 --recurse-submodules https://github.com/Swordfish90/LibretroDroid.git
git -C LibretroDroid rev-parse HEAD
```

The printed revision should be 8835c3098514390a271e36983957f7bb5f40abf1. The pinned [libretro-common](https://github.com/libretro/libretro-common/tree/b0c348ea5543c4d7fb0bc479258aa6988b20c0c9) and [Oboe](https://github.com/google/oboe/tree/b15f5e39c01a7ada306d959e5129620b145fb8b4) trees are also available directly.
