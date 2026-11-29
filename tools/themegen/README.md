# themegen

Generates the bundled background sets (Synthwave, Console Heritage, Midnight, Aurora, Ember, Phosphor, Sakura Dusk) as 1920×1080 SVGs, which are then rendered to PNG.

```bash
python3 tools/themegen/gen.py out/svg
for s in out/svg/*/*.svg; do o="out/png/${s#out/svg/}"; mkdir -p "$(dirname "$o")"; rsvg-convert -w 1920 -h 1080 "$s" -o "${o%.svg}.png"; done
```

The per-platform themes output `android`, `ns`, `ps2`, `gba`, `gbc`, `n64`, `droiddeck`, `gamenative` and `wallpaper`; the single-image themes output `home` and `platform`. Convert with `magick x.png -quality 82 x.webp`. Busy detail is kept away from the top-left (title/cover) and the bottom (button hints).
