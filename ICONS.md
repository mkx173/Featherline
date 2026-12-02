# Icons

App icons are Material Symbols Rounded, filled, weight 400, optical size 24, saved as the
Android XML from `google/material-design-icons` (`symbols/android/<name>/materialsymbolsrounded/<name>_fill1_24px.xml`)
as `res/drawable/ic_<name>.xml`. Nothing is drawn by hand. The one exception is a glyph with a
badge that moves on its own, which Material Symbols can't animate.

## Badged icons

- **Rules:** the base icon has a circle cut at the badge's center; the badge is its own
  drawable on the same 960 canvas, so the app can rotate it about that center. The cut is the
  badge's farthest reach plus 60 units (1.5 px at 24 dp), so the gap holds at every angle, and
  the center sits where that reach stays inside the canvas (reach + center <= 960).
- **Badge:** Material Symbols Rounded `sync` at weight 700, half size: weight 400 at half
  size is under a pixel thick at 24 dp.
- **Icons:** `ic_backup_syncing` + `ic_backup_syncing_badge` (Back up now at work: `backup`
  with `sync` at 0.5, centered on (736, 736)). Done is plain `cloud_done`.
- **Decisions:** `cloud_sync` (a small cloud with sync) is kept for a future cloud sync, so
  Back up now uses the big upload cloud with a small sync instead. The sync spins in the app
  (`graphicsLayer` rotation about the badge center), not as an AnimatedVectorDrawable.
- **Neighbors:** `ic_backup`, `ic_cloud_done`, `ic_history`.

## Pipeline

`npm install paper`, put the Android XML of `backup` and `sync` (`sync_wght700fill1_24px.xml`
saved as `sync700.xml`) one folder up, then `node badge.mjs 0.5 736 sync700`.

```js
// Back up now's syncing icon: Material Symbols Rounded backup (cloud upload) with a circle
// cut at its lower right, and Material Symbols Rounded sync (weight 700, so it holds up
// at half size) scaled into that circle as its own layer, which the app spins about the
// circle's center. Usage: node badge.mjs <scale> <center> <sync file>
import paper from 'paper'; import fs from 'fs';
paper.setup(new paper.Size(960, 960));
const read = (n) => fs.readFileSync(`../${n}.xml`, 'utf8').match(/android:pathData="([^"]*)"/)[1];
const SCALE = Number(process.argv[2]), C = Number(process.argv[3]), SYNC = process.argv[4], GAP = 60;
const sync = new paper.CompoundPath(read(SYNC));
const mid = new paper.Point(480, 480);
let reach = 0;
for (const ch of sync.children) for (let o = 0; o <= ch.length; o += 1) reach = Math.max(reach, ch.getPointAt(Math.min(o, ch.length)).getDistance(mid));
const center = new paper.Point(C, C);
sync.scale(SCALE, mid); sync.translate(center.subtract(mid));
const holeRadius = Math.ceil(reach * SCALE + GAP);
const base = new paper.CompoundPath(read('backup')).subtract(new paper.Path.Circle(center, holeRadius));
const vector = (desc, d) => `<?xml version="1.0" encoding="utf-8"?>
<!-- ${desc} -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"
    android:viewportWidth="960"
    android:viewportHeight="960"
    android:tint="?attr/colorControlNormal">
  <path
      android:fillColor="@android:color/white"
      android:pathData="${d}"/>
</vector>
`;
const d = (p) => p.exportSVG({ precision: 2 }).getAttribute('d');
fs.writeFileSync('ic_backup_syncing.xml', vector(`Material Symbols Rounded backup, with a circle of radius ${holeRadius} cut at (${C}, ${C}) for ic_backup_syncing_badge (built by the script in ICONS.md)`, d(base)));
fs.writeFileSync('ic_backup_syncing_badge.xml', vector(`Material Symbols Rounded sync, weight 700, at ${SCALE}x centered on (${C}, ${C}): the app spins it about that point over ic_backup_syncing`, d(sync)));
```
