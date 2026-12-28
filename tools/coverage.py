"""Проверка охвата: на всё, что в игре меняется или происходит, есть ответ в docs/coverage.tsv. ADR-0015.

python tools/coverage.py          зелёная или список: на что нет ответа, что лишнее, какого события нет в коде
python tools/coverage.py list     вещи без ответа, строками для docs/coverage.tsv

Вещи берутся из local/mcsrc и из таблиц docs/EVENTS.md. Строка: вид, вещь, ответ. Ответ один из трёх:
  категория.событие   несколько через запятую; имя сверяется с кодом мода
  этап 2              можно и рядом с именем, если часть уже пишется. Мир и отрисовка, их пишет следующий этап
  нет: причина        почему этого в записи не будет
"""
import re, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys.path.insert(0, str(ROOT / "tools"))
from testgame import MAIN  # исходники игры лежат в главной папке

SRC, TABLE = MAIN / "local" / "mcsrc" / "net" / "minecraft", ROOT / "docs" / "coverage.tsv"
LATER = {"block", "block_entity", "listener", "world", "catalog", "entity"}
READS = re.compile(r"^(get|is|can|has|count|find|raycast|calculate|collect|method_|should|as[A-Z])")
METHOD = re.compile(r"^\tpublic (?:static )?(?:synchronized )?[\w<>\[\]]+ (\w+)\(", re.M)


def text(path):
    return (SRC / path).read_text("utf-8")


def sources(folder):
    return sorted((SRC / folder).rglob("*.java"))


def things():
    for f in sources("entity"):
        if re.search(r"^public class \w+ extends \w*Entity\b", f.read_text("utf-8"), re.M):
            yield "entity", f.stem
        for key in re.findall(r"dataTracker\.startTracking\((\d+)", f.read_text("utf-8")):
            yield "data", f"{f.stem}.{key}"
        for code in re.findall(r"broadcastEntityEvent\(this, \(byte\)(\d+)", f.read_text("utf-8")):
            yield "entity_status", f"{f.stem}.{code}"
    for f in sources("block"):
        s = f.read_text("utf-8")
        if f.stem.endswith("BlockEntity"):
            if f.stem != "BlockEntity":
                yield "block_entity", f.stem
        elif re.search(r"setBlockMeta(WithoutNotifyingNeighbors)?\(|setBlock\w*\((?:[^;()]|\([^()]*\))*, (?:[^,;()]|\([^()]*\))+, (?:[^,;()]|\([^()]*\))+, (?:[^,;()]|\([^()]*\))+, (?:[^,;()]|\([^()]*\))+\)", s):
            yield "block", f.stem
    for name in re.findall(r"void (\w+)\(", text("world/event/listener/GameEventListener.java")):
        yield "listener", name
    codes = {c for f in sorted(SRC.rglob("*.java")) for c in re.findall(r"worldEvent\((?:\w+, )?(\d{4}),", f.read_text("utf-8"))}
    yield from (("world_event", c) for c in sorted(codes))
    yield from (("stat", n) for n in re.findall(r"public static Stat(?:\[\])? (\w+)", text("stat/Stats.java")))
    yield from (("achievement", n) for n in re.findall(r"public static Achievement (\w+)", text("achievement/Achievements.java")))
    for f in sources("client/gui/screen"):
        if re.search(r"class \w+ extends \w*Screen\b", f.read_text("utf-8")):
            yield "screen", f.stem
    yield from (("option", n) for n in re.findall(r'^\t([A-Z_]+)\("options', text("client/option/Option.java"), re.M))
    settings = re.findall(r"^\tpublic (?:float|int|boolean|String) (\w+)(?: =|;)", text("client/option/GameOptions.java"), re.M)
    yield from (("setting", n) for n in settings)
    yield from (("key", n) for n in re.findall(r'new KeyBinding\("([\w.]+)"', text("client/option/GameOptions.java")))
    yield from (("key", "fixed." + n) for n in sorted(set(re.findall(r"getEventKey\(\) == (\d+)\)", text("client/Minecraft.java"))), key=int))
    for name in ("World", "WorldProperties"):
        for m in dict.fromkeys(METHOD.findall(text(f"world/{name}.java"))):
            if not READS.match(m):
                yield "world", f"{name}.{m}"
    for m in dict.fromkeys(METHOD.findall(text("client/InteractionManager.java"))):
        if not READS.match(m):
            yield "action", m
    chapter = None
    for line in (ROOT / "docs" / "EVENTS.md").read_text("utf-8").splitlines():
        if line.startswith("#"):
            named = re.search(r"`(\w+)`", line)
            chapter = named[1] if named and line.startswith("### ") else None
        row = re.match(r"^\| (.+?) \| .+ \|$", line)
        if chapter and row and not row[1].startswith(("`", "Событие", "Связь", "Имя", "---")):
            yield "catalog", f"{chapter}: {re.sub('[*`]', '', row[1])[:70].strip()}"


def known_names():
    """Все строки в коде мода: имя события обязано быть одной из них."""
    found = set()
    for part in ("mod", "core"):
        for f in (ROOT / part / "src" / "main" / "java").rglob("*.java"):
            found |= set(re.findall(r'"([\w.]+)"', f.read_text("utf-8")))
    return found


def exists(answer, names):
    category, _, name = answer.partition(".")
    if name in ("ticks",) or answer in ("player_ticks", "entity_ticks", "block_changes", "block_contents", "chunk_rows", "sky_ticks", "light_rows", "drawn_frames", "frames", "passport"):  # таблицы по тикам и паспорт
        return True
    half = re.match(r"(\w+?)(_start|_end)$", name)
    return category in names and (name in names or bool(half) and half[1] in names and half[2] in names)


def main(args):
    all_things = list(dict.fromkeys(things()))
    answers, bad = {}, []
    for n, line in enumerate(TABLE.read_text("utf-8").splitlines() if TABLE.exists() else [], 1):
        if not line or line.startswith("#"):
            continue
        cells = line.split("\t")
        if len(cells) != 3 or not cells[2].strip():
            bad.append(f"строка {n}: нужны вид, вещь и ответ через табуляцию")
            continue
        answers[cells[0], cells[1]] = cells[2].strip()
    lost = [t for t in all_things if t not in answers]
    if "list" in args:
        print("\n".join("\t".join(t) + "\t" for t in lost))
        return 0
    names, numbers = known_names(), {"событие": 0, "этап 2": 0, "нет": 0}
    for (kind, thing), answer in answers.items():
        if (kind, thing) not in all_things:
            bad.append(f"лишнее, в игре такого нет: {kind} {thing}")
        parts = re.split(r",\s*", answer)
        if "этап 2" in parts:
            numbers["этап 2"] += 1
            if kind not in LATER:
                bad.append(f"этап 2 годится только для мира и отрисовки: {kind} {thing}")
        elif answer.startswith("нет:"):
            numbers["нет"] += 1
            if len(answer) < 12:
                bad.append(f"нет причины: {kind} {thing}")
        elif parts != ["этап 2"]:
            numbers["событие"] += parts[-1] != "этап 2"
        if not answer.startswith("нет:"):
            bad += [f"такого события в коде мода нет: {a} ({kind} {thing})" for a in parts if a != "этап 2" and not exists(a, names)]
    bad += [f"нет ответа: {kind} {thing}" for kind, thing in lost]
    import fields
    try:
        if not fields.main(["check"]):
            bad.append("mod/src/main/resources/blackbox/fields.tsv устарел: python tools/fields.py")
    except SystemExit as e:
        bad.append(f"docs/fields.tsv: {e}")
    print("\n".join(bad) if bad else "охват полный: " + ", ".join(f"{k} {v}" for k, v in numbers.items()))
    return 1 if bad else 0


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    sys.exit(main(sys.argv[1:]))
