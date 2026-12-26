# Patta Party

Party games for people in the same room. One Android phone hosts the table; everyone else scans a QR code and plays in their browser, on Android or iPhone, or joins from the app. No internet or accounts needed.

| Game | Players |
| --- | --- |
| **Last Card**, a colour-matching card game with optional house rules | 2 to 6 |
| **Ludo**, quick or full length | 2 to 4, others watch and play next |
| **Snakes and Ladders** | 2 to 4 |
| **Dots and Boxes**, on three board sizes | 2 to 4 |
| **Four in a Row**, with a bigger board for 3 or 4 players | 2 to 4 |

## Play

Every game has three ways to play: with friends on their own phones, **Pass and play** for 2 to 4 people sharing one phone, and **Practice with bots** for you and 1 to 3 bots. To play with friends:

1. Install the app on the host's phone, open it and pick a game.
2. Turn on that phone's hotspot, or put everyone on the same Wi-Fi.
3. Friends scan the QR code. If the page won't open, they should turn off mobile data.
4. The host starts the game. Add bots to fill seats.

**Move hints**, which point out the moves you can make, are off by default. The host can turn them on for the whole table in Settings or House rules. Settings also has sound, vibration and notifications.

The game ends when the host closes the table. A player who loses connection keeps their seat, and a bot moves for them until they return.

## Get the app

The APK for Android 8 or newer is on [Releases](https://github.com/rollychop/hotspot-card-game/releases). The app shows its version at the bottom of the home screen and in Settings, and offers a newer one on the home screen when there is one. It never does so during a game.

## How it's built

| Part | What it does |
| --- | --- |
| `core/.../Round.kt`, `Ludo.kt`, `Snakes.kt`, `Dots.kt`, `Four.kt` | The rules and bots of each game. No networking or timers. |
| `core/.../Games.kt` | Connects each game to the table. |
| `core/.../Room.kt` | The table: seats, scores, timers, and what each player may see. Knows nothing about any one game. |
| `core/.../GameServer.kt` | Ktor server: the page, the QR code and the live connection (WebSocket). |
| `core/src/main/resources/web/` | The screens. `app.js` is shared, `report.js` passes errors and app use to the app, `cards.js` and `ludo.js` draw their games, and `boards.js` holds what `snakes.js`, `dots.js` and `four.js` share. |
| `app/` | Android app: a WebView, finding tables nearby, a service that keeps the table open (`HostService.kt`), and notifications (`Notices.kt`). |

The host's phone deals, rolls and checks every move, so a browser never receives another player's hand during a round. Rolls and shuffles use Java's `SecureRandom`, the same for people and bots. In Ludo nobody gets three sixes in a row: a third one is rolled again as 1 to 5. Two or more of your own tokens on one square are a block that rivals can't take, land on or pass, except on stars and start squares. After Ludo or Snakes and Ladders, **Dice rolls** on the results screen shows how often each player rolled each number.

### Colours

Each person can pick the colour they play as, for games against bots and with friends. The pick stays on their phone: there, whoever sits in that colour swaps with them (`seatColour` in `app.js`). The table only knows seats, so two people can both be blue on their own screens. Pass and play keeps the seats' colours because everyone shares one screen.

### Adding a game

1. Write the rules and bots, with tests. A board game for up to 4 players extends `BoardGame`, like `Dots.kt`; anything else is a `Match`.
2. Add a `GameKind` for it in `Games.kt`.
3. Draw it in a new script. A board game calls `boardScreen` and `boardGame`, like `dots.js`; anything else adds itself to `GAMES`. Then list the script in `index.html` and `GameServer.kt`.

## Build

Needs JDK 17+ and the Android SDK (platform 36).

```
./gradlew :core:test             # rules tests
./gradlew :core:dev              # run the game on a computer, open the printed HOST address
./gradlew :app:testDirectReleaseUnitTest  # update tests
./gradlew :app:assembleDirectRelease      # APK to share, updates from GitHub Releases
./gradlew :app:bundlePlayRelease          # Play Store bundle, updates through Google Play
```

To sign with your own key, create `signing.properties` (git-ignored) with `storeFile`, `password` and `alias`, or pass its path with `-PsigningFile=`. Otherwise the debug key is used.

Crash reports and app use go to Firebase Crashlytics and Google Analytics, only after the player says yes. To turn them on in your build, put your own Firebase project's `google-services.json` in `app/` (git-ignored). Without it the app never asks and never reports. `Reports.kt` talks to Firebase, and `report.js` tells it about games, screens and page errors.

### Notifications

| Channel | Shows | Starts |
| --- | --- | --- |
| `host` | The table is open, and whose turn it is. Belongs to the hosting service. | On |
| `joined` | A friend sat down while the host is in another app | On |
| `turn` | The host's turn while they are in another app | On |
| `new_games` | News, push topic `pattaparty_new_games` | Off |
| `updates` | News, push topic `pattaparty_updates` | Off |

The app asks for permission the first time somebody opens a table for friends. News needs `google-services.json`; without it those two switches are hidden. To send news, use Firebase console, Messaging: choose the topic, and under additional options set the Android notification channel to `new_games` or `updates`. Without a channel it goes to `updates`.

### Releasing

Google Play doesn't allow an app it distributes to update itself from anywhere else, so there are two versions of the app, `direct` and `play`, with their own `Updates.kt`. Upload only the `play` bundle there.

Installed copies of the `direct` APK offer an update as soon as a GitHub release is published:

1. Raise `versionCode` and `versionName` in `app/build.gradle.kts`, and build with the same signing key as before. Android refuses an update signed with another key.
2. Publish a release with the version name as its tag, such as `v1.12`, and attach the `direct` APK. The release must not be a draft or a pre-release.
3. Write the release notes as a short list. The app shows the first six lines under "What's new".

[Privacy policy](PRIVACY.md). The font is [Baloo 2](https://github.com/EkType/Baloo2), under the SIL Open Font License.
