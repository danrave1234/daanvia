# Where Daanvia's road data can come from

Checked on 31 December 2026, each source at the source itself. "Not checked" marks what could not be. Licence verdicts are a plain reading, not legal advice.

## Recommendation

1. **Rebuild the maps from OpenStreetMap about once a month.** It is the biggest and freshest free source, and no other open dataset beats it for the Philippines. A rebuild takes 20 minutes on GitHub and costs nothing. Riders then download 12 MB for Cebu City and up to 60 MB for Metro Manila each time, so weekly would be a nuisance.
2. **Keep our own closures list for what can't wait for a rebuild**, filled from official reports with `tools/gather_closures.py` (below) and approved by a person.
3. **Ask DPWH in writing** for approval to use its kilometre posts and bridge list in a paid app. The tool looks places up in them today; more use, such as bridge names or load limits in the app, needs that approval first.
4. **Add rider reports as an opt-in once there are riders.** Nothing official covers small roads like the Tabunok Bridge one. This one needs the owner's decision, a new Play Data safety form and a new privacy page.

## Closures and roadworks

| Source | Covers | Fresh | Terms | Cost, effort | Use it? |
| --- | --- | --- | --- | --- | --- |
| **NDRRMC situational reports** (PDF, ndrrmc.gov.ph) | Whole country, during storms and quakes only. Every affected road and bridge: town, barangay, DPWH kilometre or bridge number, status, date | Daily during an event | Government work (see the note on RA 8293). The site turns programs away (403), so a person downloads the PDF | Free. A minute per report | **Yes**, the tool reads them |
| **DPWH advisories** (dpwh.gov.ph, regional and district offices on Facebook) | National roads: closures, one-lane sections, works | Daily while roads are shut in the Cordillera, otherwise per event | dpwh.gov.ph has a bot check. Facebook forbids automated collection without written permission | Free. Copy the text in a browser | **Yes**, the tool reads pasted text |
| **OpenStreetMap notes** | Anything a passer-by pins on the map | Live. 3,343 open notes in the country, but only 1 useful road closure in the last 60 days | ODbL side of OpenStreetMap; the API is open for light use | Free, automatic, 8 requests | **Yes, as a hint only** |
| **Daanvia riders** ("Blocked" mark) | Where riders actually go, small roads included | Immediate | Ours, with the rider's consent | A small server, moderation, privacy changes | **Later, opt-in** |
| ADINet (ASEAN's AHA Centre) | Copies of the NDRRMC PDFs, open to programs | Same day during events | "Non-commercial use only", no derivative works | Free | No: Daanvia is sold |
| ReliefWeb (UN) | Copies of the same reports | Same day | Personal, non-commercial use; the API needs an approved name | Free | No |
| Philippine News Agency (articles), PIA, MMDA | National and Metro Manila news | Daily | Refuse automated requests (403) | – | Read by hand only |
| Cebu City website | City notices | – | robots.txt allows only Google and Bing | – | Read by hand only |
| DPWH transparency portal | Projects by place and status | Not checked | Refuses automated requests (403) | – | Read by hand only |
| GDELT news index | Headlines worldwide | Not checked | Not checked | Answered "too many requests" on every try | Not now |
| Google Maps, Waze | – | – | Terms forbid it | – | Never |

DPWH's kilometre posts are what make official reports usable: they say "K0263+200, Itogon", not a coordinate.

## Roads the map is missing

| Source | Adds in the Philippines | Fresh | Licence with ODbL | Cost, effort | Use it? |
| --- | --- | --- | --- | --- | --- |
| **OpenStreetMap** via [Geofabrik](https://download.geofabrik.de/asia/philippines.html) | The base map | Extract rebuilt daily | Is ODbL | Free, already automated | **Yes, monthly** |
| [Overture Maps](https://docs.overturemaps.org/attribution/) roads | Very little: 20,375 TomTom segments beside 2,275,321 from OpenStreetMap (0.9%). In northern Cebu 40 segments, 3.4 km, none with a name | Monthly | ODbL, fits | Free, low effort | Later, if that share grows |
| [Microsoft Road Detections](https://github.com/microsoft/RoadDetections) | Roads seen by a computer in aerial photos. The file for Southeast Asia lists the Philippines; contents not checked | April 2025, archived | ODbL, fits | Free, 697 MB; every road needs a look | Later, to find gaps and fix them **in OpenStreetMap** |
| [Meta's Map With AI](https://github.com/facebookmicrosites/Open-Mapping-At-Facebook/wiki/Available-Countries) | Roads missing from OpenStreetMap in 2020 | July 2020, archived | MIT, probably fits | Free | No, too old |
| [Mapillary](https://www.mapillary.com/terms) | Street photos, signs | Varies | Its terms forbid use "in connection with real-time navigation"; photos are CC BY-SA, which does not fit | Free token | No. Mappers may use it to edit OpenStreetMap |
| Google Open Buildings | Buildings, no roads | – | – | – | No |

**How fresh is OpenStreetMap itself?** In northern Cebu, 1,982 of 6,627 road segments were last edited in October to December 2025, after the Bogo earthquake, and 709 in August 2026. About 47% have not been touched since 2021. The volunteer campaign after the quake ([project 32511](https://tasks.hotosm.org/projects/32511)) mapped buildings, not roads. Fixing a road in OpenStreetMap ourselves is free and reaches riders with the next rebuild.

## DPWH's own map layers

DPWH publishes these from its [ArcGIS account](https://www.arcgis.com/home/item.html?id=348a48119cad4424b9e7dcbb89a77a4a), open to anyone without a login:

| Layer | Records | Updated |
| --- | --- | --- |
| Kilometer Post | 33,084 posts with road name and section | 24 November 2026 (survey of 2020) |
| Detailed Bridge Inventory Final | 9,171 bridges with number, name, town, condition, load limit | 15 October 2026 |
| Road Classification | 4,571 national road sections as lines | 24 November 2026 |

- **No licence is stated.** Under [RA 8293, section 176.1](https://www.wipo.int/wipolex/en/text/488675) government works have no copyright, but using them for profit needs the approval of the agency that made them. That is the reason for recommendation 3. NAMRIA's Geoportal has older copies (2021) under a download agreement that bars selling the data.
- **They hold no closures.** The bridge layer's remarks are empty. 72 bridges are rated "Bad" and 711 "Poor", which is a condition, not a closure.
- **What we do with them now:** the tool looks a place up on the developer's PC. The point that goes on the list is moved onto OpenStreetMap's road, and no DPWH data is in the app or in this repository.

## The first version: `tools/gather_closures.py`

```
pip install pdfplumber
python tools/gather_closures.py find REPORT.pdf --notes
python tools/gather_closures.py find advisory.txt --source "DPWH Cordillera advisory" --date 2027-01-05
python tools/gather_closures.py approve 3 --as closed --until 2027-01-31
```

- `find` reads an NDRRMC report, pasted advisory text and OpenStreetMap notes. It writes `build/closures/candidates.html`, a list with the name, the place on the road, the suggested status, the source and its date.
- `approve` puts one entry into `closures/closures.json`. Riders get it after that file is pushed to `main`.
- **It never guesses in silence.** A place counts as certain only by its DPWH bridge number, by a bridge name in its own town, or by a kilometre whose road or barangay the report also names. Otherwise a person has to choose or give the point.
- **`closed` needs an official report from the last 14 days**, or `--confirmed "who, when"`. OpenStreetMap notes never count as enough on their own.
- On a motorcycle "not passable to light vehicles" means closed; "one lane passable" means roadworks.
- Reports also list casualties by name. The tool opens only the roads table. Delete the PDF afterwards.

**Tested on** NDRRMC's Situational Report No. 7 for storm Kiyapo (29 July 2026): 26 roads and bridges, 6 already open again, 20 candidates. Of those, 5 got one place on a road (2 of them certain), 3 got several places to choose from, and 12 got none: mostly village roads, where the report gives no kilometre. The copy used for this test came from ADINet once and is not in the repository.

**Accuracy of kilometres:** 1,168 known posts on 60 random road sections were hidden and placed from their neighbours. Half landed within 11 m of the real post, 95% within 156 m, the worst 947 m off along the road.

**Limits:** no source found covers city and village roads outside a disaster, and nobody is told automatically when a new report appears.

## Rider reports, if we do them

The "Blocked" mark stays on the phone today. As an opt-in it could work like this:

- After marking a road, the app asks "Tell other riders?", off by default and asked every time.
- It sends only the point on the road, the kind of problem and the day. No name, no account, no route, no exact time.
- Two riders, or one official report, before a road counts as `closed`; until then a person looks at it in the same review list.
- It needs a small server (the existing Worker could do it), the Data safety form changed to "location collected, optional", and the privacy page changed, because it now promises that exact location stays on the phone.

## Rebuilding more often

"Rebuild maps" (`.github/workflows/maps.yml`) is started by hand. A monthly timer is a two-line change. It would still stop before riders see anything: someone tries the build and runs `publish_maps.py switch`, as on 31 December 2026.
