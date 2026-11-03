# T2-F4 — Receive rich content in the composer (keyboard images, paste, drag-and-drop)

Track: T2 composer and voice. Component: `android-client-shell/`.

## What it does (user-facing)

- **When the active agent can take image attachments** (the same gate as the photo picker), the
  composer accepts images inserted from the keyboard (Gboard GIFs, stickers, Emoji Kitchen),
  pasted from the clipboard, or dragged in (split-screen / desktop windowing). Each image becomes
  a chip in the existing attachment strip, labelled "Inserted from keyboard", "Pasted" or
  "Dropped".
- While a drag hovers the composer, the field turns `secondaryContainer` and the placeholder
  reads "Drop image to attach".
- **When the gate is off** (today's production state: `canPickPhoto = false`, because Hermes
  attachment upload is not implemented yet), no receiver is attached. Compose then advertises no
  content MIME types to the IME, and keyboards fall back to their own behaviour (for example
  "can't insert here" or sharing a link). Plain-text paste always works.
- Results show as one polite line under the composer for 8 s: "Image attached", "2 of 3 images
  attached", or an error: "Couldn't attach that image (larger than 10 MB)", "Couldn't attach that
  image (it couldn't be read)", "Couldn't attach that (only images are supported)".

## How it works

| Piece | File |
| --- | --- |
| Copy to private cache, caps, MIME checks, cleanup | `attachments/RichContentImporter.kt` (`RichContentImporter`, `RichContentSource`, `RichContentResult`) |
| `ReceiveContentListener` (consume images, return the rest, keep payload referenced) | `ui/input/ComposerContentReceiver.kt` (`rememberComposerContentReceiver`, `selectImageUris`, `RichContentReport`, `RichContentEnabledKey`) |
| Composer wiring, drag hover, status line | `ui/input/HermesInputBar.kt` (`acceptsRichContent`, `onRichContentAttachment`, `dragHoverPreview`) |
| Threading | `ui/chat/ChatInputAnchor.kt`, `ui/chat/ChatShell.kt` |
| Gate + attachment list + cleanup | `ui/chat/ChatIntegrationRoute.kt` (`acceptsRichContent = canPickPhoto`) |

Flow:

1. `HermesInputBar` applies `Modifier.contentReceiver(listener)` to the state-based `TextField`
   **only when** `acceptsRichContent && composerEnabled`. (The official reference says only the
   `TextFieldState` overload of the text field can be a content receiver, so this depends on T2-F3.)
2. `onReceive`: if `!content.hasMediaType(MediaType.Image)` → return the content unchanged.
   Otherwise `selectImageUris(clipData, clipDescription)` picks URI items of an image clip;
   `content.consume { it.uri in selected }` removes them and **the remainder is returned**, so the
   default handler still inserts any text.
3. The `TransferableContent` stays in a `pendingPayloads` set until every import coroutine has
   finished (the official advice to keep the payload referenced so the read grant is not revoked
   early). Keyboard grants come from `InputContentInfo.requestPermission()` and drag grants from
   `DragAndDropPermissionsCompat`, both handled by Compose and the platform.
4. `RichContentImporter.import(uri, mimeHint, source)` on `Dispatchers.IO`:
   the URI must be `content://` and must not belong to one of this app's own providers
   (`PackageManager.resolveContentProvider(authority, 0).packageName != packageName`); otherwise
   it returns `Rejected(Unreadable)`. This blocks `file://` and other schemes, which this app would
   otherwise open with its own UID (confused deputy: a clip from another app pointing at the Room
   DB, DataStore or `shared_prefs`). `ContentResolver.getType(uri)` must then be non-null and
   `image/*`, and the clip's MIME type, when present, must agree. The sender-controlled hint
   alone is never trusted. Then it streams into `cacheDir/composer-rich-content/<uuid>.<ext>`, counting bytes. Above
   `MAX_BYTES = 10 MiB` it aborts and deletes the partial file. A `SecurityException` (grant
   revoked mid-copy) or `IOException` returns `Rejected(Unreadable)`.
5. The result is `InputAttachment(id = "rich-<uuid>", displayName (OpenableColumns or
   "keyboard-image.<ext>"), type = Image, sizeLabel, statusLabel = source label, contentUri =
   file://…, mimeType)`.
6. `ChatIntegrationRoute` adds it to `localAttachments` (deduplicated by id). Files are deleted
   when the chip is removed, after a send, when the draft (agent/session) changes, and when the
   chat route leaves composition (`deleteInBackground` / `clearAllInBackground`).
   `delete()` refuses any path whose canonical parent is not its own cache directory.

### Data contract

- `InputAttachment` is unchanged. `contentUri = file://<app cache>/composer-rich-content/<uuid>.<ext>`.
  It is never handed to another app through an Intent. The future uploader (`POST /api/chat/attachments`,
  `docs/hermes-attachment-upload-contract.md`) must read it with `ContentResolver.openInputStream`,
  which supports `file://`.
- No Room, DataStore, Gateway or ViewModel change.

## Official references

- https://developer.android.com/reference/kotlin/androidx/compose/foundation/content/contentReceiver.modifier
  — no pre-filtering, check the type, `TextFieldState` text field only, drag enter/exit hooks.
- https://developer.android.com/develop/ui/compose/touch-input/copy-and-paste — `hasMediaType`,
  `consume`, return the ignored items.
- https://developer.android.com/develop/ui/views/receive-rich-content — return what you did not
  handle; URI read permission lifetime; keep the payload referenced while processing in the background.
- https://developer.android.com/develop/ui/compose/accessibility/semantics — polite live region
  for the status line (not for the frequent drag-hover change).
- foundation 1.12.1 sources: `Modifier.contentReceiver`, `ReceiveContentListener`,
  `TransferableContent.consume`, `hasMediaType`, `MediaType.Image`.

## Configuration

No user setting. The gate is `acceptsRichContent = canPickPhoto` in `ChatIntegrationRoute`
(currently `false`). Turning on capability-driven photo attachments turns this on with no further change.

## Accessibility

- New chips are labelled by `AttachmentPreviewStrip` as before.
- The status / error line is a polite live region with `colorScheme.error` for failures.
- The drag-hover placeholder change is not a live region.

## Tests

- `src/test/java/com/universal/messenger/attachments/RichContentImporterTest.kt` (10, Robolectric):
  PNG via `ShadowContentResolver.registerInputStreamSupplier` lands in
  `cacheDir/composer-rich-content` with the right `InputAttachment` fields; a 10 MiB + 1 byte
  stream returns `Rejected(TooLarge)` and leaves no file; `text/plain` returns `NotImage`; a
  revoked grant mid-copy returns `Unreadable` with no file left; `delete` refuses forged,
  traversal and non-rich attachments; `clearAll`; extension fallback. Security cases:
  `rejectsFileUriIntoPrivateStorage` (`file://…/files/secret.db` with hint `image/png` →
  `Unreadable`, nothing copied); `rejectsThisAppsOwnProviderAuthority` (provider registered with
  `ShadowPackageManager.addOrUpdateProvider` for this package → `Unreadable`);
  `clipMimeHintAloneIsNotEnough` (no provider type → `NotImage`). The tests register small
  `ContentProvider`s through `ShadowContentResolver.registerProviderInternal`, so `getType`
  answers as a real provider would.
- `src/test/java/com/universal/messenger/ui/input/ComposerContentReceiverTest.kt` (7, Robolectric):
  `selectImageUris` keeps only the image URI of a `image/png` + `text/plain` clip and ignores
  text-only clips; `RichContentEnabledKey` is false with the gate off or the composer disabled and
  true with the gate on; the drop placeholder shows; report messages.
- Screenshot: `composer-drop-hover-light` (`ComposerScreenshotTest`).

`TransferableContent` has an internal constructor, so the listener itself is covered through the
pure helpers plus the semantics flag. End-to-end delivery is device-only (below).

## Manual verification (device)

1. Temporarily set `canPickPhoto = true` in `ChatIntegrationRoute` (debug build only).
2. Gboard → GIF/sticker → tap one: an "Inserted from keyboard" chip appears and "Image attached" is announced.
3. Copy an image in Photos/Chrome → long-press composer → Paste: "Pasted" chip.
4. Split-screen with Files → drag an image over the composer: the field tints and shows
   "Drop image to attach"; drop → "Dropped" chip.
5. Paste mixed text + image (for example from Chrome): the text is inserted and the image attached.
6. Paste an image over 10 MB: "Couldn't attach that image (larger than 10 MB)".
7. Remove a chip / switch conversation / leave chat: `run-as com.universal.messenger ls cache/composer-rich-content` is empty.
8. With the gate back to `false`: Gboard shows its own "can't insert" behaviour and text paste works.

## Known limitations / descoped

- Attachments still cannot be sent to Hermes (attachment-upload track). With the gate on, the
  existing "Attachments are not supported by this agent yet" message blocks send.
- Video, audio and document rich content.
- The `TransferableContent` listener path needs a real keyboard, clipboard and drag session (device only).

## Deviations from the spec

- Review fix (security): only `content://` URIs of another app's provider are imported, and
  `ContentResolver.getType` is required (no fallback to the clip MIME type). This is stricter than
  the original implementation and matches the spec's "validate MIME from ClipDescription and from
  ContentResolver.getType". A provider that does not implement `getType` cannot supply rich
  content (`NotImage`). Keyboards, clipboards and file managers (FileProvider, MediaStore) do
  implement it.

- `RichContentSource` carries `@StringRes labelRes` (resolved by the importer) instead of a
  hard-coded `label` string, so the labels live in `strings.xml`.
- `rememberComposerContentReceiver` reports through one `onReport(RichContentReport)` callback
  (attached/total/first rejection) instead of a separate `onRejected`, so partial failures are
  summarised once ("2 of 3 images attached") as the spec's edge cases require.
- The importer and receiver are created inside `HermesInputBar` (only the boolean gate and the
  attachment callback are parameters, as specified). `ChatIntegrationRoute` has its own importer
  instance for deletions, which works on the same cache directory.
- Cleanup runs on a background scope (`deleteInBackground` / `clearAllInBackground`) so file
  deletion stays off the main thread. On leaving Chat the whole cache directory is cleared,
  because unsent attachments only live in memory.

## Shared docs to update

- `docs/OFFICIAL_DOCUMENTATION.md`: contentReceiver, Compose copy-and-paste, receive-rich-content links.
- `android-client-shell/README.md`: "Rich input (gated)" note and the device checklist above.
- `agents.md` "Current Mobile Surface": "keyboard rich content (gated)".
- `docs/hermes-attachment-upload-contract.md`: note that `rich-*` attachments are `file://` cache URIs.
