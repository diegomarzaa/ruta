<div align="center">
  <img src="docs/icon.png" width="112" alt="Ruta icon">
  <h1>Ruta</h1>
  <p><strong>The next turn, on your Xiaomi Smart Band 10.</strong><br>Walking, cycling or driving. The phone keeps the route. Mi Fitness shows it on the band.</p>

  <p>
    <a href="LICENSE"><img src="https://img.shields.io/badge/License-MIT-2ea44f.svg" alt="MIT License"></a>
    <img src="https://img.shields.io/badge/Android-8.0%2B-3DDC84?logo=android&amp;logoColor=white" alt="Android 8.0 or newer">
    <img src="https://img.shields.io/badge/Xiaomi-Smart%20Band%2010-FF6900" alt="Xiaomi Smart Band 10">
    <img src="https://img.shields.io/badge/Maps-OpenStreetMap-7EBC6F" alt="OpenStreetMap">
    <img src="https://img.shields.io/badge/Account-none-5c6bc0" alt="No account">
  </p>
  <p><strong><a href="https://github.com/diegomarzaa/ruta/releases/download/v1.0.0/Ruta-v1.0.apk">Download Ruta 1.0</a></strong> · <a href="https://github.com/diegomarzaa/ruta/releases">All releases</a></p>
</div>

The Smart Band 10 has no GPS of its own. Ruta uses the phone’s location, asks OpenStreetMap routers for a route, and posts a short notification for the next turn. Mi Fitness already mirrors phone notifications, so the band can show that text and vibrate. The band keeps its official firmware, and Mi Fitness stays connected.

```
phone GPS → Ruta → OSM route → turn notification → Mi Fitness → band
```

On the phone you see the distance, the arrow and the street. On the band you get a short alert such as `RIGHT`, `LEFT` or `ROUNDABOUT 2`, plus the distance left.

## Get started

1. Install **[Ruta 1.0](https://github.com/diegomarzaa/ruta/releases/download/v1.0.0/Ruta-v1.0.apk)** on Android 8 or newer. Compare the file with the `.sha256` asset on the [release](https://github.com/diegomarzaa/ruta/releases/tag/v1.0.0) if you want to check the download.
2. Open **Ruta**, allow location and notifications, and accept the battery exemption if Android asks. On Xiaomi, also allow autostart. Installing over USB often turns that off; `./install-phone.sh` tries to turn it back on.
3. In Mi Fitness, open the band, then **Notifications and calls → App notifications**, and enable **Ruta**.
4. Choose **Walk**, **Bike** or **Car**, search for a destination, and start the route. Lock the phone. On the phone used to build this, Mi Fitness forwards notifications only while the phone is locked and the band is worn.

**Preview route** plays the route on the phone. **End** clears the trip. If Android kills the app, Ruta resumes the trip. A trip idle for more than two hours waits until you tap **Resume route**.

## What the band receives

- The next turn, when the route moves to a new maneuver.
- A second alert as you get close, with `Then` and the following turn if that one is near.
- One alert if you leave the route and Ruta recalculates.
- Arrival, or a short failure if the route cannot be fetched.

The phone also keeps an ongoing notification with the live distance. Mi Fitness skips ongoing notifications, which is why each turn is posted as a separate alert.

## Limits

- The band shows a short text notification. Maps, lane guidance and a compass arrow stay on the phone.
- Search and routing need a network connection. There is no offline map and no live traffic.
- Google Maps navigation notifications are ongoing, and Mi Fitness does not forward those. Ruta calculates its own route.
- This build was used with a POCO, Mi Fitness and a Smart Band 10. Other bands and companion apps are untested.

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

Ruta is an independent project. It is not affiliated with Xiaomi or Google.

## License

[MIT](LICENSE).
