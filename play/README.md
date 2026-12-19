# Play Store listing pack

Everything needed to fill in the Play Console listing for KirayaBook. Nothing here has been submitted.

## Text

The listing text is in [`fastlane/metadata/android`](../fastlane/metadata/android), in the folder layout that `fastlane supply` reads. You can also copy and paste it into Play Console.

| Field | Limit | English | Hindi |
|---|---|---|---|
| App name | 30 | [title.txt](../fastlane/metadata/android/en-US/title.txt) | [title.txt](../fastlane/metadata/android/hi-IN/title.txt) |
| Short description | 80 | [short_description.txt](../fastlane/metadata/android/en-US/short_description.txt) | [short_description.txt](../fastlane/metadata/android/hi-IN/short_description.txt) |
| Full description | 4000 | [full_description.txt](../fastlane/metadata/android/en-US/full_description.txt) | [full_description.txt](../fastlane/metadata/android/hi-IN/full_description.txt) |

Default language: English (United States), en-US. Add Hindi, hi-IN, as a translation.

Keep the listing honest and plain: no "best" or "#1", no emoji in the title, no list of keywords, and other brands (WhatsApp, UPI) only to say what the app works with.

## Graphics

| Asset | Required size | File |
|---|---|---|
| App icon | 512 × 512 PNG, 32-bit with alpha | [graphics/icon-512.png](graphics/icon-512.png) |
| Feature graphic | 1024 × 500 PNG or JPEG, no transparency | [graphics/feature-graphic-1024x500.png](graphics/feature-graphic-1024x500.png) |
| Phone screenshots | 2 to 8, strictly 9:16 | [screenshots/](screenshots): `en_*` for English, `hi_*` for Hindi |

The screenshots are 1080 × 1920, taken on an Android emulator with fake sample data (a house called Shanti Niwas, four made-up tenants): Home, Tenant, Record payment, Rooms, Reports and Receipt. `make_graphics.py` redraws the icon and feature graphic from the launcher vector.

## Store settings

- **App or game:** App
- **Category:** Business (Finance also fits)
- **Free or paid:** Free
- **Contact email:** the developer email
- **Privacy policy URL:** https://jogendra-india.github.io/jd-labs-apps/kirayabook/privacy/

## App content answers

These match how the app works today. Check them again if the app changes.

- **Ads:** No.
- **App access / sign-in:** everything is available without an account.
- **Target audience:** 18 and over. Not designed for children.
- **Content rating questionnaire:** category "All other app types"; No to violence, sexual content, language, controlled substances, gambling, user-generated content shared with other users, and location sharing. Expected rating: Everyone / 3+.
- **Data safety:**
  - Does the app collect or share user data? **No.** Everything stays on the phone; nothing is sent to the developer or any server. The app has no internet permission.
  - Reminders, receipts and backups leave the phone only when the user taps Share and picks an app; Play doesn't count that as collection or sharing by the developer.
  - Deletion: Settings → Delete all data, or uninstall.
- **Advertising ID:** No.
- **Government app:** No. **Financial features:** None (the app records rent; UPI links only open the tenant's own UPI app). **Health:** No. **News:** No.
- **Permissions:** notifications (rent summary and reminders), run at startup (restore reminders after a reboot), biometric (optional lock), vibrate. No camera, contacts, storage, SMS or location permission: photos, contacts and SMS go through Android's own pickers and apps.

## Building and signing

Release builds are signed on the local machine only, never on CI: `D:\Android\build-app.ps1 kirayabook -Release` runs the tests and makes the signed APK and the Play AAB in `D:\Android\out\`, with the next versionCode. The key stays outside git in its own signing folder. Enrol in Play App Signing with this same key (Key management → Change key → export with PEPK), so the Play build and any APK shared directly have one signature.

New personal developer accounts must run a closed test with at least 12 testers for 14 days before going to production.
