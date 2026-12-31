"""Tests for gather_closures.py on made-up roads and reports (no network, no extra packages).

usage: python tools/test_gather_closures.py
"""
import datetime, json, pathlib, sys, unittest
sys.path.insert(0, str(pathlib.Path(__file__).parent))
import gather_closures as g

TODAY = datetime.date(2026, 7, 30)
HEAD = ['REGION | PROVINCE | CITY /MUNICIPALITY | BARANGAY', '', 'TYPE', 'CLASSIFICATION', 'ROAD SECTION/BRIDG E', 'STATUS', 'DATE REPORTED (passable)',
        'TIME REPORTED (passable)', 'DATE REPORTED (not passable)', 'TIME REPORTED (not passable)', 'REMARKS']
def head(name, n='1'): return [name, n] + [''] * 9
def row(barangay, kind, place, status, remarks=''): return [barangay, '', kind, 'National (primary)', place, status, '', '', '24 July 2026', '', remarks]

# Northvale's road runs north for 5 km, then east for 5 km: a straight line between its posts would leave it.
BEND = [(10.0, 124.0), (10.0449, 124.0), (10.0449, 124.0456)]
STRAIGHT = [(10.0, 124.1), (10.0898, 124.1)]
def refs(posts=None, bridges=None, lines=None):
    posts = posts or [[k, *g.along(BEND, (k - 100) * 1000), 'S1', 'Northvale-Eastvale Rd', 'South Province'] for k in range(100, 110) if k not in (104, 105)] + \
        [[k, *g.along(STRAIGHT, (k - 100) * 1000), 'S2', 'Farside Rd', 'South Province'] for k in range(100, 110)]
    bridges = bridges or [['B00001XX', 'Alto Br.', 10.02, 124.0, 'Northvale', 'Northvale-Eastvale Rd', 'South Province'], ['B00002XX', 'Bajo Br.', 10.03, 124.0, 'Eastvale', 'Northvale-Eastvale Rd', 'South Province'],
                          ['B00003XX', 'Bajo Br.', 12.0, 122.0, 'Elsewhere', 'Other Rd', 'Province']]
    towns = [{'name': "North'vale", 'lat': 10.01, 'lon': 124.001}, {'name': 'San Juan', 'lat': 10.05, 'lon': 124.02}, {'name': 'San Juan', 'lat': 15.0, 'lon': 120.0}]
    lines = lines or {'S1': [BEND], 'S2': [STRAIGHT]}; return g.Refs(posts, bridges, towns, lambda s: lines[s])
class FakeRoads(g.Roads):
    def __init__(self, places=()):
        road = lambda name, line, kind='primary': {'properties': {'name': name, 'kind': kind}, 'geometry': {'type': 'LineString', 'coordinates': [[x, y] for y, x in line]}}
        self.roads = [road('Northvale-Eastvale Road', BEND), road('Farside Road', STRAIGHT), road('', [(10.02, 124.0001), (10.02, 124.01)], 'footway'), road('Lane', [(10.021, 124.0004), (10.021, 124.01)], 'residential')]
        self.places = [{'name': n, 'lat': a, 'lon': o} for n, a, o in places]
    def square(self, lat, lon): return self.roads, self.places
def find(rows, roads=None, r=None, listed=(), today=TODAY): return g.prepare(g.report_rows(rows, 'NDRRMC test', '2026-07-29'), r or refs(), roads or FakeRoads(), list(listed), today)
def report(*rows, province='SOUTH PROVINCE', town='Northvale'): return [HEAD, head('GRAND TOTAL'), head('REGION 1'), head(province), head(town), *rows]


class Reading(unittest.TestCase):
    def test_only_what_still_stops_a_motorcycle_is_listed(self):
        got = g.report_rows(report(row('A', 'Road', 'one', 'PATV - PASSABLE ALL TYPES VEHICLES'), row('B', 'Road', 'two', 'NPATV - NOT PASSABLE ALL TYPES VEHICLES'), row('C', 'Road', 'three', 'NPLV - NOT PASSABLE LIGHT VEHICLES'),
                                   row('D', 'Bridge', 'four', 'OLP - ONE LANE PASSABLE'), row('E', 'Road', 'five', 'PTLV - PASSABLE TO LIGHT VEHICLES'), row('F', 'Road', 'six', 'SOMETHING NEW')), 'r', '2026-07-29')
        self.assertEqual([('two', 'closed'), ('three', 'closed'), ('four', 'works'), ('five', 'works'), ('six', 'works')], [(c['text'], c['suggest']) for c in got])
        self.assertEqual({('South Province', 'Northvale', '2026-07-24')}, {(c['province'], c['town'], c['since']) for c in got})
    def test_a_new_region_or_province_forgets_the_town_before_it(self):
        got = g.report_rows(report() + [head('REGION 2'), head('WEST PROVINCE'), row('', 'Road', 'x', 'NPATV')], 'r', '')
        self.assertEqual(('West Province', ''), (got[0]['province'], got[0]['town']))
    def test_the_tables_after_the_roads_are_not_read(self):
        power = ['REGION | PROVINCE | CITY /MUNICIPALITY | BARANGAY', '', 'TYPE', 'SERVICE PROVIDER', 'DATE OF INTERRUPTION', 'TIME', 'DATE RESTORED', 'TIME', 'REMARKS']
        self.assertEqual([], g.report_rows(report() + [power, ['X', '', 'Road', '', '', '', '', '', '']], 'r', ''))
    def test_a_pasted_advisory_takes_status_and_province_from_its_headings(self):
        got = g.read_text('South Province\nClosed to traffic:\nNorthvale-Eastvale Road, K0101+500, North\'vale\nFarside-Province Road, Brgy. Uno - road cut\nLight vehicles only:\n- Farside Road, K0102+000\n'
                          'All other roads are passable to all types of vehicles.', 'DPWH', '2026-07-29', refs())
        self.assertEqual([('closed', "North'vale"), ('closed', ''), ('works', '')], [(c['suggest'], c['town']) for c in got]); self.assertEqual({'South Province'}, {c['province'] for c in got})
    def test_notes_need_a_closed_road_and_to_be_recent(self):
        note = lambda n, text, made='2026-07-20', status='open': {'geometry': {'coordinates': [124.0, 10.02]}, 'properties': {'id': n, 'status': status, 'date_created': made + ' 01:02:03 UTC', 'comments': [{'text': text}]}}
        got = g.read_notes([note(1, 'Rockslide along the Northvale-Eastvale Road'), note(2, 'The museum on Uno Street, open daily and with a fee for visitors, is closed'), note(3, 'Road closed', '2026-01-01'),
                            note(4, 'Road closed', status='closed'), {**note(5, ''), 'properties': {'id': 5, 'status': 'open', 'date_created': 'x', 'comments': []}}], TODAY)
        self.assertEqual(['OpenStreetMap note 1'], [c['source'] for c in got]); self.assertEqual('works', got[0]['suggest'])


class Placing(unittest.TestCase):
    def test_a_kilometre_follows_the_bends_of_the_road(self):
        for flipped in (False, True):  # the line may be drawn against the kilometre count, or start with a stray piece
            line = BEND[::-1] if flipped else BEND; spot = refs(lines={'S1': [[(11.0, 125.0), (11.1, 125.0)], line], 'S2': [STRAIGHT]}).km('S1', 104_990)
            self.assertLess(g.metres(spot, BEND[1]), 60)
    def test_no_place_beyond_the_road_or_without_its_line(self):
        self.assertIsNone(refs().km('S1', 115_000)); self.assertIsNone(refs().km('S1', 98_000)); self.assertIsNone(refs(lines={'S1': [], 'S2': []}).km('S1', 101_000))
    def test_a_bridge_number_is_certain(self):
        c = find(report(row('', 'Bridge', 'B00002XX - Bajo Br', 'NPATV')))[0]
        self.assertEqual((1, True, 'Bajo Bridge, Northvale'), (len(c['options']), c['options'][0]['sure'], c['name'])); self.assertEqual((10.03, 124.0), (c['options'][0]['lat'], c['options'][0]['lon']))
    def test_a_bridge_name_is_certain_only_in_its_own_town(self):
        c = find(report(row('', 'Bridge', '', 'NPATV', 'The Alto Bridge was damaged')))[0]; self.assertEqual([True], [o['sure'] for o in c['options']])
        c = find(report(row('', 'Bridge', '', 'NPATV', 'The Bajo Bridge was damaged')))[0]; self.assertEqual([False], [o['sure'] for o in c['options']]); self.assertIn('a guess', ' '.join(c['look']))
    def test_a_kilometre_on_two_roads_is_left_to_a_person(self):
        c = find(report(row('Uno', 'Road', 'K0102+000', 'NPATV')))[0]
        self.assertEqual(2, len(c['options'])); self.assertFalse(any(o['sure'] for o in c['options']))
    def test_the_road_or_the_barangay_named_in_the_report_settles_it(self):
        c = find(report(row('', 'Road', 'Northvale-Eastvale Road, K0102+000', 'NPATV')))[0]; self.assertEqual(['Northvale-Eastvale Rd'], [o['road'] for o in c['options'] if o['sure']])
        c = find(report(row('Uno', 'Road', 'K0102+000', 'NPATV')), FakeRoads([('Uno', 10.018, 124.1005)]))[0]; self.assertEqual(['Farside Rd'], [o['road'] for o in c['options'] if o['sure']])
    def test_an_unknown_town_or_a_province_with_a_similar_name_never_gives_a_certain_place(self):
        c = find(report(row('', 'Road', 'K0102+000', 'NPATV'), town='Nowhere'))[0]; self.assertFalse(any(o['sure'] for o in c['options']))
        c = find(report(row('', 'Road', 'K0102+000', 'NPATV'), province='PROVINCE', town='Nowhere'))[0]; self.assertEqual([], c['options']); self.assertIn('No place found', ' '.join(c['look']))
    def test_towns_that_share_a_name_need_the_province(self):
        self.assertEqual((10.05, 124.02), refs().town('San Juan', 'South Province')); self.assertIsNone(refs().town('San Juan', '')); self.assertIsNotNone(refs().town('Northvale City', 'South Province'))
    def test_the_point_goes_onto_a_road_riders_use(self):
        r = FakeRoads(); self.assertEqual('Lane', r.snap(10.0203, 124.005)[3])  # not the footway beside it
        self.assertEqual('Northvale-Eastvale Road', r.snap(10.021, 124.0006, 'Northvale-Eastvale Rd', True)[3]); self.assertIsNone(r.snap(11, 125))
    def test_old_reports_and_listed_places_are_pointed_out(self):
        c = find(report(row('', 'Bridge', 'B00001XX', 'NPATV')), listed=[{'name': 'Alto Bridge', 'lat': 10.0201, 'lon': 124.0, 'until': '2026-08-30'}], today=datetime.date(2026, 9, 1))[0]
        self.assertIn('34 days old', ' '.join(c['look'])); self.assertIn('Already on the list', ' '.join(c['look']))


class Approving(unittest.TestCase):
    def setUp(self): self.data = {'version': 1, 'updated': '2026-01-01', 'closures': [{'name': 'Old', 'lat': 10.06, 'lon': 124.1, 'status': 'works', 'until': '2026-09-01', 'source': 's'}]}
    def ok(self, c, status='closed', until='2026-08-30', today=TODAY, **k): return g.approve(c, self.data, status, until, today, FakeRoads(), **k)['closures'][-1]
    def test_a_certain_fresh_report_is_added_with_its_source(self):
        e = self.ok(find(report(row('', 'Bridge', 'B00001XX', 'NPATV')))[0])
        self.assertEqual({'name': 'Alto Bridge, Northvale', 'lat': 10.02, 'lon': 124.0, 'status': 'closed', 'until': '2026-08-30', 'source': 'NDRRMC test, 2026-07-29.'}, e); self.assertEqual(1, len(self.data['closures']))
    def test_closed_needs_a_fresh_report_or_someone_who_checked(self):
        c = find(report(row('', 'Bridge', 'B00001XX', 'NPATV')))[0]; late = datetime.date(2026, 8, 20)
        with self.assertRaises(SystemExit): self.ok(c, today=late)
        self.assertIn('Confirmed: rider, 19 August 2026.', self.ok(c, today=late, confirmed='rider, 19 August 2026')['source']); self.assertEqual('works', self.ok(c, 'works', today=late)['status'])
        with self.assertRaises(SystemExit): self.ok({**c, 'kind': 'note'})
        with self.assertRaises(SystemExit): self.ok({**c, 'date': ''})
    def test_a_place_that_is_not_certain_has_to_be_chosen(self):
        c = find(report(row('', 'Road', 'K0102+000', 'NPATV')))[0]
        for bad in ({}, {'option': 3}, {'option': 0}):
            with self.assertRaises(SystemExit): self.ok(c, **bad)
        self.assertAlmostEqual(10.018, self.ok(c, option=1)['lat'], 3)
        guess = find(report(row('', 'Bridge', '', 'NPATV', 'The Bajo Bridge was damaged')))[0]
        with self.assertRaises(SystemExit): self.ok(guess)
        self.assertEqual(10.03, self.ok(guess, option=1)['lat'])
    def test_a_point_off_the_road_a_repeat_or_a_past_date_is_refused(self):
        c = find(report(row('', 'Bridge', 'B00001XX', 'NPATV')))[0]
        for bad in ({'at': (10.03, 124.05)}, {'at': (12.0, 121.0)}, {'at': (10.0601, 124.1)}, {'until': '2026-07-29'}, {'until': 'soon'}):
            with self.assertRaises(SystemExit): self.ok(c, **bad)
        self.assertEqual(124.0, self.ok(c, at=(10.03, 124.0004))['lon'])
    def test_the_list_keeps_its_layout(self):
        text = g.LIST.read_text(encoding='utf-8'); self.assertEqual(text, g.dump(json.loads(text)))
    def test_the_page_shows_text_from_outside_as_text(self):
        c = find(report(row('', 'Road', '<script>alert(1)</script>', 'NPATV')))[0]; c['link'] = 'javascript:alert(1)'; p = g.page([c], [], TODAY)
        self.assertNotIn('<script', p); self.assertNotIn('javascript:', p); self.assertIn('&lt;script&gt;', p)


if __name__ == '__main__': unittest.main()
