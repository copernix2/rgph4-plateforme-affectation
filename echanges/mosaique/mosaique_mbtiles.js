/* ============================================================================
   CARTO2027 (refonte) - carte de la commune en MOSAÏQUE des MBTiles des pré-ZD
   (carte_commune_mode = 2, global_set.apc ; demande d'Oumar du 09/12/2026).
   Les MBTiles des pré-ZD sont produits par le même script QGIS (tilesxyzmbtiles sur
   le rectangle de chaque pré-ZD, tuiles rendues en entier) : une tuile présente dans
   deux fichiers est la même image, on prend donc la première trouvée.
   Pour chaque tuile, seuls les fichiers dont l'emprise (metadata « bounds ») touche
   la tuile sont interrogés. Lecture tuile par tuile par CS.Sqlite (le fichier n'est
   jamais chargé en mémoire) ; hors CSPro (aperçu Chrome), secours sql.js.
       var c = CARTO_MOSAIQUE.couche([{ prezd: '11105001', chemin: '...mbtiles' }, ...],
                                     function (info) { ... });   // info : {ouverts, echecs, zmin, zmax}
   ============================================================================ */
'use strict';
var CARTO_MOSAIQUE = (function () {
    var cs = null;
    try { cs = new CSProActionInvoker(); } catch (e) { cs = null; }
    var VIDE = 'data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7';
    var natif = !!(cs && cs.Sqlite);

    // ── accès SQLite : CS.Sqlite (CSEntry) ou sql.js (aperçu hors CSPro) ──────
    function ouvrirNatif(chemin) {
        var essais = [{ path: chemin, openFlags: 'read' }, { path: chemin }];
        for (var i = 0; i < essais.length; i++) {
            try { var id = cs.Sqlite.open(essais[i]); if (id !== undefined && id !== null) return Number(id); } catch (e) {}
        }
        return null;
    }
    function lignesNatif(db, sql, liaisons) {
        var a = { db: db, dbId: db, sql: sql, rowFormat: 'object', bytesFormat: 'dataUrl' };
        if (liaisons) a.bindings = liaisons;
        var r;
        try { r = cs.Sqlite.exec(a); } catch (e) { delete a.bytesFormat; r = cs.Sqlite.exec(a); }
        return Array.isArray(r) ? r : (r ? [r] : []);
    }
    function base64(octets) {
        var s = '', pas = 0x8000;
        for (var i = 0; i < octets.length; i += pas) s += String.fromCharCode.apply(null, octets.subarray(i, i + pas));
        return btoa(s);
    }
    function lignesSqljs(db, sql, liaisons) {
        var st = db.prepare(sql), res = [];
        if (liaisons) st.bind(liaisons);
        while (st.step()) {
            var o = st.getAsObject();
            for (var k in o) if (o[k] instanceof Uint8Array) o[k] = 'data:;base64,' + base64(o[k]);
            res.push(o);
        }
        st.free();
        return res;
    }
    function image(du) {
        var s = String(du || ''), b64 = s.substring(s.indexOf(',') + 1);
        if (!b64) return null;
        var mime = b64.indexOf('/9j/') === 0 ? 'image/jpeg' : b64.indexOf('UklGR') === 0 ? 'image/webp' : 'image/png';
        return 'data:' + mime + ';base64,' + b64;
    }

    // Ouvre un MBTiles : { prezd, lire(sql, liaisons), bounds [o, s, e, n] ou null, zmin, zmax }
    function preparer(f, lire) {
        var src = { prezd: f.prezd, lire: lire, bounds: null, zmin: 0, zmax: 18 };
        try {
            lire("SELECT name AS n, value AS v FROM metadata WHERE name IN ('bounds','minzoom','maxzoom')").forEach(function (m) {
                if (m.n === 'bounds') {
                    var b = String(m.v).split(',').map(Number);
                    if (b.length === 4 && b.every(isFinite)) src.bounds = b;
                }
            });
        } catch (e) {}
        try {
            var z = lire('SELECT MIN(zoom_level) AS a, MAX(zoom_level) AS b FROM tiles')[0] || {};
            if (z.a !== undefined && z.a !== null) src.zmin = +z.a;
            if (z.b !== undefined && z.b !== null) src.zmax = +z.b;
        } catch (e) {}
        return src;
    }

    // Emprise d'une tuile XYZ en degrés : [ouest, sud, est, nord]
    function empriseTuile(x, y, z) {
        var n = Math.pow(2, z);
        function lat(yy) { var r = Math.PI - 2 * Math.PI * yy / n; return 180 / Math.PI * Math.atan(0.5 * (Math.exp(r) - Math.exp(-r))); }
        return [x / n * 360 - 180, lat(y + 1), (x + 1) / n * 360 - 180, lat(y)];
    }
    function touche(b, t) { return !b || (b[0] <= t[2] && b[2] >= t[0] && b[1] <= t[3] && b[3] >= t[1]); }

    function couche(fichiers, quandPret) {
        if (typeof L === 'undefined') return null;
        var sources = [], echecs = [], pret = false, attente = [];

        var Couche = L.GridLayer.extend({
            createTile: function (c, fait) {
                var img = document.createElement('img');
                img.alt = '';
                // tuile (x, y, z) de la première source qui la contient, sinon null
                function lireTuile(x, y, z) {
                    var t = empriseTuile(x, y, z), row = (1 << z) - 1 - y;   // MBTiles : rangées TMS
                    for (var i = 0; i < sources.length; i++) {
                        var s = sources[i];
                        if (z < s.zmin || z > s.zmax || !touche(s.bounds, t)) continue;
                        try {
                            var l = s.lire('SELECT tile_data AS d FROM tiles WHERE zoom_level=@z AND tile_column=@x AND tile_row=@y',
                                           { '@z': z, '@x': x, '@y': row })[0];
                            if (l) { var src = image(l.d !== undefined ? l.d : l.tile_data); if (src) return src; }
                        } catch (e) {}
                    }
                    return null;
                }
                function dessiner() {
                    var src = lireTuile(c.x, c.y, c.z);
                    if (src) {
                        img.onload = function () { img.onload = null; fait(null, img); };
                        img.onerror = function () { img.onerror = null; img.src = VIDE; fait(null, img); };
                        img.src = src;
                        return;
                    }
                    // tuile absente à ce zoom (bord de pré-ZD) : partie agrandie d'une tuile d'un zoom
                    // inférieur (jusqu'à 3 niveaux), comme le fait la couche MBTiles de la carte commune
                    for (var dz = 1; dz <= 3 && c.z - dz >= 0; dz++) {
                        var px = c.x >> dz, py = c.y >> dz, sp = lireTuile(px, py, c.z - dz);
                        if (!sp) continue;
                        var parent = new Image(), k = 1 << dz;
                        parent.onload = function () {
                            try {
                                var cv = document.createElement('canvas'); cv.width = cv.height = 256;
                                var cote = 256 / k;
                                cv.getContext('2d').drawImage(parent, (c.x - px * k) * cote, (c.y - py * k) * cote, cote, cote, 0, 0, 256, 256);
                                img.onload = function () { img.onload = null; fait(null, img); };
                                img.src = cv.toDataURL('image/jpeg', 0.9);
                            } catch (e) { img.src = VIDE; fait(null, img); }
                        };
                        parent.onerror = function () { img.src = VIDE; fait(null, img); };
                        parent.src = sp;
                        return;
                    }
                    img.src = VIDE; fait(null, img);
                }
                if (pret) setTimeout(dessiner, 0); else attente.push(dessiner);
                return img;
            }
        });
        var c = new Couche({ minZoom: 0, maxZoom: 22, tileSize: 256, attribution: 'Tuiles hors ligne (mosaïque des pré-ZD)' });
        c._dbReady = false; c._mbMin = 0; c._mbMax = 18;

        function fin() {
            pret = true;
            if (sources.length) {
                c._mbMin = Math.min.apply(null, sources.map(function (s) { return s.zmin; }));
                c._mbMax = Math.max.apply(null, sources.map(function (s) { return s.zmax; }));
                c.options.minNativeZoom = c._mbMin;
                c.options.maxNativeZoom = c._mbMax;            // sur-zoom au-delà du dernier niveau
                var b = sources.filter(function (s) { return s.bounds; }).map(function (s) { return s.bounds; });
                if (b.length) c._mbBounds = L.latLngBounds([Math.min.apply(null, b.map(function (x) { return x[1]; })), Math.min.apply(null, b.map(function (x) { return x[0]; }))],
                                                           [Math.max.apply(null, b.map(function (x) { return x[3]; })), Math.max.apply(null, b.map(function (x) { return x[2]; }))]);
            }
            c._dbReady = sources.length > 0;
            attente.splice(0).forEach(function (f) { setTimeout(f, 0); });
            if (c._map) c.redraw();
            if (quandPret) quandPret({ ouverts: sources.map(function (s) { return s.prezd; }), echecs: echecs, zmin: c._mbMin, zmax: c._mbMax });
        }

        if (natif) {
            (fichiers || []).forEach(function (f) {
                var db = ouvrirNatif(f.chemin);
                if (db === null) { echecs.push(f.prezd); return; }
                sources.push(preparer(f, function (sql, liaisons) { return lignesNatif(db, sql, liaisons); }));
            });
            setTimeout(fin, 0);
        } else {
            // Aperçu hors CSPro : sql.js (fichier chargé en mémoire, réservé aux essais sur PC)
            var charger = (typeof initSqlJs !== 'undefined') ? Promise.resolve() : new Promise(function (ok, ko) {
                var sc = document.createElement('script');
                sc.src = 'js/sql.js/sql-wasm.js'; sc.onload = ok; sc.onerror = ko;
                document.head.appendChild(sc);
            });
            charger.then(function () {
                return window.SQL ? window.SQL : initSqlJs({ locateFile: function (f) { return 'js/sql.js/' + f; } });
            }).then(function (SQL) {
                window.SQL = SQL;
                return Promise.all((fichiers || []).map(function (f) {
                    return fetch(f.chemin).then(function (r) { if (!r.ok) throw new Error(r.status); return r.arrayBuffer(); })
                        .then(function (buf) {
                            var db = new SQL.Database(new Uint8Array(buf));
                            sources.push(preparer(f, function (sql, liaisons) { return lignesSqljs(db, sql, liaisons); }));
                        }).catch(function () { echecs.push(f.prezd); });
                }));
            }).then(fin, fin);
        }
        return c;
    }
    return { couche: couche, natif: natif };
})();
