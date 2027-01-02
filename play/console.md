# Google Play Console: what to enter

Answers for Daanvia's Play Console forms, matching what the Play build (`./gradlew bundlePlayRelease`) does.
Store listing text is in `listing/en-US/`, graphics in `graphics/`.

## Before the first upload

- **Account.** A personal developer account made after 13 Nov 2023 must run a closed test with at least 12 testers,
  opted in for 14 days in a row, before it can apply for production. Recruit 15 or more, in case some drop out.
- **App signing.** Choose to upload your own app signing key (Play Console › Setup › App signing › "Use a different
  key" › export with Google's PEPK tool) and give it the release key in `C:\Users\Danrave\.daanvia\release.p12`.
  Then the Play build and the website APK share one signature, so riders can move between them without losing maps,
  places or the bike pairing. If Play generates a new key instead, the two can never update each other.
- **Upload key.** Play asks for a separate upload key after that. Make a new one and keep it beside the release key
  (never in the repository); Gradle signs the bundle with whatever `signing.properties` names.

## Pricing

- Set up a payments profile (Play Console › Setup › Payments profile) before the price can be set.
- Set the price to **₱99** (Monetize › Products › App pricing) **before anything is published to any track**. A free
  app can never be made paid; a paid app can be made free later.
- One payment covers the app and every update. No in-app purchases, so no billing code in the app.
- Countries: start with the Philippines, then add others if riders ask.

Done 2026-12-20:

- Merchant account on the existing individual payments profile (legal name and Cebu City address from that
  profile, tax status Personal). Public merchant profile: business name Dravee, website
  https://daanvia-app.vercel.app, sells Computer Software, support email the public contact address, card
  statement name "Daanvia" (buyers see "Google*Daanvia"). The legal address is shown publicly with the developer
  details.
- Price ₱99 saved for all 177 countries; Play converted the rest (for example USD 1.89 in Albania with 20% VAT).
  Prices don't decide availability: the track's countries do.
- 15% service fee: enrolled. Account group "Dravee" (Associated developer accounts) holds only this developer
  account; both questions answered No (no other developer accounts, none with similar branding). The fee is 15%
  instead of 30% on the first US$1M a year, from 2026-12-20.
- Still open: no payout method yet (Payments profile › How you get paid).

## App details

| Field | Value |
| --- | --- |
| App name | Daanvia Offline Motorcycle GPS (`listing/en-US/title.txt`) |
| Default language | English (United States) – en-US |
| App or game | App |
| Free or paid | **Paid, ₱99** (see Pricing) |
| Category | Maps & Navigation |
| Website | https://daanvia-app.vercel.app |
| Privacy policy | https://daanvia-app.vercel.app/privacy |
| Email | a support address you read (shown publicly) |

## App content

- **Privacy policy:** the URL above.
- **Sign in details** (was "App access"): **No**, no part of the app is restricted. There's no account, password or
  access code; the bike's QR code only pairs hardware. If review ever asks how to see the bike display: Settings ›
  Display shows a live preview, and Settings › Help › Practice ride plays a route by itself.
- **Ads:** No, the app doesn't contain ads.
- **Content rating:** category "All other app types". No violence, sexuality, language, controlled substances,
  gambling or user-generated content. Users can't talk to each other. The app doesn't share the user's location with
  other users. No digital purchases.
- **Target audience:** 18 and over. Not designed for children.
- **News app:** No. **Government app:** No. **Financial features:** none. **Health:** none.
- **Advertising ID:** No. The app doesn't use it (check the bundle's merged manifest has no `AD_ID` permission).

## Data safety

Data is "collected" when it leaves the phone. Everything else (precise location, routes, saved places, notifications
read for the bike, the camera for the QR code, voice commands, which run on-device) stays on the phone and isn't
declared.

| Data type | Collected | Shared | Optional | Purpose | Why |
| --- | --- | --- | --- | --- | --- |
| Approximate location | Yes | Yes | No | App functionality | A position rounded to about 100 m goes to Photon (online search) and overpass-api.de (fuel and food stops), only with signal |
| In-app search history | Yes | Yes | No | App functionality | Words typed into search go to Photon when the phone has signal |
| Crash logs (App info and performance) | Yes | No | Yes | Analytics | The error and its code trace, sent with the log when the app crashes; the same switch turns it off; kept 30 days |
| Diagnostics (App info and performance) | Yes | No | Yes | Analytics | The connection and ride log, every few minutes; Settings › Help can turn it off; kept 30 days. Also the QR scanner's own diagnostics (below) |
| Device or other IDs | Yes | No | Yes | Analytics | A random id made for this install, sent with the log. Also the QR scanner's own per-install id (below) |

Crash logs were added to the form on 2026-12-31.

- Data is encrypted in transit: **Yes** (HTTPS only; the app refuses plain HTTP).
- Accounts: "My app does not allow users to create an account", and no outside logins.
- Deletion requests: **"No, but user data is automatically deleted within 90 days"**. Logs are deleted after 30
  days, and riders can turn diagnostics off.
- Every type above is "not processed ephemerally". Location and search history are required; crash logs, diagnostics
  and the install id are optional (Settings › Help turns them off).
- The QR scanner is Google's bundled ML Kit barcode library. Google says it sends device and app information,
  performance figures and a per-install id for its own diagnostics, encrypted and not passed to third parties
  (https://developers.google.com/ml-kit/android-data-disclosure). The app's switch doesn't cover it, but it's still
  optional: only a rider who scans a bike's QR code uses the scanner.
- Opening a parking lot sends that lot's OpenStreetMap number, not a position, to three Overpass servers
  (overpass-api.de, overpass.private.coffee, maps.mail.ru). A shared Google Maps link without coordinates is opened
  with Google once to find them. Neither is a declared data type; the privacy page covers both.
- With signal, map tiles come from OpenFreeMap. The tile requests show which area is on screen but carry nothing the
  app adds, so they aren't declared above; the privacy page mentions them.

## Permissions and foreground services

The Play build has no install-packages, delete-packages or battery-exemption permissions. Location is foreground
only: no background-location form is needed.

**Location permissions** (App content, appeared by 2026-12-20). Despite its URL (`background-location-permissions`)
it asks about precise location: which user-facing features need `ACCESS_FINE_LOCATION` and, in up to 4000
characters, why `ACCESS_COARSE_LOCATION` isn't enough. The Play release manifest has fine, coarse and extra-commands
location, and no background location. Saved 2026-12-20, waiting in Publishing overview like the form above:

- Feature: **Navigation** only.
- Reason: "Daanvia is turn-by-turn motorcycle navigation. During a ride it matches the rider's position to the road
  they are on, so it can announce each turn at the right moment, notice a missed turn and reroute, and show the next
  turn and speed on the phone and the motorcycle's dashboard. Approximate location is only accurate to about 2 km.
  That can't tell which street or junction the rider is on, so turn prompts would come early, late or for the wrong
  road. Precise location is used only while the map is open or a ride is running. It never leaves the phone, except
  as a position rounded to about 100 m for online search."

**Foreground service types** (App content › Foreground service permissions). Each needs a description, the user
impact if Android delayed it, and a link to a short video (an unlisted YouTube link is fine).

| Type | Service | Description | Video should show |
| --- | --- | --- | --- |
| location | NavService | Turn-by-turn navigation the rider starts. It keeps following the rider's position and speaking directions with the screen off or the phone in a pocket. | Pick a destination, tap Start ride, lock the phone, and directions still speak |
| connectedDevice | StreamService | Sends the navigation screen to the motorcycle's dashboard over Wi-Fi Direct after the rider pairs it by scanning its QR code. | Scan the bike's QR, tap Connect bike, the directions appear on the dashboard |
| mediaProjection | StreamService (mirroring) | Shows the phone's own screen on the dashboard when the rider taps Mirror phone to bike and accepts Android's screen-sharing prompt. | Tap Mirror phone to bike, accept Android's prompt, the phone screen appears on the dashboard |

If you don't have the bike at hand to film, record the location video first and the bike ones on the next ride.

Saved 2026-12-20 with the three links below; it waits in Publishing overview to be sent for review with the next
release. The Console form asks one task per permission, each with a video link, and won't save until every link is in:
connected device › "Continuous data transfer to an external device"; location › "Navigation"; media projection ›
"Media and content projection, streaming".

Videos so far (unlisted on the developer's YouTube channel):
- location › Navigation: https://youtube.com/shorts/pZyxmn75uU8 (recorded on the emulator with GPS fed along a route;
  source in `play/videos/`, which git ignores)
- connected device › Continuous data transfer: https://youtube.com/shorts/M1svPbvRP-g
  (`play/videos/fgs-connected-device.mp4`, 16 s), cut from two camera clips of the dashboard and a phone screen
  recording made on 2026-12-20.
- media projection › Media and content projection: https://youtube.com/shorts/JZhe7A_0ERU
  (`play/videos/fgs-media-projection.mp4`, 25 s), from the same screen recording: Mirror phone to bike, Android's
  prompt, Camera chosen as the shared app, the dashboard showing it.

`play/videos/make_fgs_videos.py` rebuilds both from `play/videos/raw/`. It adds the step captions and tap
markers and blurs a floating chat bubble and other apps' thumbnails in Android's share picker. The recordings show
the website build, so Android's prompt names "Daanvia Beta". The connect step itself (scanning the bike's QR code
on the phone) wasn't filmed; the video goes from the waiting dashboard to the connected app.

**Notification access** (optional, for cards on the bike). No form, but Play requires an in-app explanation before
the rider is sent to Android's Notification access screen; the app shows one.

## Testing tracks

1. **Internal testing** (free even for a paid app): upload the first bundle, install it from Play on your own phone,
   and check the update, the bike display and notification cards.
2. **Closed testing** (testers must buy a paid app here): 15 or more riders for 14 days, then apply for production.
   Give testers promo codes so they don't pay. The promotion "Closed test riders, early 2027" (Monetize with Play ›
   Promo codes, created 2027-01-01) has 30 one-time codes, usable from 2027-01-01 8:00 AM to 2027-03-31 11:00 PM
   Philippine time (the Console shows GMT). The number can't be changed later; make another promotion for more, up to
   500 codes a quarter. "Download codes" on its page gives the list. Never put the codes in this public repo.
   A code makes the app free in the closed test: confirmed by the first tester on 2027-01-03. Send the join link and the
   code only after the tester's address is on the list, or the link says they aren't invited.
   Testers should keep the app installed and use it often: the same guide says Google can ask for more testing when
   they don't.
   Someone opted in to the internal test can't get the closed test: they leave the internal one first, then join the
   closed one. So internal testers don't count toward the 12.
3. **Production.**

Closed track "Closed testing - Alpha", set up 2026-12-21 and saved (it waits in Publishing overview):

- Countries: Philippines only.
- Testers: riders go into the email list "Daanvia testers", approved for this track 2027-01-02. Putting a new list on the
  track needs a review; adding an address to a list that is already on it works at once. "Daanvia internal" is on the
  track too. Email lists and Google Groups are either/or.
- Feedback: the public support email.
- Release 1.0.1 (87): saved 2026-12-21, "Not yet sent for review". Play won't save a draft until it has a bundle,
  so the bundle goes in on the release page. Its only warning is that the bundle has native code without debug
  symbols, which is a recommendation. Release notes (the same on internal testing):

  ```
  <en-US>
  • With the screen off, the ride notification shows the next turn.
  • A ride resumed after the app was closed waits for the roads and a GPS fix before routing.
  • The area picker no longer closes by itself after a download, and the search bar always comes back.
  • Problems during a ride (location off, a failed reroute, no voice) show as a notice.
  • Get ready to ride can install an offline English voice.
  • Settings links the privacy policy and support email.
  </en-US>
  ```

Release 1.0.2 (88), built 2026-12-31. Saved on the closed track the same day in place of 1.0.1, with the corrected
description and Data safety form, submitted for review that day (15 changes) and
approved the same evening: the closed test is live. 1.0.2 went to internal testing that day too. The listing's AI question is answered "Don't label assets" (the owner's decision). Release notes:

  ```
  <en-US>
  • Long trips stay on the national highway instead of leaving it for back roads.
  • Routes avoid roads reported closed, and the route card names roadworks.
  • Your downloaded maps update by themselves on Wi-Fi.
  • More map on screen, parking on the route card, and shorter Settings pages.
  • Ride with the phone alone, without a bike display.
  • Put your own picture on the bike display instead of the map.
  • Take the turn card, street names, trip card, arrow or speed card off the bike display.
  </en-US>
  ```

Release 1.0.3 (89), built 2027-01-01. Live on internal testing since that day, 5:47 PM, and approved on the closed track the
same day. It asks for nothing new, so the Data safety form stays the same.
Release notes:

  ```
  <en-US>
  • Download as big an area as you like, up to the whole Philippines. Maps take about half the space they did.
  • A download that loses its connection goes on from where it stopped.
  • Long trips work, like Manila to Cebu with the ferries.
  • Fixed: parking on the route card no longer says it may have closed when it hasn't.
  </en-US>
  ```

Release 1.0.4 (91), built 2027-01-01. Live on internal testing since 2027-01-02, 12:14 AM (one warning, the missing native
debug symbols, as before). Internal testing comes first: the owner rides with it on the QJ before closed testers get
it. It carries the trip planner, the Google Maps links, the download square and the link to other brands' displays. A 1.0.4
(90) with only the last of these was built the same evening and never uploaded. It asks for nothing new, so the Data safety
form stays the same. The notes name no brand, because none but the QJ has been tried. Release notes:

  ```
  <en-US>
  • New trip planner: the whole trip's time and distance, and when you'll reach each stop. Drag stops into order.
  • Share a place or directions from Google Maps. Places now open at the right spot.
  • Search opens Google Maps, pasted links and coordinates.
  • The download square is no longer partly hidden, and big areas have clearer names.
  • Better support for other motorcycles that pair with a QR code. Doesn't connect? Send a report from Settings › Help.
  </en-US>
  ```

Internal testing: 1.0.1 (87) published 2026-12-21 to "Daanvia internal" (not reviewed), replacing 1.0.0 (86).
Internal releases skip review: the button is "Save and publish", and it goes live to the internal testers at once.
Testers join and install from https://play.google.com/apps/internaltest/4701676954372761727 while signed in with a
Gmail on the list.

The website APK (`./gradlew assembleSiteRelease`, "Daanvia Beta") is a private download for you, testers and phones
without Play: since 2026-12-20 it is served only from the download Worker's secret link (in
`~/.daanvia/beta.properties`; see `site/README.md`), the website has no download, and the old GitHub app releases are
drafts. It uses the same app id and key, so it installs over the Play version and back.
