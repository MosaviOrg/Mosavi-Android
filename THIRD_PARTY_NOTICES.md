# Third-Party Notices

Mosavi Android is licensed under the GNU Affero General Public License v3.0
(see [LICENSE](LICENSE)). It includes or depends on the third-party material
listed below, which remains under its own license. Copied source files keep
their original headers.

## Source and assets bundled in this repository

| Material | Location | Origin | License |
|----------|----------|--------|---------|
| Soft keyboard helpers (`SoftInput.kt`, `SoftInputUtils.kt`) | `toolkit/src/main/java/io/mosavi/android/toolkit/keyboard/` | Drake ([liangjingkanji](https://github.com/liangjingkanji)), adapted | Apache-2.0 |
| ML Kit barcode scanner sample classes | `toolkit/src/main/java/io/mosavi/android/toolkit/qr/barcodescanner/` | Google ML Kit samples, [googlesamples/mlkit](https://github.com/googlesamples/mlkit), adapted | Apache-2.0, Copyright 2020 Google LLC |
| NIP-44 v2 encryption and HKDF (`Nip44v2.kt`, `Hkdf.kt`) | `sdk/src/main/java/io/mosavi/android/sdk/nostr/data/nip/`, `sdk/src/main/java/io/mosavi/android/sdk/nostr/data/utils/` | [Amethyst](https://github.com/vitorpamplona/amethyst) (Quartz), adapted | MIT, Copyright (c) 2024 Vitor Pamplona |
| Sorted Kotlin JSON adapter (`MoshiAdapter.kt`) | `sdk/src/main/java/io/mosavi/android/sdk/net/http/convert/` | `KotlinJsonAdapter` in [square/moshi](https://github.com/square/moshi) (moshi-kotlin), adapted | Apache-2.0, Copyright (C) 2017 Square, Inc. |

## Assets made by Mosavi

The following assets were created by Mosavi's in-house designers. They are
Copyright (C) 2026 Mosavi and are distributed under this repository's
license (GNU AGPL v3.0 with the additional permission in LICENSE-EXCEPTION).
They are not third-party material.

- Pinyin table: `resource/src/main/assets/py_dic.json`
- Ringtone: `call/src/main/res/raw/ringtone_incoming.mp3`
- Lottie animations in `resource/src/main/assets/`:
  - `ic_file_loading.json`
  - `ic_group_callee_loading.json`
  - `ic_loading.json`
  - `ic_voice_listening_dark.json`
  - `ic_voice_listening_light.json`
  - `ic_voice_wave.json`
  - `message_countdown.json`
  - `moments_like.json`
  - `send_msg_loading.json`
  - `sync_data_loading.json`

## Major runtime dependencies

These are fetched by Gradle and are not stored in this repository. See each
project for its full license text. Stream Video, Firebase, Google Play
services and ML Kit are covered by the additional permission in
[LICENSE-EXCEPTION](LICENSE-EXCEPTION).

| Dependency | Use | License |
|------------|-----|---------|
| [Stream Video Android](https://github.com/GetStream/stream-video-android) (`io.getstream:stream-video-android-core`) | Voice and video calls | Stream License |
| Firebase Cloud Messaging (`com.google.firebase:firebase-messaging`) | Push notifications | Google APIs / Firebase terms (binary distribution) |
| ML Kit Barcode Scanning (`com.google.mlkit:barcode-scanning`) | QR code scanning | Google ML Kit terms (binary distribution) |
| Google Play services base (`com.google.android.gms:play-services-base`) | Play services availability checks | Android SDK license (binary distribution) |
| [ZXing](https://github.com/zxing/zxing) | QR code generation | Apache-2.0 |
| [Coil](https://github.com/coil-kt/coil) | Image loading | Apache-2.0 |
| [OkHttp](https://github.com/square/okhttp), [Retrofit](https://github.com/square/retrofit), [Moshi](https://github.com/square/moshi) | Networking and JSON | Apache-2.0 |
| [WCDB](https://github.com/Tencent/wcdb) | Encrypted database | BSD-3-Clause |
| [MMKV](https://github.com/Tencent/MMKV) | Key-value storage | BSD-3-Clause |
| [secp256k1-kmp](https://github.com/ACINQ/secp256k1-kmp) | Nostr keys and signatures | Apache-2.0 |
| [Lazysodium for Android](https://github.com/terl/lazysodium-android) | Encryption primitives | MPL-2.0 |
| [JNA](https://github.com/java-native-access/jna) | Native bindings for Lazysodium | Apache-2.0 or LGPL-2.1 |
| [Crowdin Android SDK](https://github.com/crowdin/mobile-sdk-android) | Optional over-the-air translations | MIT |
| [Lottie](https://github.com/airbnb/lottie-android) | Animations | Apache-2.0 |
| [GSYVideoPlayer](https://github.com/CarGuo/GSYVideoPlayer) | Video playback | Apache-2.0 |
| [PictureSelector](https://github.com/LuckSiege/PictureSelector) by LuckSiege, via the modified fork [MosaviOrg/picture_selector](https://github.com/MosaviOrg/picture_selector) (`com.github.MosaviOrg.picture_selector:pictureselector`, `:ucrop`, `:compress`; includes code derived from [uCrop](https://github.com/Yalantis/uCrop) by Yalantis and [Luban](https://github.com/Curzibn/Luban) by Curzibn) | Image and video picker, cropping and compression | Apache-2.0, Copyright 2016 Luck (uCrop: Apache-2.0, Copyright 2017, Yalantis; Luban: Apache-2.0) |
| [OpenImage](https://github.com/FlyJingFish/OpenImage) by FlyJingFish, via the modified fork [MosaviOrg/OpenImage](https://github.com/MosaviOrg/OpenImage) (`com.github.MosaviOrg.OpenImage:open-image-coil`, `:open-image-full`) | Full-screen image and video viewer | Apache-2.0, Copyright 2022 FlyJingFish |
| AndroidX, Jetpack Compose, Material Components, Kotlin and kotlinx libraries | Platform libraries | Apache-2.0 |

Other dependencies are declared in `gradle/libs.versions.toml`; their licenses
are listed in their published POM files.
