<div align="center">
  <img src="docs/icon.png" width="112" alt="Ruta icon">
  <h1>Ruta</h1>
  <p><strong>The next turn, on your band or watch.</strong><br>Walking, cycling or driving. The phone keeps the route. Any wearable that shows phone notifications can display it.</p>

  <p>
    <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-2ea44f.svg" alt="MIT License"></a>
    <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&amp;logoColor=white" alt="Android 8.0 or newer">
    <img src="https://img.shields.io/badge/Wearables-notification%20alerts-5c6bc0" alt="Bands and watches that show notifications">
    <img src="https://img.shields.io/badge/Maps-OpenStreetMap-7EBC6F" alt="OpenStreetMap">
    <img src="https://img.shields.io/badge/Account-none-5c6bc0" alt="No account">
  </p>
  <p><strong><a href="https://github.com/diegomarzaa/ruta/releases/download/v1.0.0/Ruta-v1.0.apk">Download Ruta 1.0</a></strong> · <a href="https://github.com/diegomarzaa/ruta/releases">All releases</a></p>
  <p><img src="docs/ruta-band.gif" width="320" alt="A Xiaomi Smart Band showing a Ruta roundabout alert, then the same alert and later turns in band format"></p>
</div>

Ruta uses the phone’s location, asks OpenStreetMap routers for a route, and posts a short notification for the next turn. It does not talk to the watch directly. If the band or watch already shows phone notifications, through its companion app or through the watch itself, it can show that turn and vibrate. The wearable keeps its official firmware and its usual connection.

```
phone GPS → Ruta → OSM route → turn notification → companion app or watch → band or watch
```

On the phone you see the distance, the arrow and the street. On the wearable you get a short alert such as `RIGHT`, `LEFT` or `ROUNDABOUT 2`, plus the distance left. This was tested on a Xiaomi Smart Band. The same notifications are meant for any band or watch that can display them.

## Get started

1. Install **[Ruta 1.0](https://github.com/diegomarzaa/ruta/releases/download/v1.0.0/Ruta-v1.0.apk)** on Android 8 or newer. Compare the file with the `.sha256` asset on the [release](https://github.com/diegomarzaa/ruta/releases/tag/v1.0.0) if you want to check the download.
2. Open **Ruta**, allow location and notifications, and accept the battery exemption if Android asks. On Xiaomi, also allow autostart. Installing over USB often turns that off; `./install-phone.sh` tries to turn it back on.
3. In the watch or band app, allow notifications from **Ruta**. The wearable has to be set to show phone notifications.
4. Choose **Walk**, **Bike** or **Car**, search for a destination, and start the route.

**Preview route** plays the route on the phone. **End** clears the trip. If Android kills the app, Ruta resumes the trip. A trip idle for more than two hours waits until you tap **Resume route**.

On the Xiaomi phone used for testing, Mi Fitness forwarded alerts only while the phone was locked and the band was worn. Other companion apps use their own rules.

## What the wearable receives

- The next turn, when the route moves to a new maneuver.
- A second alert as you get close, with `Then` and the following turn if that one is near.
- One alert if you leave the route and Ruta recalculates.
- Arrival, or a short failure if the route cannot be fetched.

The phone also keeps an ongoing notification with the live distance. Many companion apps skip ongoing notifications, and some ignore an update to a notification they already showed. Each turn is therefore posted as a new alert.

## Limits

- The wearable shows a short text notification. Maps, lane guidance and a compass arrow stay on the phone.
- Search and routing need a network connection. There is no offline map and no live traffic.
- Google Maps navigation notifications are ongoing, so many companion apps do not forward them. Ruta calculates its own route.
- Display was checked on a Xiaomi Smart Band with Mi Fitness. Other bands, watches and companion apps are expected to work when they show ordinary phone notifications, and they have not been tested here.

## Build

JDK 17, the Android SDK, and a phone with USB debugging are enough. There is no Gradle project.

```bash
./build-phone.sh
./install-phone.sh
./test-desktop.sh
```

`./install-phone.sh SERIAL` selects one phone when several are connected. `test-desktop.sh` checks route following on the computer. The Android build uses `aapt2`, `javac`, `d8`, `zipalign` and `apksigner`. The first local build creates `release.keystore` and `release.pass`. Keep both files private. The APK published on GitHub is signed with that release key.

## Data and credits

Search uses [Photon](https://photon.komoot.io/) and [Nominatim](https://nominatim.openstreetmap.org/). Routes use FOSSGIS [OSRM](https://routing.openstreetmap.de/) and, if that fails, [Valhalla](https://valhalla1.openstreetmap.de/). The phone sends those services the destination and the coordinates needed for the route. Map data © [OpenStreetMap](https://www.openstreetmap.org/copyright) contributors, ODbL. You can [improve the map](https://www.openstreetmap.org/fixthemap).

Ruta is an independent project. It is not affiliated with Xiaomi, Google, or any watch maker.

## License

[MIT](LICENSE).
