# Janus

**Turn your computers on from home and off from anywhere.** An Android app that wakes machines with a
Wake-on-LAN magic packet, shuts them down over SSH, and pings them over ICMP, without root, to show
which ones are online. Janus is the Roman god of doors, beginnings and endings, with two faces: one turns
your machines on, the other turns them off, and the door is your home network.

[![Java CI](https://github.com/YmidOrtega/Janus/actions/workflows/build.yml/badge.svg)](https://github.com/YmidOrtega/Janus/actions/workflows/build.yml)
[![Android](https://img.shields.io/badge/Android-7.0%2B-3DDC84?logo=android)](https://developer.android.com/)
[![Target SDK](https://img.shields.io/badge/targetSdk-36-3DDC84)](shared-build.gradle)
[![License](https://img.shields.io/badge/License-GPL--2.0-blue.svg)](LICENSE)

<p align="center">
  <img src="docs/img/console.webp" alt="Janus Console in Spanish with four sample computers, latency traces, power actions and the Umbral portal" width="360" />
</p>

<sub>Console rendered by the Android tests with sample devices. The two online machines show their latest latency and recent ping history. Tap the portal next to Janus to explore their orbits.</sub>

## Waking is easy, shutting down is not

Wake-on-LAN only goes one way: there is no magic packet that turns a machine off. Janus closes the loop
with SSH. It logs into the machine with a password or a private key and runs the shutdown command you set
for that device, for example `sudo shutdown -h now`. Remote shutdown works on Linux machines.

At home both directions are direct: the magic packet goes out as a broadcast and SSH goes to the local IP.
From outside, the intended route for shutting down is a VPN into your network, such as WireGuard on the
same PC, so SSH is never exposed to the internet. A WAN address and port can be set per device for routers
that forward the magic packet.

## Credentials that can't leak

The app stores what it takes to log into your machines, so it treats them that way:

- **Encrypted database.** Devices and their SSH credentials live in Room on SQLCipher. The passphrase is
  random, generated on first launch, and kept in the Android Keystore, never in the code. A plaintext
  database from an older version is encrypted in place on startup.
- **Host keys you confirm.** The connection test shows the fingerprint of the machine's host key and the
  command that prints the real one. Until you confirm they match, and again if the key ever changes, Janus
  refuses to connect instead of sending your password to a machine that may not be yours.
- **Biometrics or PIN before acting.** Shutting down and editing always ask, wherever the request comes from.
  Waking skips it on Wi-Fi networks you mark as trusted, or if you turn the setting off. Turning it off,
  trusting a network, and exporting or importing devices ask too.
- **A key that can only shut down.** Keys generated in Janus never leave the Android Keystore and sign only
  after your fingerprint or PIN. Janus gives you the `authorized_keys` line with `restrict` and a forced
  `command`, so the key can't open a shell or a tunnel on your machine.
- `allowBackup` is off, so the database never leaves the phone in a cloud backup.

## What it does

- **Wake** with a magic packet over LAN or WAN, with an optional SecureOn password.
- **Shut down** over SSH, with a password or a key, and a step-by-step connection test.
- **Live status.** Unprivileged ICMP sockets from the `ping` module, falling back to
  `InetAddress.isReachable`; a background check every 15 minutes notifies you when a device comes up or
  goes down.
- **Network scan** that discovers devices on the LAN and marks the ones already saved.
- **Command bar.** `wake workstation`, `off nas`, `apagar ubuntu`: verbs in English, Spanish and German.
- **Voice.** Google Assistant App Actions (`OPEN_APP_FEATURE` with per-device shortcuts) and a Bixby
  capsule.
- **Without opening the app.** Three Quick Settings tiles, Device Controls, a home screen widget, per-device
  launcher shortcuts and a launcher icon that shows whether your devices are on.
- **History** of every wake and shutdown, groups, and JSON export and import.
- English, Spanish and German.

Firebase (Crashlytics, Analytics, Remote Config) is optional: the app builds and runs without
`google-services.json`. Remote Config can switch background monitoring off without shipping an update.

## Console

Tap **+** in the header to add a device. Tap a device name to reveal its
masked hardware address, edit action and, when configured and available,
shutdown action. Offline devices have a **Turn on** button. The arrow beside
the command input runs the same commands as the keyboard action.

## Umbral

Tap the two arcs beside the online count on the Devices tab. Each orbiting
point represents one saved machine. Green means online, coral means offline,
amber pulses while a machine wakes, and gray means no status is available yet.
After Janus sends a shutdown command, a coral pulse contracts while Janus waits
for the device to drop offline. Pending states expire after two minutes.

Both the header and the full view expand in green when a machine comes online
and contract in coral when it goes offline. These events reflect reachability.
A lost network connection can also make a running computer appear offline.

Drag and release the portal to launch it. **Birth** replays the rose disk,
**Cross** opens the two halves, and **0.4×** slows the animation. These
gestures only affect the drawing. The view uses the existing device status
board and works without sending commands or running extra network checks.
With system animations disabled the status view stays still.

## Build it

JDK 17 and the Android SDK (compileSdk 36):

```bash
git clone https://github.com/YmidOrtega/Janus.git
cd Janus
./gradlew assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
```

Release builds read their signing config from Gradle properties: `UPLOAD_KEYSTORE_PATH`,
`KEYSTORE_PASSWORD`, `KEY_ALIAS` and `KEY_PASSWORD`.

## Testing

```bash
./gradlew :app:testDebugUnitTest     # 163 JVM tests
./gradlew connectedAndroidTest       # UI tests on a device or emulator
```

The unit tests cover the magic packet, MAC, address, port and SecureOn validation, the command bar parser,
App Actions fulfillment, the shutdown model, when authentication is required, the `authorized_keys` line,
backup validation, console rows and Umbral transitions.
The rendering tests use simulated devices. To export the power cycle frames,
set `UMBRAL_FRAMES` to an existing output directory and run the Umbral tests.

GitHub Actions builds and tests pull requests and every push to `main`. The `Jenkinsfile` runs the unit tests, builds the release bundle and
publishes it to Google Play: `master` to beta at 20 %, `release` and `develop` to internal testing.

## Project layout

```
app/src/main/java/com/ymid/wakeonlan/
├── wol/            Magic packet builder and sender
├── shutdown/       SSH shutdown (sshj) and the connection test
├── security/       Biometric gate, Keystore keys, host key pinning
├── persistence/    Room + SQLCipher, migrations, repositories
├── monitoring/     Background reachability and launcher icon workers
├── ui/             Device list, scan, history, backup, onboarding, settings
├── appactions/     Google Assistant deep links
├── quicksettings/  Quick Settings tiles
├── quickaccess/    Device Controls
├── widget/         Home screen widget
└── shortcuts/      Dynamic launcher shortcuts
ping/               Unprivileged ICMP ping library
bixby/              Bixby capsule
```

## Documentation

| Document | Content |
|---|---|
| [`AGENTS.md`](AGENTS.md) | Guide for agents and contributors: architecture, persistence and gotchas |
| [DeepWiki](https://deepwiki.com/YmidOrtega/Janus) | Generated walkthrough of the codebase |
| [ymid.me](https://www.ymid.me/projects/janus) | The story behind it, with a video on a real phone |

## License

GPL-2.0. See [LICENSE](LICENSE).

---

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/img/seal-dark.svg" />
  <img src="docs/img/seal-light.svg" alt="Seal: Janus, handbuilt by Ymid, Android 7.0+, Wake-on-LAN, SSH, since 2026. Its serial number is a 102-byte magic packet: six FF bytes, then the MAC AB:12:CD:34:EF:56 sixteen times" width="880" />
</picture>

<sub>The serial number is the packet that wakes a machine: six `FF` bytes and the target's MAC sixteen
times, 102 bytes, as `PacketBuilder` builds it and
[`PacketBuilderTest`](app/src/test/java/com/ymid/wakeonlan/wol/PacketBuilderTest.java) checks it.
Each tick of the ring is one of them. By [Ymid Ortega](https://github.com/YmidOrtega).</sub>
