<img src="docs/icon.png" width="96" alt="">

# Overall Launcher

A launcher that pops up over all your other apps. Slide your thumb in from the screen edge, slide to a category, slide to an app, and let go to launch it. It works alongside your regular home screen and with any launcher you like; and it's always available: launch another app while you're already in one, without needing to return to the home screen!

Back in the early 2010s, a dev called 5Primes released "ReLaunch", a launcher that worked on these exact same principles: it was quick, snappy, always available, auto-categorized your apps, and made it easy to change those categories. This launcher stopped being upkept and eventually the app was delisted from the Play Store. Despite gradually getting accustomed to popular modern launchers, I wanted it back.

I'm not a coder, so Claude did all the heavy lifting on this: I simply provided the original APK (which was decompiled and analyzed for features and methodology, but none of the original code or art was copied), then prompted my way through several modernizations and improvements. I find this launcher incredibly useful, so I hope some others find it useful as well. There's a ton of customization options already included, and I am open to suggestions for improvements, bugfixes, and new features.


## Install it

1. Download the APK from this project's **Releases** page and open it on your phone.
2. If Android asks, allow your browser or file app to install apps.
3. Open Overall Launcher. The setup walkthrough takes it from there (see [First run](#first-run)).

Needs Android 12 or later. It can't go online: it doesn't ask for internet access.

## Features

### Launcher

- **Two styles:**
  - **Arc** (default): category bubbles curve around the point where your thumb came in. Apps fan out on arcs
    centered on the category you're on.
  - **Classic**: a column of categories on the edge with a grid of apps.
- **Arc shape:** sliders for how round or gentle the curve is and how much space sits between categories. If the
  arc won't fit on a short screen, the spacing tightens itself.
- **Arc layout:** a cap on apps per arc, with apps split evenly across rows (8 apps with a cap of 6 gives 4 + 4).
  Icons are kept on screen. Sticky selection keeps a highlight from flickering between neighbors, and sliding out
  toward a category's apps never switches categories on the way.
- **Edge hotspots** on the left and/or right edge, with adjustable position and width. Each physical screen (say, a
  foldable's cover and inner screens) is recognized by its resolution and keeps its own settings, and either set
  can be copied from the other. Swipes start from the bezel and work alongside gesture navigation.
- **Category title** in big type in the corner away from your thumb. You choose the top or bottom corner, and the
  apps make room for it. The lit app's name, with a small copy of its icon, floats above your thumb (or sits still
  above the icon if you prefer).
- **Animations:** a quick fly-in and fly-out, apps fanning out, and a bounce when a category, app or nav button
  lights up. One switch turns them all off.
- **Nav arc** (optional): Back, Home and Recents as nav-bar-style glyphs on a small arc inside the categories.
  There's a slider for the gap between the nav arc and the categories, and the buttons can be put in any order. The default is Recents on top, Back in the middle and Home at the bottom, so a stray Back swipe lands on Back.
- **Hold to move or hide:** keep your thumb on an app, then drag it onto another category, onto Hide, or onto
  Cancel.

### Categories and apps

- Modern default categories: Messages, Social, Entertainment, Music, Games, Photos, Money, Shopping, Health,
  Travel, Home, Work, Tools and Other.
- Apps are sorted automatically using a list of well-known apps, the category each app declares, and keyword
  matching.
- Settings → **Categories**: rename, add, delete and reorder, with a picker of Material Symbols icons.
- Settings → **Apps**: search, rename, move to another category, hide or unhide.
- Sort alphabetically or by launch count.

### Look and feel

- Icon and bubble sizes, distance from the edge (up to 100 dp in), and app grid width (classic style).
- Accent and text colors, with a full color picker. The accent follows Material You by default.
- Background dimming (amount and color) and background blur.
- Frosted glass panels, drop shadows, and an optional faint frosted hint where the launcher opens.
- App icons in their own shape or as circles. Themed (monochrome) icons are optional, and there's an option to
  re-theme apps that don't ship a themed icon.
- **Google Sans Flex** built in and used by default. It's a variable font, so every weight is drawn exactly.
  You can also pick other fonts and weights for app names and the category title, or import any `.ttf` / `.otf`.

### Behavior and system

- Haptic ticks, touch snap, start on boot, launcher delay, and orientation lock.
- **Two overlay modes:**
  - **Standard** uses "display over other apps".
  - **Accessibility** (advanced) draws the launcher through an accessibility service, so Android's "displaying
    over other apps" notice goes away. The same service runs the nav arc. It doesn't read screen content.
- Settings are split into Basic and Advanced.
- A setup walkthrough on first run (and from **Run setup again**) that explains the two modes and grants the
  right permission.
- Back up and restore everything to a JSON file, plus an optional notification when a new app gets sorted.
- Icons are rendered ahead of time in the background (when the overlay starts, when the screen turns on, after
  installs and after look changes), so the launcher opens instantly even after sitting idle. Icon memory is capped
  by size, and only half of it is given back when the phone is genuinely short of memory.

## First run

The setup walkthrough opens the first time you launch the app. It covers:

1. **Picking a mode.**
   - **Standard** uses "Display over other apps". It's one switch to turn on, but Android shows a "displaying over
     other apps" notice, and Play Protect may flag the app now and then.
   - **Accessibility** uses an accessibility service. There's no notice, and it unlocks the nav arc. If Android
     says the switch is a "Restricted setting" (it does this for apps not installed from the Play Store), open
     App info, tap ⋮, choose **Allow restricted settings**, and try again.
2. **Granting the permission** that mode needs.
3. **Notifications** (optional), for the new-app messages.
4. **Trying it out:** swipe in from the right edge, about halfway down. Adjust where it opens under **Edge hotspots**.

## Build it yourself

Open this folder in Android Studio, let it sync (choose **Use JVM 21** if asked), plug in a phone with USB debugging on, and press Run.

Or from the command line, with a JDK and the Android SDK set up:

```sh
./gradlew assembleDebug
```

The APK lands in `app/build/outputs/apk/debug/app-debug.apk`.

## Code map

| File | What it does |
|---|---|
| `LauncherView.kt` | Gestures, layout (arc and classic), animations and all the drawing for the launcher |
| `OverlayController.kt` | The overlay windows (hosted in bare dialogs for window background blur): edge strip ↔ full screen, gesture exclusion |
| `EdgeService.kt` | Foreground service that hosts the overlay in standard mode |
| `OverallAccessibilityService.kt` | Hosts the overlay in accessibility mode, and presses Back / Home / Recents |
| `AppRepository.kt` | Installed apps, categories, per-app moves/hides/renames, launch counts, icon rendering and cache |
| `Categorizer.kt` | Automatic category guesses |
| `CategoryIcons.kt` | Material Symbols category glyphs |
| `Fonts.kt` | Built-in fonts (including Google Sans Flex at exact weights) and imported fonts |
| `Backup.kt` | JSON backup and restore |
| `BootReceiver.kt` | Start on boot |
| `Prefs.kt` | Settings |
| `ui/` | The Compose settings app (setup walkthrough, pages, color picker, categories and apps editors) |
| `assets/fonts/GoogleSansFlex.ttf` | Google Sans Flex, SIL Open Font License 1.1 |

## Licenses

Overall Launcher is under the [MIT license](LICENSE).

It includes work by others, under their own licenses:

- **Google Sans Flex**, © 2015 The Google Sans Flex Authors, [SIL Open Font License 1.1](https://openfontlicense.org). The full text is in `app/src/main/assets/OFL.txt`.
- **Material Icons** and the **AndroidX** libraries, by Google and the Android Open Source Project, [Apache License 2.0](https://www.apache.org/licenses/LICENSE-2.0).
