# TavernDeck for Android (Kotlin + Jetpack Compose + ML Kit OCR)

A native Android Hearthstone deck tracker and on-device collection scanner built for **Google Pixel 11 Pro Fold** and Android tablets (Android 11+ / API 30+).

## Features
- **On-Device ML Kit OCR Collection Scanner (`HearthstoneAccessibilityService` + `CardOcrMatcher`)**: Uses Android 11+ `AccessibilityService.takeScreenshot()` (zero root, zero PC, screenshots never leave your phone) to recognize card titles and `x2` copy badges as you flip through your Hearthstone Collection, automatically updating your local collection list.
- **Draggable Floating Overlay (`DeckOverlayService`)**: Floats beside the Hearthstone board with remaining cards, mana costs, live draw odds, one-tap mark-drawn, Undo/Reset, plus **Scan** and **Auto-Scan** buttons.
- **Full Collection Editor & CSV Export**: Pre-loaded with your 1,240-entry `Hearthstone Collection` (synced Dec 3, 2026) and the complete 8,342-card HearthstoneJSON database. Edit copy counts, add cards, or share/export a CSV matching your Google Sheet.
- **Owned-Card Deck Builder & Real Deckstring Codec**: Build or edit decks strictly from owned cards and generate valid Base64 varint Hearthstone deck codes (`DeckstringCodec.kt`).

## Build & Install on Your Pixel 11 Pro Fold
1. Unzip `TavernDeck-Android.zip` and open the folder in **Android Studio** (Ladybug / Koala or newer, JDK 17).
2. Let Gradle sync (downloads Compose BOM + `com.google.mlkit:text-recognition:16.0.1`).
3. Connect your Pixel 11 Pro Fold via USB (USB Debugging enabled) and click **Run** (or run `./gradlew installDebug`).
4. Open **TavernDeck** on your phone:
   - Tap **Enable** next to **Draw Over Hearthstone** (`SYSTEM_ALERT_WINDOW`).
   - Tap **Enable** next to **Accessibility OCR Service** and turn on **TavernDeck Hearthstone Scanner**.
   - Tap **Start Overlay**, open **Hearthstone**, go to **My Collection**, and tap **Scan** or **Auto-Scan** as you flip pages!
