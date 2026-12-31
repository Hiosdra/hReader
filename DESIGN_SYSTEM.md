# hReader Visual Design System

Dark theme only. The values live in `presentation/theme/`; when this file and the code disagree, fix one of them in the same change.

## Principles

- A calm editorial look: warm graphite, a sand accent, and muted status colors.
- Article content takes priority over app chrome; each screen has one prominent action.
- Colors have semantic roles. Do not communicate state through color alone.
- Keep the article list flat. Use cards to group settings or related states.
- Use shared Material 3 tokens for spacing, typography, and shapes.

## Colors

Use the role from `MaterialTheme.colorScheme`, never the hex value. `Color.kt` defines the values and `Theme.kt` assigns them.

| Role | Color |
| --- | --- |
| Background | `#181611` |
| Low surface | `#221F19` |
| Group surface | `#2C2722` |
| Raised surface | `#35312A` |
| Primary text | `#E7E4DE` |
| Secondary text | `#CBC5BB` |
| Primary accent | `#E0C295` |
| Secondary accent | `#D4C2AE` |
| Success / warning / error | `#A4D388` / `#E7C358` / `#FFB3A3` |
| Subtle outline | `#4B4640` |

Use the matching `on*` role for text on tinted surfaces. Pair success, warning, and error colors with text or an icon; reserve `error` for actual errors. Credibility ratings take their colors from `LocalCredibilityColors`.

## Icon and promotional images

- The mark is a lowercase "h" drawn like the RSS symbol: a stem, an arch and a dot. The adaptive icon has a separate monochrome layer for themed icons.
- The icon uses the app's own colors: the primary accent `#E0C295` as the background, the app background `#181611` for the mark, and dark sand `#5B4224` for the dot. A dark background disappears on dark wallpapers.
- Images in the README and store listing use a graphite background and an amber accent, with headlines in bold Georgia. The app itself keeps the system font.
- Screenshots show the real app with fictional articles only.

## Typography

Use the system font and Material 3 scale. Use `Bold` sparingly; titles use `Medium` or `SemiBold`.

| Role | Style |
| --- | --- |
| Article title | `headlineSmall`, 24/32 sp, SemiBold |
| View title | `titleLarge`, 22/28 sp, SemiBold; `titleMedium` in the list and reader bars |
| Row or group title | `titleMedium`, 16/24 sp, Medium |
| Small heading | `titleSmall`, 14/20 sp, SemiBold |
| Article body | `bodyLarge`, 16/24 sp |
| Preview and description | `bodyMedium`, 14/20 sp |
| Supporting text | `bodySmall`, 13/18 sp |
| Metadata / secondary label | `labelMedium`, 12/16 sp / `labelSmall`, 11/16 sp |

Article reading preferences remain under the reader's control.

## Spacing and shapes

`HReaderSpacing` provides a 4 dp grid: `space1`–`space6` and `space8` map to 4, 8, 12, 16, 20, 24, and 32 dp. Use 16 dp screen margins and 24 dp between independent sections.

Material 3 corner sizes are 4, 8, 12, 16, and 28 dp. Use full rounding for filters and short status chips. Do not use shadows as default separators or nest cards.

## Components

- **List:** Filters never scroll sideways; they wrap when space runs out, with a round button for leaving a source and a removable search chip first. The mark-read button stays visible while scrolling. Show the unread count beside a single-line title. Retain date headings and subtle dividers.
- **Article row:** Show source and time, a title up to two lines, and a preview up to two lines. Rows have no thumbnail.
- **Related sources:** A chip with a layers icon under the preview, and first among the reader actions, shows how many other sources carry the story. It opens a bottom sheet with source, title, date, and read state; the reader's app-bar menu offers the same.
- **Read state:** Use SemiBold and an accent marker for unread titles; keep read titles legible. The read-state control is a round toggle with its own 48 dp touch target.
- **Reader:** Keep the title and metadata in a compact header; the source is named only in the app bar. AI, source, and original-page actions form one compact group that wraps instead of scrolling sideways, each with its own icon; the original page is an icon-only button. A content warning comes first, and complete articles need no status chip. Put original-page, share, and external-tool actions in the app-bar menu.
- **AI:** Keep summaries collapsed until a result is available. Explain cloud processing and request confirmation before sending article text.
- **Images:** If the lead-image URL already occurs in the article HTML, omit the duplicate header image. App styling must not override source HTML.
- **Settings:** Group related settings in cards. A collapsed group shows a title and a summary of up to two lines; controls share the same surface. Exclusive choices use radio rows; a small "Recommended" badge marks at most one of them, with the measured reason under the group title.
- **Read-aloud:** Show progress as a percentage. Technical units such as chunks or parts never reach the reader.
- **Loading:** Use a quiet skeleton shaped like the content it replaces. Reserve spinners for actions in progress.
- **States and actions:** Distinguish empty results, missing subscriptions, and errors, and provide the relevant next action. Use filled, tonal, and text buttons for primary, secondary, and tertiary actions. Confirm destructive actions when their effects are hard to reverse.

## Sources and wide screens

- `FeedIcon` identifies a source: 18 dp in article rows, 32 dp in subscriptions. It is decorative, so the source name always stands next to it, except in a single-source list, where rows show neither.
- Lists and settings use `ReadableWidth`, which centers content at up to 760 dp like the reader.
- Choice chips are fully rounded everywhere.
- Settings summaries hold one short fact and wrap instead of being cut off.
- Text size changes in a bottom sheet without a scrim, so the article stays visible while it changes.

## Accessibility and motion

- Touch targets are at least 48 × 48 dp. State is not communicated through color alone.
- Primary text has at least 4.5:1 contrast. Action names and status text remain readable with system text scaling.
- Check new layouts at 130% system font scale and on a wide screen.
- Every control has a spoken name and a role.
- `MotionDuration`: 120 ms for exit, 140 ms for quick changes, 240 ms for standard changes, and 320 ms for screens and moving rows. Respect the system's animation scale, including off.
- Take transitions from `Motion` instead of writing new ones: `screen` for navigation, `contentFade` for replaced content, `expand`/`collapse` for panels, `iconSwap` for icons, and `count` for numbers.
- Motion explains a change of state and never delays an action. Do not loop, bounce, or animate content the reader is reading; only loading states may repeat.
