# CondiCalc adaptive launcher icon

Copy the `app/src/main/res/` directory contents into your project's matching `app/src/main/res/` directory (merge folders; do not replace unrelated resources).

- API 21-25: legacy density-specific PNG launcher icons.
- API 26-32: adaptive icons (foreground + lavender background).
- API 33+: adaptive icons with monochrome layer for themed icons.

The foreground is a 432x432 px transparent PNG, with artwork kept inside the central adaptive-icon safe area. Background color: `#B78AEF`.

Your existing manifest references are already correct:
`android:icon="@mipmap/ic_launcher"`
`android:roundIcon="@mipmap/ic_launcher_round"`

No Gradle changes are needed. Keep your actual `minSdk = 21`; `targetSdk = 35` is independent.
