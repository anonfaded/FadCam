# FadCam Design System

This document describes the implemented FadCam visual system: the theme registry, semantic
colour roles, Material 3 integration, component rules, navigation invariants, Home camera
surface rules, customization ownership, and the procedure for adding a theme or component.

It reflects the current native Android Java/XML implementation.

## 1. Principles

1. Surfaces establish hierarchy before borders or shadows.
2. Theme accents mark selection and emphasis; they do not flood every card. Headers use a
   distinct themed layer and the app's inverse-corner carve-out, not a saturated accent bar.
3. Functional states (recording, success, warning, error) keep their meaning in every theme.
4. Black camera and media canvases are functional surfaces, not theme backgrounds.
5. User customizations override theme defaults; applying a theme never rewrites unrelated
   preferences.
6. Artwork keeps its intrinsic colours and is not blanket-tinted.
7. Every ordinary UI colour has a semantic owner.
8. New themes and components should not require edits across fragments and adapters.

## 2. Canonical theme registry

The registry lives at
[`app/src/main/java/com/fadcam/theme/FadCamTheme.java`](../../app/src/main/java/com/fadcam/theme/FadCamTheme.java)
and
[`FadCamThemeRegistry.java`](../../app/src/main/java/com/fadcam/theme/FadCamThemeRegistry.java).

| Stable ID | Display / persisted name | Style | Light | AMOLED |
|---|---|---|---|---|
| `crimson_bloom` | Crimson Bloom | `Theme.FadCam.Red` | No | No |
| `midnight_dusk` | Midnight Dusk | `Theme.FadCam.MidnightDusk` | No | No |
| `faded_night` | Faded Night | `Theme.FadCam.Amoled` | No | Yes |
| `premium_gold` | Premium Gold | `Theme.FadCam.Gold` | No | No |
| `silent_forest` | Silent Forest | `Theme.FadCam.SilentForest` | No | No |
| `shadow_alloy` | Shadow Alloy | `Theme.FadCam.ShadowAlloy` | No | No |
| `pookie_pink` | Pookie Pink | `Theme.FadCam.PookiePink` | No | No |
| `snow_veil` | Snow Veil | `Theme.FadCam.SnowVeil` | Yes | No |

The existing `app_theme` preference intentionally keeps the historical display-name format for
backup and downgrade compatibility. The registry normalizes aliases (including `AMOLED`,
`Amoled`, `amoled`) and corrupt values. Unknown values recover to Crimson Bloom. New code must
compare semantic properties (`themeId`, `isLightTheme`, `isAmoledTheme`) rather than display
strings.

All activities apply the theme through `FadCamThemeRegistry.apply(this)` before
`super.onCreate`/`setContentView`. There are no independent eight-theme switch statements in
activities.

## 3. Palette sources

Raw per-theme values live only in
[`app/src/main/res/values/colors_semantic.xml`](../../app/src/main/res/values/colors_semantic.xml).
Theme styles map them to semantic attributes and Material roles.

### 3.1 Core surfaces

| Theme | Background | Surface | Elevated | Recessed |
|---|---|---|---|---|
| Crimson Bloom | `#141112` | `#1E191B` | `#2A2124` | `#100D0E` |
| Midnight Dusk | `#141219` | `#1F1B29` | `#2B2538` | `#100E15` |
| Faded Night | `#000000` | `#101010` | `#1D1D1D` | `#070707` |
| Premium Gold | `#171410` | `#221E18` | `#2E2820` | `#110F0C` |
| Silent Forest | `#0A1A17` | `#102723` | `#1A3A33` | `#071310` |
| Shadow Alloy | `#1A1B1D` | `#232529` | `#2B2D30` | `#151618` |
| Pookie Pink | `#191317` | `#241C23` | `#31252F` | `#130F12` |
| Snow Veil | `#F1F7FC` | `#FAFEFF` | `#FFFFFF` | `#DFEDF8` |

### 3.2 Accent and foregrounds

| Theme | Accent | Accent foreground | On accent | Selected surface | Primary | Secondary | Tertiary |
|---|---|---|---|---|---|---|---|
| Crimson Bloom | `#EF4444` | `#FF8A8A` | `#140F10` | `#3A2529` | `#F4F4F6` | `#B0B4BC` | `#9298A1` |
| Midnight Dusk | `#B39DDB` | `#CBB8F0` | `#17121F` | `#332A47` | `#F0EDF7` | `#B8B1C8` | `#A29AB1` |
| Faded Night | `#C4C4C4` | `#E0E0E0` | `#111111` | `#2A2A2A` | `#F5F5F5` | `#B0B0B0` | `#929292` |
| Premium Gold | `#E3B960` | `#F2D18C` | `#1A150D` | `#3A2F1F` | `#F5F0E6` | `#B8AFA0` | `#A99E8C` |
| Silent Forest | `#26A69A` | `#4DB6AC` | `#00110D` | `#1B463E` | `#FFFFFF` | `#80CBC4` | `#7FC9C1` |
| Shadow Alloy | `#A5A9AB` | `#D1D9E6` | `#000000` | `#33363A` | `#FFFFFF` | `#B8C0C4` | `#9A9EA2` |
| Pookie Pink | `#E6A0BC` | `#F2B8D0` | `#24131D` | `#44303F` | `#F6EDF2` | `#C0AFBC` | `#AE9AA9` |
| Snow Veil | `#176C9E` | `#0F4C73` | `#FFFFFF` | `#D2E7F6` | `#10283B` | `#3B5C74` | `#425F78` |

Borders, dividers, interactive outlines, disabled foregrounds, ambient moon/star/sleep colours
and all remaining raw values are in `colors_semantic.xml`.

### 3.3 Functional colours

Functional colours are theme-independent.

| Role | Dark themes | Snow Veil | Filled action |
|---|---|---|---|
| Recording / live / destructive | `#F87171` | `#B91C1C` | Stop `#FF3B30` / white |
| Success / connected | `#4ADE80` | `#15803D` | Start/Resume `#00C853` / white |
| Warning / torch active | `#FBBF24` | `#92400E` | Pause `#FF9500` / white |
| Information | `#60A5FA` | `#1D4ED8` | — |
| Paused | `#F59E0B` | `#B45309` | — |

Status containers use `fadStatus*Surface`; they are not used to fill whole dashboard sections.

## 4. Semantic attributes

The attributes are declared in
[`attrs.xml`](../../app/src/main/res/values/attrs.xml). All themes and the Base fallback must
define every role.

| Attribute | Purpose |
|---|---|
| `fadBackground` | App/page/idle Home background |
| `fadSurface` | Cards, dialogs, sheets, grouped containers |
| `fadSurfaceElevated` | Secondary buttons, popovers, elevated cards |
| `fadSurfaceRecessed` | Inputs, segmented tracks, recessed controls |
| `fadSurfaceSelected` | Neutral selected rows/cells |
| `fadForegroundPrimary` | Titles, values, important content |
| `fadForegroundSecondary` | Descriptions, metadata, chevrons, ordinary icons |
| `fadForegroundTertiary` | Low-priority supporting information |
| `fadForegroundDisabled` | Genuinely disabled content only |
| `fadBorder` | Decorative card outline |
| `fadDivider` | Row and section separators |
| `fadOutline` | Meaningful interactive boundary |
| `fadAccent` | Accent fill |
| `fadAccentForeground` | Accent text/icons on ordinary surfaces |
| `fadOnAccent` | Content on a filled accent surface |
| `fadHeader` | Solid themed header layer; fills the content-top corner mask |
| `fadDialog`, `fadSheet`, `fadInput` | Dialog, sheet and input surfaces |
| `fadNavigationFoundation` | Always `#000000` |
| `fadNavigationForeground` / `fadNavigationInactive` | White / `#808080` |
| `fadPressedOverlay`, `fadFocus`, `fadScrim` | Interaction and modal states |
| `fadCameraCanvas`, `fadMediaCanvas` | Always black functional canvases |
| `fadOnMedia`, `fadOnMediaSecondary`, `fadOnMediaDisabled` | Content over media |
| `fadMediaPlate`, `fadMediaPlateBorder` | Control plates over media |
| `fadStatus*` | Functional foregrounds and containers |
| `fadClockBackground` / `fadClockForeground` | Clock theme defaults; selected surface + accent |
| `fadAvatarMoon` / `fadAvatarStars` / `fadAvatarSleepText` | Home sleeping ambience |
| `fadIsLightTheme` / `fadIsAmoledTheme` | Explicit capabilities |

### 4.1 Legacy attributes

Existing layouts still consume legacy attributes. They are mapped once per theme:

| Legacy | New role |
|---|---|
| `colorTopBar` | Header layer |
| `colorBottomNav` | Black navigation foundation |
| `colorHeading` | Primary foreground |
| `colorButton` | Accent fill |
| `colorToggle` | Accent fill |
| `colorDialog` | Surface |
| `colorStatusBar` | Header layer |
| `sectionHeaderColor` | Secondary foreground |
| `homeRailCardSurface` | Surface |
| `homeRailCardBorder` | Border |
| `homeRailTileSurface` | Elevated surface |
| `homeRailSegmentedSurface` | Recessed surface |
| `homeRailSegmentActive` | Accent |
| `homeRailSegmentActiveText` | On accent |
| `homeRailTextPrimary` | Primary foreground |
| `homeRailTextSecondary` | Secondary foreground |
| `homeRailAccent` | Accent foreground |
| Picker gradient roles | Header → surface → selected-surface sheet gradient |

## 5. Material 3 integration

Each user theme declares the complete set of roles actually supported by Material 1.14:
primary/secondary/tertiary and containers; surface, on-surface, variants and container levels
0–5; outline/outline-variant; error/on-error/containers; inverse roles; fixed roles; control
normal/activated/highlight; Android text/background roles; and explicit light/dark/window
behaviour. `elevationOverlayEnabled` is false so tonal elevation cannot shift the palette.

Both `Base.Theme.FadCam` and all eight themes are explicit dark or light parents. The old
`values-night/themes.xml` Base override was removed; Snow Veil stays light under Android dark
mode, and dark themes stay dark under Android light mode.

`colorSurfaceTint` is not a Material 1.14 theme attribute; surface tinting is disabled through
`elevationOverlayEnabled=false` instead.

## 6. Theme resolution rules

- `FadCamThemeRegistry.apply(activity)` reads/normalizes `app_theme`, sets the style, and is
  called before view creation.
- Runtime surfaces use the themed activity context. Dialogs/sheets created outside that tree
  use `CustomBottomSheetDialogTheme`, `ThemeOverlay.FadCam.Dialog`, or
  `FadCamThemeRegistry.themedContext(...)`.
- Custom views that need a raw value call `FadCamThemeRegistry.color(context, attr)`. A missing
  required role throws during development rather than silently substituting a random colour.
- Crimson Bloom is the intentional recovery theme for invalid persisted theme data.
- Stored theme names are normalized through aliases; backup import does the same.
- Clock mode/theme migration preserves ambiguous legacy custom colours as explicit custom
  choices. The user can explicitly choose **Follow theme**.

## 7. Component rules

### Cards
- Ordinary card: `fadSurfaceElevated` or `fadSurface`, 12–16dp radius, 0 elevation, optional
  1dp `fadBorder`.
- Instrument card: `fadSurfaceElevated`, 10–12dp radius, compact 8–12dp internal spacing.
- Grouped settings: one elevated surface with the shared 24dp radius, containing square
  `fadSurface` rows and inset `fadDivider` separators. The group card is clipped to its own
  outline; rows have no corner radius, so their corners cannot expose the parent surface as
  stray "satellite" wedges. Row backgrounds carry the ripple; the group card carries the
  border.
- Media cards: black canvas nested inside a themed host; on-media controls.

### Shape
- Ordinary cards, group cards, sheet tops and the content-top mask use the shared
  `@dimen/fad_corner_radius` (24dp). Small controls (tiles, chips, buttons) keep their own
  scale-appropriate radius; large surfaces share one smoothness.

### Headers
- Header surface: a solid `fadHeader` rectangle (`header_bar_solid_bg`).
- Content top: `HeaderContentMask` adds a non-interactive overlay in the root's
  `ViewGroupOverlay` immediately below the header. The overlay paints the two corner wedges
  in `fadHeader`, leaving the content's quarter-circle top corners visible. This is the
  reference-app construction: the content rounds down/out and the header colour fills the
  inverse corners behind it. The mask follows the header on layout changes, so expanded
  headers and banner notices keep the same edge.
- All fragment headers use `header_bar_solid_bg`; `MainActivity` installs the content mask
  when it applies the status-bar band, so tab screens and subpages share one rule.
- Header artwork keeps its intrinsic colours. There is no theme-dependent wordmark tint or
  white-detail substitute.
- Status-bar scrims follow the header role so the band and header read as one carved surface.

### Buttons
- Primary: `fadAccent` + `fadOnAccent`, 10–12dp radius.
- Secondary: `fadSurfaceElevated` + primary foreground, optional border.
- Tertiary: transparent/semantic surface + accent or secondary foreground.
- Destructive: error foreground/surface.
- Recording actions use the independent functional colours in §3.3.
- Pro actions use the scoped Pro palette, never the global accent.

### Dialogs and sheets
- Surface: a `pickerGradientStart` → `pickerGradientMid` → `pickerGradientEnd` gradient.
  Every theme ramps from its ocean/accent-tinted gradient top down to pitch black at the
  bottom; header and on-gradient text/icons use `fadOnMedia` and `fadOnMediaSecondary`.
  Sidebars follow the same rule for dark themes; Snow Veil is the light theme exception and
  ramps from ocean blue down to white (`#FFFFFF`) for both sidebars and bottom sheets.
- Scrim: `#80000000`.
- Title primary, body secondary, actions semantic.
- Menu: elevated surface, primary text, secondary icons, error destructive action.
- No dialog inherits the Material lavender baseline.

### Inputs and selection
- Input: recessed surface, secondary placeholder, focus accent outline.
- Switch: accent track, on-accent thumb when checked; elevated/outline off state.
- Checkbox/radio: accent selected fill and on-accent glyph.
- Filter chip: selected accent/on-accent or selected surface; unselected elevated/secondary.
- Press: white 6% on dark, black 6% on light; filled buttons use on-accent contrast.

### Notices and badges
- Use status surfaces and foregrounds.
- Ordinary NEW badges use the theme accent. Pro gold is reserved for Pro/entitled or established
  gold-branded content.
- MENU/status badges remain semantically named; recording indicators stay functional red.

## 8. Typography, spacing and shape

- Ubuntu remains the ordinary FadCam family, with a script-appropriate system fallback.
- Doto/monospace instrument and terminal styles, Pro/dossier styles and Faditor/Motion Lab
  identities remain scoped.
- Baseline scale: 20–24sp screen titles; 16–18sp major section titles; 14–16sp settings rows;
  14sp body; 12–13sp descriptions; 11–12sp metadata; 10–11sp compact instrument labels.
- Spacing: 4 / 8 / 12 / 16 / 20–24 / 32dp.
- Radii: 6–8 small control, 10–12 instrument/button, 12–16 card, 16 grouped list, 20 featured,
  20–24 sheet, 32 main content bottom corners.
- Compact-phone dimensions provide 46dp recording-control buttons (`sw320dp`), up from
  the old 38dp base sizing, with wider Start/Stop targets.

## 9. Navigation invariants

The navigation is a product invariant across all themes:

- Foundation: `#000000`; no theme-tinted dock.
- Content host bottom corners: 32dp.
- Navigation height: 56dp, full width, zero margins/elevation/radius.
- Selected label: `#FFFFFF`; inactive visible label: `#808080`; labels selected-only.
- Press feedback: `#0FFFFFFF`; no selection pill/indicator/glow.
- Existing full-colour artwork is preserved at full opacity and is not tinted.
- Home icon picker remains.
- Full destinations: Home, Records, Remote, Faditor Mini, Settings, Lab.
- Lite destinations: Records, Home, Settings.
- Landscape uses the leading-edge rail with the same black foundation and selected-only labels;
  the content host uses square corners on the rail edge.
- Content host background follows the chosen theme; camera/media canvases nested inside remain
  black.

The content host uses `BottomRoundedFrameLayout`, which clips with a bottom-corner path on API
24+, avoiding the API 30-only `Outline.setPath`.

## 10. Home idle, preview and avatar

| Surface | Background |
|---|---|
| Idle Home / sleeping avatar / preview disabled | `fadBackground` |
| Preview loading where actual camera canvas is needed | `fadCameraCanvas` (`#000000`) |
| Live camera frames | Actual frames / black canvas |
| Video and image media | `fadMediaCanvas` (`#000000`) |
| Fullscreen camera canvas | `#000000` |
| Faded Night idle | `#000000` (intentional) |

The TextureView is transparent; a separate black `camera_canvas` sits behind it and is visible
only when the preview is live. This separates the themed idle presentation from the functional
camera canvas without touching the capture pipeline.

Avatar artwork, eye colours, wake/sleep/blink animations, moon, stars, zZz and header-avatar mode
are preserved. Theme-specific ambient tokens control moon/stars/sleep text. Snow Veil uses light
ambient tones and dark supporting text; dark themes keep the graphite avatar with subtle
ambience. The selected eye colour is never overwritten by the theme accent.

Quick actions use the elevated themed plate while idle, and switch to the on-media plate
(`#CC17191C`, `#40FFFFFF` border, white/secondary on-media text) when actual camera frames are
behind them.

## 11. Scoped module identities

These intentionally do not use the ordinary global palette:

- **Pro**: `#101112` background, `#1B1C1E` surface, `#1E1F22` elevated, gold `#E8C77B`,
  champagne `#C6A66A`, text `#F5F2EA` / `#B8B7B2`, on-gold `#18150F`.
- **Onboarding / What's New**: charcoal, champagne, mascot, dossier and cinematic scenes.
- **Faditor editor workspace**: dark creative canvas and champagne controls. The Faditor Mini
  outer tab shell/header/cards follow the global theme; the gold action remains scoped.
- **Lab / Forensics**: evidence board, dossier paper, torn edges, olive/champagne/red
  classification. Outer header/navigation follow the theme; the board remains dark.
- **Motion Lab**: terminal green `#7CFF8A`, lime `#B2FF59`, cyan `#67E8F9`, amber `#FBBF24`,
  red `#F87171` on the fixed dark monitor surface. Surrounding settings/header follow the theme.
- **Remote**: server-room artwork remains dark; ordinary dashboard surfaces follow the theme;
  status colours retain connected/error semantics.
- **Launcher icons, widgets, shortcuts**: independent; not forced into the in-app palette.
- **FadRec annotation/floating controls**: fixed dark creative overlay with its existing
  functional annotation colours.
- **Camera/media canvases**: black by function.

Brand red `#E43C3C` is the stable product mark, independent of the selected theme accent.

## 12. User customization ownership

Preserved and owned as explicit overrides:

- Theme, app icon, splash, header logo, avatar eye colour.
- Home icon and quick-action order.
- Tab transition speed.
- Clock display, hour format, Arabic calendar format, colour.
- Time-left colour.
- Elapsed timer compact/digital, alignment, size, font, flag, black/white/transparent.
- Storage indicator style and total visibility.
- Sidebar mini-app order/count, shortcuts, widgets.
- Language/RTL.

Clock model:

1. `clock_card_color_mode` is `theme` or `custom`.
2. Legacy stored clock colours without a mode are preserved as `custom`.
3. Theme mode resolves `fadClockBackground`/`fadClockForeground`.
4. Custom mode keeps the exact chosen background and picks readable foreground by relative
   luminance contrast.
5. The colour picker exposes **Follow theme**.

Time-left uses the same principle: absence of a stored custom colour means follow theme; an
explicit selection is preserved; the picker offers **Follow theme** and removes the override.

Theme application must not rewrite unrelated preferences.

## 13. Accessibility and contrast

Automated tests verify:

- Eight unique themes and aliases.
- Every required semantic role in every theme.
- Black navigation/camera/media invariants.
- Light/AMOLED classification.
- Primary/secondary/accent foreground contrast on background, surface and elevated surface,
  plus on-accent contrast.

Targets: 4.5:1 normal text, 3:1 large text and meaningful UI. Custom colours are preserved; date
text on a custom clock background falls back to the full readable foreground when a decorative
alpha would drop below 4.5:1.

State is never conveyed by colour alone: labels, icons, checkmarks, ON/OFF text and existing
accessibility descriptions remain. Compact controls use expanded parent hit areas/48dp targets
where practical.

## 14. Performance

- Theme tokens are XML resources; Java resolves only at setup/state changes.
- `FadCamThemeRegistry` caches no per-frame work.
- Quick-action plate changes happen on preview state changes, not per frame.
- `BottomRoundedFrameLayout` uses one reusable Path/RectF and clips once per draw.
- Camera preview and recording pipelines were not modified.
- Theme switching still uses safe activity recreation. Recording services remain independent.
- No blur, recycled-bitmap, or continuous decorative animations were added.

## 15. Verification

- `FadCamThemeRegistryTest` verifies the eight unique themes, aliases, required semantic roles,
  black navigation/camera/media invariants, light/AMOLED classification and foreground contrast.
- The full `:app:testDefaultDebugUnitTest` suite covers the theme registry and related UI tests.
- Visual checks are performed on the emulator and physical devices. Screenshots are not
  committed to this repository.

## 16. Add a ninth theme

1. Add the raw palette to `colors_semantic.xml` using a new prefix.
2. Add a `FadCamTheme` enum constant with stable ID, display name, style resource, light/AMOLED
   flags and a static preview drawable.
3. Add the theme style in `themes.xml`, copying the full semantic + Material role set.
4. Add the display name string if it will be localized; otherwise use the brand name.
5. Add `theme_preview_<id>.xml` swatches.
6. Add a registry unit test row and run `FadCamThemeRegistryTest`.
7. Add the theme to the visual verification notes and verify contrast.
8. Do not edit fragments/adapters: they consume roles, not theme names.

## 17. Add a component

1. Choose semantic roles from §4. Never use raw hex in ordinary layouts.
2. Use `fadBackground` for page surfaces, `fadSurface` for cards, `fadSurfaceElevated` for
   secondary controls and `fadSurfaceRecessed` for inputs/tracks.
3. Use `fadAccentForeground` for fine accent text/icons; `fadAccent` + `fadOnAccent` only for
   filled controls.
4. Use `fadBorder` for decoration and `fadOutline` when the boundary is functional.
5. Use `fadDivider` for separators and `fadForegroundDisabled` only for disabled content.
6. For camera/media overlays use the `fadOnMedia*`/`fadMediaPlate*` roles.
7. Add a scoped palette only for a real module identity or intrinsic artwork, and document it in
   this file.
8. Verify Snow Veil, Faded Night and a tinted dark theme; run the theme tests.
9. Do not add theme-name branches for ordinary colour selection.

## 18. Known limitations

- Static source audit and automated tests cannot prove visual correctness for every locale,
  font scale and OEM inset implementation. Visual checks are performed on device rather than
  from checked-in screenshots.
- Tests cannot substitute for a full recording/streaming regression pass on physical hardware.
- Some module-owned creative surfaces (Pro, onboarding, FadRec editor/annotation, Forensics,
  Motion Lab terminal, camera/media canvas) intentionally retain fixed colours.
- Custom clock/time-left colours can be user-chosen with arbitrary contrast. The UI preserves
  the choice; automatic foreground adjustment is applied to clock dates, not to the user's
  selected swatch.
- Theme switching during active recording still relies on the existing activity recreation
  behavior; recording itself is service-owned and must remain uninterrupted.
