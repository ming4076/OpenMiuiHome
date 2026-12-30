# iOS appearance

Home settings offers `miuix` (the default) and `iOS`. Both builds use the same appearance preference. Glasmio provides glass, controls and navigation on phones and tablets.

This implementation under `theme/ios/` also serves as the reference pattern for integrating optional third-party themes or extensions without altering the default HyperOS launcher architecture (see [AGENTS.md](../AGENTS.md)).

## Build from source

Gradle includes a sibling checkout of `NEORUAA/Glasmio` at `../Glasmio` by default. CI checks out its default branch on each run and installs Android SDK Platform 37.1, Platform 37.2, Build Tools 37.0.0, NDK 27.1.12297006, and CMake 3.22.1. To use a different local checkout, set `glasmio.sourceDir` in `local.properties` or pass the absolute path to Gradle.

```sh
./gradlew -Pglasmio.sourceDir=/path/to/Glasmio \
    :app:testSystemDebugUnitTest :app:compileStandaloneDebugKotlin :app:assembleSystemRelease
```

Record the Glasmio revision when comparing renderings across builds. The explicit `-Pglasmio.source=false` path resolves published packages at `glasmio.version` and requires a release with the APIs used by this repository.

## Layout ownership

`HomeApplication.launcherLayout` selects a projection for supported modes. `HomeState.withIosLayout` restores an existing themed workspace or projects a 4 × 6 phone grid with four Dock slots. Tablets have their own `ios:pad:desktop` and `ios:pad:drawer` workspaces. Rotation maps the 6 × 4 and 4 × 6 grids in both directions. Oversize legacy widgets keep a compatible grid. Stack selection uses the same layout key. `HomeState.primaryLayout` returns the primary workspace for the provider, system preferences and backups.

Use `HomeApplication.layout` when moving icons. Preserve item IDs, container IDs, widget bindings and the other layouts. A canceled drag discards the preview. `IosGeometry` supplies the cell bounds used by the desktop, the folder animator and drop targets.

## Rendering and input

```text
[Personal Assistant] <-> [Home 1] <-> ... <-> [Home N] <-> [App Library]
                              [Search / page dots]
                              [       Dock       ]
```

- `HomeScreen` places the enabled Assistant and App Library on opposite sides of the phone workspace. The Assistant service provides the live leading page and its scroll callbacks. The Dock and page control travel by the same page fraction. The page dots count Home pages only.
- `IosBackdrop` records the wallpaper once. When a filter draws an opaque replacement, both the screen and the glass skip the covered copy. `IosDesktopGlass` applies the shape, optical profile and face treatment. The resting search pill samples local luminance and carries the same ink into Spotlight.
- `IosFolder`, `FolderMotion` and `FolderSlots` share preview placement, folder glass and zoom progress. `WithFolderScene` blends the wallpaper and the moving workspace before applying one lens. The preview maps children by ID, including those on other folder pages.
- `IosSpotlight` tracks the pull, field bounds and keyboard separately. The field uses a 0.8 damping ratio and 0.47 s response. Its bounds and center can pass the target. The hint and editor each keep their own layout size and scale uniformly. Window focus changes reapply the IME adjustment.
- `IosAppLibrary` keeps category cards behind the alphabetical results. Its phone search spring uses a 1.0 damping ratio and 0.4698 s response. The backdrop follows the full transition and the results appear over the final 70% of the range.
- `Interactions` owns the edit hold, second pointer, edge paging and drop. `IosHomeChrome` hides the status bar for editing and keeps the controls in their final positions. The toolbar samples the moving workspace only when its lenses can reach it. The add action uses the host widget picker.
- `IosWidgetStack` tracks the target member by ID. `IosStackEditor` projects the release velocity onto the nearest widget center and animates the glass aperture.
- `IosSettings` shares the default Glasmio toolbar across Home, About and License. The page applies its toolbar insets once. Both layouts expose new app placement and App Library badges. Phones expose the Home search pill. Tablets expose large icons, recent apps and the App Library shortcut in the Dock.

## iPad layout

```text
           [      Spotlight      ]

  [Pinned apps] | [Recent apps] [Library]
                                  |
                      [ Search App Library ]
                      [   ] [   ] [   ] [   ]
```

- `IosPadGeometry` fits pinned apps, recent apps and accessories with one scale. The widget corner radius follows the small widget canvas at every span, including stack editing and window launch. Folders use four columns and four rows.
- `IosSpotlight` sizes its floating panel to the content up to 600 dp. Its opacity layer includes the entire shadow. App Library uses four columns of categories and six columns in an expanded category.
- `IosLibraryMotion` drives the Dock presentation. Each visible category moves between its own stack frame and grid cell. Horizontal travel, depth, icon crossfade, search, background and Dock use separate tracks. A horizontal pan can settle back or redirect the wave. The last page continues to follow the pager.
- The system build can present a floating Dock above another app. `AppDock` and `PadDockWindow` expand the same window for App Library, take keyboard focus and restore the narrow input region on dismissal. SurfaceFlinger supplies the live task blur. Glasmio draws the translucent face and highlights.
- The Dock and final page share category ordering and icon actions. During a presentation only the visible library handles long presses. Its foreground supplies the menu backdrop. `Geometry.mirrorIosBounds` maps start-relative slots to physical screen coordinates for RTL animations.

## Window transitions

`IosUnlockProjection` supplies the icon and Dock tracks for the host user-present callback. `IosGenieModel` and `IosGenieTransition` provide the icon-to-window animation. `SwipeUpTransition` and `OverviewMotion` own the task surfaces and release destination. The hold haptic commits overview on release. `IosDeckScroll` tracks the touched card and preserves the finger offset during a pan.

The launcher and inline switcher share the gesture bar policy. A separate recents activity or an overview dialog applies the policy to its own window. Three-button navigation keeps the system controls.

On phones, tapping empty space moves the deck out as a group. A bottom swipe follows the selected card, separates its neighbors and returns the card to its icon or the upper-third fallback. `PadTaskGrid` arranges tablet tasks in two rows above the floating Dock.

## Reference work

Compare the SpringBoard and SpringBoardHome state changes, spring settings and material recipes with the corresponding Android code. Use a physical iPhone or iPad for the matching visual reference. Capture the same gesture continuously on Android and compare frame timestamps, bounds, opacity and the final handoff. For unlock motion, pull down Notification Center and dismiss it. Use a visible tablet AVD for layout and interaction checks, and collect frame timing and energy estimates on a physical high-refresh-rate Android device separately from video capture.

The JVM checks in `IosThemeTest` and `WorkspaceTest` cover geometry, layout projection, drag state, search, stacks and motion. Device checks cover the IME, window ownership, system widget picker, Assistant service and live task surfaces. Keep recordings, device databases, firmware and analysis output outside the repository.
