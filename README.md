# Amazon Fast

A light, fast Android app for shopping on amazon.com, written in Kotlin with Jetpack Compose.

Search, products, brand stores, best sellers and the cart are shown in native screens with live data. Behind them Amazon's own mobile
pages are open in Android's WebView; the app reads what they show and presses their buttons when you press ours. Signing in and
checking out happen on Amazon's own page inside the app.

**Unofficial.** This project is not made by, connected with or endorsed by Amazon. Amazon and its logos are trademarks of Amazon.com, Inc.; the small pictures on the Menu and photo search pages are Amazon's and are used only to match the look of its app.

## What it does
- Search with suggestions, filters, and search with a photo or a barcode
- Product pages with photos, videos, sizes and colors, details, similar products and reviews
- Choose the quantity, or compare what other sellers ask, and add from any of them
- Today's Deals with groups and categories, Best Sellers and New Releases
- Brand stores with their whole menu
- The home page with its big pictures, films and offers; "Shop all" pages open as a list with filters
- Cart: tick what you want to buy, select or deselect all, change quantities, save for later, send as a gift, go to checkout
- Lists, Buy Again and Keep shopping for, one tap from the cart
- Choose the ZIP code to deliver to, without signing in
- Everything moves: photos fly from the list into the product page, panels roll open and closed

## Privacy
- No logs, no analytics, no server of ours. The app talks to Amazon, and to Google Play services when you scan a barcode.
- Your password is typed on Amazon's own page. The app does not read or store it.
- Your recent searches stay on the phone.

## Install
Download `amazon-fast.apk` from the [latest release](../../releases/latest). Android 8.0 or newer.

## Build
Android SDK 37 (minor version 2), JDK 21 and Gradle 9.9.4:

    gradle :app:assembleRelease

The APK in `app/build/outputs/apk/release/` is unsigned; sign it with `apksigner` and your own key.

## Where things are
- `app/src/main/assets/engine.js` reads Amazon's page and presses its buttons
- `Engine.kt` one unseen page, `Shop.kt` what the app knows and does
- `Screens.kt`, `Home.kt`, `Pages.kt`, `Cart.kt`, `ProductPage.kt`, `Sellers.kt`, `Store.kt`, `Menu.kt`, `Filters.kt`, `Lens.kt`, `Viewer.kt` what you see
- `Motion.kt` all movement
