"""Ищет в записи личное: python tools/leakcheck.py ФАЙЛ.bbx|ПАПКА слово [слово ...].

Папка blackbox проверяется целиком: живые куски, моменты, журналы. Сегменты распаковываются. Слово ищется и как текст,
и по буквам: набранное пишется по клавише на событие, поэтому из нажатий собирается строка, и ищутся любые 4 буквы подряд.
Короткое имя пиши с "=": =bob ищется целым словом, иначе найдётся в NVIDIA и inventory. Картинки так не проверяются.
"""
import io, re, struct, sys, zipfile, zlib
from pathlib import Path

TEXTS = re.compile(rb"[\x20-\x7e]{12,}")
TYPED = re.compile(r"^e\d+ t=\d+ \w+ +input +key .* key=(\S+) .*down=true", re.M)


def segment(d):
    start = 12 + struct.unpack(">i", d[8:12])[0]
    at, out = start, [d[:start]]
    while at + 12 <= len(d):
        raw, packed, crc = struct.unpack(">iii", d[at:at + 12])
        try:
            out.append(zlib.decompress(d[at + 12:at + 12 + packed]))
        except zlib.error:
            break  # игру убили на середине записи
        at += 12 + packed
    return b"".join(out)


def pieces(name, d):
    if name.endswith(".bbx"):
        z = zipfile.ZipFile(io.BytesIO(d))
        for n in z.namelist():
            yield from pieces(f"{name}/{n}", z.read(n))
    else:
        yield name, segment(d) if name.endswith(".bbs") and len(d) > 12 else d


def main(path, words):
    path, bad, seen = Path(path), 0, 0
    files = [f for f in sorted(path.rglob("*")) if f.is_file()] if path.is_dir() else [path]
    for f in files:
        try:
            data = f.read_bytes()
        except PermissionError:
            continue  # lock идущей игры
        for name, d in pieces(str(f.relative_to(path)) if path.is_dir() else f.name, data):
            seen += 1
            low = d.lower()
            typed = "".join(k for k in TYPED.findall(d.decode("utf-8", "replace")) if len(k) == 1).lower() if name.endswith(".log") else ""
            for w in map(str.lower, words):
                if w.startswith("="):
                    word = re.compile(rb"(?<![a-z0-9_])" + re.escape(w[1:].encode()) + rb"(?![a-z0-9_])")
                    texts = [low] if not name.endswith((".bbs", ".png", ".jpg", ".duckdb")) else [] if name.endswith((".png", ".jpg")) else TEXTS.findall(low)  # в числах сегмента буквы случайны
                    if any(word.search(t) for t in texts):
                        print("НАЙДЕНО словом", w[1:], "в", name)
                        bad = 1
                    continue
                if w.encode() in low or w.encode("utf-16-le") in low:
                    print("НАЙДЕНО", w, "в", name)
                    bad = 1
                if any(w[i:i + 4] in typed for i in range(max(1, len(w) - 3))):
                    print("НАЙДЕНО по буквам", w, "в", name)
                    bad = 1
    print(f"проверено кусков: {seen},", "есть личное" if bad else "чисто")
    return bad


sys.stdout.reconfigure(encoding="utf-8")
sys.exit(main(sys.argv[1], sys.argv[2:]))
