# Last Card

A colour-matching card game for 2 to 6 people in the same room. One Android phone hosts the table; everyone else scans a QR code and plays in their browser, on Android or iPhone. No internet or accounts needed.

## Play

1. Install the app on the host's phone and open it.
2. Turn on that phone's hotspot, or put everyone on the same Wi-Fi.
3. Friends scan the QR code. If the page won't open, they should turn off mobile data.
4. Tap **Deal**. Add bots to fill empty seats or to try it alone.

The game ends when the host closes the app. A player who loses connection keeps their seat, and a bot moves for them until they return.

## How it's built

| Part | What it does |
| --- | --- |
| `core/.../Round.kt` | The rules and the bot. No networking or timers. |
| `core/.../Room.kt` | Seats, scores, turns for bots and people who dropped off, and what each player may see. |
| `core/.../GameServer.kt` | Ktor server: the page, the QR code and the live connection. |
| `core/src/main/resources/web/index.html` | The whole game screen, used by the host and by friends. |
| `app/` | Android shell: a WebView plus a service that keeps the table open. |

The host's phone deals the cards and checks every move, so a browser never receives another player's hand during a round.

## Build

Needs JDK 17+ and the Android SDK (platform 35).

```
./gradlew :core:test             # rules tests
./gradlew :core:dev              # run the game on a computer, open the printed HOST address
./gradlew :app:assembleRelease   # APK in app/build/outputs/apk/release
```

To sign with your own key, create `signing.properties` (git-ignored) with `storeFile`, `password` and `alias`, or pass its path with `-PsigningFile=`. Otherwise the debug key is used.

The font is [Baloo 2](https://github.com/EkType/Baloo2), under the SIL Open Font License.
