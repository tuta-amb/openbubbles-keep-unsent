# Install and test considerations

## Before installing on your phone

- Only ARM64 `com.openbubbles.messaging` `2.0.0`/`20002304` was targeted. Keep the old app and a readable backup until you decide you're ready. [OpenBubbles backup and restore](https://openbubbles.app/docs/backupandrestore.html) · [Activation FAQ](https://openbubbles.app/docs/faq.html) · [Renewal help](https://openbubbles.app/docs/renewal.html).
- From 0.8.0 the patched app installs as `com.openbubbles.messaging.patched`, next to the store app, with separate data. Builds before 0.8.0 used the store ID and are not updated by newer ones.
- Android normally rejects an in-place update signed by a different key. The CI fixture uses a disposable key. If building for your own use, keep your signing key private and safe for future updates. Don't uninstall a working build to get past a signature error without a recovery plan.
- Keep hardware-info and activation files private and on devices you control. Never attach them to an issue, a run log, or a message to someone helping you test. A reactivated client does not necessarily pull your full history.
- A recalled attachment cannot be rendered if the bytes are missing or no longer obtainable. Storage cleaning can still remove local bytes. This patch uses the app's normal part renderer, so a recalled image may display on its own instead of in the original media group.
- Quiet typing and receipt controls apply to the patched installation. Other devices may still send their own status. The manual read button passes the selected incoming message as the native receipt cutoff. **Mark delivered** is only for eligible ordinary delivery events in the current session, available for up to 15 minutes (most recent 64). It is not shown after restart or for events that needed transport certification. Neither button guarantees what the recipient device displays.
- **Typing prelude** is an explicit per-send exception to passive typing settings. It is best effort and requires an eligible scheduled one-to-one iMessage and OpenBubbles running and online near send time. There is no automatic rearm after an app restart or after changing the scheduled time. Multiple messages grouped under the same time do not get a switch. It still respects blocked conversations and the stock recent-conversation typing check. Neither the prelude nor a missed prelude changes the Send Later time.
- Plain links suppress the rich card, including its visual metadata. Clicking still opens the link through the app's usual link handling. This is not a firewall: it does not change the app's background preview-fetch policy.

## What verification means

| Check | Evidence / boundary |
| --- | --- |
| Build and coordinate validation | JDK 21 builds a Morphe bundle. The parser test exercises valid coordinates, boundaries and malformed input. |
| Patch application | The fixture script checks the stock archive hash and split signer, applies the selected patches together, then checks package/build, ARM64 libraries and the output signature. No app APK is uploaded. |
| Offline emulator launch | The separate CI step installs the patched ARM64 APK on an API 35 emulator with ARM64 binary translation, checks it opens and stays foreground, and checks the crash log. See the live run for pass/fail. This does not validate authenticated screens or GrapheneOS. |
| Offline feature fixtures | The instrumented pin check uses a fresh composer state and verifies local validation/vCard creation. The caption check uses the real composable and verifies the red warning over a plain fixture backdrop. Check the live run for each result. These don't test entering a real conversation, receiving an unsend, preserving its content, or sending a message. |
| Feature UI and live iMessage | Not verified by an offline launcher test. Use a consenting second account/device with synthetic content. Don't use important conversations or your only working install as the test case. |

## Feature checklist for an activated test install

- **Unsend:** Have the other test device send text, an image, a generic document and a voice message. Open/cache each once and then have the other device unsend each. Check content stays visible beside a red/error-colored caption and each attachment still opens. Repeat with an unopened attachment and record whether it was actually downloaded. Test your own outgoing unsend and compare with stock. Check mixed parts/carousels and older edits for regressions.
- **Pin:** Open the normal Location attachment entry. Verify invalid inputs can't attach; valid coordinates only create a draft. Cancel the draft once. Send a neutral test pin, then check the recipient sees the entered coordinates. Separately check the stock Use GPS option with the expected permission prompt.
- **Read/typing:** Compare with the second device using its receipts and typing settings on. Confirm it still shows inbound indicators on your patched device, while opening/typing on yours sends no automatic participant status. Turn off stock receipts for an eligible direct chat, then use the button on an older received message. Check that it does not send the latest message as the cutoff. Verify local unread behavior and, if available, own-device sync separately. Verify a group has no button. In a merged conversation, check that only eligible incoming iMessage rows have buttons and target their actual message routes.
- **Wallpaper and links:** Confirm a set wallpaper is hidden locally, still visible to the other device where supported, and returns when rebuilt without the patch. Test a bare URL, URL plus conversation text, a rich card, and a reaction overlay. Text and links should remain, without titles/thumbnails/cards supplied by metadata. Test a malformed URL and long-press gestures too.

## Review before declaring stable

- Review the bytecode against the exact device APK variant, especially register assumptions and Compose group balance around recalled parts and the new chat menu row.
- Test notification behavior, mixed attachment downloads and partially recalled messages. No claim is made that Android notifications log unsends or that bytes survive clearing the cache.
- Check how contacts, groups, merged chats, and multiple devices affect status in practice. The manual action is scoped to a single eligible chat, not account-wide control over every device.
- Scope candidates still on the table: always-visible timestamps, attachment autoplay controls and finer download rules (beyond Wi-Fi only and Data Saver), keep unread until explicitly cleared. They are not in this bundle.
