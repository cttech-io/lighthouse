# fonts

The interface fonts in `app/src/main/res/font/` come from [google/fonts](https://github.com/google/fonts) (all SIL OFL 1.1) and are subset to Latin to keep the APK small (about 0.8 MB for all of them). Variable fonts keep their weight axis; `LhFonts` (theme/Fonts.kt) asks for weights 400, 500, 600 and 700. Characters a font lacks fall back to the system font.

```bash
python3 -m venv /tmp/ft && /tmp/ft/bin/pip install fonttools
U="U+0000-017F,U+0131,U+02BB-02BC,U+02C6,U+02DA,U+02DC,U+0300-0309,U+0323,U+0329,U+2000-206F,U+20AC,U+2122,U+2190-2199,U+2212,U+2215,U+25A0-25FF,U+2713,U+2715,U+FEFF,U+FFFD"
/tmp/ft/bin/pyftsubset "Inter[opsz,wght].ttf" --unicodes="$U" --layout-features='kern,liga,calt,tnum,lnum' --output-file=inter.ttf
```

Sources: `ofl/inter/Inter[opsz,wght].ttf`, `ofl/nunito/Nunito[wght].ttf`, `ofl/lexend/Lexend[wght].ttf`, `ofl/spacegrotesk/SpaceGrotesk[wght].ttf`, `ofl/exo2/Exo2[wght].ttf`, `ofl/pixelifysans/PixelifySans[wght].ttf`, and the static `ofl/rajdhani/Rajdhani-{Regular,Medium,SemiBold,Bold}.ttf`.

Adding one: subset it, drop it in `res/font/`, add it to `LhFonts.all`, NOTICE, `OpenSourceLibraries` and docs/THEMES.md.
