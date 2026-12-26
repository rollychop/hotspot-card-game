# Patta Party privacy policy

Last updated: 26 December 2026

Patta Party is a set of games for people in the same room. This policy covers the Android app and the game page that friends open in their browser.

**The games run on your own network, and what you type goes only to the phones at your table.** There are no accounts or ads. The app can also send us crash reports and play counts, and get news about the app, but only if you turn those on. Until you do, nothing about you or your games is sent to us.

## What the app uses, and where it stays

- **Your name and face.** You choose a name and a picture for the table. They are saved on your phone and shown to the people at your table.
- **Game settings and results.** Your house rules, sound setting and win record are saved on your phone.
- **The local network.** The phone that hosts sends the game to the other phones over your hotspot or Wi-Fi. This includes names, moves and reactions. The host's phone keeps it only while the table is open, and it never leaves that network. The connection isn't encrypted, so play on a network you trust.
- **A seat code.** Each phone keeps a random code so it can return to its seat after losing connection. It isn't linked to you or your device.

## Crash reports and play counts, only if you say yes

The app asks once, on its first screen. You can change your answer at any time in Settings, under "Crash reports and play counts". If you say yes, it uses two Google services, Firebase Crashlytics and Google Analytics for Firebase, to send:

- **Crash reports:** what went wrong and where in the app's code, the app version, and details of the phone such as its model, Android version, free memory and storage.
- **Play counts:** which game was started, finished or stopped, how it was played (with friends, pass and play, or with bots), how many people and bots played, whether move hints were on, how long it took, and whether the host won. Also that you joined a friend's table, and general use of the app, such as when it was opened.
- **Random IDs:** made by these services for this installation of the app, so we can tell one phone with ten crashes from ten phones with one.
- **Rough location:** Google works out your country or city from your internet address. The app never asks for your phone's location.

We never send names, faces, moves, cards, network addresses or your phone's advertising ID, and we don't use any of this for ads. Reports wait on your phone until it has internet.

Friends who play in a browser send us nothing. The reports are only about the phone they come from.

Google processes this data for us, sent over an encrypted connection. Crash reports are kept for 90 days and then removed. Data tied to a phone's random ID in Analytics is kept for at most 14 months. Totals without IDs may stay longer. See [Privacy and security in Firebase](https://firebase.google.com/support/privacy).

## News, only if you turn it on

Settings, Notifications has two kinds of news: "New games" and "App updates". Both are off until you turn one on. Then the app uses Firebase Cloud Messaging, a Google service, to receive them. Google gets a random ID for this installation of the app, which news you chose, the app version, and details of the phone such as its model and Android version. We can't see who chose what, and we send the same message to everyone who did. If you also said yes to play counts, those include whether a news notification was opened.

Turn both off and the app stops the news and asks Google to delete the messaging ID.

Notifications about your own table, such as a friend joining or your turn, are made on your phone. Nothing about them is sent anywhere.

## Looking for updates

The app looks for a newer version when you open it, twice a day at most, and when you ask it to. It never downloads one until you say so.

- **The app from GitHub** asks github.com for the newest release. As with any website, GitHub sees your internet address. The app sends nothing else about you or your phone.
- **The app from Google Play** asks the Google Play app already on your phone.

Without internet the games work the same.

## Permissions

- **Notifications:** to show that your table is open, that a friend joined or that it's your turn, and news if you turned it on. The games work without it.
- **Network and Wi-Fi:** to host a table, find tables nearby and join them.
- **Foreground service and wake lock:** to keep a table open while friends are playing, even if the host's screen turns off.
- **Install apps**, only in the app from GitHub: to install an update you chose to download. Android asks you each time.
- **Vibration:** so you feel your taps, rolls and turns. You can switch it off in Settings.

## Deleting your data

Clear the app's storage in Android settings, or uninstall the app. In a browser, clear the site data for the game's address.

Turning off "Crash reports and play counts" stops sending, deletes reports still waiting on your phone and resets the Analytics ID. Crash reports and play counts already sent carry no name, and are removed after the times above.

## Children

The app is meant for people aged 13 and over. It treats everyone the same: nothing is sent to us or to Google unless the player turns it on, whatever their age.

## Contact

Open an issue at https://github.com/rollychop/hotspot-card-game/issues. If this policy changes, the new version appears on this page.
