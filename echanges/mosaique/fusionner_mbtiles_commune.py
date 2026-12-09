# -*- coding: utf-8 -*-
"""Fusionne les MBTiles des pré-ZD d'une commune en une seule carte de la commune.

Sert au mode 1 de la composition des ZD (carte_commune_mode = 1, global_set.apc) : la plateforme
produit map_<commune5>.mbtiles et le dépose dans le dossier des cartes du serveur (srv_cartes).

Les MBTiles des pré-ZD sont produits par le même script QGIS (native:tilesxyzmbtiles sur le
rectangle de chaque pré-ZD, tuiles rendues en entier) : une tuile présente dans deux fichiers est
la même image, on garde la première (INSERT OR IGNORE). Les fichiers source ne sont que lus.

    python outils/fusionner_mbtiles_commune.py <dossier_source> <dossier_sortie> [commune5 ...]

Sans commune : toutes les communes trouvées (map_<8 chiffres>.mbtiles groupés par 5 premiers).
"""
import glob
import os
import re
import sqlite3
import sys
import time


def pre_zd_par_commune(dossier):
    communes = {}
    for f in sorted(glob.glob(os.path.join(dossier, 'map_*.mbtiles'))):
        m = re.match(r'map_(\d{8})\.mbtiles$', os.path.basename(f))
        if m:
            communes.setdefault(m.group(1)[:5], []).append(f)
    return communes


def fusionner(commune, sources, sortie):
    os.makedirs(os.path.dirname(os.path.abspath(sortie)), exist_ok=True)
    if os.path.exists(sortie):
        os.remove(sortie)
    db = sqlite3.connect(sortie)
    db.executescript("""
        PRAGMA journal_mode = OFF; PRAGMA synchronous = OFF;
        CREATE TABLE metadata (name TEXT, value TEXT);
        CREATE TABLE tiles (zoom_level INTEGER, tile_column INTEGER, tile_row INTEGER, tile_data BLOB);
        CREATE UNIQUE INDEX tile_index ON tiles (zoom_level, tile_column, tile_row);
    """)
    o = s = 180.0
    e = n = -180.0
    zmin, zmax, formats = 99, -1, set()
    for f in sources:
        db.execute('ATTACH DATABASE ? AS src', (f,))
        meta = dict(db.execute('SELECT name, value FROM src.metadata'))
        if meta.get('format'):
            formats.add(meta['format'])
        b = [float(v) for v in str(meta.get('bounds') or '').split(',') if v.strip()]
        if len(b) == 4:
            o, s, e, n = min(o, b[0]), min(s, b[1]), max(e, b[2]), max(n, b[3])
        db.execute('INSERT OR IGNORE INTO main.tiles SELECT zoom_level, tile_column, tile_row, tile_data FROM src.tiles')
        a, z = db.execute('SELECT MIN(zoom_level), MAX(zoom_level) FROM src.tiles').fetchone()
        if a is not None:
            zmin, zmax = min(zmin, a), max(zmax, z)
        db.commit()
        db.execute('DETACH DATABASE src')
    meta = {
        'name': 'map_%s' % commune,
        'type': 'baselayer',
        'version': '1.1',
        'description': 'Commune %s : fusion de %d MBTiles de pré-ZD' % (commune, len(sources)),
        'format': sorted(formats)[0] if formats else 'jpg',
        'minzoom': str(zmin), 'maxzoom': str(zmax),
        'bounds': '%s,%s,%s,%s' % (o, s, e, n),
        'center': '%s,%s,%s' % ((o + e) / 2, (s + n) / 2, min(zmax, 15)),
    }
    db.executemany('INSERT INTO metadata VALUES (?, ?)', list(meta.items()))
    db.commit()
    nb = db.execute('SELECT COUNT(*) FROM tiles').fetchone()[0]
    db.close()
    if len(formats) > 1:
        print('  attention : formats de tuiles différents', formats)
    return nb, meta


def main():
    if len(sys.argv) < 3:
        print(__doc__)
        sys.exit(1)
    source, sortie = sys.argv[1], sys.argv[2]
    communes = pre_zd_par_commune(source)
    for c in (sys.argv[3:] or sorted(communes)):
        if c not in communes:
            print(c, ': aucune pré-ZD')
            continue
        t0 = time.time()
        dest = os.path.join(sortie, 'map_%s.mbtiles' % c)
        nb, meta = fusionner(c, communes[c], dest)
        taille = sum(os.path.getsize(f) for f in communes[c])
        print('%s : %d pré-ZD (%.1f Mo) -> %s, %d tuiles, %.1f Mo, zooms %s-%s, %.1f s'
              % (c, len(communes[c]), taille / 1e6, dest, nb, os.path.getsize(dest) / 1e6,
                 meta['minzoom'], meta['maxzoom'], time.time() - t0))


if __name__ == '__main__':
    main()
