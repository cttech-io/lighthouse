# Changelog

## 0.7.0 (in testing)

**Changed**
- **Newer versions of the libraries Lighthouse is built with**, such as Android's interface toolkit. Nothing should look or work differently.

## 0.6.0 (2026-12-31)

**New**
- **Showcase, a new layout** for HOME and for platform tabs: the highlighted game's art, logo, details and description fill the top of the screen, with its covers below. Turn it on for HOME in Settings → Home, and for platform tabs with Y or in Settings → Appearance. New installs start with it on HOME; if you're updating, nothing changes until you choose it.
- **Game art:** backgrounds, logos and screenshots, from Steam, libretro and, with a key, SteamGridDB. Nothing is downloaded until you say yes, the first time you use Showcase or in Settings → Covers. Games without any use their cover. It's part of backups.
- **Game art in the other layouts too**, with Settings → Appearance → Game art. Backdrop puts the highlighted game's art behind everything; Wide card opens its cover into its art and logo, on HOME and in Carousel. It's off until you turn it on.
- **A new details page.** The game's art fills the page behind its details, its logo takes the place of the title, and its screenshots are in a row along the bottom. A opens a screenshot full screen, ◀ ▶ go through them. Games without art look as before, with their cover blurred behind.

**Changed**
- **Finding covers from libretro is much faster** when its list of names has to be searched.

**Fixed**
- **Games no longer show "SD card out" while the device starts up.** Android only makes storage available a few seconds after Lighthouse appears, so every game was greyed out, even on internal storage. If the card really is out, its games are greyed out about a minute after starting.

## 0.5.1 (2026-12-28)

**Fixed**
- **Right on the last game stays there.** It could jump to the search or status icons at the top, in every layout and on HOME.
- **More libretro covers are found.** Box art that libretro has under a slightly different name, such as "(USA, Canada)" for a "(USA)" game, wasn't. For games you already have, press Settings → Covers → Find missing covers.

## 0.5.0 (2026-12-27)

**New**
- **One Quick Settings panel.** The network, Bluetooth, volume and battery icons in the top bar are now one button. It opens sliders for brightness and volume, a tile each to switch Wi-Fi, Bluetooth, mute, haptics, battery saver, adaptive brightness and Tailscale. X on a slider or tile opens the rest of its settings. The D-pad has one stop there instead of four.
- **Screen brightness**, with adaptive brightness on devices with a light sensor. It stays the same in games. A press moves it by 1%; hold to go faster. The volume slider works the same way, as finely as Android allows: many devices only have 15 volume levels. Both tick as they move if haptics are on. Android's "Modify system settings" permission is needed, which the panel asks for (one press with root).
- **Multi-disc games ask which disc to play** when they have no `.m3u` playlist. Before, only the first disc could be started. The list opens on the disc you played last. Games with a playlist still start straight away.
- **Rename a game** from its options menu. The new name is shown and sorted by everywhere in Lighthouse; the file keeps its name, and "Use the original" undoes it.
- **Write your own description** for games no database knows, such as ROM hacks: Details → Add description, then type or paste it. It shows on the details page and in List + Details, is kept when you delete downloaded game info, and is part of backups.
- **Games on an SD card that's out stay where they are, greyed out**, on HOME, every layout and in Search, rather than leaving the shelves. Playing one says the card isn't in. If the same game is also on internal storage, that copy is shown. For a card that's gone for good, remove its folder in Settings → Library.
- **PS3 games kept as a folder** (`PS3_GAME/USRDIR/EBOOT.BIN`) are listed, by the title inside them, and start in ARMSX3. Installed games' folders work too; updates and game data are left out. ARMSX3 needs access to the folder itself.
- **Text size**, in Settings → Appearance: up to one and a half times, on top of Android's own font size. Menus, tiles and lists make room for it, on small screens too.
- **Daylight**, a light theme. Your own themes can be light as well now: buttons, icons and highlights follow the theme's colours instead of always being white. Dimming a light theme's backgrounds makes them lighter.

**Changed**
- **New menus.** A game's options now slide in from the right, with its cover at the top, an icon for each option, and what's set now (emulator, collections) beside it. Collections, Rename, the emulator and disc lists, the app drawer's menu and the lists in Settings use the same panel. In Collections, Emulator and Rename, B goes back to the menu rather than closing it.
- **Start and Select have swapped.** Start opens a game's or app's options, and Select opens Settings.
- **Haptics everywhere you move**, not just between games: menus, Settings, the app drawer, the cover picker, tabs and moving a favourite all tick. Switches, favourites and "press again" buttons give a firmer one. Opening a panel or coming back from a game doesn't tick, and holding a direction ticks at most about ten times a second. Settings → Controls → Haptics sets the strength or turns it off.
- **Moving around takes less work.** Each D-pad press used to rebuild the whole library behind the screen. With 3,000 games, a press now needs about a quarter to 40% less processor time.
- **Big libraries scan about three times faster.** Lighthouse looks at each file once instead of four times (3,000 games: 11 seconds down to 3 to 4 on a test emulator).
- **The clock follows Android's 24-hour setting.** It always showed 24-hour time before.

**Fixed**
- **DroidDeck games from its other stores are listed**: Epic, GOG, EA, Xbox, Rockstar, itch.io, Ubisoft, Amazon, Battle.net, Game Jolt and Humble. Only its Steam games and ones you added yourself were.
- **Games released as a pair get their description**: Pokemon FireRed, Ruby, Red Rescue Team and others, which share one Wikipedia article with their other version. Everything saved as not found is looked up again once.
- **GameNative's Steam games on an SD card are greyed out with the rest when the card is out.** Their shortcuts are usually on internal storage, so they looked playable. Lighthouse has to have seen the card once. Epic, GOG and Amazon games aren't covered yet.
- **A copy number after the tags isn't part of the name**: "Pokemon - Silver Version (UE) [C][!] 1.zip" is Pokemon: Silver Version.
- **The details page keeps its focus after Get game info.** The button went away when pressed, and the D-pad then did nothing until you pressed B.
- **Play time counts when you go back to a game from recents.** It used to stop the first time you returned to Lighthouse. A game's time ends when its app starts another game, when you open that app by itself from the app drawer, or after a day.
- **Turning haptics off and on again** in the top bar keeps your Light or Strong setting. It always went back to Normal.
- **Easier to read:** the fainter text, and the text on tiles that are switched on, stand out more in every theme and with every accent colour.
- **TalkBack** names text fields (search, new collection, API key), says what symbols such as ◀ ▶ do, reads search progress in the cover picker, and no longer wanders behind an open panel.
- **A game's menu over Search** keeps Y, L1 and R1 to itself. They typed or changed the filter behind it.
- **X and Y do nothing in menus that don't use them.** X chose the highlighted row and Y closed the menu.
- **The Bluetooth icon stays visible when Bluetooth is off** and the status icons are highlighted. It was white on white, as were the unlit Wi-Fi bars.
- **Closing Quick Settings goes back to its button**, rather than to the first game.
- **The clock is right as soon as the device wakes.** It could show the old time for up to a minute.
- An app in the drawer that can't be opened shows a message instead of closing Lighthouse.

## 0.4.1 (2026-12-24)

**Fixed**
- **Taking out the SD card no longer resets its games.** They leave the shelves while the card is out (they couldn't be played) and come back exactly as they were, instead of all showing as recently added. Lighthouse now also notices by itself when a card is put in or taken out.
- **Favourites, play time, covers and collections follow a game that moves** to another folder or card. This includes games added after a restore.
- **Multi-disc games open their playlist.** With an `.m3u`, the game's card now plays that rather than disc 1, so every disc can be reached, and discs or `.cue` tracks aren't listed as games of their own.
- **ROM hacks don't hide the original game.** "Pokemon Emerald (Randomizer)" and "Pokemon Emerald (USA)" are now two cards.
- **Switch games with "DLC" or "Update" at the start of their name** (DLC Quest) are listed.
- **No answer isn't "not found".** When Steam or Wikipedia was busy or the connection dropped, a game was remembered as having no info and never looked up again. Now only a real "not found" is; everything saved as not found is looked up again once.
- **Downloading two platforms' game info at once** could save one of them with games missing. Downloads now take turns, and one that's cut short isn't kept. If a platform's details look incomplete, delete game info in Settings → Covers and get it again.
- **New games and folders appear straight away** while covers or game info are downloading.
- **A crash on Android 11** when 1,000 or more games of one platform went away at once, and crashes when the storage is full. Lighthouse says what went wrong instead.
- **Restoring a backup is safer.** It doesn't start unless your current setup could be saved first, and if one part can't be restored, the rest is and Lighthouse says which. Failed backups don't leave files behind or retry every time you return to Lighthouse.
- **Root extras give up on a root manager that doesn't answer**, rather than holding up the library.
- The recovery screen opens one start sooner after a freeze or native crash, and pressing A repeatedly doesn't start a game twice.

**Testing**
- Unit tests now run on every change, not only for releases, and there are new device tests for the library, game info and failed backups.

**Known issues** (fixed in 0.5.0)
- GameNative games installed on an SD card stay on the shelves when the card is out, because their shortcuts are on internal storage.
- Games that share a Wikipedia article with their other version (Pokemon FireRed) get no description.

## 0.4.0 (2026-12-23)

**New**
- **Backup and restore** (Settings → System → Backup). One file holds your whole setup: settings, favourites, collections, hidden items, play time, emulator choices, covers and game info. It's saved in `Lighthouse/backups/` on internal storage, now or once a week (the newest 4 weekly ones are kept). Restore lists backups there on any storage and in `Download/`. Games are matched by platform and file name, so a backup fits a new device, a reset or games moved to another card; your current setup is backed up before a restore replaces it.
- **Setup offers backups.** A new Backup step, after Your games, lists backups found on the device: restore one and Lighthouse restarts on the last step (Home app) with everything back. It also offers the weekly backup.
- No "before a restore" backup when there's nothing to lose yet (a fresh install restoring from setup).
- **Restores bring back all game details.** Backups now hold every downloaded platform database as well as the Steam and Wikipedia answers, so a restored device shows the same details without going online or turning on automatic game info.
- **A way out of a crash loop.** If Lighthouse stops on two starts in a row, a plain recovery screen opens instead of the home screen: open another home screen, choose the Home app, reset Lighthouse's settings (favourites, collections and play time stay) or try again. It also shows the last crash. A Home app that crashes on start could otherwise leave no way into the device. Design from [Lumen](https://github.com/mattxslv/Lumen) (MIT).
- **Lighthouse restarts reliably after a restore.** It now restarts itself straight away instead of relying on Android to bring the Home app back (on some devices it didn't, and HOME kept the old settings until reloaded). What the restore did is shown once it's back.
- **Your own wallpaper and accent colour.** Settings → Appearance → Your touches puts your own picture behind HOME (or every tab), from your photos or from `Lighthouse/wallpapers/` on your storage, and changes how much backgrounds are dimmed and the accent colour, on top of any theme. They stay when you switch themes and are in backups. **Save as a theme** makes them a theme of your own in `Lighthouse/themes/`, ready to share or edit.

**Fixed**
- The privacy note in Settings → System → About now lists everything Lighthouse can go online for (game info, libretro box art from GitHub), not just covers.

**Known issues** (fixes planned for 0.4.1)
- If the storage is full, the automatic "before a restore" backup can fail and the restore still goes ahead. Make sure there's free space before you restore.
- Games that are added after a restore, in a different folder from the one in the backup, don't pick up their saved data. Add your games first, then restore.
- Starting Lighthouse without the SD card that holds your games takes those games off the shelves until the card is back, and they can then show as recently added.

## 0.3.6 (2026-12-02)

**Fixed**
- **libretro box art works again.** libretro's thumbnail server (thumbnails.libretro.com) has been emptied, so every cover search through it found nothing ("0 new"). Lighthouse now also fetches the same images from libretro's GitHub repositories, following the links those use for duplicates, so automatic and offered covers and the cover picker find libretro box art again.
- **Fewer empty or one-line descriptions.** Some libretro "descriptions" are just the first line of a longer text ("STORY:", "PLOT:"); those are now ignored, so the description comes from Wikipedia. Wikipedia is also searched under libretro's name for a game, the spelling of Japanese titles no longer gets in the way (Ookami finds Ōkami), and expansions such as Monster Hunter Freedom Unite count as games. Games that weren't found before are looked up again once.

**Docs**
- **New README screenshots** with real games: HOME, List + Details, a details page, Grid and Carousel, Settings and setup.

## 0.3.5 (2026-12-02)

**Fixed**
- **No more empty descriptions while moving between platforms in List + Details.** Game info was never downloaded twice, but each tab read it back from storage when opened, and only two platforms' databases stayed unpacked, so switching tabs could leave the description empty for a second or two. Lighthouse now reads your library's game info once, in the background after it starts, and keeps it for the session, shared by every tab; when game info changes it refreshes quietly while still showing what it had.

## 0.3.4 (2026-12-02)

**Fixed**
- **PSP and DS games get the right Wikipedia article.** Lighthouse had the PlayStation Portable and Nintendo DS mixed up when preferring the article for a game's platform, so a PSP game sharing its name with another version (Gran Turismo) could get the wrong one. Answers saved before this fix (and every "not found") are looked up again once.
- **Search by name takes a Wikipedia article's exact title**, such as "Gran Turismo (2009 video game)". Before, the "(…)" part stopped it from matching anything.
- **A typed name no longer hides the libretro match.** After Search by name, the game's file name still finds it in the libretro database if the typed name doesn't.

## 0.3.3 (2026-12-02)

**Fixed**
- **Real descriptions for PSP games (and some GBA, SNES and DS ones).** For these, the libretro database's "description" is usually just the game's release name ("Grand Theft Auto - Vice City Stories (USA) (v1.03)"), which the details page showed as the description. Those are now ignored, so the description comes from Wikipedia instead: automatically if game info is set to Automatically, otherwise with the details page's **Get description** button. Game info already downloaded is cleaned up too, with no need to download it again. The same goes for Android and PC games: when the game's Steam store page has no description, it comes from Wikipedia, with Steam's genre, date and developer kept.

**Testing**
- **Database upgrades are tested.** A new test builds a database from every version Lighthouse has shipped (1 to 7), fills it like a real library (games, folders, favourites, launches, covers, hidden items, play time), upgrades it to the current version and checks nothing was lost. It runs, with the other on-device tests, on an Android 11 emulator for every change (GitHub Actions "Device tests").
- **Testing Lighthouse** ([docs/TESTING.md](docs/TESTING.md)) and a better **Device report** form (rooted or not, and a line per game started) for people trying it on other handhelds.

## 0.3.2 (2026-12-01)

**Fixed**
- **Dreamcast games start in Flycast.** Flycast refused the link Lighthouse gives it ("Storage access failed: Invalid URI"), because it only accepts links from an Android documents provider. Lighthouse's ROM links now come from one, still read-only and limited to the one game being launched. PPSSPP uses the same links and keeps working.
- **Controllers work from the first press on Android 11 and 12.** These versions start apps in "touch mode", where Lighthouse couldn't put the highlight on anything, so on a fresh start (first-run setup, or HOME after a restart) no button did anything until the screen was touched. Lighthouse now takes focus as soon as the first controller button is pressed.
- **Small screens (4:3 and square handhelds).** The details page's buttons wrap onto a second line instead of squeezing the last one to nothing (which pushed the facts off the screen), and on small screens the page scrolls, with ▼ going through the description. List + Details gives names half the width there, with a smaller title and cover.
- **The list shows app icons** for Android apps without a cover, rather than a blank square.
- **"1 app", not "1 apps"**, and HOME no longer shows a platform tile for an empty Android tab.

**Docs**
- **Emulator support table** ([docs/EMULATORS.md](docs/EMULATORS.md)): every system's emulator, its game files, and whether the launch has been confirmed on a device. Most systems were also checked on an unrooted Android emulator with free test software: NES, SNES, Mega Drive, PC Engine, Dreamcast, 3DS and PSP reach gameplay; GameCube, Wii and DS emulators open the game Lighthouse gives them. PSP `.pbp` files are listed as a known risk.

## 0.3.1 (2026-11-30)

**New**
- **New look for new installs.** A fresh install now starts on the List + Details layout, the Aurora theme and the Exo 2 font. Updating keeps whatever you had, including the old defaults (Lighthouse theme, theme's font, Carousel) if you never changed them.
- **List + Details layout.** A third way to show a platform tab, next to Carousel and Grid: game names down the left with a small cover, and on the right the focused game's cover, proper title, platform, year and genre, developer, players, play time and the start of its description. ▲ ▼ move through the list; A plays, X favourites and Select opens the game menu as on the other layouts. **Y** now goes Carousel → Grid → List, and **Settings → Appearance → Layout** has it too. The game info is whatever is already on the device (from details pages or automatic game info); it's read for the whole tab in the background, so moving through the list shows each game's details at once, and scrolling never goes online by itself.

## 0.3.0 (2026-11-30)

**New**
- **Game details.** In a game's options (Select), **Details** opens a page for the game: its cover, genre, release date, developer and publisher, how many can play, the series, and a description, alongside your play time, when you last played it and the emulator it opens in. A plays it, X favourites it, and ▼ reaches the description, which ▲ ▼ scroll.
- **Where game info comes from.** ROMs use the [libretro database](https://github.com/libretro/libretro-database) (CC BY-SA 4.0): the database for a game's platform is downloaded once (1 to 8 MB) and works offline from then on. Games are matched by their No-Intro or Redump file name, then by a disc serial in the file name, then by title (loosely, so "Ratchet and Clank" finds "Ratchet & Clank" and "Pokemon Emerald" finds "Pokemon - Emerald Version"). The database has descriptions for most PS1, PS2, GameCube, Wii and Switch games and genres and dates for most cartridge systems, but some well-known games have no entry yet. Android games (including ports and recomps such as Silksong), Moonlight games and DroidDeck / GameNative games use the game's **Steam store page** instead, found by name (DroidDeck and GameNative games by their Steam app id); soundtracks, DLC and different mobile games ("Call of Duty: Mobile") aren't mistaken for the game. Anything those don't know, such as the big PS2 games libretro has no details for (GTA San Andreas, Kingdom Hearts II), Xbox 360 games, and mobile games that aren't on Steam (Genshin Impact), is looked up on **Wikipedia and Wikidata**: the article's first paragraph is the description, and the genre, developer, publisher, series and the release date on your game's platform come from Wikidata. Only an article that Wikidata says is a video game with your game's title is used, preferring the version for your platform over a remake.
- **Search by name.** When a game isn't found, or the wrong game was, **Search by name** (or **Wrong game?**) on its details page lets you type its full name with the controller keyboard; Lighthouse remembers it for that game, including in automatic mode. Common short names are spelled out by themselves: "RDR" finds Red Dead Redemption, "GTA SA" Grand Theft Auto: San Andreas, "BotW" Breath of the Wild.
- **Details pages show the game's proper title** from wherever its info came from ("The Legend of Zelda: Breath of the Wild" rather than the file's "Zelda Breath of the Wild"), and a description that libretro cut short ("…exploration...") is replaced by the first paragraph of the game's Wikipedia article: automatically in automatic mode, or with **Full description**. Play time reads "Not measured" rather than "None yet" for a game you've played without Usage access on.
- **Covers move to the details page.** The cover on a game's details page can be selected: A (or a tap) opens the cover picker, which also has **Remove cover**. The game menu no longer has its own Change cover and Remove cover rows, so it's two rows shorter.
- **Automatic game info.** **Settings → Covers → Game info → Get game info**: **When I ask** (the default) fetches nothing until you press **Get game info** on a details page; **Automatically** fetches what your whole library needs straight away and after every scan, and details pages fill in by themselves. **Downloaded game info** shows what's stored and deletes it.

**Fixed**
- **Uninstalling a big app no longer freezes Lighthouse.** Android's uninstall screen used to stay over Lighthouse, dimmed and ignoring every button, until the app was gone, which can take several seconds. Lighthouse now asks Android to uninstall in the background: you still confirm in Android's dialog, then Lighthouse is usable straight away, shows **Uninstalling …** at the bottom of the screen until it's done, and the app leaves the drawer when it finishes ("… uninstalled", or a message if it couldn't be).

## 0.2.0 (2026-11-30)

**New**
- **Five new themes.** **Aurora** (northern lights over a pine ridge), **Ember** (warm sparks on charcoal), **Phosphor** (a green-screen terminal), **Sakura Dusk** (blossom at twilight) and **OLED Black** (true black with no artwork, which saves battery on OLED screens). Themes now set the colour of all text, not just the background, and the theme cards in **Settings → Appearance** show a small preview of HOME in each theme's colours, cover shape and font.
- **Fonts.** **Settings → Appearance → Font** changes the font for the whole interface: System, Inter, Nunito, Lexend, Space Grotesk, Exo 2, Rajdhani or Pixelify Sans. ◀ ▶ switches it as you go, so you can see each one in place. Themes can come with a font of their own (Synthwave uses Exo 2, Phosphor uses Pixelify Sans), which **Theme's font**, the default, follows.
- **Theme files: platform colours and fonts.** A theme can now name a `font`, give every platform its own glow over one background image with `platformTint` (so new platforms get a look without new images), and turn off the coloured fade with `platformGradient` for true black. See docs/THEMES.md.
- **Button hints match your controller.** The buttons drawn along the bottom now look like the ones you press: ▷ and ▢ for Start and Select on AYN's Odin, ✕ ○ □ △ on a PlayStation controller, + − and B A Y X (as printed) on a Nintendo one, LB RB on Xbox. Lighthouse goes by the controller you last pressed: the built-in controls by device, a plugged-in or Bluetooth pad by its maker. Choose a set yourself in **Settings → Controls → Button glyphs**. With **Button layout** set to Nintendo, the A and B hints swap too, so they always show the key to press.
- **Reorder your favourites.** In a favourite's options, **Move in Favourites** picks its card up on HOME's Favourites row: ◀ ▶ slide it along, and A or B puts it down. Newly added favourites still go at the end.
- **Peanuts Native on the Switch tab.** Switch games built by [Peanuts Native](https://github.com/igawa6/peanuts-native), which runs them natively instead of emulating them, are listed with your other Switch games. Their `.nup` files always start in Peanuts Native, whichever emulator Switch uses, and your dumps keep starting in Eden or Lemon. When a game is there both as a dump and as a Peanuts build, it's one game, and it plays the Peanuts build. A game starts straight away if Peanuts has built it; otherwise Peanuts opens on it so you can build it. A folder called `Peanuts`, `Peanuts Native` or `Peanut Roms` is found by itself, and **Settings → Emulators** shows Peanuts Native under **Switch · .nup games**. The icon Peanuts' PC builder saves beside a `.nup` is used as its cover, and names such as "Metroid- Samus Returns" read "Metroid: Samus Returns". (0.2.0-rc10 put these games on a Peanuts tab of their own; its folders move to Switch by themselves.)
- **Choose the emulator for one game.** When a platform has more than one emulator installed, a game's options have an **Emulator** row: pick another emulator for just that game, or **Platform's emulator** to follow Settings → Emulators again. If the emulator you picked is uninstalled, the game goes back to the platform's.
- **More streaming apps on HOME.** GeForce NOW, the Xbox app (for Xbox Cloud Gaming), PS Remote Play and PXPlay join Moonlight and Steam Link in the Streaming row, and count as games for Continue playing.
- **Collections.** Make your own shelves ("Co-op", "Pokémon"): in a game's options, **Add to a collection** puts it in one or more, or in a new one you name. Each collection is a row on HOME, which you can move or hide in **Settings → Home → Home sections**, and **Settings → Home → Collections** renames or deletes them (the games stay in your library).
- **PS3 and Xbox 360, and more Switch emulators.** New PS3 and Xbox 360 tabs: put games in a `PS3` or `Xbox 360` folder. PS3 games start in **ARMSX3** (`.iso` and `.chd`, plus the `.ps3` files its Frontend Export writes for games installed from a `.pkg`), and Xbox 360 games in **Xendroid+** (`.iso` and `.zar`). Switch games can also start in **Eden Nightly** or **Lemon**, chosen in Settings → Emulators; compressed `.nsz` and `.xcz` dumps are now listed too, for Lemon.
- **Play time.** Games started from Lighthouse now count how long they were actually played, shown in the game's menu ("Played 3 h 20 min"). It uses Android's **Usage access**, which you allow in **Settings → Library → Play time**, so time asleep, with the screen off or in another app doesn't count. Without Usage access nothing is measured, and Continue playing works as before. The hours stay on the device.
- **Network panel: Ethernet and Tailscale.** The Wi-Fi icon in the top bar is now the network icon. On a wired connection (a USB-C dock or adapter) it shows Ethernet, and the panel shows its address. If Tailscale is installed, the panel shows whether it's on (with the device's tailnet address) and turns it on or off; a small dot on the icon means it's on. Name an exit node in **Settings → System → Tailscale** to switch to it, or stop using it, from the panel. This uses Tailscale's own connect and disconnect commands, so Tailscale must already be signed in and allowed as a VPN.
- **Android desktop mode.** Lighthouse now works in Android's desktop windowing (Android 16+, DeX, a phone on an external display). In a window it can be resized and moved freely, shows the system title bar instead of hiding it, and keeps its place when dragged between displays. Set as the home app, it also becomes the home screen of an external display, and games, emulators and apps you start open on the display you're using rather than on the phone.

**Improved**
- **Simpler Settings.** Seven sections instead of eight, grouped by what you're doing: **Appearance** (theme, font, shelves), **Home** (HOME's sections, platform tabs and collections, which used to be split across Appearance, Platforms and Library), **Library** (where games come from), **Emulators**, **Covers**, **Controls**, and **System**, which now ends with what was **About**. With a controller, a row's explanation shows once, at the bottom of the screen, for the row you're on, instead of every row carrying its paragraph; with touch, they stay under each row. The long **Hidden** and **Apps that count as games** lists are each one row now that opens its list, so the Library page no longer runs on past every installed app.

**Fixed**
- **Settings works with a controller whatever theme you use.** With a theme further along the row than fits on screen (Synthwave, say), Settings opened with nothing selected and ignored the controller until you tapped the screen. The theme row now starts at your theme.
- **HOME no longer cuts things off at the edges.** With Library stats on, scrolling down could leave the stats line half hidden under the tabs; it now stays put above the rows. And the focused card in the lowest row on screen could lose the bottom of its highlight ring: moving to a row now scrolls the whole row into view, with room for the enlarged card.
- **Recently added shows every new game.** A game counted as added when its file was last changed, and copying a file keeps that date, so a game copied over today could count as months old and never show up. Games now count from when Lighthouse first finds them. (On a brand-new library, the first scan still goes by file dates, so the whole library doesn't show as new.) A game Lighthouse already listed keeps its old date: to bring one into Recently added, move its file to another folder. Android apps only appear there if they're games (or you marked them as one), as in Continue playing.
- **Settings → Emulators no longer lists Moonlight or Shortcuts.** They don't start through an emulator, so they only ever showed "None installed" with nothing to install.
- **Root extras asks for root, and says when it's been refused.** Magisk remembers a "deny" (including a prompt left to time out) and never asks again, so Settings used to show "On · no root" with no way forward. It now shows **On · denied · Open Magisk**, and A opens Magisk's app to allow Lighthouse; when root simply hasn't been answered yet, **Ask again** brings the prompt back. Turning Root extras on, or opening Settings, asks again for real, so access revoked in Magisk brings its prompt back instead of Lighthouse still acting as if it had root.
- **Magisk 31.1 and later: "allow in Magisk".** Magisk 31.1 removed root request pop-ups, so apps have to be allowed ahead of time in its Superuser tab. On those versions Root extras says **On · allow in Magisk** and A opens Magisk; setup's Emulators step shows the same row when root isn't allowed yet.
- **The Wi-Fi name no longer blinks in the Network panel.** With root reading the name, every signal-strength update wiped it and looked it up again, and each time the panel opened it started blank. The name now stays put, and reopening the panel shows it straight away while it's refreshed in the background.

## 0.1.9 (2026-10-26)

**New**
- **Opt-in crash reports.** If Lighthouse closes unexpectedly, it saves a report on the device and asks about it next time: read it, then **Report on GitHub** (a pre-filled issue in your browser), **Email it** (to lighthouse@cttech.io, from your own email app), **Share log**, or **Delete**. Nothing is ever sent automatically, and storage paths (which can contain your folder names) are removed from the report. The latest report stays in Settings → About.

**Improved**
- **TalkBack basics** (#27). The status icons say what they show ("Battery 80 percent, charging", "Wi-Fi connected, signal 3 of 4"); a game is read once by its title, with "Favourite" and an add/remove favourite action; each button hint is one announcement ("Select, A button"); tabs are announced as tabs, with the current one selected; settings rows read their value as their state (on/off rows as switches), and the current choice in a list or theme is "selected"; section, row and pop-up titles are headings, so TalkBack can jump between them. While Settings or a pop-up is open, TalkBack stays in it instead of wandering into HOME behind.

## 0.1.8 (2026-10-22)

**Changed**
- **The button hints follow what's open.** Menus, dialogs, Quick Settings, the cover picker and the app drawer show their own hints (B Close, A Select…) instead of HOME's, and the hints are no longer dimmed behind a pop-up.
- **"No emulator installed" says what to get and where.** RetroArch profiles read as "RetroArch (mGBA core)" instead of "RetroArch · mGBA", and the dialog has a **Get … (browser)** button for each emulator that would work. Settings → Emulators uses the same names.
- **Setup: L1/R1 move between steps**, like the sections in Settings, so you no longer have to scroll to the Next button at the bottom of each step. R1 stops on the last step: finishing still takes Finish.
- **The cover picker works without a SteamGridDB key.** It shows libretro's box art for the game (when there is one) first, marked "libretro", with or without a key. Without a key it no longer opens on a search box that can't search: it starts on the box art, or on **Image from storage**, and **Set up SteamGridDB key** opens Settings → Covers.
- **No "N games have no cover" pop-up straight after setup.** Setup's Covers step has just asked; games added later are still offered.
- **Game and app menus are an even list.** Full-width rows instead of pills of different widths, with Hide (or Remove shortcut) set apart at the bottom.
- **Remove cover and Remove shortcut ask first.** The first A changes the button to "Press A again to remove…"; moving away or waiting a few seconds cancels. Both deleted something straight away before. The cover picker only offers Remove cover when there is one.
- **Settings and setup polish.** One "L1 R1 Section" (or "Step") hint instead of a bare L1 chip; theme tiles only outline the current theme, now labelled "Current"; Root extras says "On · no root" when root isn't available; Platforms shows how many Android apps there are; an emulator's "Ready" sits in its row like the other statuses; ROM folders only mark the ones you added; setup's "Check each folder's platform" note is above the folders it refers to.
- **Grid layout: the focused row is always whole.** Moving down scrolls the row to the top, and the row below fades out at the bottom edge instead of looking cut off by the button hints.

**Fixed**
- A game added while HOME was open didn't pick up its own cover image or get the "no cover" pop-up until the next full scan or restart. Both now happen a moment after the file arrives.

## 0.1.7 (2026-10-22)

**New**
- **DS** games through melonDS: .nds, .dsi, .srl and .ids in a `DS` (or `Nintendo DS`) folder, with libretro box art.
- **Dreamcast** games through Flycast: .gdi, .cdi, .chd and .cue in a `Dreamcast` (or `DC`) folder, with libretro box art. Both are launched the way the emulators' own manifests describe but haven't been tried on a device yet. A Dreamcast game that is split into separate track files (.gdi, .cue) may not load from Lighthouse; a single .chd or .cdi will.
- **App drawer menu.** Press Select (or long-press) on an app in the drawer for **Open**, **App info**, **Uninstall** and **Hide from Lighthouse** (or **Unhide**). Uninstall isn't offered for system apps and Hide only for apps Lighthouse lists on its shelves. The drawer reloads when you come back, so an uninstalled app disappears.

**Fixed**
- The battery icon's red "low" warning never showed in practice: Android turns battery saver on at about 15%, and saver's amber took priority. Plugged in is green, then under 15% is red, then battery saver is amber. Battery saver also gets a small plus sign so it isn't only a colour, and the colours are deeper when the icon sits on the white focus pill.
- "Send from phone" now refuses a request that sends less data than it promised (it could have been half a key) instead of relying on padding to reject it.

**Improved**
- Platform tabs now run in release order within each family: PS1, PS2, PSP; NES, SNES, N64, GameCube, Wii, Switch; GBC, GBA, 3DS; Master System, Mega Drive, Game Gear. A tab order you set yourself in Settings is unchanged.

## 0.1.6 (2026-10-22)

**New**
- **PS1** games through DuckStation (from the Play Store) or RetroArch with PCSX ReARMed: .cue, .chd, .pbp and .m3u in a `PS1` (or `PSX`, `PlayStation`) folder, with libretro box art. For a .cue or .m3u game, the emulator can read the game's folder (for its track and disc files) for that launch.
- **PSP** games through PPSSPP (or PPSSPP Gold): .iso, .cso, .chd and .pbp in a `PSP` (or `PlayStation Portable`) folder, with libretro box art.
- **NES, SNES, Mega Drive, Master System, Game Gear, PC Engine and Atari 2600** through RetroArch (cores: FCEUmm, Snes9x, Genesis Plus GX, Beetle PCE Fast, Stella). Put games in a folder named for the system (`NES`, `SNES`, `Genesis`, `Master System`, `Game Gear`, `PC Engine`, `Atari 2600`, and the usual alternative names); download the core once in RetroArch. Libretro box art works for all of them.
- **Download missing RetroArch cores in one tap (root, optional).** When a game needs a core RetroArch doesn't have, the "Core not installed" pop-up now names every core that will do (e.g. Snes9x, or Snes9x 2010/2005/2002) and, on a rooted device, offers **Download core**: it fetches the core from libretro's own build server (buildbot.libretro.com) and installs it into RetroArch. Only when you press it, and nothing happens without root. Without root the pop-up still takes you to RetroArch's Core Downloader.
- **A one-time heads-up for RetroArch games when Lighthouse can't check the core (no root).** The first time you play a game that needs a core Lighthouse can't look for, it says which core to download (and where), then **Play anyway** starts the game. It shows once per core.
- **3DS** games through Azahar: .3ds, .cci, .cxi, .3dsx and .cia in a `3DS` (or `Nintendo 3DS`) folder, with libretro box art.
- **GameCube and Wii** games through Dolphin: .iso, .gcm, .rvz, .wbfs, .wia, .ciso, .gcz (plus .dol and .elf homebrew) in a `GameCube` (or `GC`) or `Wii` folder, with libretro box art. Lighthouse starts Dolphin correctly, but playback hasn't been tried with a full game on a device yet.

**Fixed**
- Installing an Android app no longer pops up "1 game has no cover" (or searches online for it). Apps keep their icons; **Settings → Covers → Covers for Android apps** turns online covers back on for them.
- RetroArch games (GBA, N64) said "Core not installed" on rooted devices even when the core was installed. Lighthouse's root check couldn't see inside RetroArch's folder on Android 11 and later. It now looks in the right place, and if it can't check, it lets the game start instead of blocking it.
- N64 games still said "Core not installed": Lighthouse looked for a Mupen64Plus-Next core that RetroArch doesn't offer on Android. It now finds the GLES3 or GLES2 version, whichever you downloaded.

## 0.1.5 (2026-10-21)

**Improved**
- Pinned shortcut tiles show which app added them ("Shortcut · Chrome").
- Choosing a ROM folder: "Use this folder" isn't offered on a whole storage volume (open a folder inside it instead), and Lighthouse watches at most 2,000 folders so it can't use up the system's file-watch limit.

**Fixed**
- A huge or wrongly named file (a cover image, a download, a game-ID file) could crash Lighthouse by filling its memory. Anything over 20 MB for images, or 64 bytes for ID files, is now ignored.
- Emulators no longer keep read access to every game you've launched until the next reboot; access lasts for the launch only.
- The list of games already offered a cover search no longer keeps games you've deleted.

## 0.1.4 (2026-10-21)

**Improved**
- Returning to Lighthouse (after a game, or from Android settings) does less work: repeated refreshes are merged, Moonlight's list is reread at most every 5 minutes (Settings → rescan forces it), and Lighthouse doesn't look for your own cover images for games that already have a downloaded or picked cover.

**Fixed**
- Setup went back to step 1 after making Lighthouse the Home app. It now carries on where you were.
- A cover search that got an unexpected reply (a Wi-Fi sign-in page, a proxy) could crash Lighthouse. It now just finds nothing.
- Coming back to HOME with a lower row (such as Platforms) or a far-right item remembered left nothing focused, so the controller did nothing on HOME.
- Send from phone: closing the pop-up while it was starting could leave its server running in the background. It now always stops.

## 0.1.3 (2026-10-21)

**New**
- Signed release APKs are published on the GitHub Releases page, with a `SHA256SUMS` file and the signing certificate's fingerprint. Install it like any APK, or add the repository to Obtainium to get updates.
- The release build installs as its own app ("Lighthouse", `io.cttech.lighthouse`), separate from development builds.
- Settings → About lists the open-source libraries Lighthouse uses, with their licences.

**Fixed**
- The focused cover in the carousel was blurry: artwork is now loaded at the size it's shown when enlarged.
- Root commands that include a file path now quote it safely, so unusual file names can't break them.

## 0.1.2 (2026-10-20)

**Fixed**
- Android 11 crashed at startup. Bluetooth device names on Android 11 also work now.
- Start pressed whatever was highlighted when nothing used it (for example, it opened the highlighted app in the app drawer). It now does nothing there.
- The first controller press after a restart or update was lost.
- Setup: pressing Down to reach the buttons landed on Back instead of Next.

**Small screens** (4:3 and square handhelds, from 640×480)
- The top bar keeps room for tabs: smaller status icons, and no battery percentage on narrow screens.
- Button hints stay on one line; the least important drop off first.
- Settings and setup keep side margins; the Settings tabs scroll; setup shows "Step 2 of 6".
- Pop-ups fit the screen and scroll when they're taller than it.

## 0.1.1 (2026-10-20)

**New**
- **PC game apps:** DroidDeck and GameNative games appear on their own tabs, kept in sync by each app's folder sync. GameNative's Epic, GOG, Amazon and custom games launch with the right store.
- **Moonlight:** your PCs' games on a Moonlight tab and an "On your PC" HOME row, with box art; A starts the stream directly (root needed to read the game list).
- **Shortcuts:** "Create shortcut" / "Add to home screen" from any app goes to a Shortcuts tab.
- **HOME sections:** reorder or hide each HOME row (Settings → Appearance); Favourites now comes first. The library stats line is optional, and off by default.
- The Home button returns to HOME from Settings, the app drawer and any pop-up.

**Improved**
- A bigger tab bar that uses the free space, with faded edges when tabs don't fit.
- Focus fixes: the first press after touching the screen works, and Down from the SteamGridDB key field goes to the right button.

## 0.1 (2026-10-20)

First tagged version, used daily on an AYN Odin 2 Portal.
- **Library:** Switch, PS2, GBA, GBC, N64 and Android, found automatically and watched for changes.
- **Launching:** through per-emulator profiles (Eden, ARMSX2, RetroArch, DroidDeck, GameNative), with clear fixes when something's missing.
- **Covers:** your own images, libretro box art, SteamGridDB, and a cover picker.
- **Interface:** HOME dashboard, carousel and grid shelves, quick settings, app drawer, and four themes plus user themes.
- **Setup and Settings:** a first-run setup wizard and full controller-driven Settings, and Lighthouse can be the default Home app.
