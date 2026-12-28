"""Переводит docs/fields.tsv в имена сборки для мода: python tools/fields.py [list]

В docs/fields.tsv ответ на каждое простое поле игрока, сущностей, мира и его свойств. Мод по нему решает, о чём промолчать:
  имя события   об изменении уже рассказывает событие
  ticks         есть в таблицах по тикам
  each_tick     меняется само каждый тик: пишется на TRACE
  watch         события нет, пишется field.change
  static        одно на всех, мод на него не смотрит
Третий столбец, если он есть, это ответ для всех, кроме своего игрока.
Итог: mod/src/main/resources/blackbox/fields.tsv, его читает mod/Fields. list печатает поля, на которые ответа нет.
"""
import re, sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
TABLE, OUT = ROOT / "docs" / "fields.tsv", ROOT / "mod" / "src" / "main" / "resources" / "blackbox" / "fields.tsv"
PLAIN = set("IFDZJSBC")


def mappings():
    found = sorted((Path.home() / ".gradle" / "caches" / "fabric-loom" / "b1.7.3").glob("*biny*/mappings.tiny"))
    if not found:
        sys.exit("нет таблицы имён biny, соберите мод один раз")
    return found[0]


def parents():
    """Класс -> предок, по исходникам из local/mcsrc главной папки."""
    sys.path.insert(0, str(ROOT / "tools"))
    from testgame import MAIN
    src, up = MAIN / "local" / "mcsrc" / "net" / "minecraft", {}
    for f in src.rglob("*.java"):
        m = re.search(r"\bclass (\w+)(?:<[^{]*?>)? extends (\w+)", f.read_text("utf-8", "replace"))
        if m and m[1] == f.stem:
            up[m[1]] = m[2]
    return up


def fields():
    """(класс, поле, имя в сборке) всех простых полей, за которыми следит мод."""
    up = parents()

    def watched(name):
        if name in ("World", "WorldProperties"):
            return True
        seen = set()
        while name in up and name not in seen:
            seen.add(name)
            name = up[name]
        return name == "Entity"

    rows, entities, inside = [], {}, None
    lines = mappings().read_text("utf-8").splitlines()
    for line in lines:
        c = line.split("\t")
        if c[0] == "c":
            entities["L" + c[1] + ";"] = watched(c[-1].split("/")[-1]) and not c[-1].endswith(("/World", "/WorldProperties"))
    for line in lines:
        c = line.split("\t")
        if c[0] == "c":
            name = c[-1].split("/")[-1]
            inside = name if watched(name) and not re.search(r"/client/|/server/", c[-1].replace("ClientPlayerEntity", "").replace("/client/entity", "")) else None
        elif inside and len(c) > 4 and c[1] == "f" and c[0] == "" and (c[2] in PLAIN or entities.get(c[2])):
            rows.append((inside, c[-1], c[3]))
    return rows


def answers():
    table = {}
    for line in TABLE.read_text("utf-8").splitlines() if TABLE.exists() else []:
        if line and not line.startswith("#"):
            name, *answer = line.split("\t")
            table[name] = "\t".join((answer + answer)[:2])
    return table


def main(args):
    all_fields, table = fields(), answers()
    names = {f"{c}.{f}": i for c, f, i in all_fields}
    lost = [n for n in names if n not in table]
    extra = [n for n in table if n not in names]
    if "list" in args:
        print("\n".join(lost))
        return
    if lost or extra:
        sys.exit("\n".join([f"нет ответа: {n}" for n in lost] + [f"нет такого поля: {n}" for n in extra]))
    text = "".join(f"{i}\t{n}\t{table[n]}\n" for n, i in sorted(names.items()))
    if "check" in args:
        return OUT.exists() and OUT.read_text("utf-8") == text
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(text, "utf-8", newline="\n")
    print(f"полей {len(names)}: " + ", ".join(f"{k} {v}" for k, v in sorted(count(table.values()).items())))


def count(values):
    n = {}
    for v in values:
        v = v.split("\t")[0]
        k = v if v in ("ticks", "each_tick", "watch", "static") else "события"
        n[k] = n.get(k, 0) + 1
    return n


if __name__ == "__main__":
    sys.stdout.reconfigure(encoding="utf-8")
    main(sys.argv[1:])
