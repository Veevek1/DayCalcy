# Changelog

## 3.44.5

### New
- Long-press the app icon for New to-do and New reminder shortcuts.
- Backup: save your reminders, to-dos, saved trackers and history to a file, and restore them later by merging or replacing.

### Improvements
- Deleting a to-do or a reminder now shows Undo (to-dos no longer ask first).
- Widgets show Loading... while they start after an update, instead of a placeholder like "Choose a reminder" or "0 TO-DOS".
- Clearer wording in the year-end and New Year notifications.

### Fixes
- Tracker widgets no longer pick the wrong tracker after restoring a backup on a new phone.
- The year-end notification now shows the year that is ending (2026 on 31 Dec 2026), not the year before it.

## 3.44.4

### Fixes
- The resizable widget can now be made bigger, because launchers like Kvaesitso stopped it from growing enough to show the full information.

## 3.44.3

### Improvements
- Cleaner Saved Tracker and reminder cards.
- Value Tracker: Frequency now sits above Starting value.
- Roomier tap highlights, and arrows and icons that look the same on every phone.
- The To-do widget's empty message is now centered and follows the app's theme.
- System Default on a dark phone now uses Dark. AMOLED is used only if you pick it.
- Reminder forms now tell you when notifications or exact alarms are off.

### Fixes
- The To-do popup now follows your Light, Dark and AMOLED theme.
- Fixed the text cursor staying on screen when setting a reminder in the To-do popup.
- Fixed the "Reminder date" title being hard to read.
- Fixed the back button highlight sitting off-centre on some phones.
- Fixed the Year Progress widget caption using the wrong colour when the app and phone themes differ.

## 3.44.2

### New
- One resizable widget for a reminder or a tracker. Stretch it from 2 to 4 cells wide. Your existing widgets keep working.
- The widget can now be made one row tall.
- Added widget previews.

### Improvements
- Smaller month and day pickers.
- Simplified the Saved Tracker widgets. The small widget shows the name, the value and one progress bar. The large widget adds a slim time bar with the end date.

### Fixes
- Fixed the reminder widget ring starting empty on a newly added widget.

## 3.44.1

### New
- Added a To-do List. Add tasks, tick them off and set reminders for them.
- Added a To-do widget for your home screen that you can resize.
- Reminders can now repeat every day, week or month, or on your own schedule.

## 3.44.0

### New
- Added Saved Trackers to save and manage your calculations.
- Added small and large home-screen widgets for Saved Trackers.

### Improvements
- Improved the appearance and layout of Reminder and Year Progress widgets.
- Improved date and countdown information display.
- And many more changes and improvements!

## 3.43.9

### New
- Added a separate Dark theme with charcoal and dark-gray surfaces alongside Light and AMOLED.

### Improvements
- Improved small-widget reminder titles by placing the first word on line one and the remaining title on line two, with truncation based on the widget text width.
- Updated the large Year Progress widget countdown to spell out “minutes” and place the minutes remaining on a second line.
- Added a small history icon beside Changelog in the About section.
- Updated Bitcoin support wording from “Donate” to “Support.”

## 3.43.8

### Fixes
- Integrated Value Tracker calculations with the existing History section and Calendar history system.

## 3.43.7

### New
- Added Value Tracker to calculate values by adding or subtracting at daily, weekly, monthly, or every-few-days intervals.
- Added optional starting value and unit, date range selection, and Copy/Share results.
- Value Tracker remembers the last-used inputs locally on the device.
- Moved Date Reminder to the end of the main cards and replaced its number with a theme-adaptive reminder icon.

### Improvements
- Reorganized Value Tracker inputs into full-width rows to improve readability and prevent labels from wrapping on narrow screens.
- Simplified Value Tracker labels and added clearer input hints, including a dedicated “Repeat every (days)” field for custom intervals.
- Added a Value Tracker date-range warning when the Target Date is earlier than the Start Date.
- Rounded the Value Tracker frequency dropdown to match the Holiday month picker in Light and Dark themes.
- Improved result wording for every-few-days calculations and omitted zero starting values from the result description.
- Restored each section's scroll position when returning, while freshly opened sections start at the top, including after recreation.
- Optimized monthly Value Tracker occurrence counting for large date ranges.
- Reset now clears the Value Tracker starting value, amount, and custom interval instead of restoring sample values.


## 3.43.6

### UI Improvements
- Matched the home-screen overflow menu background to the main cards and added rounded corners.
- Matched Holiday dropdown backgrounds to the app surfaces and refined their borders for Light and Dark themes.
- Balanced dropdown sizing: a wider month list, a comfortable day-number list, and equal scrollable maximum heights.
- Rounded the Holiday list container without changing its existing colours.

## 3.43.5

### Stability
- Fixed the donation method card background in Light Mode.
- Reduced spacing around the offline privacy message on the home screen.
- Addressed the missing app title in the F-Droid listing.

## 3.43.4

### Reminders
- Fixed yearly reminders and their Done behavior.
- Made reminder types easier to identify.
- Recheck reminder date and time when saving to avoid reminders with no scheduled notification.

### UI Improvements
- Improved the Tools layout on narrow screens and larger font sizes.
- Added a little space before the Tools section and moved the offline message above it.
- Kept the overflow menu compact and on-screen.
- Made the Buy me a coffee card match the GitHub card styling in Light mode.
- Used neutral theme colors for outlined fields, dividers, and selected History filters.
- Improved About section alignment and made version information copyable.

### Calculators
- Calculator inputs and results are now remembered locally between visits.
- Opening a History calculation no longer overwrites the calculator's separately saved inputs.
- Fixed History duplicate prevention after clearing History.


## 3.43.3

### UI
- Improved the layout for small, normal, large, and extra-large display and font sizes.
- Fixed pressed card effects so they stay inside rounded corners.
- Updated the About dialog layout for different screen sizes.
- Made the GitHub card consistent between Light and Dark mode and renamed it to Star on GitHub.
- Kept Privacy Policy clickable without the underline.

## 3.43.2

### Fixes
- Calculator inputs and the open screen are now kept when you rotate the phone or switch apps.
- Reminder and widget settings are handled more reliably after restoring from a backup.
- Widget countdown refresh is lighter on battery.
- Cards in the About section are now easier to see in dark mode.

### Icon
- Added an adaptive app icon that matches your phone's icon shape and supports themed icons on Android 13 and newer.
- Reduced the app size by removing duplicate icon images.

## 3.43.1

### About
- Removed the Telegram link from About.
- Added a compact "Buy me a coffee" support option to the direct-distribution build.
- Added PayPal and Google Pay / UPI support using DayCalcy's theme-adaptive UI.
- Updated the Play Store GitHub description to "For more information, check GitHub."
- Kept the direct-distribution GitHub description as "For updates, check GitHub."

### Build
- Enabled R8 code shrinking and optimization for release builds.

### Distribution
- Added separate Play Store and direct-distribution build flavors.
- The Play Store flavor excludes the external payment UI and payment actions.

## 3.43.0

### Theme & System Bars
- Fixed status-bar icons to follow DayCalcy's selected Light, Dark, or System theme.
- Fixed navigation-bar icons to follow DayCalcy's selected Light, Dark, or System theme.
- Reworked Light/Dark theme switching to apply the selected system-bar style through AndroidX edge-to-edge handling, reducing the visible status-bar transition flash.
- Made the navigation bar transparent so the app background continues naturally behind it.
- Fixed the extra white/black area above the Android navigation bar in 3-button navigation mode.
- Fixed bottom content insets so the last Home screen card is not clipped by the navigation area.

## 3.42.9

### Duration Calculator
- Added a new Duration Calculator as the 6th main calculator, with Date Reminder remaining as the 7th.
- Calculates elapsed time between two dates and times, including overnight and multi-day durations.
- Added optional break-time deduction with validation.
- Duration calculations are saved to History and can be reopened.

### About
- Removed the “Thank you for using DayCalcy!” message and refined the About dialog spacing and Changelog row.

## 3.42.8

### Calendar
- Improved selected-date information with matching Reminders, Calculation History and Year Progress sections.
- Added separate reminder and history markers, including yearly reminder markers on the same month and day.
- Reminder and history items now open their existing screens without changing the calendar date selection behavior.

### Navigation
- Returning from a reminder or reopened calculation now returns to the screen it was opened from.

## 3.42.7

### New
- Added Date Calculation History for recent calculations.
- Added a Calendar view with reminder and history markers.
- Renamed the app to DayCalcy.

### Tools
- Added compact Calendar and History cards to the home screen.
- Added theme-aware Calendar and History icons for Light and Dark mode.

### Other
- Updated the proprietary license to allow use and sharing of the official unmodified app.
- Kept DayCalcy completely offline.

## 3.42.6

### App Icon
- Introduced the new Day Calculator calendar and clock icon.
- Updated the About section to use the same small app logo.
- Prepared the icon as a clean square source for launcher theming.

### Reminders
- Added Done and Snooze 10 min actions to reminder notifications.
- Snoozing keeps the saved reminder date unchanged and does not replace the next yearly occurrence.

### Results
- Added one Copy and Share action for each complete calculation result.

### About
- Refined the Changelog item with a small inline history icon and no arrow.

### Stability
- Continued date, reminder, widget and Year Progress checks.

## 3.42.5

### Reminder Notifications
- Improved reminder notification information.
- Added clearer Today, Tomorrow, and In X days wording.
- Added human-readable dates and weekdays.
- Improved expanded notification content.

### Smart Reminders
- Clear reminder titles can receive a more relevant notification style.
- Unrecognized reminders keep the standard notification.

### Year Progress
- Added special year-end and New Year notifications.
- Added positive messages that vary by year.

### Reminders
- Deleting a reminder now also cancels its posted notification.
- Improved reminder scheduling and cancellation reliability.

### About
- Changed the About title to Day Calculator.
- Removed the Created by Vivek text.
- Added an in-app Changelog.

## 3.42.4

### Year Progress
- Refined Year Progress widgets.
- Improved the 2×2 widget.
- Simplified the 4×2 widget.

### Widgets
- Fixed widget backgrounds to follow Day Calculator's selected Light/Dark theme.

### Reminders
- Improved alarm request ID handling to avoid collisions.
- Improved fallback handling when Exact Alarm access is unavailable.
- Cleaned up migration handling for older reminder alarms.

### Other
- Refreshed the About section with Telegram and GitHub links.
- GitHub link now opens the Day Calculator Releases page.
- Continued stability and correctness improvements.
