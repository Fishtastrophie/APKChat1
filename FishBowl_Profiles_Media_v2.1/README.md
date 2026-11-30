# FishBowl Mobile 1.6 – source

Rebuilt Android source for FishBowl Public Chat. Java, plain Android views (no XML layouts),
**Firebase Authentication (email/password) + Firebase Realtime Database** – same Firebase project
and data layout as the 1.5 APK, so existing accounts, rooms, friends and blocks keep working.

## Build the APK
1. Install Android Studio (Koala / Ladybug or newer, JDK 17 is bundled).
2. File > Open > select this folder. Let Gradle sync (it downloads Gradle 8.9 and the Firebase libraries).
3. Build > Build Bundle(s) / APK(s) > Build APK(s). Output: `app/build/outputs/apk/debug/app-debug.apk`.

Firebase settings live in `app/build.gradle` (`buildConfigField` lines) – they are the values from the 1.5 APK.
No `google-services.json` is needed.

> Upgrading over 1.5: Android only allows this if both APKs are signed with the same key. If the
> install is refused, uninstall 1.5 first (accounts are in Firebase, nothing is lost).

## Files
| File | What it does |
|---|---|
| `MainActivity.java` | Screens (sign in, chat, menu drawer), all Firebase reads/writes |
| `Palette.java` | The 14 themes, with the desktop client's exact colours |
| `Ui.java` | Builds desktop-style widgets: beveled buttons, sunken inputs, gradient bars |
| `BevelDrawable.java` | The 2px raised / sunken Windows-style border |
| `DottedLine.java` | Dotted divider between messages |
| `SwipeFrameLayout.java` | Swipe-to-open / close drawer |

## Firebase data used (unchanged from 1.5)
```
users/{uid}                     displayName, status, color, theme
presence/{uid}                  online, room, updatedAt
friends/{uid}/{otherUid}        true | false
blocks/{uid}/{otherUid}         true | false
rooms/{room}/messages/{id}      uid, displayName, text, createdAt
rooms: room1 (Public Chat), art, movies, music, games, general
```

## What changed vs 1.5
**Look - rebuilt after the desktop client, screen by screen**

*Chat screen*: framed window on the desktop colour (3dp raised frame); gradient title bar with small
outlined "Menu" / "Sign out" buttons; the yellow "To ALL Chatters: Messages disappear after 12 hours!"
notice bar with a green/red connection dot; a "Message History" panel (gradient heading, "Room: ..." on the
right) holding the sunken message area; red monospace `[HH:mm:ss]` stamps, bold coloured names, dotted
dividers, and the desktop's `System:` welcome line (blue name, italic magenta text); a "Message" label,
large input and "Send Msg" button; the desktop footer tagline.

*Menu drawer*: the desktop sidebar - raised cards with gradient headers and [+]/[-] toggles:
User Customization, People Online (count badge), Friends, Topic Rooms. People rows are sunken entries with a
coloured name, a tag chip (current room / Offline) and a dotted underline.

*Sign in / Register*: the desktop "FishBowl Account" window on the teal desktop - title bar with icon and
_ / square / x buttons (_ minimises, x closes the app), Sign in | Register tabs, labelled fields,
status bar ("FishBowl Account Manager ... Ready").

All 14 themes use the desktop's exact colours. Layout structure is unchanged (title bar, info, messages,
composer, left drawer).

**Phone-friendly changes kept**: status/navigation bars stay visible so the keyboard never covers the
composer; one-tap colour swatches and a theme picker with previews; tap a name or long-press a message for
actions (new: Copy message); sign-out confirmation; swipe right from the left 40% of the screen opens the
menu, back closes it; auto-scroll only when you are already at the bottom; Topic Rooms and People Online are
open by default (User Customization and Friends start collapsed, as on desktop); usernames stay readable on
dark themes; starting offline no longer signs you out.

## Publish Firebase Realtime Database rules

The project includes `database.rules.json` at the repository root. It is written for the paths
used by this Android client and keeps the database closed by default:

- Signed-in users can read public profile and presence lists. Each user can write only their own profile and presence record.
- Friends and blocks are readable/writable only by the signed-in account that owns that list.
- Signed-in users can read messages in the six supported rooms. A user can create or edit only messages whose `uid` is their own authenticated UID; message text is limited to 500 characters.

To publish it, open **Firebase Console → fishbowl-chat → Realtime Database → Rules**, replace the rules with the contents of `database.rules.json`, then click **Publish**. This is a manual Firebase Console action; including the file in this ZIP does not publish it automatically.

**Important compatibility note:** these rules intentionally allow only the six room IDs used by this mobile source (`room1`, `art`, `movies`, `music`, `games`, `general`). If the desktop client writes additional paths or fields, review and merge those requirements before publishing so desktop features are not inadvertently blocked. Test with a non-admin account after publishing.


## Build with Codemagic (no Android Studio required)

This repository includes `codemagic.yaml` with a Linux Android build workflow. It creates a **debug APK** and exposes it as a downloadable build artifact.

1. Push this entire `FishBowl_Mobile_Source` folder to a GitHub repository (the `codemagic.yaml` file must be at the repository root).
2. In Codemagic, add the GitHub repository and select the `fishbowl-android-apk` workflow.
3. Start a build. The workflow uses Java 17, generates the Gradle 8.9 wrapper, and runs `assembleDebug`.
4. When the build finishes, open **Artifacts** and download `app-debug.apk`.

### Important build notes
- The workflow builds a **debug-signed APK**, suitable for testing and emulator installation. It is not a release-signed Play Store APK.
- The Android application ID remains `com.fishbowl.mobiletesters` and version remains `1.6` (versionCode `7`).
- Installing over an existing app requires the same signing key. If Android reports a signature conflict, uninstall the older app first; Firebase-hosted account data is not deleted by uninstalling.
- Firebase project values remain configured in `app/build.gradle`; no service-account key or `google-services.json` is added. Do not place Firebase Admin credentials in this mobile project.
- This configuration has been prepared but has **not** been run on Codemagic, so a successful APK build is not yet verified.


## Profile and chat media update (v2.1)

- The profile view is a full-screen page with avatar, banner image or animated GIF, online/idle/offline state, about, pronouns, interests, hobbies, likes, location, website, badges and join date.
- Tap your own username in chat to open your profile; tap **Edit Profile** to edit it. Tapping another user's name opens their user actions, including **View profile**.
- The message composer includes a **+** button. It opens the device image picker, uploads the selected image to Firebase Storage, and sends the resulting image URL as a chat message.
- A direct `.gif` URL in a chat message is rendered inline using Glide, which supports animated GIFs.
- Presence activity is refreshed from touch interaction (throttled to one Firebase write per minute). A signed-in user is shown as Idle after five minutes without activity while still online.

### Firebase Storage setup for chat images

This source is configured for the modern default bucket name `fishbowl-chat.firebasestorage.app`. Confirm that exact name in Firebase Console → Build → Storage → Files. If your console shows a different bucket, update `FIREBASE_STORAGE_BUCKET` in `app/build.gradle` to match it exactly (without `gs://`).

**Billing requirement:** Firebase currently requires the Blaze pay-as-you-go plan to provision or continue using Cloud Storage for Firebase. The Google Cloud Storage Always Free tier may cover eligible usage in supported regions, but Blaze still requires a linked billing account. Set budget alerts before enabling billing. See the Firebase Storage FAQ: https://firebase.google.com/docs/storage/faqs-storage-changes-announced-sept-2024

1. In Firebase Console, open Build → Storage and create/enable the default bucket if it does not already exist.
2. Confirm the bucket name matches `fishbowl-chat.firebasestorage.app` or change the Gradle value to the name shown in your console.
3. In Firebase Console → Storage → Rules, publish `storage.rules` from this ZIP.
4. In Firebase Console → Realtime Database → Rules, publish `database.rules.json` from this ZIP. Review it against any desktop-specific paths before replacing existing rules.
5. Commit and push the whole project to GitHub, then run the `fishbowl-android-apk` Codemagic workflow. It explicitly builds `:app:assembleDebug` and checks that the APK exists.

The ZIP is source code, not an APK. It must be built by Codemagic before installation. A successful remote build still needs to be confirmed in Codemagic's build log and Artifacts tab.
