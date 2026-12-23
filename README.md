<div align="center">
  <img src=".github/assets/tsubaky-icon.png" width="128" alt="Tsubaky icon"/>

  <h1>Tsubaky</h1>

  <p align="center">
    <img src="[[https://img.shields.io/badge/platforms-Android%208.0%2B-00AE9F?labelColor=162129&color=1b2a33&style=for-the-badge](https://github.com/Zykrave/Tsubaky-Media/blob/main/app/src/main/ic_launcher-playstore.png?raw=true)"](https://github.com/Zykrave/Tsubaky-Media/blob/main/.github/assets/tsubaky-icon.png?raw=true)" alt="Android 8.0+"/>
    <a href="LICENSE.md"><img src="https://img.shields.io/badge/license-UPL%20%2F%20GPLv3-1b2a33?labelColor=162129&style=for-the-badge" alt="License"/></a>
    <a href="https://github.com/Zykrave/Tsubaky-Media/stargazers"><img src="https://img.shields.io/github/stars/Zykrave/Tsubaky-Media?style=for-the-badge&labelColor=162129&color=1b2a33" alt="Stars"/></a>
  </p>
</div>

# Tsubaky: AniList and MAL tracking client

**Tsubaky** is a fork of Editotsu, built on [Dantotsu](https://github.com/rebelonion/Dantotsu).

> [!IMPORTANT]
> **Tsubaky is a client and tracking app.** It does not host, provide, distribute
> or index any media, and it ships with no content sources.
>
> **Extensions are third-party.** Playback and reading only work through extensions
> that you choose to install. They are developed and maintained by their own
> authors, not by Tsubaky. The extension system is meant for services and media
> you are permitted to access, such as your own media server.
>
> **Your responsibility.** By installing or using Tsubaky you agree to use it in
> line with the law where you live and with the terms of the services you connect
> to, and you take responsibility for any extensions you install. Tsubaky is
> provided as-is, without warranty.
>
> **Services.** Tsubaky has no server of its own. It talks directly to AniList,
> MyAnimeList and the metadata, skip-time, subtitle and translation services
> listed in the [privacy policy](privacy_policy.md). Questions about content
> belong to the service or extension that provides it.

## Screenshots

<div align="center">
  <table>
    <tr>
      <td><img src="Screenshots/Tsubaky1.jpg" width="250" alt="Tsubaky screenshot 1"/></td>
      <td><img src="Screenshots/Tsubaky2.jpg" width="250" alt="Tsubaky screenshot 2"/></td>
      <td><img src="Screenshots/Tsubaky3.jpg" width="250" alt="Tsubaky screenshot 3"/></td>
    </tr>
    <tr>
      <td><img src="Screenshots/Tsubaky4.jpg" width="250" alt="Tsubaky screenshot 4"/></td>
      <td><img src="Screenshots/Tsubaky5.jpg" width="250" alt="Tsubaky screenshot 5"/></td>
      <td><img src="Screenshots/Tsubaky6.jpg" width="250" alt="Tsubaky screenshot 6"/></td>
    </tr>
  </table>
</div>

## Downloads

- Download the latest signed release from the [Releases page](https://github.com/Zykrave/Tsubaky-Media/releases/latest).
- **arm64** suits most current phones; **universal** covers the other architectures.

## What Tsubaky adds

- **Material 3 Expressive UI**: floating navigation pills, spring-animated filter chips, theme swatch picker (light, dark, OLED, Material You), grouped settings, and redesigned info, character, staff, studio, profile, stats, feed/forum, notifications, calendar, stories, comments, and reader screens
- **Unified search & smarter home**: search anime, manga, characters, staff, studios, and users from one tab with in-place filter pickers and grouped genres/tags; Watch Next recommendations, next-episode airing countdowns on covers, and one-tap continue watching
- **mpv player**: Vulkan rendering, hardware decoding, GPU upscaling (CuNNy shaders), picture-in-picture seek controls, and cleaner source, track, speed, and sleep timer sheets
- **AnimeThemes**: openings and endings on every anime page and in a dedicated screen, with favourites, completed-list radio, a spoiler shield, and offline downloads
- **AniList and MyAnimeList together**: dual progress tracking, Rescue mode when AniList is down, and Discord Rich Presence
- **Full backup and restore**: settings and app data in one file
- **One-handed player**: menus open in a side panel on the right while the video stays visible, and the main player buttons sit at the top right for easy right-hand reach
- **Built-in extension repositories**: optional anime, manga and novel repositories you can switch on or off, while still adding your own

> [!TIP]
> ⭐ **Star this repository** if you like the app. It helps more people find it.

## Contribute

Bug reports, ideas and pull requests are welcome. Please check the
[open issues](https://github.com/Zykrave/Tsubaky-Media/issues) first, and open one
before a large change.

Join the official Tsubaky community on [Telegram](https://t.me/Pixel_Purity).

## Privacy

Firebase crash reporting and analytics are turned off. Details are in the
[privacy policy](privacy_policy.md).

## Building

You need Android Studio, the Android SDK with compile API 37, and JDK 21.

```bash
git clone https://github.com/Zykrave/Tsubaky-Media.git
cd Tsubaky-Media

./gradlew :app:assembleGoogleDebug

./gradlew :app:testGoogleDebugUnitTest
```

## Credits

- [Dantotsu](https://github.com/rebelonion/Dantotsu) by rebelonion and its
  contributors: the client Editotsu is built on, including the original icon
  style that Editotsu's E follows.
- [mpv](https://mpv.io) and libmpv.
- [AnimeThemes](https://animethemes.moe) for the themes database.
- [Aniyomi](https://github.com/aniyomiorg/aniyomi/): parts of the extension system under app/src/main/java/eu/kanade/tachiyomi are based on its code, see the NOTICE.md in that folder.
- [CuNNy](https://github.com/funnyplanter/CuNNy) by funnyplanter: the GPU upscaler shaders, licensed LGPL-3.0 or later. The license and notice are in app/src/main/assets/upscaler_bundles/cunny.

## License

Tsubaky is licensed under the same terms as Dantotsu and Editotsu: the Unabandon Public License (UPL), see [LICENSE.md](LICENSE.md).
