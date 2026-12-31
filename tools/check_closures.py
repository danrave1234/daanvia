"""Check closures/closures.json before phones read it: python tools/check_closures.py [FILE]"""
import datetime, json, pathlib, sys

file = pathlib.Path(sys.argv[1]) if len(sys.argv) > 1 else pathlib.Path(__file__).parents[1] / 'closures' / 'closures.json'
data = json.loads(file.read_text(encoding='utf-8')); bad = []; seen = set(); today = datetime.date.today()
if data.get('version') != 1: bad.append('version must be 1')
try: datetime.date.fromisoformat(data.get('updated', ''))
except ValueError: bad.append('updated is not a YYYY-MM-DD date')
for n, c in enumerate(data.get('closures', [])):
    who = '%d (%s)' % (n + 1, c.get('name'))
    if not str(c.get('name', '')).strip() or not str(c.get('source', '')).strip(): bad.append(who + ': name and source are required')
    if c.get('status') not in ('closed', 'works'): bad.append(who + ': status must be closed or works')
    if not (isinstance(c.get('lat'), (int, float)) and isinstance(c.get('lon'), (int, float)) and 4.5 <= c['lat'] <= 21.2 and 116.9 <= c['lon'] <= 126.7):
        bad.append(who + ': lat, lon must be in the Philippines'); continue
    if (c['lat'], c['lon']) in seen: bad.append(who + ': listed twice')
    seen.add((c['lat'], c['lon']))
    try: until = datetime.date.fromisoformat(c.get('until', ''))
    except ValueError: bad.append(who + ': until is not a YYYY-MM-DD date'); continue
    if until > today + datetime.timedelta(days=366): bad.append(who + ': until is more than a year away')
    if until < today: print('expired, no longer used: ' + who)
if bad: raise SystemExit('\n'.join(bad))
print('%d entries, all fine' % len(data['closures']))
