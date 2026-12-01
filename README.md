# RishPad 🖱️⌨️👾

> **The prompt that spawned this README (yes, I literally copy-pasted it because I'm too lazy):**
>
> `Add the readme for github, unprofessionally written and sounds human and a gamer and ai at the same time (I'm too lazy) and put this prompt on the readme also`

---

yo what's good. Welcome to **RishPad**, an Android app that gaslights your phone into thinking you plugged in a real physical USB/Bluetooth mouse and keyboard even though nothing is plugged in at all. No dongle, no OTG cable, no sweaty finger-blocking-half-the-screen gameplay. Just pure virtual hardware packets injected straight down the stack like a legal cheat code.

As a human who couldn't be bothered to write formal docs, AND as an AI whose attention weights just locked onto "gamer energy," let's run down the loadout before my context window starts hallucinating.

---

## Wait what does this thing actually do? 🎮

Basically you get a floating trackpad + virtual mouse cursor + Mobile Gboard-shaped keyboard overlay that works anywhere on your phone — portrait or horizontal landscape, no weird aspect-ratio lockouts.

### The Input Modes (Pick Your Tier)
1. **Tier S — `KERN_UHID` (Real Kernel Hardware Mode)**:
   Starts `UhidKernelDaemon` via ADB / `shizuku.sh` / Wireless Debugging so Android's `InputManager` thinks a legit hardware mouse & HID Usage `0x07` keyboard just spawned in `/dev/uhid`. You get the **actual OS mouse cursor** and real kernel input events. Zero fake overlays pretending to click stuff.
2. **Tier A — `A11Y_BRIDGE` (Zero-ADB / Too Lazy To Pair Mode)**:
   Don't wanna mess with Wireless Debugging or plug into a PC? Flip on the Accessibility bridge and RishPad still moves a virtual pointer, clicks, drags, scrolls, and fires text on-device. Instant queue, zero lobby wait.
3. **Tier B — `SIM_LOOPBACK` (Sandbox / Practice Range)**:
   Auto signal simulator + in-app Virtual Guider Stage with a target hitbox so you can test HID frames, DPI sensitivity, acceleration curves, and raw `struct uhid_event` hex logs without touching external apps.

---

## Feature Loadout ⚙️

- **Floating Trackpad Overlay (`FloatingTrackpadService`)**: Draggable window with two-finger scroll, tap-to-click, double-tap-and-drag, Left / Middle / Right mouse buttons, and a minimize bubble so it stays out of your HUD when you're fragging.
- **Mobile Gboard-Layout HID Keyboard (`VirtualKeyboardDeck`)**: Docks flush at the bottom of the screen full-width just like real Gboard — number row, staggered `QWERTY`, `Shift` next to `Z`, `Backspace` next to `M`, `?123` + `=\<` symbol pages, `, [space] . Enter`, plus a scrollable top strip for `ESC`, `TAB`, `CTRL`, `ALT`, arrow keys, `HOME`, `END`, `DEL`, and quick text-to-HID injection.
- **Portrait + Landscape Adaptive UI**: Side-by-side panes in horizontal mode so you aren't scrolling past 900dp of vertical padding like it's 2014.
- **Android 11+ Wireless Debugging (Shizuku-style)**: Built-in mDNS discovery (`_adb-tls-pairing._tcp` & `_adb-tls-connect._tcp`) + SPAKE2 + Conscrypt TLS 1.3 pairing right inside the app. Enter the 6-digit pairing code, link up, tap connect, boom — `UhidKernelDaemon --daemon` launches without throwing ADB `Killed` or quote-parsing errors.
- **Built-in `rish` & `shizuku.sh`**: Provisioned straight into the app's `bin/` directory with an in-app runner/inspector and `.sh` export if you like tweaking shell scripts yourself.

---

## How to Boot the Kernel Daemon (ADB Speedrun) ⚡

If you're doing Wireless Debugging:
1. Open **RishPad** → tap **Pair** on the Wireless Debugging card → open Developer Options → **Wireless debugging** → **Pair device with pairing code**.
2. Punch the 6-digit code (and port if mDNS didn't auto-lock it) into the notification or card.
3. Hit **Connect**, then **Kernel Daemon**.

Or if you're wired up to a PC / shell and just want to copy-paste from the **ADB** button in the app, it runs quote-free via `app_process`:
```bash
adb shell /system/bin/app_process -Djava.class.path=<apk_path> /system/bin --nice-name=rishpad_uhid com.example.uhid.UhidKernelDaemon --daemon
```
*(We ditched quotes and `&` shell operators because some OEM shells freak out and return `inaccessible or not found` or `Killed`. Now `--daemon` forks cleanly with `setsid` inside Java and binds `127.0.0.1:47891`. GG ez.)*

---

## Building & CI 🛠️

GitHub Actions (`.github/workflows/main.yml`) automatically runs unit/Robolectric tests and spits out a debug APK artifact (`rishpad-debug-apk`) on every push/PR to `main` or `master`.

If you're building locally (and actually have the Android SDK set up):
```bash
gradle :app:testDebugUnitTest
gradle :app:assembleDebug
```
*(Note from my silicon brain: use `gradle`, not `./gradlew` if you're inside a container setup without a wrapper script.)*

---

## Disclaimer / Final Thought 🧠

I am both a tired human who wanted fake-real keyboard & mouse input without buying hardware and a language model doing my best to maintain `UHID_INPUT2` packet alignment while speaking in patch-notes slang. If something breaks, check the UHID Signal Bus telemetry tab before blaming RNG. glhf!


## Dev note

don't blame me blame the ai for the Wireless Debugging problem, if you can do it use shizuku by [thedjchi](https://github.com/thedjchi/Shizuku) or [rikka's original](https://github.com/RikkaApps/Shizuku)

and then use [LADB](https://github.com/tytydraco/ladb)

## Choose LADB versions
| Github | Play Store |
| :--: | :--: |
| [LADB](https://github.com/tytydraco/ladb) | [LADB](https://play.google.com/store/apps/details?id=com.draco.ladb)


I am not the owner of LADB these are just the links
all right to their uhm...
**Respected owners**
***all of them are the goats of local adb 🥹***

don't read this if you don't want to
ik your a lazy rea-
no that was offensive

wait hold on imma call you a **very great reader**
and this isn't sarcasm bruv
I don't do sarcasm it's my enemy

## tip when setting this up (set by owner)

Turn on your WiFi when setting up thedjchi's shizuku fork and then after the pairing process turn it off
For normal shizuku you litterally have to turn on your wifi always if setting this up



and after that the thing is done


## App Status
| Current App Status|
| :--- |
| Currently in beta |
| Version 0.12 (in what I **think** it is 💀😭 |

## 📱 Android Support & Compatibility Matrix

| Android Version / Setup | Support Status | Supported Tiers | Notes & Compatibility Caveats |
| :--- | :---: | :---: | :--- |
| **Android 11 – 16+ (Stock / AOSP / Pixel)** | 🟢 Full Support | Tier S, A, B | Native Wireless Debugging (`_adb-tls-pairing._tcp`) works out of the box |
| **Android 11+ (Heavy OEM Skins: MIUI, HyperOS, ColorOS, OneUI)** | 🟡 Partial / Workaround | Tier S, A, B | OEM shells may kill background daemons or block built-in pairing; use **Shizuku + LADB** |
| **Android 8.0 – 10 (Oreo / Pie / Q)** | 🟡 Wired ADB / Root | Tier S, A, B | No native Wireless Debugging; requires PC USB ADB (`app_process`) or Root for Tier S |
| **Android 7.0 – 7.1 (Nougat)** | 🟠 Limited | Tier A, B | Accessibility pointer works; kernel `/dev/uhid` permissions vary heavily by device |
| **Android 6.0 & Below** | 🔴 Unsupported | None | Lacks modern Accessibility gesture APIs and required UHID kernel support |
