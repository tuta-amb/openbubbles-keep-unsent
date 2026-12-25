# OpenBubbles patches

Independent, opt-in Morphe patches for the Android Kotlin app `com.openbubbles.messaging`, version `2.0.0`, build `20002304`, ARM64. These are not patches for the older Flutter source tree.

| Patch | What it changes |
| --- | --- |
| **Keep incoming unsent messages** | Keeps a received part visible beside the warning-colored unsent caption if the content still exists. Covers text and uses the normal per-part renderer for attachments. Outgoing unsends still behave normally. |
| **Send a chosen map pin** | Open the location attachment menu and enter decimal coordinates. The pin goes into the draft; it is not sent until you tap Send. Use GPS is still available separately. Does not touch live location or Android's location service. |
| **Do not send typing indicators** | Stops this installation from publishing typing indicators through the app's outgoing path. Does not change the incoming handler. |
| **Send read receipts only on request** | Keeps the app's local read state and stock own-device sync path while suppressing participant notifications through its automatic read path. Long-press an eligible direct chat in the chat list for **Send read receipt**. This targets the stock latest-message path, not a chosen bubble. Group and merged chats have no manual action. |
| **Hide conversation wallpaper locally** | Uses the stock no-wallpaper backdrop in the transcript. Does not delete wallpaper or modify wallpaper sync. |
| **Show links without preview cards** | Replaces the rich card with a plain message bubble and tappable URL. Does not change message data or promise to block preview networking. |

The bundle does not change Apple's messaging protocol, settings on another device, or how someone else's client chooses to report status. No app APKs, account data, or signing keys belong in this repo.

## Build and apply

1. Run `bash ./gradlew :patches:buildAndroid` with JDK 21, or get **openbubbles-patches** from the latest successful build in [GitHub Actions](https://github.com/tuta-amb/openbubbles-keep-unsent/actions). The payload is a `.mpp` in `patches/build/libs/`.
2. Use the matching stock build and add the `.mpp` in Morphe. Select the patches you want. The test input was a signed APKPure ARM64 split archive. The reported Play variant has a different minimum SDK; matching the name and build number alone does not prove identical DEX. Don't force a failed patch or mix in other splits.
3. Before changing your installed app, read [install and test considerations](docs/considerations.md). A differently signed APK generally cannot update the store build in place. Don't uninstall the original until you've checked your backup and know how you will restore or reactivate.

## Slop disclaimer

This is AI-generated slop written at the account owner's request. Read the patch source before trusting it with your messages. The pinned ARM64 archive was patched and the output signature verified. That is not proof of live iMessage behavior, complete attachment recovery, or safe migration from your install. See [the test checklist](docs/considerations.md) for the difference between patch application, emulator launch, and live message testing.
