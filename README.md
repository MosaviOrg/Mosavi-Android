# Mosavi Android

Android client of Mosavi, an end-to-end encrypted messenger built on the Nostr
protocol.

Features include one-to-one and group chats, disappearing messages, contacts,
moments, voice and video calls, channels, team conversations, full-text
search, and multiple accounts.

## Requirements

| Item         | Version                              |
|--------------|--------------------------------------|
| JDK          | 21                                   |
| AGP          | 8.13.2                               |
| Kotlin       | 2.2.20                               |
| `minSdk`     | 26                                   |
| `compileSdk` | 36                                   |

## Build

```bash
./gradlew :app:assembleDebug
```

The app has a single configuration that targets the production server, built
as `debug` or `release`. Debug builds are debuggable, log verbosely and trust
user-installed certificates; release builds are minified with R8. Both use the
same application ID.

Run the unit tests with `./gradlew testDebugUnitTest`, or
`./gradlew :<module>:testDebugUnitTest` for one module.

## Configuration

The repository ships without service endpoints or keys. A build compiles
without any of the settings below, but it needs an env file to reach a server.
The official Mosavi services are operated for the official app only; builds
from this source need to be pointed at services you run yourself.

### Env file

The app reads the `app/src/main/assets/env.json` asset. Copy the template and
fill in your values; the file is ignored by Git.

```bash
mkdir -p app/src/main/assets
cp app/env.example.json app/src/main/assets/env.json
```

The template lists every field:

```json
{
  "VERSION": 1,
  "BASE_DOMAIN": "chat.example.com",
  "API_KEY": "<api key>",
  "CLIENT_KEY": "<64-character hex secp256k1 private key>",
  "ENCRYPTED_FILE_SALT": "<file encryption salt>"
}
```

`BASE_DOMAIN` is a `host[:port]` without a scheme. The client derives
`https://<domain>` for HTTP requests and `wss://<domain>/ws` for the relay.

### Gradle properties

Optional values are read from Gradle properties, for example in
`~/.gradle/gradle.properties`:

| Property                 | Purpose                                        |
|--------------------------|------------------------------------------------|
| `mosavi.applicationId`   | Application ID; defaults to the placeholder `com.example.mosavi` |
| `mosavi.callPubkey`      | Public key of the call service                 |
| `mosavi.botPubkey`       | Bot public key used for request encryption until the server provides one |
| `mosavi.crowdinDistHash` | Crowdin over-the-air distribution hash         |
| `mosavi.eventRuleKey`    | Key that decrypts the optional message version rules file `app/src/main/assets/event_rule`; without the file, empty rules are used |

### Firebase

Push notifications use Firebase Cloud Messaging. Builds without
`app/google-services.json` skip the Google Services plugin. To enable it, copy
the template and replace it with the values of your Firebase project, which
must register the application ID:

```bash
cp app/google-services.example.json app/google-services.json
```

The real file is ignored by Git.

### Translations

Strings ship in English (`values/`) and in Japanese, Malay, Russian, Thai,
Simplified Chinese (`values-zh-rCN/`) and Traditional Chinese (`values-zh-rTW/`)
in each module. `crowdin.yml` maps the same paths for the Crowdin CLI. Over-the-air
updates through `mosavi.crowdinDistHash` are optional.

## Third-party services

Besides the server set in the env file, the app connects to these services:

- Voice and video calls use [Stream](https://getstream.io) for media.
- Push notifications use Firebase Cloud Messaging when `app/google-services.json`
  is present.
- The clock is checked against the NTP server `time.android.com` at startup.
- Translations can be updated over the air from Crowdin when
  `mosavi.crowdinDistHash` is set.
- Images and videos in messages and moments load directly from
  the URLs they point to.

## Modules

| Module          | Responsibility                                              |
|-----------------|-------------------------------------------------------------|
| `app`           | Application entry, main activity, and route registration    |
| `sdk`           | Nostr protocol, relay and HTTP clients, encrypted storage   |
| `base`          | Shared managers, view model base classes, and utilities     |
| `interface`     | Cross-module service interfaces                             |
| `toolkit`       | Wrappers around third-party libraries                       |
| `resource`      | Shared resources                                            |
| `conversation`  | Conversation list and chat                                  |
| `contact`       | Contacts and channels                                       |
| `moments`       | Moments                                                     |
| `call`          | Voice and video calls                                       |
| `team`          | Team conversations                                          |
| `search`        | Full-text search                                            |
| `my`            | Profile and settings                                        |
| `login`         | Sign-in, sign-up, and account switching                     |
| `media-preview` | Media preview, upload, and download                         |

Modules communicate through the interfaces in `interface` and the KComponent
router. Business modules do not depend on each other directly.

## Contributing

See [CONTRIBUTING.md](CONTRIBUTING.md). To report a security issue, follow
[SECURITY.md](SECURITY.md).

## License

Copyright (C) 2026 Mosavi

Licensed under the [GNU Affero General Public License v3.0](LICENSE), with an
[additional permission under section 7](LICENSE-EXCEPTION) that allows the app
to be linked with Stream Video, Firebase, Google Play services and ML Kit,
which are distributed under their own licenses.
Third-party code, assets and dependencies are listed in
[THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## Code of Conduct and Trademarks

Everyone taking part in this project is expected to follow the
[Code of Conduct](CODE_OF_CONDUCT.md). "Mosavi", the Mosavi logo, and the
Mosavi app icons are trademarks and are not licensed under the AGPL; see
[TRADEMARKS.md](TRADEMARKS.md) before publishing a fork.
