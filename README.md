# Patta Party

Party games for people in the same room. One Android phone hosts the table; everyone else scans a QR code and plays in their browser, on Android or iPhone, or joins from the app. No internet or accounts needed.

| Game | Players |
| --- | --- |
| **Last Card**, a colour-matching card game with optional house rules | 2 to 6 |
| **Ludo**, quick or full length | 2 to 4, others watch and play next |

## Play

Every game has three ways to play: with friends on their own phones, **Pass and play** for 2 to 4 people sharing one phone, and **Practice with bots**. To play with friends:

1. Install the app on the host's phone, open it and pick a game.
2. Turn on that phone's hotspot, or put everyone on the same Wi-Fi.
3. Friends scan the QR code. If the page won't open, they should turn off mobile data.
4. The host starts the game. Add bots to fill seats.

**Move hints**, which point out the cards or tokens that can be played, are off by default. The host can turn them on for the whole table in Settings or House rules. Settings also has sound and vibration.

The game ends when the host closes the table. A player who loses connection keeps their seat, and a bot moves for them until they return.

## How it's built

| Part | What it does |
| --- | --- |
| `core/.../Round.kt`, `Ludo.kt` | The rules and bots of each game. No networking or timers. |
| `core/.../Games.kt` | Connects each game to the table. |
| `core/.../Room.kt` | The table: seats, scores, timers, and what each player may see. Knows nothing about any one game. |
| `core/.../GameServer.kt` | Ktor server: the page, the QR code and the live connection (WebSocket). |
| `core/src/main/resources/web/` | The screens. `app.js` is shared, `cards.js` and `ludo.js` draw the games. |
| `app/` | Android app: a WebView, finding tables nearby, and a service that keeps the table open. |

The host's phone deals, rolls and checks every move, so a browser never receives another player's hand during a round. Rolls and shuffles use Java's `SecureRandom`, the same for people and bots. After a Ludo game, **Dice rolls** on the results screen shows how often each player rolled each number.

### Adding a game

1. Write the rules as a plain class, like `Ludo.kt`, with tests.
2. Add a `Match` and a `GameKind` for it in `Games.kt`.
3. Draw it in a new script that adds itself to `GAMES`, like `ludo.js`, and list the script in `index.html` and `GameServer.kt`.

## Build

Needs JDK 17+ and the Android SDK (platform 36).

```
./gradlew :core:test             # rules tests
./gradlew :core:dev              # run the game on a computer, open the printed HOST address
./gradlew :app:assembleRelease   # APK
./gradlew :app:bundleRelease     # Play Store bundle
```

To sign with your own key, create `signing.properties` (git-ignored) with `storeFile`, `password` and `alias`, or pass its path with `-PsigningFile=`. Otherwise the debug key is used.

[Privacy policy](PRIVACY.md). The font is [Baloo 2](https://github.com/EkType/Baloo2), under the SIL Open Font License.
