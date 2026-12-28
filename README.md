<div align="center">

<img src=".github/weatherglass-icon.png" width="96" alt="">

# Weatherglass TV

**Your TV's home screen, without the noise.**

A home screen for Google TV and Android TV that shows you the time, the weather and your apps, and sells you nothing. Made from [Free My TV](https://github.com/simbasjungles/free-my-tv) by simbasjungles: the same fast, ad-free launcher, taken further.<br>
Modified by xACTDx · English and Bahasa Indonesia

[GitHub](https://github.com/faizaldjoo/weatherglass-tv) · [Free My TV](https://github.com/simbasjungles/free-my-tv) · [The tour](#the-tour) · [Install](#install) · [Settings](#settings)

<img src=".github/weatherglass-forest.webp" width="880" alt="An animated day over the pine forest live wallpaper: misty sunrise, clear noon, a rain shower with drops sliding down the glass, sunset and a moonlit night, with the flip clock, greeting and weather changing along">

</div>

## The tour

**Turn the TV on and it says hello.** "Good Evening, Faizal", with a wave, over a sky that is doing what the sky outside is doing. The time is big, the weather is right there, and the next prayer is a glance away. Your apps wait on a glass shelf at the bottom. That's the whole screen.

### Three themes

- **Live wallpaper.** A painted sky that follows the real weather and the real hour in your city: sunrise, noon, golden hour, a rain shower, a starry night. Pick the scenery under it (*Theme → Scenery*):
  - **Ink mountains:** brushed peaks with mist drifting between them, and a few birds.
  - **Rice terraces:** five depths that glide as you move, and village windows that light up at night.
  - **Pine forest:** clear under a clear sky and around noon, full of drifting mist for the rest.

  When it rains outside, rain falls at three depths, drops slide down the glass, and a few splash on the shelf and on the screensaver's clock. The clock is a flip clock whose cards turn with the minute, or (*Theme → Clock style*) glass: clock, weather and date on cards that catch the light of the sun or the moon, and *Theme → Panels* is what it all sits on: *Transparent* glass or *Flat* (one see-through color, taken from the scene). Both follow the wallpaper, and the text turns white or dark to stay readable. *Sky preview* shows any weather at any hour.
- **Movie.** With a free [TMDB key](#the-tmdb-key), the home screen becomes a film billboard. Popular, Now Playing, Upcoming and Top Rated sit in one glass pill; the selected film's artwork fills the screen and breathes slowly; its card waits on a deck at the left, with the app it streams on among yours. Popular and Now Playing mix in what's popular and new on Netflix where you live. ← → deal the next card, and left alone the deck deals one by itself every 15 seconds. OK opens the film in its app, or plays the trailer on YouTube when it isn't streaming yet. A story TMDB doesn't have in your language is translated; in Indonesian the titles stay in English, as the films are known. The screensaver shows the same films, labeled by category.
- **Lite.** For TVs with little memory (the 1 GB sets). An aurora drawn once, the clock as text, the shelf as flat glass, and a screensaver that is the clock on the dimmed aurora, redrawn once a minute. Nothing is loaded for a sky or films, nothing moves on its own, and the home screen sits at 0% CPU.

### Around the themes

- **A CCTV camera on the shelf.** Give it the camera's RTSP address and it gets its own tile with a still that refreshes every 5 minutes; OK opens it live over the home screen, OK again goes full screen in VLC. It speaks RTSP itself (Digest or Basic login, H.264 or H.265), so cameras Android's player can't log in to still work. See [Connecting a CCTV camera](#connecting-a-cctv-camera).
- **The weather from where you choose.** Open-Meteo anywhere; in Indonesia, BMKG can set the conditions for your own kelurahan (`bmkg_area`), and *Widgets → Weather source* switches between the two.
- **Prayer times and exchange rates.** The next prayer on the home screen and today's five in the drawer, with the Indonesian names; up to four currencies priced in yours.
- **A greeting with your name,** on the home screen and the screensaver, each TV its own.
- **English and Bahasa Indonesia,** following the TV's language or the one you pick.

### In your hand

- **Settings in a drawer.** It slides in from the right over the home screen, which stays where it is behind the glass. → opens a section, ← goes back. Home Screen, Screensaver, Appearance, Theme, Widgets, Shelf, Remote Buttons, TV Status, About, TV Settings.
- **Try a look before you keep it.** On the Theme page every choice shows right away on the home screen behind the drawer. Going back asks whether to apply it or discard it.
- **TV Status.** Memory with Weatherglass's own share, storage, how long the TV has been on, the network signal, the TV's CPU; and the care actions for when the TV feels slow: free memory, clear caches, restart the home screen, reboot.
- **A control page on your Wi‑Fi.** The TV serves its own page at `http://<the TV's address>:8765`: a remote shaped like the TV's, with haptic taps on Android phones; the TV's status; one-tap app launches; the same care actions. Nothing goes through the internet. See [The control page](#the-control-page).

### Under the hood

- **No ads.** No sponsored rows, banners or autoplaying promos. Not one.
- **Fast.** Up to 60 fps, drawn by hand on one Canvas, on the TV's own chip. On Full HD sets with Android 10 and 11 the wallpaper itself is drawn at 720p, which keeps moving around smooth; the clock, the text and the shelf stay in Full HD. The home screen uses a fraction of the stock launcher's memory, and Lite a fraction of that.
- **Light by day, dark by night,** following your city's real sunset. Over a live wallpaper, the panels take their look from the scene itself.
- **Safe.** No root. Nothing is uninstalled. One button brings back the factory home screen, and if the new one ever crashes three times in five minutes, it brings itself back.

Everything else is Free My TV's work.

## Screenshots

<table>
<tr>
<td width="50%"><img src=".github/screens/home-transparent.jpg" alt="The home screen over the pine forest in the rain, with see-through glass panels: the greeting, a flip clock, the weather, the next prayer, exchange rates and the shelf"><br><sub><b>Transparent panels.</b> Clear glass: the forest shows through.</sub></td>
<td width="50%"><img src=".github/screens/home-flat.jpg" alt="The same home screen with flat panels, each one a darker see-through color taken from the forest"><br><sub><b>Flat panels.</b> One see-through color, taken from the scene.</sub></td>
</tr>
</table>

<sub>The home screen on a TCL TV with Android 11. The greeting's name and the city are changed, and the camera's tile is blurred.</sub>

<table>
<tr>
<td width="50%"><img src=".github/screens/scenery-ink-golden.webp" alt="Ink mountains in the late afternoon: a low orange sun, brushed peaks, mist and birds"><br><sub><b>Ink mountains,</b> golden hour.</sub></td>
<td width="50%"><img src=".github/screens/scenery-ink-night.webp" alt="Ink mountains at night with a full moon and stars"><br><sub><b>Ink mountains,</b> night.</sub></td>
</tr>
<tr>
<td width="50%"><img src=".github/screens/scenery-terraces-morning.webp" alt="Green rice terraces in the morning under white clouds"><br><sub><b>Rice terraces,</b> morning.</sub></td>
<td width="50%"><img src=".github/screens/scenery-terraces-sunset.webp" alt="Rice terraces at sunset under a purple and orange sky"><br><sub><b>Rice terraces,</b> sunset.</sub></td>
</tr>
<tr>
<td width="50%"><img src=".github/screens/scenery-forest-mist.webp" alt="A pine forest in drifting mist under a cloudy sky"><br><sub><b>Pine forest,</b> a cloudy morning.</sub></td>
<td width="50%"><img src=".github/screens/scenery-forest-rain.webp" alt="The pine forest in the rain, with drops sliding down the glass"><br><sub><b>Pine forest,</b> in the rain.</sub></td>
</tr>
</table>

<sub>The live wallpaper's sceneries, drawn by the app's own code, without the clock and the shelf. Below, the rest of the app on a TCL Google TV, in version 1.1.</sub>

<table>
<tr>
<td width="50%"><img src=".github/screens/settings-theme.webp" alt="The Theme section of the settings drawer: Theme, Motion, Sky preview, Light or dark, Clock widget, Glass"><br><sub><b>Theme settings.</b> Preview any sky and pick the clock's size and the panels. An older picture: the page now also has the scenery and the clock's style, <i>Glass</i> is named <i>Panels</i>, and <i>Light or dark</i> shows only where it has an effect.</sub></td>
<td width="50%"><img src=".github/screens/movie-popular.webp" alt="Movie theme: Spider-Man: Brand New Day artwork full screen with its card on the deck"><br><sub><b>Movie.</b> The film's artwork fills the screen; its card waits on the deck. OK plays the trailer.</sub></td>
</tr>
<tr>
<td width="50%"><img src=".github/screens/movie-popular-2.webp" alt="Movie theme: Clayface artwork with its card, Popular selected"><br><sub><b>Popular,</b> with what's popular on Netflix in your country mixed in. The deck deals the next film by itself.</sub></td>
<td width="50%"><img src=".github/screens/movie-upcoming.webp" alt="Movie theme, Upcoming: an Indonesian film with a Coming soon badge and its release day"><br><sub><b>Upcoming,</b> with the release day where you live. Clock, weather and the next prayer stay in the corner.</sub></td>
</tr>
<tr>
<td width="50%"><img src=".github/screens/lite.webp" alt="Lite theme: a dark aurora, the greeting, a large clock, date, weather, city and the next prayer, the shelf"><br><sub><b>Lite.</b> For TVs with 1 GB of memory: an aurora drawn once, the clock as text, nothing that moves.</sub></td>
<td width="50%"><img src=".github/screens/lite-screensaver.webp" alt="Lite screensaver: the clock, date, weather and prayer on a dimmed aurora"><br><sub><b>Lite screensaver.</b> The clock drifts slowly on the dimmed aurora, once a minute.</sub></td>
</tr>
<tr>
<td width="50%"><img src=".github/screens/settings-lite.webp" alt="The settings drawer over Lite: Home Screen, Screensaver, Appearance, Theme, Widgets, Shelf, Remote Buttons, TV Status, About, TV Settings"><br><sub><b>Settings,</b> in a drawer over the home screen. TV Status shows memory, storage, network and CPU.</sub></td>
</tr>
</table>

<p align="center"><img src=".github/screens/tv-status.webp" width="760" alt="TV Status in the settings drawer: memory 68% with Weatherglass's share, storage, up for 3 days, network Wired, CPU 12%, and the care actions Free memory, Clear caches, Restart home screen, Reboot TV"><br><sub><b>TV Status.</b> How the TV is doing, and what to do when it feels slow.</sub></p>

## Install

About ten minutes. You need a Google TV or Android TV (Android 9 or newer) and a computer on the same Wi-Fi.

Works on Android TV and Google TV 9+ (Sharp, Xiaomi, Polytron, Coocaa, Sony, Philips…). Tested on **TCL**, **Hisense** and **Toshiba** TVs and an **Akari** TV box, from 1 GB to 2 GB of memory.

### The easy way: an AI assistant

1. **On the TV**, turn on developer mode: Settings → System → About → press *Android TV OS build* 7 times. Then Settings → System → Developer options → turn on **USB debugging**. Write down the TV's IP address (Settings → Network & Internet).
2. **On your computer**, open an AI coding assistant ([Claude Code](https://claude.com/claude-code), Codex or Antigravity) and say:
   > Install Weatherglass TV (github.com/faizaldjoo/weatherglass-tv) on my TV at 192.168.1.50. I live in Jakarta.

   It downloads the code, installs the tools it needs, builds the app and puts it on your TV, and asks before anything important. Swap in your TV's IP and your city.
3. **On the TV**, open *Weatherglass TV* → *Home Screen* → *Weatherglass TV*, and accept the debugging prompt (tick *Always allow*).

### The download

No building, but you need a computer with adb. Good for trying it: you set everything on the TV.

1. **On the TV**, do step 1 above.
2. **On your computer**, download `WeatherglassTV.apk` from the [latest release](https://github.com/faizaldjoo/weatherglass-tv/releases/latest), then:
   ```bash
   adb connect 192.168.1.50:5555
   adb install -r WeatherglassTV.apk
   ```
   On TCL TVs, also run the `appops` line from the manual way below.
3. **On the TV**, open *Weatherglass TV* → *Home Screen* → *Weatherglass TV*. Then set your city (*Widgets → City*) and, for the films, your [TMDB key](#the-tmdb-key) (*Theme → TMDB key*).

The newest work in this repository can be ahead of the download: Flat panels, the BMKG weather and the splashes on the shelf came after 1.2.2. Build it yourself (below) to have them now.

A later release installs over this one and keeps your settings. It doesn't install over an app you built yourself, which is signed with your own key.

### The manual way

1. **On the TV**, do step 1 above.
2. **Tools:** a JDK (17+), the Android SDK command-line tools (build-tools 34, platform android-34) and adb. On a Mac:
   ```bash
   brew install --cask temurin android-commandlinetools android-platform-tools
   sdkmanager "build-tools;34.0.0" "platforms;android-34"
   ```
   On Linux, get OpenJDK 17, Android's command-line tools and adb from your package manager, then run the same `sdkmanager` line. On Windows, use Git Bash (which Claude Code uses there) or WSL.
3. **Build:**
   ```bash
   ./build.sh
   ```
   The first run creates `config.properties`. Set your city and your [TMDB key](#the-tmdb-key) there, then run it again.
4. **Install:**
   ```bash
   adb connect 192.168.1.50:5555
   adb install -r FreeMyTV.apk
   ```
   On TCL TVs, also let it run in the background (TCL blocks it by default, and the switch never starts):
   ```bash
   adb shell "appops set io.freemytv AUTO_START allow || appops set io.freemytv APP_AUTO_START allow"
   ```
5. **On the TV**, open *Weatherglass TV* → *Home Screen* → *Weatherglass TV*.

## LG TVs (webOS)

*The LG and Samsung versions are Free My TV's own web apps, unchanged in Weatherglass TV: the changes above are for Android TV and Google TV.*

The same home screen as an LG app: the picks, the glass shelf with your apps, the drawer with inputs, weather and prices, day and night, Home Settings and the shelf editor. It installs through LG's own Developer Mode, with nothing rooted or changed on the TV. LG's home screen stays where it is, and Free My TV is one press of a number key away.

You need an LG TV (webOS 3 or newer) and a computer on the same Wi-Fi, with Python 3.

1. **On the TV**, open the LG Content Store and install **Developer Mode**. Sign in with a free [LG developer account](https://webostv.developer.lge.com), turn on **Dev Mode Status** (the TV restarts), then turn on **Key Server**. Write down the IP address and the passphrase it shows.
2. **On your computer**, get the code and build. `config.properties` works as for Google TV (your city, your [TMDB key](#the-tmdb-key)):
   ```bash
   git clone https://github.com/simbasjungles/free-my-tv && cd free-my-tv
   python3 webos/build.py
   ```
3. **Install.** The first time, it asks for the TV's passphrase; updates don't:
   ```bash
   python3 webos/install.py 192.168.1.50
   ```
4. **On the TV**, while Free My TV is open, hold a number key on the remote. From then on, that key opens it from anywhere.

With an AI assistant, say *"Install Free My TV (github.com/simbasjungles/free-my-tv) on my LG TV at 192.168.1.50. I live in Lisbon."* It builds the app and hands you the install command, so you type the passphrase yourself.

Developer Mode lasts about 40 days: open the Developer Mode app now and then and press **EXTEND**. To remove Free My TV, run `python3 webos/install.py 192.168.1.50 --uninstall`.

## Samsung TVs (Tizen)

The same home screen as a Samsung app, with everything the LG one has: the picks, the shelf, the drawer with the inputs, the weather and the prices, day and night, and its own settings. It installs through Samsung's own Developer Mode, with nothing rooted or changed on the TV, and Samsung's home screen stays where it is.

You need a Samsung TV from 2017 or newer (Tizen 3+) and a computer on the same Wi-Fi.

1. **On the TV**, open **Apps** and type `1 2 3 4 5` on the remote. Turn **Developer mode** on, type your computer's IP address in **Host PC IP**, and restart the TV.
2. **On your computer**, download [TizenBrew Installer](https://github.com/reisxd/TizenBrewInstaller/releases/latest), the community's installer for Samsung TVs, open it and connect to your TV.
3. **Install from GitHub:** type `faizaldjoo/weatherglass-tv` (once a release has the Samsung file; until then, build it yourself as below). On 2023 and newer TVs it asks you to sign in to your Samsung account once, to sign the app for your TV.
4. **Straight to it:** in the TV's settings, under Start Screen Options, turn on **Autorun Last App**: the TV turns on into Weatherglass TV.

That build takes your city from the TV's time zone. For your exact city and the trending picks, build it with your own `config.properties` and [TMDB key](#the-tmdb-key): open the folder in Claude Code and say *"Install Weatherglass TV on my Samsung TV at 192.168.1.50. I live in Lisbon."* It sets up Samsung's tools, and on 2023 and newer TVs you sign in to your Samsung account in the browser to make the certificate. Your signed build installs with `python3 tizen/install.py 192.168.1.50`, which needs only Python: no Tizen Studio, and no Rosetta on Apple Silicon Macs.

## Settings

The first values come from `config.properties`, created by the first build (Google TV, LG and Samsung use the same file). Most of them can also be changed on the TV, in the settings drawer (*Appearance*, *Theme* and *Widgets*), and the TV's choice wins:

| Key | What it does | Default |
|---|---|---|
| `tmdb_key` | Your free TMDB key, for the Movie theme's films and the screensaver's photos. Also *Theme → TMDB key* on the TV | empty |
| `tmdb_region` | Your country (two letters): which titles are on which app | `ID` |
| `watchmode_key` | Optional, free [Watchmode](https://api.watchmode.com/) key: a pick opens the title's page in its app | empty |
| `latitude`, `longitude` | Your city, for the weather and the sunset. Also *Widgets → City* on the TV | Jakarta |
| `bmkg_area` | Indonesia only: your kelurahan or village's code (like `31.71.03.1001`), so BMKG sets the weather's conditions. *Widgets → Weather source* on the TV then switches between BMKG and Open-Meteo | off |
| `city` | The name on the weather card | `Jakarta` |
| `hide_animation` | Leave cartoons and anime out of the picks | `false` |
| `language` | `auto` (follows the TV: Bahasa Indonesia if the TV is in Indonesian, else English), `en` or `id` | `auto` |
| `show_crypto` | Show the prices on home and screensaver: the exchange rates when `rates` is set, else Binance crypto | `true` |
| `currency` | Your currency: the rates (or crypto prices) are in it. `IDR`, `USD`, `EUR`… | `IDR` |
| `temperature` | `C`, `F` or `auto` | `C` |
| `disable_assistant` | Also turn off Google Assistant | `false` |
| `rates` | Exchange rates on the home screen: up to four currencies priced in yours, e.g. `USD,AUD,SGD,JPY`; empty for crypto. Also *Widgets → Currencies* on the TV | `USD,AUD,SGD,JPY` |
| `prayer_times` | The next prayer on the home screen and in the drawer, from your coordinates. Also *Widgets → Prayer times* on the TV | `true` |
| `weather_wallpaper` | The theme the TV starts with: `true` the live wallpaper (the ink mountains), `false` Movie; the rice terraces, the pine forest and Lite are picked on the TV (*Settings → Theme*) | `true` |
| `weather_motion` | The sky's clouds and rain move, and the film's artwork breathes. Also *Theme → Motion* | `true` |
| `cctv_url` | A CCTV camera's RTSP address (`rtsp://user:password@ip:port/path`): a live tile at the end of the shelf. Also *Widgets → Camera address* on the TV | empty: no camera |
| `cctv_name` | The camera's name, read by TalkBack | `CCTV` |
| `greeting_name` | The name in the greeting before the date ("Good Evening, Haikal"). Also *Appearance → Your name* on the TV | empty: just the greeting |

Changed something? Run `./build.sh` and install again. Keep `freemytv.keystore`: updates are signed with it.

### TV Status

*Settings → TV Status* shows how the TV is doing, read live while the screen is open:

- **Memory:** how much is in use of the total, with Weatherglass's own share, and a bar that turns amber from 85%.
- **Storage:** how full it is and what's free.
- **Up for:** how long since the TV last started.
- **Network:** the signal as bars and a word (Strong, Good, Fair, Weak, or Wired).
- **CPU:** how busy the whole TV is, measured over 15 seconds.

And four actions for when the TV feels slow:

| Action | What it does |
|---|---|
| **Free memory** | Stops apps left running in the background (nothing is closed that you're using, and nothing is uninstalled) |
| **Clear caches** | Clears the apps' temporary files; your sign-ins and settings stay |
| **Restart home screen** | Restarts Weatherglass TV itself, in a second or two |
| **Reboot TV** | Restarts the TV (OK twice, so it can't happen by accident); about 40 seconds |

The same readings and actions are on the [control page](#the-control-page) on your phone.

### The control page

The TV serves a page for your phone or laptop, on your own Wi‑Fi only.

1. **On the TV**, open *Settings → About*. Under DASHBOARD it shows the address, like `http://192.168.1.105:8765`, and a four-digit code.
2. **On the phone or computer**, on the same Wi‑Fi, open that address in the browser and type the code once. The phone stays paired. From the browser's share menu, *Add to Home Screen* makes it open like an app.

What it shows and does:

- **The remote,** shaped like the TV's: the ring with OK, Back, Home, play, volume and channel, mute, a sleep key, rewind and forward, and the Netflix, YouTube and Prime keys. Holding a key repeats it. On a laptop the arrow keys, Enter and Escape work. On Android phones each key gives a short haptic tap (iPhones don't let a web page vibrate).
- **Type to the TV:** a search, a Wi‑Fi password.
- **Status:** the app in front, memory with Weatherglass's own share, storage, uptime and the Wi‑Fi signal, refreshed every few seconds.
- **Open:** your shelf apps, Live TV, the HDMI inputs, the camera and the TV's settings, one tap each.
- **Care,** for when the TV feels slow: *Free memory* stops the apps in the background (Android keeps recent apps loaded so they reopen fast; this lets them go, and they start cold next time), *Clear caches* trims every app's cache, *Restart home screen*, a sleep timer, and *Reboot TV*, which asks first.

It works through the TV's own debugging, like the home-screen switch: only the keys and the commands above can ever be sent, and typed text is reduced to plain characters before it reaches the TV. Nothing goes through the internet, and a wrong pairing code waits a second before answering.

### Connecting a CCTV camera

Optional: without a camera, there's simply no camera tile. Any camera that streams RTSP on your home network works; it was made and tested with an **Eyesec** Wi-Fi camera.

1. **Find the camera's address on your network**, for example `192.168.1.20`: in the camera's app (device info), or in your router's list of connected devices. It helps to reserve that address in the router, so it doesn't change.
2. **Know its username and password**: the camera's own login, set in its app (often `admin` and the password you chose), not your account in the app.
3. **Write its RTSP address.** For an Eyesec camera:
   ```
   rtsp://admin:yourpassword@192.168.1.20:554/stream0
   ```
   `stream0` is the full picture, `stream1` the small one (the tile's still uses `stream1` by itself). Other brands use other paths: look up "RTSP URL" for your model. Check the address first in VLC on a phone or computer (*Open Network Stream*): if VLC shows the picture, the TV will too.
4. **Put it in**, either on the TV (*Settings → Widgets → Camera address*, typed with the remote or the Google TV app's keyboard on your phone) or in `config.properties` (`cctv_url=`) before building. *CCTV camera* turns the tile on and off without forgetting the address.
5. **Install VLC** on the TV (Play Store) to watch it full screen: OK on the tile opens the live popup, OK again opens VLC.

The address, password included, stays on the TV (and in your `config.properties`, which stays out of git). Settings shows only the camera's IP.

### The TMDB key

Free, and it takes two minutes: create an account at [themoviedb.org](https://www.themoviedb.org/signup), then open [Settings → API](https://www.themoviedb.org/settings/api) and request a developer key. Paste the *API Read Access Token* (or the *API Key*) after `tmdb_key=`, or type it on the TV in *Settings → Theme → TMDB key* (the Google TV remote app on your phone can paste it). It's your key: `config.properties` stays out of git, and the TV shows only its last four characters.

### Opening a title, not just its app (optional)

With a free [Watchmode](https://api.watchmode.com/) key (`watchmode_key=` in `config.properties`), a pick opens its own page in the streaming app instead of the app's home. The free plan (2,500 credits a month) is enough: each title costs two requests the first time and is remembered after that. It works where the app takes the title's web address (tested: Prime Video and JioHotstar); where it doesn't, the pick just opens the app, as without a key.

## Going back

<p align="center"><img src=".github/weatherglass-original.webp" width="760" alt="Going back to the TV's own home screen: ↑ to the gear, OK opens Settings, Home Screen, pick Original, wait while it switches and measures, and the TV's own home screen, screensaver and apps are back"><br><sub>Back to the TV's own home screen in four steps: the gear, Home Screen, Original, a few seconds' wait.</sub></p>

On the TV: *Weatherglass TV* → *Home Screen* → *Original*. The factory home screen, screensaver and every app come back exactly as they were. If the new home screen ever crashes three times in five minutes, it switches back by itself.

To remove it for good, switch to *Original* first, then uninstall *Weatherglass TV* (Settings → Apps). Uninstalled it while it was on? Install it again and pick *Original*: the list of what it turned off is kept in the TV's settings, so everything comes back.

## What it changes

- It becomes the home screen and the screensaver.
- It turns off, without uninstalling:
  - the stock home screen and screensaver;
  - Google TV's recovery home, Play Games and YouTube Music;
  - on TCL TVs, the TCL Channel, messages, store demo, hotel menu, manuals, mirroring and logging apps;
  - on Philco TVs, AI PONT (promo channels and app downloads) and the manual;
  - on Multilaser TVs, Anoki's screen-content recognition (ACR), the store demo and the manual;
  - on KTC-made TVs (NextStar), Anoki's screen-content recognition (ACR), the store demo and the manual;
  - Google Assistant, only with `disable_assistant=true`.
- On TCL TVs, the remote's Netflix, YouTube and Prime buttons keep working through a small accessibility service that only reads those buttons. Pick what each one opens in *Weatherglass TV* → *Remote Buttons*; *Original* turns the service off. On Vestel-made TVs (F&U and other store brands) and Xiaomi (Formovie) projectors the same goes for the Netflix button, and on KTC-made TVs (NextStar) for the Tabii button. On Sony TVs, the BRAVIA CORE, Netflix, Disney+, Prime Video, YouTube and Crunchyroll buttons can each open the app you pick, or keep Sony's default.
- Picture, sound, inputs, remote pairing, Google services and the Play Store are on a protected list, checked before every change.
- Apps that saved a Wi-Fi network are never turned off, since Android would erase the network. If the TV's first setup saved yours, the switch asks you to forget the network and connect again in Settings first (saved networks out of range don't show there; Claude Code can remove them).

## Any TV

It runs on Google TV and Android TV: TCL, Sony, Hisense, Philips, Xiaomi, Vestel-made TVs (F&U), KTC-made TVs (NextStar) and more, plus streamers like Chromecast with Google TV, the Google TV Streamer, onn 4K and NVIDIA Shield. And on [LG](#lg-tvs-webos) and [Samsung](#samsung-tvs-tizen) TVs, as an app.

**Any other TV:** plug a Google TV streamer into HDMI and free that one. Same steps, same home screen.

**A different brand or model:** ask Claude. It is made to be adapted by AI. Open the folder in Claude Code and say *"set it up for my Sony"*: it reads your TV, finds its home screen and its promo apps, updates the lists below and walks you through a test. [CLAUDE.md](CLAUDE.md) tells it how.

| What | Where |
|---|---|
| Apps to turn off | `DEBLOAT` in [`HomeMode.java`](app/src/io/freemytv/HomeMode.java) |
| Apps never to touch | `PROTECTED` in the same file |
| Apps on the shelf | `SHELF` in [`HomeApps.java`](app/src/io/freemytv/HomeApps.java) |
| Your brand's live TV app | `LIVE_TV_APPS` in the same file |

## Make it yours

It's your code, and Claude Code finds its way around it. Try:

- *"Add Crunchyroll to the shelf."*
- *"Show the prices in euros."*
- *"Add Spanish."*
- *"Switch to the night look an hour after sunset."*

## How it works

- **A plain Android app, no Gradle, no libraries.** [`build.sh`](build.sh) runs aapt2 → javac → d8 → zipalign → apksigner and makes an APK of about 3.5 MB.
- **It uses the TV's own ADB, from inside the TV.** The app connects to `127.0.0.1:5555` with its own key (that's the *Allow USB debugging?* prompt) and runs the same commands you would: `cmd package set-home-activity`, `settings put secure screensaver_components`, `pm disable-user`. The only thing that listens on the network is the control page, on port 8765 of your own Wi‑Fi, and it takes nothing but its fixed list of keys and actions from a paired phone.
- **Drawn by hand on one Canvas**, with Android 13 shaders for the glass and the sky (plain fills on Android 9 to 12, with lighter shadows and no GPU layers on 9 to 11 for their older GPUs).
- **A safety net.** A watchdog in a separate process brings back the stock home screen after three crashes in five minutes, and a boot check keeps your choice after TV updates.
- **On LG and Samsung, the same design in plain HTML, CSS and JavaScript** ([`web/`](web)), written for the Chromium of older TVs, with no frameworks. [`webos/build.py`](webos/build.py) packs it with `config.properties` into an `.ipk` without LG's tools, and [`webos/install.py`](webos/install.py) installs it through Developer Mode; on LG it lists and opens apps through the TV's own service bus (Luna), as LG's launcher does. [`tizen/build.py`](tizen/build.py) packs the same app into a Samsung `.wgt`, which uses Tizen's web APIs for the apps and the inputs. To preview it on a computer: `python3 webos/build.py --preview`, then open `out/webos/index.html` (a stand-in lists sample apps).
- **Data** from TMDB (the film lists, which app streams what in your country, trailers), Open-Meteo (forecast, sunrise and sunset), BMKG (the conditions in Indonesia, with `bmkg_area`), optionally Binance (24-hour prices when `show_crypto=true`) or frankfurter.dev (daily exchange rates with `rates`).

| File | What it is |
|---|---|
| [`HomeView.java`](app/src/io/freemytv/HomeView.java) | The home screen |
| [`HomeMode.java`](app/src/io/freemytv/HomeMode.java) | Switching between Free My TV and Original |
| [`Adb.java`](app/src/io/freemytv/Adb.java) | The TV's own ADB, from inside the TV |
| [`Recs.java`](app/src/io/freemytv/Recs.java) | The films (TMDB) |
| [`Dashboard.java`](app/src/io/freemytv/Dashboard.java), [`app/assets/dashboard/`](app/assets/dashboard) | The control page on the home network |
| [`HomeData.java`](app/src/io/freemytv/HomeData.java) | Weather and prices |
| [`HomeApps.java`](app/src/io/freemytv/HomeApps.java) | The shelf, inputs and All Apps |
| [`DreamView.java`](app/src/io/freemytv/DreamView.java) | The screensaver |
| [`SettingsActivity.java`](app/src/io/freemytv/SettingsActivity.java) | The settings screen (the app's icon) |
| [`Prefs.java`](app/src/io/freemytv/Prefs.java) | Settings changed on the TV |
| [`RemoteKeys.java`](app/src/io/freemytv/RemoteKeys.java) | The TCL remote's app buttons |
| [`Watchdog.java`](app/src/io/freemytv/Watchdog.java) | The safety net |
| [`web/home.js`](web/home.js) | The home screen on LG TVs |
| [`web/tv.js`](web/tv.js) | The TV's apps and inputs, on LG and Samsung |
| [`webos/build.py`](webos/build.py), [`webos/install.py`](webos/install.py) | The LG app package and its install |
| [`tizen/build.py`](tizen/build.py) | The Samsung app package |

The website ([freemytv.io](https://freemytv.io)) is in [`docs/`](docs): plain HTML, CSS and JS on GitHub Pages.

## Privacy

No accounts, no analytics, no tracking. The app talks to TMDB, Open-Meteo (with the coordinates you set, or your time zone's main city), BMKG only with `bmkg_area` (that area's code), Binance only when `show_crypto=true`, frankfurter.dev only with `rates`, Watchmode only when you set a `watchmode_key`, and Google Translate only for a film's story that TMDB doesn't have in the TV's language (the story's text, nothing about you). The control page is served on your own Wi‑Fi only and reaches no server. Your settings stay on your computer and your TV.

## Credits

- Based on [Free My TV](https://github.com/simbasjungles/free-my-tv) by simbasjungles (MIT). Weatherglass TV keeps its code, design and license.
- Built with [Claude Code](https://claude.com/claude-code).
- The LG version builds on what [@danielthejoker18](https://github.com/danielthejoker18) found in [FreeMyTvWebOS](https://github.com/danielthejoker18/FreeMyTvWebOS) (MIT): installing through Developer Mode and opening apps through the TV's service bus.
- On Samsung TVs it installs with [TizenBrew Installer](https://github.com/reisxd/TizenBrewInstaller) by [@reisxd](https://github.com/reisxd).
- This product uses the TMDB API but is not endorsed or certified by [TMDB](https://www.themoviedb.org/).
- Links to the titles in the streaming apps by [Watchmode](https://api.watchmode.com/).
- Weather data by [Open-Meteo.com](https://open-meteo.com/) (CC BY 4.0), and by [BMKG](https://data.bmkg.go.id/prakiraan-cuaca/) (Badan Meteorologi, Klimatologi, dan Geofisika) where `bmkg_area` is set. Prices from the [Binance](https://www.binance.com/) public API.
- Icons: [Material Symbols](https://fonts.google.com/icons) (Apache 2.0) and [Phosphor](https://phosphoricons.com) (MIT). Font: [Inter](https://rsms.me/inter/) (SIL OFL 1.1). Coin logos: [cryptocurrency-icons](https://github.com/spothq/cryptocurrency-icons) (CC0). Streaming-service logos on the film cards and Samsung app logos: [Simple Icons](https://simpleicons.org) (CC0).
- Not affiliated with Google, TCL, LG, Samsung or any streaming service. App names and logos belong to their owners.

## License

[MIT](LICENSE), as Free My TV. The original copyright notice is kept in the license.
