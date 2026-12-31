"""Build the one country-wide routing graph that tools/build_grid.py cuts into map squares.

usage (Linux, `pip install pyvalhalla==3.9.0`): python tools/build_country_tiles.py philippines.osm.pbf TILE_DIR

pyvalhalla must be the version the app's router runs (valhalla-mobile in app/build.gradle). TILE_DIR must be on a
native Linux filesystem: valhalla_build_tiles memory-maps its intermediate files and crashes on a WSL /mnt drive.
"""
import json, os, pathlib, shutil, subprocess, sys
import valhalla

if len(sys.argv) != 3: raise SystemExit(__doc__)
pbf, tiles = pathlib.Path(sys.argv[1]).resolve(), pathlib.Path(sys.argv[2]).resolve()
if not pbf.is_file(): raise SystemExit('No such file: %s' % pbf)
shutil.rmtree(tiles, ignore_errors=True); tiles.parent.mkdir(parents=True, exist_ok=True)
cfg = json.loads(pathlib.Path(__file__).with_name('valhalla-template.json').read_text(encoding='utf-8')); m = cfg['mjolnir']
m.update(tile_dir=str(tiles), tile_extract=str(tiles) + '.tar', concurrency=os.cpu_count() or 4); m.pop('tile_url', None)
for k in ('traffic_extract', 'admin', 'landmarks', 'timezone', 'transit_dir', 'transit_feeds_dir'): m[k] = ''
config = tiles.parent / (tiles.name + '.json'); config.write_text(json.dumps(cfg, indent=1), encoding='utf-8')
log = tiles.parent / (tiles.name + '.log')
with open(log, 'w', encoding='utf-8') as out:
    code = subprocess.call([str(pathlib.Path(valhalla.__file__).parent / 'bin' / 'valhalla_build_tiles'), '-c', str(config), str(pbf)], stdout=out, stderr=subprocess.STDOUT)
if code: raise SystemExit('valhalla_build_tiles failed (%d):\n%s' % (code, ''.join(open(log, encoding='utf-8', errors='replace').readlines()[-30:])))
for level in (0, 1, 2):
    files = list((tiles / str(level)).rglob('*.gph'))
    if not files: raise SystemExit('No level %d tiles were built' % level)
    print('level %d: %d tiles, %d bytes' % (level, len(files), sum(f.stat().st_size for f in files)), flush=True)
