# Vistara IPTV: Milestone 1

Fetch one playlist, list channels (Malayalam first, English second), play one.
Scope and acceptance criteria: section 1A of `../native_iptv_player_project_plan.md`.

## Run

1. Open this folder in Android Studio (Koala or newer, JDK 17). It creates the
   Gradle wrapper and installs the SDK on first sync.
2. Create an **Android TV** emulator (API 34) and run the `app` configuration.
3. Unit tests: `./gradlew :app:testDebugUnitTest`

## Change the playlist

Edit `PlaylistRepository.DEFAULT_PLAYLIST_URL`. Try the Malayalam list
`https://iptv-org.github.io/iptv/languages/mal.m3u`.

## Layout

- `playlist/M3UParser.kt`, `LanguageClassifier.kt`: pure Kotlin, JVM-testable
- `playlist/PlaylistRepository.kt`: OkHttp fetch, parse, sort
- `ChannelsViewModel.kt`: list and selected-channel state
- `ui/ChannelListScreen.kt`: D-pad focusable list
- `ui/PlayerScreen.kt`: Media3 ExoPlayer, releases on exit

## Known shortcuts (deliberate, see plan)

- Cleartext HTTP allowed (`res/xml/network_security_config.xml`)
- No database, no source dropdown, no health checks, no zapping
- Placeholder launcher icon, no TV banner
