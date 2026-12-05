# FyneTrack Android UI parity fixes

The Android home screen was adjusted against the FyneTrack 2.0.7 iOS source:

- Header and mode selector now share the same grouped vertical structure as the iOS `topBar`.
- Summary typography and spacing were aligned with the iOS `summary` view.
- Quick filter controls use the iOS 36 dp height and horizontal padding.
- The expense list remains a single glass surface; the empty state is no longer wrapped in an extra card and no longer inserts an extra Add button.
- Empty-state icon and copy now follow the iOS empty state, including the filtered-empty case.
- Decorative background blur uses unbounded edges to avoid rectangular clipping artifacts.
- Glass surfaces were retuned to more closely approximate the iOS regular-material gradient and border.

This is a source-level UI revision. It has not been built into an APK in this environment; validate it with Android Studio on the target emulator/device.
