# OpenBubbles patches

Independent, opt-in Morphe patches for the Android Kotlin app `com.openbubbles.messaging`, version `2.0.0`, build `20002304`, ARM64. These are not patches for the older Flutter source tree.

| Patch | What it changes |
| --- | --- |
| **Keep incoming unsent messages** | Keeps a received part visible beside the warning-colored unsent caption if the content still exists. Covers text and uses the normal per-part renderer for attachments. Outgoing unsends still behave normally. |
| **Send a chosen map pin** | Open the location attachment menu and enter decimal coordinates. The pin goes into the draft; it is not sent until you tap Send. Use GPS is still available separately. Does not touch live location or Android's location service. |
| **Do not send typing indicators** | Sending is off by default. Set **Send typing indicators** in main Settings, or choose **Default**, **On**, or **Off** in a conversation's settings. Incoming indicators are unchanged. |
| **Send read receipts only on request** | Choose **No receipts**, **Delivery receipts only**, or **Delivery + read receipts** in Settings. A conversation can override that default. Eligible incoming messages have a manual read button when automatic read receipts are off. In **No receipts**, **Mark delivered** is available only for eligible recent delivery events held in memory. The patch does not resend transport certification. |
| **Hide conversation wallpaper locally** | Turn on **Hide conversation wallpaper** in a conversation's settings. Wallpapers show by default, with no global override. This does not delete wallpaper or change sync. |
| **Show links without preview cards** | Use **Show link previews** in main Settings to switch between stock cards and plain, tappable links. Cards are off by default. This does not block preview networking. |
| **Show all known message timestamps** | Tap a message to see the stored sent date, plus separate delivered and read dates when recorded for an outgoing message. No inferred arrival or local read dates. |
| **Add emoji search and regional Tapbacks** | Search by English name, keyword, or glyph in the Tapback picker and the stickers menu’s emoji grid. The Tapback **Flags** category also includes single regional indicators A–Z. Stock Tapback and sticker actions are unchanged. Live delivery and recipient display of a lone indicator are not verified. |
| **Add a typing prelude to scheduled sends** | Schedule with **Send Later**, then enable **Typing prelude** on an eligible queued direct iMessage. With OpenBubbles running and online, it aims to show typing for a random 7–12 seconds before send. This one send can show typing even when passive typing is off. The scheduled message sends as usual if the prelude is missed. |
| **Add inline text effects** | Select text in the composer, open the selection menu, and pick **Text Effects**: Big, Small, Shake, Nod, Explode, Ripple, Bloom or Jitter. **No effect** removes it. Affected words are tinted in the composer and animate after sending. An effect replaces bold, italic, underline or strikethrough on those words, and is dropped if you edit them. Per [Apple](https://support.apple.com/guide/iphone/format-text-and-animate-messages-iphe5c5af4d4/ios), older devices and SMS show plain text. Live recipient rendering is not verified. |
| **Limit automatic attachment downloads** | Adds **Auto-download on Wi-Fi only** to main Settings (off until you turn it on). With it on, cellular and metered networks wait for a tap. While Android Data Saver is on, automatic downloads pause whether or not the option is on. The stock **Download Attachments Automatically** switch still turns everything off. Tap to download; voice messages and photos in a stack fetch on the first tap. Stickers still load as before, and a download already running is not cancelled. |
| **Open reply threads at the latest message** | Stock loads a reply thread 40 messages at a time and visibly scrolls down on open when it has more. This loads up to 250 at once, so threads that size or smaller open at the newest message. |
| **Install alongside stock OpenBubbles** | Installs as `com.openbubbles.messaging.patched`, named **OpenBubbles Patched** with a purple icon, so the store app can stay. It is a separate app with its own data and needs its own activation and sign-in. Not tried with a real sign-in. |

The bundle does not change Apple's messaging protocol, settings on another device, or how someone else's client chooses to report status. No app APKs, account data, or signing keys belong in this repo.
Emoji search uses [Unicode CLDR English annotations](third-party/README.md). Search stays on the device.

## Build your own

Full steps, from a fresh Linux machine to a signed ARM64 APK: **[docs/building.md](docs/building.md)**.

Short version, with JDK 21 and Android SDK Build-Tools 36.0.0:

```sh
bash ./gradlew :patches:buildAndroid
bash scripts/patch-local.sh patches/build/libs/*.mpp your-key.p12 OpenBubbles-patched.apk
```

The patches apply to the released app (build `20002304`), so no Flutter toolchain or app source is needed. Before installing, read [install and test considerations](docs/considerations.md).

## Slop disclaimer

This is AI-generated slop written at the account owner's request. Read the patch source before trusting it with your messages. The pinned ARM64 archive was patched and the output signature verified. That is not proof of live iMessage behavior, complete attachment recovery, or safe migration from your install. See [the test checklist](docs/considerations.md) for the difference between patch application, emulator launch, and live message testing.
