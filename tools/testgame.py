"""Тестовая копия сборки в local/game, запускается без лаунчера.

python tools/testgame.py sync                    взять моды и настройки из вашей сборки (только чтение)
python tools/testgame.py run ИМЯ [--scenario fall] [--seconds N] [--without halite,shineko] [--replace halite=свой.jar] [--keep yes] [-Dключ=значение ...]

Прогон живёт в local/runs/ИМЯ, поэтому разные прогоны можно запускать одновременно. Мод и testkit берутся из сборки проекта.
--keep yes не стирает прошлый прогон с тем же именем.
--sounds yes кладёт в копию звуки и пластинки из ресурсов сборки. Без него файлов нет и всё молчит.
Громкость в тестах всегда QUIET: игра считает звук включённым, а ухо его не слышит.
--gc Serial запускает с другим сборщиком мусора: у обычного ZGC паузы короче миллисекунды.
--target vanilla запускает чистую 1.7.3 с java-агентом, --scenario тогда имя файла из scenarios/: docs/adr/0040.
--target base то же для Babric и StationAPI с нашим модом, --target pack для всей сборки: игру ведёт агент, пишет мод.
  --seed N другой мир; --world ПРОГОН мир, который оставил прогон чистой игры; --testkit yes с нашими нарочными правками; --poke "at 90 push 0.000001 0 0" шаг, о котором запись молчит; --record no без записи;
  --pulse yes пишет pulse.tsv, состояние игры одним числом на тик; --loose yes не трогает случайность и время;
  --trace "World.<init>#1:200000" пишет draws.txt, кто брал числа у случайности мира: игры расходятся там, где спросил другой.
  --trace "World.<init>#1:1305-1315:200000" то же только на этих тиках: весь прогон слишком велик.
--set "unitweaks/bugfixes.yml:fenceBoundingBoxFix=false,..." меняет настройку мода в копии этого прогона. Нет такого файла или ключа: прогон не начнётся.
--bare yes без сборки: только StationAPI, GlassConfigAPI и наши, с testkit.
--beside yes вторая игра в папке прогона, пока первая жива: папку не трогает, журнал beside.log.
--alone yes ждёт, пока закончатся чужие прогоны, и не пускает новые: для замера цены и опытов с окном и клавишами.

Из рабочей копии git (local/wt/...) моды берутся из local/ главной папки, а прогоны лежат в своей. Одновременно идёт не больше
SLOTS игр на все копии, остальные ждут очереди.
"""
import json, os, re, shutil, subprocess, sys, time, zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
LAUNCHER = Path(os.environ["APPDATA"]) / "FreesmLauncher"
SOURCE = LAUNCHER / "instances" / "Beta 1.7.3 optimized"
MAIN = Path(subprocess.run(["git", "rev-parse", "--path-format=absolute", "--git-common-dir"], cwd=ROOT, capture_output=True, text=True).stdout.strip() or ROOT / ".git").parent
GAME, NATIVES, BUSY = MAIN / "local" / "game", MAIN / "local" / "natives", MAIN / "local" / "busy"
SLOTS = 5
QUIET = "0.001"
BASE = ("StationAPI", "GlassConfigAPI", "glass-networking")  # без чего наш мод не живёт
JAVA = LAUNCHER / "java" / "java-runtime-delta" / "bin" / "java.exe"
VANILLA_JAVA = LAUNCHER / "java" / "jre-legacy" / "bin" / "java.exe"
JVM = ["-Xms512m", "-Xmx2048m", "-XX:+UseZGC", "-XX:-ZUncommit", "-XX:+ZProactive"]


def java_running():
    out = subprocess.run(["tasklist"], capture_output=True, text=True, errors="replace").stdout.lower()
    return "javaw.exe" in out


def alive(pid):
    # не просто «есть такой номер»: Windows отдаёт номер убитого прогона другой программе, и место в очереди не освобождалось
    out = subprocess.run(["tasklist", "/FI", f"PID eq {pid}", "/FO", "CSV", "/NH"], capture_output=True, text=True, errors="replace").stdout.lower()
    return out.startswith('"python') and f'"{pid}"' in out


def take_turn(alone):
    """Файл local/busy/<pid>, внутри alone или shared. Кто пришёл раньше, тот и первый."""
    BUSY.mkdir(parents=True, exist_ok=True)
    mine = BUSY / f"{time.time_ns()}-{os.getpid()}"
    mine.write_text("alone" if alone else "shared")
    told = False
    while True:
        ahead = []
        for f in sorted(BUSY.iterdir()):
            if f.name >= mine.name:
                break
            try:
                if alive(f.name.split("-")[1]):
                    ahead.append(f.read_text())
                else:
                    f.unlink()  # прогон убит, а запись осталась
            except OSError:
                pass
        if not ahead or (not alone and "alone" not in ahead and len(ahead) < SLOTS):
            return mine
        if not told:
            print(f"жду очереди, впереди {len(ahead)}", flush=True)
            told = True
        time.sleep(1)


def library(name):
    group, artifact, version, *classifier = name.split(":")
    tail = "-" + classifier[0] if classifier else ""
    return LAUNCHER / "libraries" / group.replace(".", "/") / artifact / version / f"{artifact}-{version}{tail}.jar"


def classpath():
    NATIVES.mkdir(parents=True, exist_ok=True)
    pack = json.loads((SOURCE / "mmc-pack.json").read_text("utf-8"))
    jars, main = {}, None
    for part in pack["components"]:
        if part["uid"] == "com.unascribed.unsup":
            continue  # обновляет моды, в тестах не нужен
        version = part.get("version") or part.get("cachedVersion")
        patch = SOURCE / "patches" / (part["uid"] + ".json")
        meta = json.loads((patch if patch.exists() else LAUNCHER / "meta" / part["uid"] / f"{version}.json").read_text("utf-8"))
        main = meta.get("mainClass") or main
        libs = list(meta.get("libraries", []))
        if "mainJar" in meta:
            libs.append(meta["mainJar"])
        for lib in libs:
            if "natives" in lib:
                found = library(lib["name"] + ":natives-windows")
                if found.exists():
                    with zipfile.ZipFile(found) as z:
                        z.extractall(NATIVES, [n for n in z.namelist() if n.endswith(".dll") and not (NATIVES / n).exists()])
                if "artifact" not in lib.get("downloads", {}):
                    continue
            jars[":".join(lib["name"].split(":")[:2])] = library(lib["name"])
    missing = [str(p) for p in jars.values() if not p.exists()]
    if missing:
        sys.exit("нет библиотек:\n" + "\n".join(missing))
    return [str(p) for p in jars.values()], main


def sync():
    GAME.mkdir(parents=True, exist_ok=True)
    for name in ("mods", "config", "libraries"):
        shutil.rmtree(GAME / name, ignore_errors=True)
        shutil.copytree(SOURCE / "minecraft" / name, GAME / name, ignore=shutil.ignore_patterns("*.disabled"))
    for name in ("resources", "texturepacks"):
        shutil.copytree(SOURCE / "minecraft" / name, GAME / name, dirs_exist_ok=True)
    shutil.copy2(SOURCE / "minecraft" / "options.txt", GAME)
    print("модов:", len(list((GAME / "mods").glob("*.jar"))))


def run(args):
    if java_running():
        sys.exit("СТОП: запущен javaw, возможно, идёт игра")
    name = args[0]
    opt = {args[i]: args[i + 1] for i in range(1, len(args) - 1) if args[i].startswith("--")}
    turn = take_turn("--alone" in opt)
    try:
        play(name, args, opt)
    finally:
        turn.unlink(missing_ok=True)


def agent_jar(side):
    return next(j for j in (ROOT / "agent" / "build" / "libs").glob("blackbox-agent-*.jar") if j.stem.endswith("-thin") == (side == "modded"))


def agent(game_dir, opt, side="vanilla"):
    """Агент ведёт игру по сценарию из scenarios/, в чистой игре ещё и пишет."""
    table = next((Path.home() / ".gradle" / "caches" / "fabric-loom" / "b1.7.3").glob("*biny*/mappings.tiny"))
    told = f"side={side};names={table};dir={game_dir / 'blackbox'}"
    if "--scenario" in opt:
        told += f";scenario={ROOT / 'scenarios' / (opt['--scenario'] + '.txt')}"
    for key in ("seed", "poke", "record", "loose", "trace", "world"):
        if "--" + key in opt:
            told += f";{key}={opt['--' + key]}"
    if "--pulse" in opt:
        told += f";pulse={game_dir / 'pulse.tsv'}"
    return f"-javaagent:{agent_jar(side)}={told}"


def lay_world(opt, home):
    """--world ПРОГОН: мир, который оставил прогон чистой игры; без него мир строится по сиду."""
    if "--world" in opt:
        shutil.copytree(ROOT / "local" / "runs" / opt["--world"] / "home" / ".minecraft" / "saves" / "bbx-test", home / "saves" / "bbx-test")


def plain(name, args, opt):
    """Команда для чистой игры. Её файлы только читаются, папка .minecraft своя, в сеть она не ходит."""
    game_dir = ROOT / "local" / "runs" / name
    if "--keep" not in opt:
        shutil.rmtree(game_dir, ignore_errors=True)
    home = game_dir / "home" / ".minecraft"
    home.mkdir(parents=True, exist_ok=True)
    (home / "options.txt").write_text("music:0.0\nsound:0.0\n", "utf-8")
    lay_world(opt, home)
    natives, version = game_dir / "natives", "2.9.4-nightly-20150209"
    for part in ("lwjgl:lwjgl-platform:" + version, "jinput:jinput-platform:2.0.5"):
        group, artifact, v = part.split(":")
        with zipfile.ZipFile(library(f"{'org.lwjgl.lwjgl' if group == 'lwjgl' else 'net.java.jinput'}:{artifact}:{v}:natives-windows")) as z:
            z.extractall(natives, [n for n in z.namelist() if n.endswith(".dll")])
    jars = [library(n) for n in (f"org.lwjgl.lwjgl:lwjgl:{version}", f"org.lwjgl.lwjgl:lwjgl_util:{version}", "net.java.jinput:jinput:2.0.5",
                                 "net.java.jutils:jutils:1.0.0", "com.mojang:minecraft:b1.7.3:client")]
    offline = ["-Dhttp.proxyHost=127.0.0.1", "-Dhttp.proxyPort=9", "-Dhttps.proxyHost=127.0.0.1", "-Dhttps.proxyPort=9"]
    return [str(VANILLA_JAVA), "-Xmx1g", *offline, *[a for a in args if a.startswith("-D")], f"-Djava.library.path={natives}", agent(game_dir, opt),
            "-cp", ";".join(map(str, jars)), "net.minecraft.client.Minecraft", "Tester", "-"]


def configure(told, config):
    """--set файл:ключ=значение, через запятую: одна строка yml или properties, отступ и порядок остаются."""
    for one in told.split(","):
        file, setting = one.split(":", 1)
        key, value = setting.split("=", 1)
        text = (config / file).read_bytes().decode("utf-8")
        text, times = re.subn(rf"(?m)^(\s*{re.escape(key)}\s*[:=]\s*)[^\r\n]*", lambda m: m[1] + value, text)
        if times != 1:
            sys.exit(f"--set: в {file} ключ {key} нашёлся {times} раз, нужен один")
        (config / file).write_bytes(text.encode("utf-8"))


def play(name, args, opt, watch=None):
    """watch(game, папка, секунд с запуска) зовётся дважды в секунду, пока игра идёт: tools/startups.py снимает так стеки."""
    if opt.get("--target") == "vanilla":
        game_dir = ROOT / "local" / "runs" / name
        return watched(name, plain(name, args, opt), game_dir, opt, watch, {**os.environ, "APPDATA": str(game_dir / "home")})
    # retroauth ходит в сеть за профилем игрока, в тестах это лишнее
    without = ["retroauth"] + [w for w in opt.get("--without", "").split(",") if w]
    game_dir = ROOT / "local" / "runs" / name
    beside = "--beside" in opt  # вторая игра в папке первой, которая ещё жива: tools/stops.py
    if "--keep" not in opt and not beside:
        shutil.rmtree(game_dir, ignore_errors=True)
    for part in () if beside else ("config", "texturepacks", "libraries"):
        shutil.copytree(GAME / part, game_dir / part, dirs_exist_ok=True)
    if "--set" in opt:
        configure(opt["--set"], game_dir / "config")
    # музыки в тестовой копии нет, и ZastavkaAPI от этого роняет игру
    options = re.sub(r"(?m)^music:.*$", "music:0.0", (GAME / "options.txt").read_text("utf-8"))
    (game_dir / "options.txt").write_text(re.sub(r"(?m)^sound:.*$", f"sound:{QUIET}", options), "utf-8")
    if "--sounds" in opt:
        for part in ("newsound", "sound3", "streaming", "music"):
            shutil.copytree(GAME / "resources" / part, game_dir / "resources" / part, dirs_exist_ok=True)
    mods = game_dir / ("mods-beside" if beside else "mods-run")
    shutil.rmtree(mods, ignore_errors=True)
    mods.mkdir()
    led = opt.get("--target") in ("base", "pack")
    if led:  # клавиши и сложность у всех сторон одни
        lay_world(opt, game_dir)
        text = (game_dir / "options.txt").read_text("utf-8")
        (game_dir / "options.txt").write_text(re.sub(r"(?m)^key_.*\n?", "", text), "utf-8")
    ours = [next((ROOT / m / "build" / "libs").glob(f"{j}-*.jar")) for m, j in (("mod", "blackbox"), ("testkit", "testkit"))[:1 if led and "--testkit" not in opt else 2]]
    for jar in [*(GAME / "mods").glob("*.jar"), *ours]:
        if (opt.get("--target") == "base" or "--bare" in opt) and jar not in ours and not jar.name.startswith(BASE):
            continue
        if not any(jar.name.lower().startswith(w.lower()) for w in without):
            shutil.copy2(jar, mods)
    for name_path in filter(None, opt.get("--replace", "").split(",")):  # halite=путь: подменить мод сборки своим файлом
        prefix, path = name_path.split("=")
        for jar in mods.glob(prefix + "*.jar"):
            jar.unlink()
        shutil.copy2(path, mods)
    if "--scenario" in opt and not led:
        args.append(f"-Dtestkit.scenario={opt['--scenario']}")
    jars, main = classpath()
    # в обычной сборке пропавшее подключение не мешает запуску, а здесь должно быть видно
    jvm = [a for a in JVM if "GC" not in a and "XX:+Z" not in a and "XX:-Z" not in a] + [f"-XX:+Use{opt['--gc']}GC"] if "--gc" in opt else JVM
    if "--testkit" in opt:
        args.append("-Dtestkit.led=true")
    leading = [agent(game_dir, opt, "modded"), f"-Dfabric.systemLibraries={agent_jar('modded')}", "--add-opens=java.base/java.util=ALL-UNNAMED"] if led else []
    cmd = [str(JAVA), *jvm, *leading, "-Dmixin.debug.countInjections=true", *[a for a in args if a.startswith("-D")], f"-Dfabric.modsFolder={mods}",
           f"-Djava.library.path={NATIVES}", "-cp", ";".join(jars), main,
           "--username", "Tester", "--session", "-", "--gameDir", str(game_dir)]
    return watched(name, cmd, game_dir, opt, watch)


def watched(name, cmd, game_dir, opt, watch=None, env=None):
    started = time.time()
    said = game_dir / ("beside.log" if "--beside" in opt else "game.log")
    with open(said, "w", encoding="utf-8", errors="replace") as log:
        game = subprocess.Popen(cmd, cwd=game_dir, stdout=log, stderr=subprocess.STDOUT, env=env)
        deadline, code, dying = started + float(opt.get("--seconds", 55)), None, None
        while (code := game.poll()) is None:
            time.sleep(0.5)
            if watch:
                watch(game, game_dir, time.time() - started)
            if dying is None and "\nStopping!" in said.read_text("utf-8", "replace"):
                dying = time.time()
            if dying and time.time() - dying > 90:  # после вылета окно с отчётом само не закроется; запись дописывает до минуты после выхода
                game.kill()
                code = "ВЫЛЕТ, см. журнал"
                break
            if time.time() > deadline:
                game.kill()
                code = "остановлена по времени"
                break
    print(f"{name}: выход {code}, {time.time() - started:.0f} с, журнал local/runs/{name}/{said.name}", flush=True)
    return code


if __name__ == "__main__":
    {"sync": lambda a: sync(), "run": run}[sys.argv[1]](sys.argv[2:])
