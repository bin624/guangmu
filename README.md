# Reeds Toolbox

Reeds is a native Android toolbox built with Kotlin and Jetpack Compose.

## Current features

- Floating Liquid Glass bottom navigation: Home / Media / Parser / Me.
- Local video playback through Android VideoView and the system document picker.
- Local audio playback through Android MediaPlayer and the system document picker.
- Public share-link parsing for supported short-video platforms, with copy/open/download actions.
- Offline text utilities: Base64 encode/decode, URL encode/decode, text statistics, random password generation, JSON formatting, and UUID generation.

## Media and network boundaries

- Movie and music playback currently uses files selected by the user on-device. No unauthorized online movie or music catalog is bundled.
- The short-video parser depends on public platform page/API structures, which can change at any time.
- This build intentionally disables account-home batch parsing and NetEase Music parsing. It does not attempt to bypass DRM, subscriptions, private posts, or other access controls.
- Only download media that you are authorized to save and use.

## Open-source code

The short-video parsing core is adapted from xingmihai/short-video-parser, licensed under MIT. See OPEN_SOURCE_NOTICES.md and licenses/short-video-parser-MIT.txt.

The site 一个木函 is used as a product-category reference only; no site assets or restricted source code are copied.

## Build

Build with ./gradlew assembleDebug. Requirements: JDK 17 and Android SDK 36.
