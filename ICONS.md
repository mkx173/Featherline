# Icons

App icons are Material Symbols Rounded, filled, weight 400, optical size 24, saved as the
Android XML from `google/material-design-icons` (`symbols/android/<name>/materialsymbolsrounded/<name>_fill1_24px.xml`)
as `res/drawable/ic_<name>.xml`. Nothing is drawn by hand. The one exception is an icon whose inner glyph changes or turns
while the shape around it stays still, which Material Symbols can't animate.

## Cut-out glyphs

- **Rules:** the shape is one drawable that never changes; each glyph is its own drawable on
  the same 960 canvas, filled where the glyph is a hole. The app draws the shape in its own
  layer and clears each glyph out of it (`BlendMode.DstOut`) by that glyph's opacity, so one
  glyph can fade into another, or turn, while the shape stays whole and still.
- **Glyphs:** the upload arrow and the check are exactly what Material Symbols Rounded
  `backup` and `cloud_done` cut from `cloud`. Sync is `sync` at weight 700 (weight 400 this
  small is under a pixel thick at 24 dp) at 0.425, centered on (480, 512), where the cloud is
  widest: turning, its reach (190) stays about 100 units inside the cloud's edge.
- **Icons:** Back up now: `ic_cloud` with `ic_cloud_glyph_upload`, `ic_cloud_glyph_sync`
  (turning while its run is at work) and `ic_cloud_glyph_done`.
- **Decisions:** `cloud_sync` (a small cloud with sync) is kept for a future cloud sync, so
  Back up now keeps the big cloud and puts the sync inside it. The sync turns in the app
  (rotation about (480, 512) while drawing), not as an AnimatedVectorDrawable.
- **Neighbors:** `ic_history`.

## Pipeline

`npm install paper`, put the Android XML of `cloud`, `backup`, `cloud_done` and `sync`
(`sync_wght700fill1_24px.xml` saved as `sync700.xml`) one folder up, then `node glyphs.mjs`.

```js
// Back up now's icon as one still cloud and three glyphs cut out of it: the upload arrow and
// the check are what Material's backup and cloud_done cut from the cloud; sync is the
// weight-700 sync at 0.425, centered on (480, 512), where the cloud is widest.
import paper from 'paper'; import fs from 'fs';
paper.setup(new paper.Size(960, 960));
const read = (f) => fs.readFileSync(f, 'utf8').match(/android:pathData="([^"]*)"/)[1];
const cloud = new paper.CompoundPath(read('../cloud.xml'));
const upload = cloud.subtract(new paper.CompoundPath(read('../backup.xml')));
const done = cloud.subtract(new paper.CompoundPath(read('../cloud_done.xml')));
const sync = new paper.CompoundPath(read('../sync700.xml'));
sync.scale(0.425, new paper.Point(480, 480)); sync.translate(new paper.Point(0, 32));
const out = { cloud, upload, done, sync };
// Each goes into res/drawable as ic_cloud, ic_cloud_glyph_upload, _sync and _done.
for (const [k, p] of Object.entries(out)) fs.writeFileSync(k + '.d', p.getPathData(null, 2));
```
