# 368D

Wireless Android Auto on the Zontes 368 TFT, with dashboard designs you can change.

368D is a modified version of [RideScreen AA](https://github.com/mgb1982/ridescreen-aa) v3.1 by mgb1982, itself a
fork of [OpenCfMoto](https://github.com/zanderp/open-cfmoto) by Alexandru (zanderp). Modified December 2026.
Not affiliated with Zontes, Google or either project.

## What this version changes

- Four designs for the 368's 1024x425 panel (`dashpacks368/build.py`): Tour, Sport, Twin and a Screen test.
- On first start, Tour is chosen and opens when the bike connects.
- **My 368D screen**: make your own dash screen in the app: layout, photo, logo, colour and what each box shows.
- Its own name (368D), icon and app ID, so it installs next to RideScreen AA.
- No update check, statistics, live sharing or group rides: those use the original project's servers.
- The Wear OS app is not built.

## Build

- GitHub: push to `main`, open **Actions > Build Dash368 APK**, download **Dash368-APK**.
- Android Studio: open the folder and run `./gradlew :app:assembleGithubRelease`.

## Licence

AGPL-3.0-or-later (see `LICENSE` and `NOTICE`). If you give the APK to anyone, give them this source too.
