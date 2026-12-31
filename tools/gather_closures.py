"""Turn official road reports into a list of possible closures for a person to check, then add the approved ones to
closures/closures.json. Nothing gets on the list phones read without `approve`.

usage: python tools/gather_closures.py find [FILE ...] [--notes] [--source TEXT] [--date YYYY-MM-DD]
       python tools/gather_closures.py approve N --as closed|works --until YYYY-MM-DD [--option K | --at LAT,LON]
                                       [--name TEXT] [--confirmed "WHO, WHEN"]

  find     FILE is an NDRRMC situational report (PDF, downloaded by you from ndrrmc.gov.ph: the site turns programs away;
           needs `pip install pdfplumber`), or a .txt file with a DPWH or city advisory you copied out of your browser
           (say where it is from and its date with --source and --date). --notes also looks through the open notes on
           OpenStreetMap. Writes build/closures/candidates.html, to read, and candidates.json, for approve.
  approve  adds candidate N to closures/closures.json. `closed` needs a report from the last 14 days, or --confirmed
           with who checked it and when. Phones get the entry once closures.json is pushed to main.

Where a place is comes from DPWH's public map layers (kilometre posts, bridges, national roads): reports name national
roads by them, "K0263+200" or bridge "B01051MN". The point is then moved onto the road in Daanvia's own live maps, since
the router closes the road nearest to it. What can't be placed for certain is listed without a point, never guessed.
Reports also hold the names of casualties: only the roads table is read, and the PDF is best deleted afterwards.
"""
import argparse, datetime, html, io, json, math, pathlib, re, subprocess, sys, time, unicodedata, urllib.parse, urllib.request, zipfile

ROOT = pathlib.Path(__file__).resolve().parents[1]
WORK = ROOT / 'build' / 'closures'; LIST = ROOT / 'closures' / 'closures.json'
AGENT = {'User-Agent': 'closure-candidates/1.0 (road closure review tool)'}
DPWH = 'https://services1.arcgis.com/IwZZTMxZCmAmFYvF/arcgis/rest/services/'
MAPS = 'https://github.com/danrave1234/daanvia/releases/download/'
NOTES = 'https://api.openstreetmap.org/api/0.6/notes.json?'
FRESH_DAYS, NOTE_DAYS, REFS_DAYS = 14, 60, 90
ON_ROAD, NAMED_ROAD, SAME_PLACE, NEAR_TOWN = 60, 150, 150, 25_000  # metres
MAJOR = {'motorway', 'trunk', 'primary', 'secondary', 'tertiary'}
NOT_ROADS = {'footway', 'path', 'steps', 'pedestrian', 'cycleway', 'corridor', 'emergency_bay', 'services', 'rest_area'}


# ---------------------------------------------------------------- geometry
def metres(a, b):
    """Between two (lat, lon) points; flat-earth, fine for the distances here."""
    k = math.cos(math.radians((a[0] + b[0]) / 2)); return 111_320 * math.hypot(a[0] - b[0], (a[1] - b[1]) * k)
def project(p, line):
    """The point of a [(lat, lon), ...] line nearest to p: (distance off it, distance along it, point)."""
    best, run = (math.inf, 0, None), 0
    for a, b in zip(line, line[1:]):
        k = math.cos(math.radians(p[0])); dx, dy = (b[1] - a[1]) * k, b[0] - a[0]; n = dx * dx + dy * dy
        t = 0 if n == 0 else max(0, min(1, ((p[1] - a[1]) * k * dx + (p[0] - a[0]) * dy) / n))
        q = (a[0] + t * (b[0] - a[0]), a[1] + t * (b[1] - a[1])); d, seg = metres(p, q), metres(a, b)
        if d < best[0]: best = (d, run + t * seg, q)
        run += seg
    return best
def along(line, dist):
    for a, b in zip(line, line[1:]):
        seg = metres(a, b)
        if dist <= seg and seg: t = max(0, dist / seg); return (a[0] + t * (b[0] - a[0]), a[1] + t * (b[1] - a[1]))
        dist -= seg
    return line[-1]


# ---------------------------------------------------------------- words
def plain(s):
    """Lower case, no accents or punctuation, and one spelling for the usual short forms."""
    s = unicodedata.normalize('NFKD', str(s or '')).encode('ascii', 'ignore').decode().lower(); s = re.sub(r"\([^)]*\)|'", lambda m: '' if m[0] == "'" else ' ', s)
    s = re.sub(r'\bh-?way\b|\bhiway\b|\bhwy\b', 'highway', re.sub(r'[^a-z0-9/-]+', ' ', s))
    s = re.sub(r'\brds?\b', 'road', re.sub(r'\bbr\b|\bbrdg\b', 'bridge', re.sub(r'\bsta\b', 'santa', re.sub(r'\bsto\b', 'santo', s))))
    return re.sub(r'[\s/-]+', ' ', s).strip()
def town_key(s): return re.sub(r'\b(city of|municipality of|city|capital)\b', ' ', plain(s)).strip()
KM = re.compile(r'\bK(?:M\.?)?\s*0*(\d{1,4})\s*\+\s*\(?\s*(-?\d{1,4})', re.I)
BRIDGE_ID = re.compile(r'\bB\d{5}[A-Z]{2}\b')
def day(s):
    s = re.sub(r'\s+', ' ', str(s or '')).strip()
    for f in ('%Y-%m-%d', '%d %B %Y', '%B %d, %Y', '%d %b %Y'):
        try: return datetime.datetime.strptime(s, f).date().isoformat()
        except ValueError: pass
    return ''


# What a status means on a motorcycle, which counts as a light vehicle. None: open again, not a candidate.
STATUS = [(r'\bNPATV\b|\bNPLV\b|not passable (to )?(all|light)', 'closed'), (r'\bPTHV\b|passable to heavy vehicles', 'closed'),
          (r'\bOLP\b|one[- ]lane|\bPTLV\b|passable (only )?to light|light vehicles? only', 'works'), (r'\bPATV\b|passable (to )?all', None)]
def suggest(text):
    for pattern, s in STATUS:
        if re.search(pattern, text, re.I): return True, s
    return False, None


# ---------------------------------------------------------------- reading reports
def report_rows(rows, report, as_of, link=''):
    """Candidates from the rows of NDRRMC's "ROADS AND BRIDGES" table. The place comes in heading rows above each entry."""
    out, col, where = [], None, {}
    for r in rows:
        r = [re.sub(r'\s+', ' ', c or '').strip() for c in r]; head = [re.sub(r'[^A-Z]', '', c.upper()) for c in r]
        if head and head[0].startswith('REGIONPROVINCE'):
            find = lambda *k: next((i for i, h in enumerate(head) if any(h.startswith(x) for x in k)), None)
            col = {'type': find('TYPE'), 'class': find('CLASSIFICATION'), 'place': find('ROADSECTION'), 'status': find('STATUS'),
                   'since': find('DATEREPORTEDNOTPASSABLE'), 'remarks': find('REMARKS')}
            if None in (col['type'], col['place'], col['status']): col = None  # another table: power, water, airports
            continue
        if col is None or len(r) <= max(v for v in col.values() if v is not None): continue
        got = {k: r[v] if v is not None else '' for k, v in col.items()}
        if got['type'].lower() not in ('road', 'bridge'):  # a heading: region, then PROVINCE, then Town
            t = r[0]
            if not t or t.upper() == 'GRAND TOTAL': continue
            if re.match(r'(REGION\b.*|CAR|NCR|NIR|BARMM|MIMAROPA|CARAGA|CALABARZON)$', t): where = {'region': t}
            elif t == t.upper(): where = {'region': where.get('region', ''), 'province': t.title()}
            else: where = {**where, 'town': re.sub(r'\s*\([^)]*\)', '', t)}
            continue
        known, status = suggest(got['status'])
        if known and status is None: continue
        out.append({'kind': 'report', 'text': got['place'], 'type': got['type'].lower(), 'class': got['class'], 'province': where.get('province', ''),
                    'town': where.get('town', ''), 'barangay': r[0], 'official_status': got['status'], 'suggest': status or 'works',
                    'since': day(got['since']), 'remarks': got['remarks'][:400], 'source': report, 'date': as_of, 'link': link})
    return out
TABLE = re.compile(r'ROADS AND BRIDGES\s+as of\s*\(?\s*([A-Z][a-z]+ \d{1,2}, \d{4})')
def read_pdf(path):
    try: import pdfplumber, pypdfium2  # pypdfium2 comes with pdfplumber
    except ImportError: raise SystemExit('Reading a PDF needs pdfplumber: pip install pdfplumber')
    doc = pypdfium2.PdfDocument(str(path)); text = lambda i: doc[i].get_textpage().get_text_range()
    named = re.compile(r'Sit(?:uational|uation)?\s*Rep(?:ort)?\s*No\.?\s*\d+[^\r\n]*', re.I)  # the cover is often a scan: then the file's name says it
    title = next((m[0].strip() for t in [text(i) for i in range(min(3, len(doc)))] + [re.sub(r'[_\s]+', ' ', pathlib.Path(path).stem)] for m in [named.search(t)] if m), pathlib.Path(path).stem)
    start = next((i for i in range(len(doc)) if TABLE.search(text(i))), None)
    if start is None: raise SystemExit('%s: no "ROADS AND BRIDGES as of (date)" table found' % path)
    as_of = day(TABLE.search(text(start))[1]); doc.close(); rows, ended = [], False
    with pdfplumber.open(path, pages=range(start + 1, start + 61)) as pdf:  # the pages before it, the casualty list included, are never read
        for p in pdf.pages:
            for t in p.find_tables():
                t = t.extract(); head = re.sub(r'[^A-Z]', '', ' '.join(c or '' for c in t[0]).upper()) if t else ''
                if head.startswith('REGIONPROVINCE') and 'ROADSECTION' not in head:  # on the first page the table before, later the one after
                    ended = bool(rows); continue
                if not ended and (rows or 'ROADSECTION' in head): rows += t
            p.close()
            if ended: break
    entries = sum(any((c or '').strip().lower() in ('road', 'bridge') for c in r) for r in rows)
    if not entries: raise SystemExit('%s: the roads table could not be read; has NDRRMC changed its layout?' % path)
    out = report_rows(rows, 'NDRRMC ' + title, as_of)
    print('%s: %d roads and bridges as of %s, %d of them open again' % (pathlib.Path(path).name, entries, as_of, entries - len(out)))
    return out
def read_text(text, source, date, refs):
    """Candidates from an advisory pasted as text: every line about a road, bridge or kilometre that is closed by its own
    words or by the heading above it. A province or town counts only between commas: "Benguet-Nueva Vizcaya Road" is neither."""
    out, province, status = [], '', None; keys = {province_key(p): p for p in refs.provinces}
    for line in (re.sub(r'\s+', ' ', x).strip(' -•*\t') for x in text.splitlines()):
        if not line: continue
        known, s = suggest(line)
        if not known and re.search(r'\b(closed|impassable|not passable)\b', line, re.I): known, s = True, 'closed'
        parts = [x.strip() for x in re.split(r'[,;:()]| - |–|—', line)]; named = [keys[province_key(x)] for x in parts if province_key(x) in keys]
        spot = KM.search(line) or BRIDGE_ID.search(line)
        if not spot and not ROAD_WORD.search(line):  # a heading: a province, or "Closed to traffic:"
            if named: province, status = named[-1], None
            if known: status = s
            continue
        if known and s is None or not (known or status or spot): continue
        here = named[-1] if named else province; towns = [x for x in parts if here and refs.town(x, here) and province_key(x) != province_key(here)]
        out.append({'kind': 'advisory', 'text': line[:300], 'type': 'bridge' if re.search(r'\bbridge\b', line, re.I) else 'road', 'class': '', 'province': here, 'town': towns[-1] if towns else '',
                    'barangay': '', 'official_status': '', 'suggest': (s if known else status) or 'works', 'since': '', 'remarks': '', 'source': source, 'date': date, 'link': ''})
    return out
ROADS = r'(?:roads?|rd|highway|hwy|bridge|street|st|avenue|ave|lane|kalsada|dalan|karsada|tulay|taytayan)'
SHUT = r'(?:closed|closure|blocked|sarado|sirado|impassable|not passable|landslide|rock ?slide|collapsed|washed out|detour|guho|guba|road ?works?)'
ROAD_WORD = re.compile(r'(?i)\b%s\b' % ROADS)
SHUT_ROAD = re.compile(r'(?i)\b(?:%s\W+(?:[\w-]+\W+){0,4}?%s|%s\W+(?:[\w-]+\W+){0,4}?%s)\b' % (ROADS, SHUT, SHUT, ROADS))
def read_notes(features, today):
    """Recent open OpenStreetMap notes about a closed road. Anyone can write one, so they are only a hint."""
    out = []
    for f in features:
        p = f['properties']; said = (p.get('comments') or [{}])[0].get('text', ''); made = p.get('date_created', '')[:10]
        if p.get('status') != 'open' or not day(made) or (today - datetime.date.fromisoformat(made)).days > NOTE_DAYS: continue
        if not SHUT_ROAD.search(said): continue
        lon, lat = f['geometry']['coordinates']
        out.append({'kind': 'note', 'text': re.sub(r'\s+', ' ', said)[:300], 'type': 'road', 'class': '', 'province': '', 'town': '', 'barangay': '', 'official_status': '',
                    'suggest': 'works', 'since': '', 'remarks': '', 'source': 'OpenStreetMap note %d' % p['id'], 'date': made,
                    'link': 'https://www.openstreetmap.org/note/%d' % p['id'], 'options': [{'lat': lat, 'lon': lon, 'how': 'where the note was put', 'road': '', 'sure': False}]})
    return out


# ---------------------------------------------------------------- finding the place
SAME_PROVINCE = {'mountain province': 'mt province', 'maguindanao del sur': 'maguindanao', 'maguindanao del norte': 'maguindanao', 'north cotabato': 'cotabato',
                 'compostela valley': 'davao de oro', 'western samar': 'samar', 'ncr': 'metro manila', 'national capital region': 'metro manila'}
def province_key(s): s = plain(s); return ' '.join(sorted(SAME_PROVINCE.get(s, s).split()))  # "Occidental Mindoro" is "Mindoro Occidental" at DPWH
class Refs:
    """DPWH's kilometre posts [km, lat, lon, section, road, province] and bridges [id, name, lat, lon, town, road, province]."""
    def __init__(self, posts, bridges, towns, lines_of):
        self.posts, self.bridges, self.towns, self.lines_of = posts, bridges, towns, lines_of; self.sections = {}
        for p in posts: self.sections.setdefault(p[3], []).append(p)
        self.provinces = sorted({p[5] for p in posts if p[5]} | {'Mountain Province', 'Occidental Mindoro', 'Oriental Mindoro'})
    def town(self, name, province):
        """The (lat, lon) of a town, or None. Names repeat, so it has to be the only one, or the one beside a national road of its province."""
        same = [(t['lat'], t['lon']) for t in self.towns if town_key(t['name']) == town_key(name)] if name else []
        if province:
            near = [p for p in self.posts if province_key(p[5]) == province_key(province)]
            if near:
                ranked = sorted((min(metres(t, (p[1], p[2])) for p in near), t) for t in same)
                return ranked[0][1] if ranked and ranked[0][0] < NEAR_TOWN else None
        return same[0] if len(same) == 1 else None
    def km(self, section, mark):
        """The spot `mark` metres into the road's kilometre count (K0263+200 is 263200) on one section, along the road's own line; or None."""
        posts = sorted({p[0]: p for p in self.sections[section]}.values(), key=lambda p: abs(p[0] * 1000 + 500 - mark))[:2]
        if len(posts) < 2 or abs(posts[0][0] * 1000 - mark) > 3000: return None
        a, b = posts
        for line in self.lines_of(section):
            da, ma, _ = project((a[1], a[2]), line); db, mb, _ = project((b[1], b[2]), line)
            if max(da, db) > 200: continue
            scale = (mb - ma) / ((b[0] - a[0]) * 1000); at = ma + (mark - a[0] * 1000) * scale
            if .5 < abs(scale) < 1.5 and -50 <= at <= project(line[-1], line)[1] + 50: return along(line, max(0, at))
        return None
    def options(self, c, town):
        """Every place a candidate may be. "sure" only for a bridge by its DPWH number; rank() decides on the others."""
        text = c['text'] + ' ' + c.get('remarks', ''); bridge = lambda b, how, sure: {'lat': b[2], 'lon': b[3], 'how': how, 'road': b[5] or '', 'bridge': b[1] or '', 'sure': sure}
        m = BRIDGE_ID.search(text); hit = [b for b in self.bridges if m and b[0] == m[0]]
        if hit: return [bridge(hit[0], 'DPWH bridge ' + m[0], True)]
        marks = [int(k) * 1000 + int(o) for k, o in KM.findall(c['text'])]
        if marks:
            mark = sum(marks[:2]) / 2 if len(marks) > 1 and abs(marks[0] - marks[1]) < 5000 else marks[0]; out = []
            for section, posts in self.sections.items():
                near = [p for p in posts if abs(p[0] * 1000 - mark) <= 3000]
                if not near or not (any(metres(town, (p[1], p[2])) <= NEAR_TOWN + 3000 for p in near) if town else c['province'] and province_key(near[0][5]) == province_key(c['province'])): continue
                spot = self.km(section, mark)
                if not spot or town and metres(town, spot) > NEAR_TOWN or any(metres(spot, (o['lat'], o['lon'])) <= SAME_PLACE for o in out): continue
                road = near[0][4] or ''; words = set(plain(road).split())
                out.append({'lat': spot[0], 'lon': spot[1], 'how': 'DPWH kilometre %d+%03d' % divmod(round(mark), 1000), 'road': road, 'sure': False, 'named': len(words) > 1 and words <= set(plain(c['text']).split())})
            return out
        # A bridge by name, only within its own province, and only sure within its own town: names repeat all over the country.
        said = ' %s ' % plain(text); out = []
        for b in self.bridges:
            name = re.sub(r'\b(bridge|parallel|\d+)\b', ' ', plain(b[1])); name = ' '.join(name.split())
            if len(name) > 3 and ' %s bridge ' % name in said and c['province'] and province_key(b[6]) == province_key(c['province']):
                out.append(bridge(b, 'DPWH bridge of that name in ' + (b[4] or 'the province').title(), bool(c['town']) and town_key(b[4]) == town_key(c['town'])))
        own = [o for o in out if o['sure']]
        for o in own: o['sure'] = len(own) == 1
        return own or out
def rank(c, opts, town, village):
    """Likeliest first. A kilometre count repeats on many roads, so a place found by one is sure only when the report also
    names that road, or the barangay it names lies clearly nearest to it."""
    if not opts or 'named' not in opts[0]: return opts
    anchor = village or town
    for o in opts: o['away'] = round(metres(anchor, (o['lat'], o['lon']))) if anchor else None
    opts.sort(key=lambda o: (not o['named'], o['away'] or 0)); first, rest = opts[0], opts[1:]
    alone = first['named'] and not any(o['named'] for o in rest)
    first['sure'] = bool(town) and (alone or bool(village) and first['away'] <= 3000 and all(o['away'] > 3 * first['away'] for o in rest))
    return opts if not first['sure'] else [first]


def get(url, **q):
    if q: url += ('&' if '?' in url else '?') + urllib.parse.urlencode(q)
    with urllib.request.urlopen(urllib.request.Request(url, headers=AGENT), timeout=60) as r: return r.read()
def layer(path, fields, where='1=1', geometry=False):
    """Every record of a DPWH layer, page by page: its fields, then its geometry."""
    out, n = [], 0
    while True:
        j = json.loads(get(DPWH + path + '/query', where=where, outFields=','.join(fields), outSR=4326, returnGeometry='true', resultOffset=n, orderByFields='OBJECTID', f='json'))
        if 'error' in j: raise SystemExit('DPWH map service: %s' % j['error'].get('message'))
        for f in j['features']: g = f.get('geometry') or {}; out.append([f['attributes'][x] for x in fields] + [g.get('paths') if geometry else (g.get('y'), g.get('x'))])
        n += len(j['features'])
        if not j.get('exceededTransferLimit') or not j['features']: return out
def load_refs():
    f = WORK / 'dpwh.json'
    if not f.is_file() or time.time() - f.stat().st_mtime > REFS_DAYS * 86400:
        print('fetching DPWH kilometre posts and bridges (once every %d days)' % REFS_DAYS, flush=True)
        posts = [[int(re.sub(r'\D', '', k)), round(g[0], 6), round(g[1], 6), s, road, prov] for k, s, road, prov, g in
                 layer('Kilometer_Post/FeatureServer/0', ['KM_POST', 'SECTION_ID', 'ROAD_NAME', 'PROVINCE']) if g[0] and re.search(r'\d', k or '')]
        bridges = [[i, n, round(g[0], 6), round(g[1], 6), t, road, prov] for i, n, t, road, prov, g in
                   layer('Detailed_Bridge_Inventory_Final/FeatureServer/1', ['BRIDGE_ID', 'BR_NAME', 'MUNICIPAL', 'ROAD_NAME', 'PROVINCE']) if g[0] and i]
        if len(posts) < 20_000 or len(bridges) < 5_000: raise SystemExit('DPWH layers came back short: %d posts, %d bridges' % (len(posts), len(bridges)))
        WORK.mkdir(parents=True, exist_ok=True); f.write_text(json.dumps({'posts': posts, 'bridges': bridges}), encoding='utf-8')
    j = json.loads(f.read_text(encoding='utf-8')); kept = WORK / 'lines.json'
    lines = json.loads(kept.read_text(encoding='utf-8')) if kept.is_file() and kept.stat().st_mtime >= f.stat().st_mtime else {}
    def lines_of(section):
        if section not in lines:
            lines[section] = [[(y, x) for x, y, *_ in p] for r in layer('Road_Classification/FeatureServer/1', ['SECTION_ID'], "SECTION_ID='%s'" % re.sub(r'\W', '', section or ''), True) for p in r[1] or []]
            kept.write_text(json.dumps(lines), encoding='utf-8')
        return lines[section]
    return Refs(j['posts'], j['bridges'], json.loads((ROOT / 'app/src/main/assets/overview/towns.json').read_text(encoding='utf-8')), lines_of)


GENERIC = {'road', 'highway', 'street', 'avenue', 'national', 'bridge', 'jct', 'junction', 'boundary', 'bdry', 'coastal', 'del', 'de', 'sur', 'norte', 'the', 'of', 'city'}
def alike(a, b):
    """Whether two names are of the same road: at least half of the shorter one's telling words are shared."""
    a, b = set(plain(a).split()) - GENERIC, set(plain(b).split()) - GENERIC; return bool(a and b) and len(a & b) * 2 >= min(len(a), len(b))
class Roads:
    """The roads and places of Daanvia's live maps, square by square."""
    def __init__(self): self.index = None; self.squares = {}
    def square(self, lat, lon):
        """(roads, places) of the map square a point is in."""
        if self.index is None: self.index = json.loads(get(MAPS + 'maps/areas-current.json'))
        c = next((c for c in self.index['cells'] if c['box'][0] <= lon <= c['box'][2] and c['box'][1] <= lat <= c['box'][3]), None)
        if not c: return [], []
        if c['id'] not in self.squares:
            f = WORK / 'squares' / c['file']
            if not f.is_file(): f.parent.mkdir(parents=True, exist_ok=True); f.write_bytes(get(MAPS + self.index['release'] + '/' + c['file']))
            with zipfile.ZipFile(io.BytesIO(f.read_bytes())) as z: self.squares[c['id']] = json.loads(z.read('roads.geojson'))['features'], json.loads(z.read('places.json'))
        return self.squares[c['id']]
    def snap(self, lat, lon, road='', major=False):
        """The nearest point on a road riders can use: (metres away, lat, lon, road name), or None. For a national road
        (`major`) that is the road of that name within 150 m, as DPWH's lines can be off in the mountains, or else a big one."""
        best = {}
        for f in self.square(lat, lon)[0]:
            kind, name = f['properties'].get('kind', ''), f['properties'].get('name', '')
            if kind in NOT_ROADS or f['geometry']['type'] != 'LineString': continue
            line = [(y, x) for x, y, *_ in f['geometry']['coordinates']]
            if not (min(y for y, _ in line) - .02 < lat < max(y for y, _ in line) + .02 and min(x for _, x in line) - .02 < lon < max(x for _, x in line) + .02): continue
            d, _, q = project((lat, lon), line)
            for group, fits in (('any', True), ('major', kind in MAJOR), ('named', kind in MAJOR and alike(name, road))):
                if fits and (group not in best or d < best[group][0]): best[group] = (d, round(q[0], 5), round(q[1], 5), name)
        if major and 'named' in best and best['named'][0] <= NAMED_ROAD: return (0,) + best['named'][1:]
        if major and 'major' in best and best['major'][0] <= ON_ROAD: return best['major']
        return best.get('any')
    def village(self, names, town):
        """Where a barangay or sitio is, by the first of `names` our maps know within reach of the town; or None."""
        for n in names:
            same = [(metres(town, (p['lat'], p['lon'])), (p['lat'], p['lon'])) for p in self.square(*town)[1] if plain(p.get('name')) == plain(n)] if plain(n) else []
            if same and min(same)[0] <= NEAR_TOWN: return min(same)[1]
        return None


# ---------------------------------------------------------------- the review list
def title(c, o):
    """What the rider would see: the bridge or road, then the town."""
    m = re.search(r"((?:[A-Z][\w.'ñÑ-]*[ -]+){1,4}Bridge)\b", c['text'] + ' ' + c.get('remarks', '')); name = ''; first = c['text'].split(',')[0]
    if o.get('bridge'): name = re.sub(r'\bBr\.?(?=\s|$)', 'Bridge', o['bridge']).strip()
    elif c['type'] == 'bridge' and m: name = re.sub(r'^(?:The|At|On|In) ', '', m[1])
    name = name or o.get('on') or re.sub(r'\bRd\.?(?=\s|$)', 'Road', o.get('road') or '') or (first if ROAD_WORD.search(first) else c['text'])[:60]
    return ', '.join(x for x in (name, c['town']) if x and not (x == c['town'] and plain(x) in plain(name)))
def prepare(cands, refs, roads, listed, today):
    """Places every candidate, puts it on a road, and says what a person has to look at."""
    for n, c in enumerate(cands, 1):
        c['n'] = n; kept = []; town = refs.town(c['town'], c['province']); opts = c['options'] if 'options' in c else refs.options(c, town)
        villages = [c['barangay']] + re.findall(r"(?:Brgy|Bgy|Barangay|Sitio)\.?\s*([A-Z][\w'ñÑ-]*(?: [A-Z][\w'ñÑ-]*)*)", c['text'], re.I)
        for o in rank(c, opts, town, roads.village(villages, town) if town and len(opts) > 0 and 'named' in opts[0] else None):
            s = roads.snap(o['lat'], o['lon'], o['road'], 'named' in o or 'bridge' in o)
            if s: o.update(off=round(s[0]), on=s[3], **({'lat': s[1], 'lon': s[2]} if s[0] <= ON_ROAD else {}))
            else: o.update(off=None, on='')
            kept.append(o)
        c['options'] = kept; c['name'] = title(c, kept[0] if len(kept) == 1 else {}); look = c['look'] = []; sure = len(kept) == 1 and kept[0]['sure']
        age = (today - datetime.date.fromisoformat(c['date'])).days if c['date'] else None
        if age is None: look.append('The report has no date.')
        elif age > FRESH_DAYS: look.append('The report is %d days old: check that it still holds.' % age)
        if c['kind'] == 'note': look.append('Anyone can write an OpenStreetMap note: check it with an official report or a rider.')
        if not kept: look.append('No place found: find it on a map and give it with --at.')
        elif len(kept) > 1: look.append('%d places fit: choose one with --option.' % len(kept))
        elif not sure and c['kind'] != 'note': look.append('The place is a guess: check it on a map, then give --option 1.')
        if len(kept) == 1 and (kept[0]['off'] is None or kept[0]['off'] > ON_ROAD): look.append('The place is not on a road in Daanvia’s maps%s: check it on a map.' % ('' if kept[0]['off'] is None else ' (%d m off)' % kept[0]['off']))
        for e in listed:
            if any(metres((o['lat'], o['lon']), (e['lat'], e['lon'])) <= SAME_PLACE for o in kept): look.append('Already on the list as “%s”.' % e['name'])
    return cands
def page(cands, listed, today):
    esc = lambda s: html.escape(str(s or ''), quote=True)
    at = lambda o: '<a href="https://www.openstreetmap.org/?mlat=%.5f&amp;mlon=%.5f#map=17/%.5f/%.5f">%.5f, %.5f</a><br>%s%s' % (o['lat'], o['lon'], o['lat'], o['lon'], o['lat'], o['lon'], esc(o['how']), esc(', on ' + o['on'] if o.get('on') else ''))
    rows = ''.join('<tr><td>%d<td><b>%s</b><br>%s<td class=%s>%s<br><small>%s</small><td>%s<td>%s<br>%s%s<td>%s</tr>' % (
        c['n'], esc(c['name']), esc(' · '.join(x for x in (c['text'], c['remarks'], ', '.join(y for y in (c['barangay'], c['town'], c['province']) if y)) if x)), c['suggest'], c['suggest'], esc(c['official_status']),
        '<br>'.join(('<i>%d</i> ' % k if len(c['options']) > 1 else '') + at(o) for k, o in enumerate(c['options'], 1)) or 'not found', esc(c['source']), esc(c['date'] or 'no date'),
        '<br><a href="%s">open</a>' % esc(c['link']) if c['link'].startswith('https://') else '', '<br>'.join(map(esc, c['look']))) for c in cands)
    soon = [e for e in listed if e['until'] <= (today + datetime.timedelta(days=FRESH_DAYS)).isoformat()]
    return ('<!doctype html><html lang="en"><meta charset="utf-8"><title>Closures to check</title><style>body{font:15px/1.45 system-ui;margin:24px;max-width:1300px}table{border-collapse:collapse}'
            'td,th{border:1px solid #ccc;padding:8px;vertical-align:top;text-align:left}.closed{background:#fde2de}.works{background:#fff3cf}</style><h1>Closures to check, %s</h1>'
            '<p>Nothing here is on riders’ phones. Check each one, then:<br><code>python tools/gather_closures.py approve NUMBER --as closed --until 2027-01-31</code></p>%s'
            '<table><tr><th>No.<th>Place<th>Suggested<th>Where<th>Source<th>Look at</tr>%s</table></html>') % (
            today, '<p><b>Running out within %d days, look at them again:</b> %s</p>' % (FRESH_DAYS, esc('; '.join('%s (%s)' % (e['name'], e['until']) for e in soon))) if soon else '', rows)


def dump(data):
    """closures.json the way it is written by hand: one field a line, lat and lon together."""
    q = lambda s: json.dumps(s, ensure_ascii=False)
    one = lambda e: '  {\n   "name": %s,\n   "lat": %.5f, "lon": %.5f,\n   "status": %s,\n   "until": %s,\n   "source": %s\n  }' % (q(e['name']), e['lat'], e['lon'], q(e['status']), q(e['until']), q(e['source']))
    return '{\n "version": %d,\n "updated": %s,\n "closures": [\n%s\n ]\n}\n' % (data['version'], q(data['updated']), ',\n'.join(map(one, data['closures'])))
def approve(c, data, status, until, today, roads, option=None, at=None, name='', confirmed=''):
    """The closures.json data with this candidate added; stops with the reason when it may not be."""
    if not day(until) or until < today.isoformat(): raise SystemExit('--until must be a coming date, YYYY-MM-DD')
    fresh = c['kind'] != 'note' and c['date'] and 0 <= (today - datetime.date.fromisoformat(c['date'])).days <= FRESH_DAYS
    if status == 'closed' and not (fresh or confirmed): raise SystemExit('closed needs an official report from the last %d days, or --confirmed "who checked it, and when"' % FRESH_DAYS)
    if at: lat, lon = at
    else:
        if option is None and len(c['options']) == 1 and not c['options'][0]['sure']: raise SystemExit('the place is not certain: check it on a map, then give --option 1 or --at LAT,LON')
        if option is None and len(c['options']) != 1: raise SystemExit('%s: give %s' % ('no place found' if not c['options'] else '%d places fit' % len(c['options']), '--at LAT,LON' if not c['options'] else '--option NUMBER'))
        if option is not None and not 1 <= option <= len(c['options']): raise SystemExit('there is no option %d' % option)
        o = c['options'][(option or 1) - 1]; lat, lon = o['lat'], o['lon']
    s = roads.snap(lat, lon)
    if not s or s[0] > ON_ROAD: raise SystemExit('that point is %s: give one on the road itself with --at' % ('%d m from the nearest road in Daanvia’s maps' % s[0] if s else 'outside Daanvia’s maps'))
    for e in data['closures']:
        if metres((s[1], s[2]), (e['lat'], e['lon'])) <= SAME_PLACE: raise SystemExit('already on the list as “%s”: change that entry instead' % e['name'])
    source = '%s, %s.' % (c['source'], c['date'] or 'no date') + (' Confirmed: %s.' % confirmed.strip(' .') if confirmed else '')
    return {**data, 'updated': today.isoformat(), 'closures': data['closures'] + [{'name': (name or c['name']).strip(), 'lat': s[1], 'lon': s[2], 'status': status, 'until': until, 'source': source}]}


def note_features():
    """Open notes over the whole country: eight boxes, as the server takes at most 25 square degrees at once."""
    out = {}
    for x in (116.9, 121.85):
        for y in (4.5, 8.7, 12.9, 17.1):
            for f in json.loads(get(NOTES, bbox='%s,%s,%s,%s' % (x, y, x + 4.95, min(y + 4.2, 21.2)), limit=10000, closed=0))['features']: out[f['properties']['id']] = f
    return list(out.values())
def main(argv=None):
    ap = argparse.ArgumentParser(description=__doc__.split('\n\n')[0]); sub = ap.add_subparsers(dest='step', required=True)
    f = sub.add_parser('find'); f.add_argument('files', nargs='*'); f.add_argument('--notes', action='store_true'); f.add_argument('--source', default=''); f.add_argument('--date', default='')
    a = sub.add_parser('approve'); a.add_argument('n', type=int); a.add_argument('--as', dest='status', required=True, choices=('closed', 'works')); a.add_argument('--until', required=True)
    a.add_argument('--option', type=int); a.add_argument('--at'); a.add_argument('--name', default=''); a.add_argument('--confirmed', default='')
    a = ap.parse_args(argv); today = datetime.date.today(); data = json.loads(LIST.read_text(encoding='utf-8')); store = WORK / 'candidates.json'
    if a.step == 'approve':
        if not store.is_file(): raise SystemExit('run find first')
        c = next((x for x in json.loads(store.read_text(encoding='utf-8')) if x['n'] == a.n), None)
        if not c: raise SystemExit('there is no candidate %d' % a.n)
        at = None
        if a.at:
            m = re.fullmatch(r'\s*(-?\d+\.?\d*)\s*,\s*(-?\d+\.?\d*)\s*', a.at)
            if not m: raise SystemExit('--at must be LAT,LON')
            at = float(m[1]), float(m[2])
        before = LIST.read_bytes(); new = approve(c, data, a.status, a.until, today, Roads(), a.option, at, a.name, a.confirmed)
        LIST.write_bytes(dump(new).encode('utf-8'))
        if subprocess.run([sys.executable, str(ROOT / 'tools' / 'check_closures.py')]).returncode: LIST.write_bytes(before); raise SystemExit('not added: closures.json is as it was')
        e = new['closures'][-1]; print('added %s (%s until %s) at %.5f, %.5f. Phones get it once closures.json is pushed to main.' % (e['name'], e['status'], e['until'], e['lat'], e['lon'])); return
    if not a.files and not a.notes: raise SystemExit('nothing to read: give a report, a text file or --notes')
    for x in a.files:
        if not pathlib.Path(x).is_file(): raise SystemExit('no such file: ' + x)
    texts = [x for x in a.files if not x.lower().endswith('.pdf')]
    if texts and not (a.source and day(a.date)): raise SystemExit('a pasted advisory needs --source and --date (YYYY-MM-DD)')
    refs = load_refs(); cands = []
    for x in a.files:
        got = read_pdf(x) if x.lower().endswith('.pdf') else read_text(pathlib.Path(x).read_text(encoding='utf-8-sig'), a.source, a.date, refs)
        print('%s: %d possible closures' % (pathlib.Path(x).name, len(got)), flush=True); cands += got
    if a.notes: got = read_notes(note_features(), today); print('OpenStreetMap notes: %d possible closures' % len(got), flush=True); cands += got
    prepare(cands, refs, Roads(), data['closures'], today); WORK.mkdir(parents=True, exist_ok=True)
    store.write_text(json.dumps(cands, indent=1, ensure_ascii=False), encoding='utf-8'); (WORK / 'candidates.html').write_text(page(cands, data['closures'], today), encoding='utf-8')
    print('%d to check, %d placed on a road: open %s' % (len(cands), sum(len(c['options']) == 1 and c['options'][0]['off'] is not None and c['options'][0]['off'] <= ON_ROAD for c in cands), WORK / 'candidates.html'))


if __name__ == '__main__': main()
