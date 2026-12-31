<div align="center">
<img src="docs/icon.png" width="128" alt="DRPC for Android icon">
<h1>DRPC for Android</h1>
<p>Discord Rich Presence for Android: show the app you are using and the media you are playing on your Discord profile.</p>
<p>
<img src="https://img.shields.io/badge/Minimum%20SDK-27-5b5ef7?style=flat-square" alt="Minimum SDK 27">
<a href="https://github.com/yknaga/DRPC-for-Android/releases/latest"><img src="https://img.shields.io/github/v/release/yknaga/DRPC-for-Android?style=flat-square&color=5b5ef7&display_name=release" alt="Release"></a>
<img src="https://img.shields.io/badge/Kotlin-5b5ef7?style=flat-square&logo=kotlin&logoColor=white" alt="Kotlin">
</p>
</div>

## Features

- **Foreground app detection** — shows the app currently in use, with its icon. Icons for apps listed on Google Play are referenced directly from the Play Store listing; other apps fall back to uploading the on-device icon, refreshed automatically before the uploaded link expires.
- **Media presence** — shows the currently playing track with title, artist, album, cover art, playback state icon, and live timestamps that count along with the track.
- **Custom RPC** — build your own presence with templates, activity type, status, party size, and buttons.
- **Quick settings tile and shortcuts** — start or stop the presence service without opening the app.
- **Material You UI** with light and dark themes.

## Login

Two login methods are available:

### OAuth (Recommended)

Sign in through Discord's official authorization page in your browser or the Discord app. Passkey login works, and the app never sees your password or login cookies. The authorization only grants permission to display a presence (`openid` + `sdk.social_layer_presence` scopes), and the token is refreshed automatically. Logging out revokes the authorization.

Note: with OAuth, the presence belongs to this app's Discord application, so the custom application ID setting does not apply.

### User Token

The classic method: log in inside the app (password/TOTP, or QR code scanned with another device) and the app connects with your account token. This allows a custom application ID, but passkey login is not possible in the embedded login view, and using a user token is at your own risk.

## Installation & Setup

1. Download the latest APK from the [Releases](https://github.com/yknaga/DRPC-for-Android/releases/latest) page and install it.
2. Grant the permissions the app asks for:
   - **Usage Access** — to detect the foreground app.
   - **Notification Access** — to read currently playing media.
3. Log in with **OAuth (Recommended)** or **User Token**.
4. Choose which apps and media players to show, then start the service.

## Building from Source

Prerequisites: Android Studio (recent version) and JDK 17.

```console
git clone https://github.com/yknaga/DRPC-for-Android.git
```

Open the project in Android Studio, sync Gradle, and build the `app` module. Release builds in CI are signed with a fixed keystore so they can be installed over previous versions.

## Disclaimer & License

This is an unofficial client and is not affiliated with Discord Inc. Presence is shown through Discord's gateway; use it at your own risk.

DRPC for Android is open source under the [GNU GPL 3.0](LICENSE).

## Credits

This project is a fork of [Kizzy](https://github.com/dead8309/Kizzy). All original credits go to the Kizzy developers.
