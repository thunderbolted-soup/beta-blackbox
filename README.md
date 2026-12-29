# Beta Blackbox

[По-русски](README.ru.md)

A flight recorder for Minecraft Beta 1.7.3. It always remembers the last minutes of play, so when something strange happens you can find out what it was *afterwards*.

- Lost health and have no idea why?
- Fell through a floor that was there a second ago?
- A mod is doing something odd, but only once an hour?

Play as usual. When it happens, the moment is already saved.

![A recording watched with the free camera: a house, an animal pen, the player with a wolf, and the time bar with marks](docs/images/viewer-free-camera.png)

*A recording watched with a free camera; coloured marks on the bar show what happened.*

> **Early version.** Tested in one large modpack, in singleplayer.

## What it does

- **Always on.** Keeps the last 10 minutes (1 to 60) and writes them to disk when something happens.
- **Saves by itself** when you are hurt, die, get thrown by something other than walking, when the game crashes, or when background work of a mod touches the world at the wrong time. Each of these can be turned off.
- **Knows the cause.** Beta itself often cannot say what hurt you: falling, fire and drowning look the same to it. Beta Blackbox names the cause and follows it back:

```
damage   explosion, asked 11, health 20 -> 9
└─ explosion   power 4, 671 blocks
   └─ primed TNT appeared
      └─ click on TNT, flint and steel in hand
         └─ the player pressed it
```

- **Records nearly everything:** movement, keys, damage, mobs with their targets and paths, items, chests and crafting, sounds, screens, achievements and statistics, frame times, and errors from the log. The full list is in [EVENTS.md](docs/EVENTS.md) (in Russian).
- **Readable by people and by AI agents.** Recordings hold a plain text log, and `bbx` answers questions, SQL included.

## Watching a recording

Press **Recordings** in the title menu or in the pause menu. Pick one and watch it: with your own eyes, from behind, or with a free camera (drag to look around, WASD to fly).

- The world, mobs, light, weather, chests and sounds are as they were. Your worlds are not touched.
- Play it from 0.1x to 8x, step tick by tick, drag along the bar. Coloured marks show where you were hurt, died or were thrown; Page Up and Page Down go from one to the next.
- **Numbers** shows what happened in this tick and why. **Layers** draws collision boxes, your path and changed blocks.
- In the list you can keep a recording, delete it, or make it one file.

![List of recordings with pictures, what happened in each and its size](docs/images/recordings-list.png)

*The list of recordings.*

![A recording seen through the eyes of the player, sword in hand](docs/images/viewer-player-eyes.png)

*With the eyes of the player.*

![Numbers panel after an explosion: the player lost 3 health because of the explosion](docs/images/viewer-cause.png)

***Numbers**: who was hurt, by how much, and what caused it.*

![Layers: collision boxes, the path of the player and the wall that stopped them](docs/images/viewer-layers.png)

***Layers**: where the player wanted to go and what held them.*

![A chest opened while watching a recording, with its contents](docs/images/viewer-chest.png)

*Click a chest to see what was in it at that moment.*

![A recording at night in a thunderstorm: lightning, mobs and torch light](docs/images/viewer-night-storm.png)

*Night, storm and light as they were.*

## Installing

Download `blackbox-0.1.1.jar` from the Releases page of this repository, or build it (see below).

You need:

- Java 21
- Fabric Loader 0.19.5 or newer, set up for Beta 1.7.3 (Babric)
- StationAPI 2.0.0-alpha.6.4, one of two builds. I recommend [my unofficial fork](https://github.com/thunderbolted-soup/StationAPI/releases): it is the same version with one fix. In the original a block you have just placed can vanish for good when another thread works on the same piece of the world, seen with Shineko. The [original](https://github.com/ModificationStation/StationAPI) works with this mod too, and most of the long tests were made with it; with the fork I ran falling, walking, movement, watching a recording and four minutes of scripted play
- GlassConfigAPI 3.2.5 or newer
- Glass Networking (tested with 1.0.7): GlassConfigAPI does not ask for it, but without it the game crashes when a world is opened
- Mod Menu, if you want to open the settings from the mod list

Put `blackbox-*.jar` into the `mods` folder and start the game.

It works in singleplayer only. On servers it records nothing.

## Known problems with Halite

The mod works without [Halite](https://modrinth.com/mod/halite). Halite 0.5.0-alpha, as released, has thread races that this mod did not create and does not fix:

- the floor or a wall can be missing for a tick, and you fall or suffocate (seen together with Shineko);
- a rare crash on entering a world with a chest or a furnace nearby;
- wrong block light, grass and leaf colour taken from another place, a chunk that stays lit as by day after sunset.

The mod records such things, and for some of them saves the moment by itself. It was accepted with a locally patched Halite and without Halite; the patched Halite is not part of this project.

## Keys

| Key | What it does |
| --- | --- |
| F9 | Save the last minutes now |
| F10 | Start or stop a long recording (a demo) |
| F4 | Switch between normal and detailed mode |
| F12 | Settings |

All of them can be changed in the game's controls screen.

![Settings screen](docs/images/settings-screen.png)

*The settings screen (F12).*

## Where the recordings are

In the `blackbox/moments` folder of your game. Each `.bbx` file is an ordinary zip archive: open it and read `events.log`.

Beside the files there are folders named `*.chunks`: what several moments have in common is stored there once. **A moment without its folder is almost empty.** To give one to somebody, press **One file** in the list of recordings: the whole recording appears in `blackbox/exported`. `bbx export FILE` does the same into the folder you run it from.

Moments take 2 GB at most (you can change that), then the oldest ones are deleted. Demos, and moments you marked to keep, are never deleted.

## Asking a recording

`bbx` is a separate command line program. It is not part of the mod.

Ready to run: take `bbx-0.1.1-windows-x64.zip` from the Releases page, unpack it anywhere and run `bin\bbx.bat`. It needs Java 21 (`JAVA_HOME`, or `java` on the `PATH`). The DuckDB library (MIT) is inside, nothing is downloaded. The ready archive is for Windows on x64; on other systems build from source, the build takes the DuckDB library of your machine (not tried).

```
bbx list                                    all recordings
bbx explain last                            what hurt me, and why
bbx why last --event 1255                   the tree of causes of one event
bbx story last --who zombie#812             the life of one mob
bbx sql last "SELECT tick, hp FROM player_ticks"
```

`last` is the newest moment. Tell `bbx` where your recordings are with the `BBX_DIR` variable: the path to the `blackbox` folder of your game. Run it without arguments for the rest. SQL tables with examples: [QUERIES.md](docs/QUERIES.md) (in Russian).

## Comparing with the plain game

The same scripted play (a *scenario*, `scenarios/*.txt`) can be run in plain Beta 1.7.3, in Babric with StationAPI and this mod, and in the whole modpack. `bbx diff` then names the first tick and field where they part, or says that they do not.

```
bash tools/bbx run walk                        plain game
bash tools/bbx run walk --target base          Babric, StationAPI, this mod
bash tools/bbx run walk --target pack --as walk-pack1
bash tools/bbx run walk --target pack --as walk-pack2
bash tools/bbx diff local/runs/walk-vanilla local/runs/walk-base local/runs/walk-pack1+local/runs/walk-pack2 --near 15
```

The pack is run twice because it does not always repeat itself: what differs between its own two runs is listed apart and not judged. What a mod is meant to change is in `docs/expected.tsv`.

This is a developer tool, not part of the mod. It runs from the source tree in Git Bash on Windows, needs Python and a built project, and the places of the launcher and of the modpack are written in `tools/testgame.py`. Light, what is in chests and how mobs look are not compared. In a large modpack the generated land differs from run to run, so it cannot be judged there.

## What it costs

Measured in a modpack of about 20 mods, the game with the mod against the game without it:

| | Game tick (it has 50 ms) | FPS |
| --- | --- | --- |
| Walking | +0.4 ms | −1 to −3% |
| 100 mobs near | +0.4 ms | −2 to −3% |
| First seconds of a new world | +0.8 ms | −5% |
| Flying fast over new land | +1.2 ms | −8% |

The aim was 0.3 ms a tick; it is not reached. Heavy play with a lot of fighting and dying saved 350 to 500 MB of moments an hour.

## Privacy

- The mod sends nothing anywhere. Recordings stay on your computer.
- Your player name, account and folder paths are not written.
- Keys pressed in chat and on screens where you type text are hidden, and so are commands such as `/login`, so a password typed there is not written. Keys pressed during play *are* written: a password typed by mistake with the chat closed would be in the recording.
- **Look before you share a recording.** It does contain the chat lines you sent, the seed of your world, the list of your mods, and screenshots.

## If something goes wrong

If the mod fails, it stops recording and says so on the screen; the game goes on. It writes only to `blackbox` and `config/blackbox`, never to your worlds, and a world played with it opens without it.

To report a problem, attach the `.bbx` file and `logs/latest.log`, but read the privacy note above first.

## Building

JDK 21 is needed.

```
./gradlew build :cli:installDist
```

The mod appears in `mod/build/libs`, `bbx` in `cli/build/install/bbx`. Notes for developers, in Russian: [docs](docs/README.md).

## About

I am a Java developer, new to Minecraft modding. I built it with AI: it helped me find my way around the game and modding, write the code and refactor it. What the mod does and how it behaves is my call, and I play with it in my own modpack.

Not affiliated with Mojang or Microsoft.
