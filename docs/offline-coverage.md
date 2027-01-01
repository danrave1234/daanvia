# Philippines-wide offline coverage: measurements and recommendation

Measured 19 Oct 2026 against Geofabrik `philippines-261018.osm.pbf` (611 MB, MD5 verified) with Valhalla 3.9.0 (pyvalhalla) and the app's own `valhalla-template.json`. "Compressed" is deflate-6, which is what an APK/AAB zip entry costs. Pack areas are in `tools/packs.json`.

## Sizes (MB, raw / compressed)

| Pack | Routing graph | Roads + search + parking (GeoJSON/JSON) | Land + water polygons | Total raw | Compressed |
|---|---|---|---|---|---|
| Metro Cebu (ships today) | 19.4 / 7.3 | 17.8 / 3.2 | 0.5 / 0.1 | 38 | **11** |
| Metro Manila | 105.0 / 37.6 | 81.6 / 14.0 | 2.9 / 0.7 | 189 | **52** |
| Visayas | 119.3 / 48.1 | 128.1 / 27.2 | 23.4 / 5.7 | 271 | **81** |
| Mindanao | 161.9 / 67.6 | 197.4 / 45.2 | 20.3 / 5.4 | 380 | **118** |
| Luzon (incl. Palawan, Mindoro, Masbate) | 344.2 / 132.7 | 339.8 / 68.7 | 36.5 / 9.2 | 721 | **211** |
| Philippines, one graph | 598.8 / 237.3 | 632.9 / 134.1 | 73.8 / 18.7 | 1,306 | **390** |

- The per-pack graphs come from clipped PBFs (`tools/clip_pack_pbf.py`). Carving the country graph by area instead keeps whole coarse tiles, so it costs more for city packs: 154 MB for Metro Manila and 31 MB for Cebu.
- Roads alone are 597 MB of GeoJSON nationwide, with 1.62 M ways and 554 k place names. Footways, paths and steps make up 70 MB of that.
- Parks and forest polygons (`green.geojson`) are not in the table. They would add 145 MB raw / 36 MB compressed nationwide, so they are not worth shipping in this format.
- Build cost on this PC:
  - Nationwide graph: 2.5 min with 3.8 GB peak RAM.
  - Data pass: 13 min.
  - Clip: 7 min.
  - Per-pack graphs: 4–68 s.
- Today's debug APK is 68.9 MB: 42 MB of native libraries (two ABIs) plus 12 MB of Cebu data.

## Can a single APK hold it?

**No.**

- **Size.** A nationwide APK would be about 450 MB to download. On the phone it would take about 1 GB, because the graph tar is also copied out of the APK into app storage. That is far above Google Play's base download limit.
- **Memory.** This was the real blocker until 1.0.3 (see the next section). `NavSession` read `roads.geojson` whole into a String, parsed every road into memory, and handed the same String to MapLibre. Luzon (317 MB), Visayas (121 MB) and Mindanao (190 MB) could not fit a normal Android heap, and Metro Manila (72 MB) was already risky.
- **Graph.** The routing graph scales fine: Valhalla memory-maps the tar.

## Downloaded areas of any size (1.0.3)

Until 1.0.2 one area could hold 60 MB of raw road data. Since 1.0.3 only the phone's free space limits it, because nothing
is loaded for a whole area any more except its place names:

- **Roads** are filed in squares of about 2 km (`RoadTiles`), a dozenth of their GeoJSON size. The bike display, street names
  and the phone's small streets read the squares near the rider or on screen; at most about 60,000 roads stay in memory.
- **Main roads, land and water** stay in the squares they were downloaded in (`MapCells`): in full for the ones in view from
  zoom 11, otherwise in a light version drawn to about 30 m. Over 100 squares in view, the built-in country map takes over.
- **Place names** load after the map and directions are ready. Search needs them all.
- Areas from before 1.0.3 are converted once, when they are first opened.

Measured 2027-01-01 with map build g20261231T105314Z, on an emulator with a 192 MB app heap:

| Area | Download | On the phone | Before 1.0.3 |
|---|---|---|---|
| Cebu + Bohol | 41 MB | 98 MB | 196 MB |
| Leyte + Samar and around | 47 MB | 121 MB | |
| Nearly the whole country | 318 MB | 806 MB | not possible |

- The picker counts on 2.6 times the download. The heap held 99 MB with the whole country open, and a Manila→Cebu route
  (ferries included) took about 2 s; `max_distance` is 2,000 km for it.
- A download notes its progress after every file (`progress.json`), so a lost connection, a closed app or Android's
  ten-minute limit on background updates doesn't start it over.

## Recommended pack format

One directory per pack, named by its id.

- **`region.json`** carries the pack's metadata:
  - `id`, `display_name`, `bounds`
  - optional `areas`: several `[minLon,minLat,maxLon,maxLat]` boxes, so an archipelago pack does not claim the sea between groups
  - `home`, `demo`, `built`, source and licence
  - `files` with bytes + sha256 for each file
- **`valhalla_tiles.tar`** + **`valhalla-template.json`** stay unchanged.
- **Map:** replace `roads.geojson` with a **PMTiles vector archive** of roads, land, water and labels. MapLibre Android ≥ 11.7 reads `pmtiles://file://…` from app storage, and the app is on 13.7.1. The TFT renderer should then query a small per-pack spatial index (or the same tiles) instead of holding every road.
- **Search:** replace `places.json` with a per-pack SQLite FTS file.
- **Pack layout:** three island-group packs plus Metro Manila and Metro Cebu city packs.
  - Packs may overlap. The app routes inside the smallest installed pack that holds both ends.
  - Inter-island trips fail across separate packs. With the nationwide graph, Cebu→Davao routes over a RoRo ferry (675 km).
  - Shipping the nationwide graph (237 MB compressed) as its own optional pack enables those trips.

## How the phone gets packs (offline-first, no per-trip fees)

1. **Bundled:** keep one small starter city pack in the APK (Metro Cebu today, 11 MB).
2. **Downloaded once (recommended now):** the app is sideloaded with a test key, so host the pack zips on a static file host.
   - Download over Wi-Fi, check the sha256 from `region.json`, and unpack to `files/regions/<id>/`.
   - The download is a one-time fetch per pack refresh (rebuild monthly from Geofabrik). After that everything runs offline.
3. **Play Asset Delivery** once the app is on Play: one on-demand pack per region.
   - Engine docs quote 512 MB per on-demand pack. That fits Luzon at 211 MB compressed, but check Google's current limits first.
   - Copy or point the delivered folder into `files/regions/<id>/`.
4. **User-supplied:** copy an unpacked pack over USB to `Android/data/net.drave.atrdiagnostics/files/regions/<id>/`. This works today and is useful for field tests.

## What is implemented now (prototype)

- **`NavSession` discovers every installed pack**, in this order:
  1. `files/regions/<id>/`
  2. `Android/data/…/files/regions/<id>/`
  3. `assets/regions/<id>/`

  The first copy of an id wins.
- **Startup pack:** it shows the pack containing the last known location, else the one shown last time, else the first.
- **`plan()`:**
  - Picks the smallest pack containing both origin and destination, and routes with that pack's own Valhalla engine. Engines are created lazily and cached per pack.
  - If that pack is not the one shown, it swaps in its map, search and parking data first.
  - Cross-pack trips are rejected with "Start and destination are in different offline regions".
  - Reroute reuses the planned route's pack.
  - The routing request, the reroute rule (3 off-route fixes, 12 s gap) and GPS handling are unchanged.
- **The bundled graph is re-copied when its size in `region.json` changes.** Before, the first install's copy was kept forever, so an APK update could never replace a stale graph.
- **The support report now includes `offline_region` and `installed_regions`.**
- **`regionText("lots.json")`** (or any other pack file) reads from the pack now shown, so the UI does not need asset paths. Call it off the UI thread and reload when `regionVersion` changes.
- **Why the bounds check matters:** host tests show that ferry lines let a pack's graph "route" far outside the pack. The Visayas pack returned a 2,269 km ferry route from Cebu to Davao. The app-level check stops this before Valhalla is called.
- **Tests:** `RegionPackTest` has 8 cases. The build, 39 unit tests and lint pass (0 errors). Not run on a phone or emulator.
- **Host route checks (pyvalhalla 3.9.0, the app's scooter request):** every pack's demo route works.

  | Pack / trip | Distance | Uses a ferry |
  |---|---|---|
  | Cebu demo | 3.96 km | no |
  | Manila demo | 8.3 km | no |
  | Luzon demo | 13.7 km | no |
  | Davao demo | 6.6 km | no |
  | Manila→Baguio (Luzon pack) | 268 km | no |
  | Cebu→Iloilo (Visayas pack) | 217 km | yes |

  Route times were 60–650 ms on the host.

## Coastlines and land use

- **Coastlines:** `tools/build_packs.py` assembles OSM `natural=coastline` into land polygons. Nationwide that gives 7,915 islands, all closed, with no open chains. They are clipped per pack and simplified to about 3 m.
- **Water:** lakes, reservoirs and river areas over about 20 m × 20 m go into `water.geojson`.
- **Cost:** land plus water is cheap (Cebu 0.5 MB, nationwide 74 MB raw). Parks and forest are not cheap (see above).
- **Shipped:** every downloadable area includes `land.geojson` and `water.geojson`, listed in its `region.json`.
- **Not drawn yet.** `MapStyle` needs:
  - a sea-coloured background
  - a fill layer for `land.geojson`, then one for `water.geojson`
  - roads on top

## Tools

`tools/packs.json` defines the packs. The pipeline:

1. `tools/build_packs.py` makes the per-pack map, search, parking, land and water data in one pass. It also writes the search-only `lots.json` in `tools/build_lots.py`'s record shape; for Metro Cebu the output is identical to `build_lots.py`. It runs on Windows Python with `osmium` and `shapely`.
2. `tools/clip_pack_pbf.py` makes one routing input per pack.
3. `tools/build_pack_tiles.py --clipped DIR` builds a graph per pack; `--country PBF` builds the country graph and carves it.
   - It needs Linux/WSL with `pyvalhalla==3.9.0` and `shapely`.
   - The work directory must be on the Linux filesystem: `valhalla_build_tiles` crashes on `/mnt/<drive>`.

## Rebuilding the maps

The live maps are rebuilt on GitHub, not on a PC:

1. GitHub › Actions › **Rebuild maps** › Run workflow. It takes Geofabrik's newest extract, builds the country graph
   (`tools/build_country_tiles.py`) and the map squares, checks routes with the app's own request, and uploads the build
   as `maps-<generation>` beside the live one. That takes about 20 minutes. Phones still use the old maps.
2. Download the run's `maps-index` artifact and try the new build on an emulator.
3. `python tools/publish_maps.py DIST switch` makes it live, where DIST holds the artifact's `areas-index.json`. Phones
   then update every downloaded area by themselves within about a day of being on Wi-Fi, or at once when Daanvia is
   opened there (`MapUpdates`). On mobile data they offer "New map data for …" with its size instead. GitHub may give out the old index for some
   minutes more. Copy the artifact's `overview/` files to `app/src/main/assets/overview/` for the next app version.
4. `python tools/publish_maps.py DIST cleanup` lists builds that can go; add `--yes` to delete them.

Roads that are closed or under repair don't need a rebuild: see `closures/README.md`. Where else road data can come from:
`docs/data-sources.md`.
