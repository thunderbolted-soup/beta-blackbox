# Вопросы на SQL

Сначала готовые команды: `explain`, `why`, `story`, `state` отвечают быстрее и короче. SQL нужен, когда вопрос свой.

```bash
bash tools/bbx sql last "SELECT tick, fall FROM player_ticks WHERE fall > 3"
bash tools/bbx sql last            # какие есть таблицы и сколько в них строк
bash tools/bbx sql last - < q.sql  # длинный запрос из файла
bash tools/bbx sql live "..."      # игра, которая идёт сейчас: данные до последней секунды
```

Язык: [SQL от DuckDB](https://duckdb.org/docs/current/sql/introduction). `--json` даёт по объекту на строку.

## Таблицы

Точный список столбцов печатает `bbx sql ФАЙЛ`. Новые потиковые таблицы появляются там сами, раньше, чем здесь.

**`player_ticks`**: свой игрок в конце каждого тика. Тиков 20 в секунду.

| Столбец | Что |
| --- | --- |
| `tick`, `frame` | тик и кадр, внутри которого он прошёл |
| `x` `y` `z`, `feetY` | место, в блоках. `y` это глаза, высоту пола сравнивать с `feetY` |
| `vx` `vy` `vz` | скорость, блоков за тик. Стоя на земле `vy` = −0.0784, это норма |
| `askX` `askY` `askZ` | какой сдвиг игра запросила; что вышло, видно по разнице `x` соседних тиков |
| `fall` | высота падения. После урона уже 0: смотреть предыдущий тик |
| `hp`, `air`, `fire` | здоровье в половинках сердца, запас воздуха (полный 300) и горение в тиках (меньше нуля: не горит) |
| `ground` `wet` `ladder` `hitWall` `riding` | на земле, в воде, на лестнице, упёрся, едет |
| `forward` `sideways` `jump` `sneak`, `yaw` `pitch` | чего хочет игрок и куда смотрит |
| `slot`, `item`, `dimension` | ячейка в руке, номер предмета, мир (−1 это Незер) |

**`entity_ticks`**: все остальные сущности не дальше 320 блоков. С обычным уровнем категории `entity` они на диске за всё время записи.
- Строка есть, только когда что-то изменилось. **Нет строки: всё как в предыдущей.** Последняя строка с `gone`: умерла, исчезла или осталась далеко. Состояние на тик T это последняя строка не позже T, если в ней нет `gone`. Проще: `bbx state ФАЙЛ --tick T`.
- `look` чем она отличается от других такого же вида: `item=minecraft:coal:1*5`, `block=minecraft:gravel`, `colour=14 sheared`, `size=4`, `saddled`, `sitting tame owner=player`, `cart=chest cargo=3:minecraft:coal:1*5`, `art=Kebab facing=3 on=x,y,z`, `stuck`, `by=player#0` чья стрела. `data17=0` это поле мода.
- `body` куда повёрнуто тело, `swing` взмах от 0 до 1, `hurt` красный от удара, у лодки и вагонетки качание, `death` сколько тиков падает мёртвым, `fuse` ТНТ и крипер, `born` на каком тике предмету было 0, `vehicle` номер того, на ком едет, или −1.
- В записях старше формата 6 нет `look`, `gone` и остального из этого, зато есть строка раз в секунду.
- `who` как в событиях, `id` номер. `x` `y` `z` точные, `vx` `vy` `vz` округлены до `float`. `y` у мобов это ноги, у предметов, стрел и ТНТ выше.
- `hp` не бывает меньше 0, −1 значит, что здоровья нет вовсе. `fire`, `fall`, `yaw`, `pitch`, `ground`, `wet`, `riding` как у игрока.
- Первые строки записи могут иметь тик раньше её начала: тогда сущность в последний раз и менялась.

**`player_looks`**: чем игрок отличается на вид: `look` с `hand`, `head`, `chest`, `legs`, `feet`, `sleeping`, и те же `body`, `swing`, `hurt`, `death`, `vehicle`. Строка, когда что-то изменилось.

**`frames`**: каждый кадр. `tick` последний посчитанный к этому кадру, `ticks` сколько тиков прошло за кадр, `nanos` время, `partial` доля тика, `active` окно в фокусе, `screen` открытый экран или `none`.

**`drawn_frames`**: чем был занят отрисовщик. Строка только у кадра, который отличается от прежнего: на кадр F смотри последнюю с `frame <= F`. Участок здесь это куб 16×16×16.
- `sections` нарисовано, `visible` в поле зрения, `loaded` всего. `waiting` ждут перестройки, `building` строятся в других потоках, `built` готовы в этом кадре. `drawCalls` вызовов рисования. Это числа Halite, без него нули.
- `entities` нарисовано сущностей, `entitiesInAll` есть в мире, `blockEntities` сундуков и табличек.

**`block_changes`**: каждый блок, который изменился: `tick`, `x` `y` `z`, `was`, `now`, `how`, `event`.
- `was` и `now` это `stone`, `wool:14`, `air`; после двоеточия метаданные. `was` пуст: участок ещё не был записан.
- `how` каким образом, `event` номер из `events`. Что бывает: [EVENTS.md](EVENTS.md). Одно место удобнее спросить так: `bbx block ФАЙЛ --at x,y,z`.
- Нет строк об этом месте: не менялось или участок не записан, скажет `chunk_rows`.

**`block_contents`**: что лежит в сундуке, печи, раздатчике, на табличке, в проигрывателе, рассаднике, нотном блоке и в блоке, который двигает поршень. Строка, когда изменилось; `gone`: этого больше нет.
- `holds` по ячейкам: `0:minecraft:sand*3,1:minecraft:coal:1*1`. `nbt` всё, что игра сохранила бы в файл мира.
- `clocks`: `BurnTime=1599-1 CookTime=2+1` значит, что на этом тике 1599 и дальше на 1 меньше за тик, пока нет новой строки.
- Одно место: `bbx block ФАЙЛ --at x,y,z --tick T`, там уже посчитано на тик T.

**`chunk_rows`**: `tick`, `x` `z` участка (блок делить на 16), `what`: `base`, `new`, `decorated`, `silent`, `forgotten`.

**`sky_ticks`**: час и погода. Строка, когда пошло не так, как обещала прошлая: на тике T время равно `time + step * (T - tick)`. Проще: `bbx state ФАЙЛ --tick T`.
- `time` время мира, 24000 в сутках, 0 это шесть утра. `step` 1 идёт, 0 стоит.
- `rain`, `thunder` от 0 до 1. На экране гроза это `thunder * rain`: в ясную погоду `thunder` бывает 1.
- `darkness` на сколько небо светит слабее: 0 днём, 11 ночью. `flash` сколько тиков ещё светит молния. `difficulty` 0 мирная.

**`light_rows`**: `tick`, `x` `z` участка, `parts`, `writers`: когда нашли, что свет участка другой, и кто его писал. Сам свет в таблицу не ложится, одно место скажет `bbx block ФАЙЛ --at x,y,z --tick T`. Изменилось не позже этого тика и не раньше, чем за секунду до него; у `unseen` за круг сверки, до минуты.

**`events`**: `id`, `tick`, `frame`, `level`, `category`, `name`, `who`, `fields`, `text`. Что бывает: [EVENTS.md](EVENTS.md).
- Подробности лежат в `fields`: `fields->>'cause'` даёт текст, `(fields->>'hp')::INT` число, `(fields->>'dealt')::DOUBLE` дробное без потерь. Такого поля у события нет: `NULL`. Значение `none`: игра назвала «никого».
- `level <= 'INFO'::LEVEL` это `ERROR`, `WARN` и `INFO`. Без `::LEVEL` DuckDB молча сравнит как текст, и `DEBUG` окажется «меньше» `INFO`.
- `text` та же строка, что в `events.log`.

**`links`**: почему. `effect` случилось из-за `cause`, оба номера из `events.id`. `kind`: `call`, `later`, `state`, `input`, все точные. У `state` в `field` прочитанное поле. Причины нет в `events`: она старше записи или не прошла по уровню, скажет `bbx why`. `cause` пуст (`NULL`): причина была, но её уровень выключен.

**`meta`**: `key`, `value`. Паспорт (`passport.mods.halite`), повод (`reason`), какие уровни писались (`levels.disk`, `levels.memory`), повреждения (`problems.0`).

## Ловушки

- Имя столбца в двойных кавычках, текст в одинарных: `who = 'zombie#812'`. Свой игрок: `who LIKE 'player%'`, номер у него разный.
- `fall`, `yaw`, `pitch` это `FLOAT`, как в игре. С дробью сравнивать на «больше», а не на «равно».
- Пропущенные тики это отсутствующие строки. `lag` перескочит через дыру: проверь `tick - lag(tick) = 1`.
- Листаешь страницами: поставь `ORDER BY`, иначе порядок может смениться.
- В `text` и `fields` имена методов видны как `method_1234`, на экран выходят уже переведёнными. Искать надо по номеру.
- Долгое демо целиком в SQL не влезает: `bbx sql ФАЙЛ "..." --from T --to T`. Остальные команды берут только своё сами.
- Момент без папки `*.chunks` рядом почти пуст, `bbx check` это скажет. Отдать кому-то: `bbx export ФАЙЛ --to НОВЫЙ.bbx`. Демо целые всегда.
- Русские буквы в самом запросе Windows портит. Нужны они: `bbx sql ФАЙЛ - < файл.sql`.
- Запрос дольше 60 секунд останавливается.
- Пустой ответ говорит, что из двух: в таблице ничего нет или ничего не подошло.
- Запрос видит только свою запись. Файлы, сеть и изменения закрыты.

## Примеры

Каждый запрос отсюда выполняет тест, поэтому они работают.

Высота падения росла, пока игрок на земле:

```sql
SELECT tick, before, fall, feetY
FROM (SELECT *, lag(fall) OVER w AS before, tick - lag(tick) OVER w AS step FROM player_ticks WINDOW w AS (ORDER BY tick))
WHERE ground AND fall > before AND step = 1
ORDER BY tick
```

Весь урон игрока и высота падения на тик раньше:

```sql
SELECT e.id, e.tick, fields->>'cause' AS cause, fields->>'by' AS by, (fields->>'dealt')::INT AS dealt, p.fall AS fall_before
FROM events e LEFT JOIN player_ticks p ON p.tick = e.tick - 1
WHERE category = 'damage' AND name = 'hit' AND who LIKE 'player%'
ORDER BY e.id
```

Здоровье упало, а события урона нет:

```sql
SELECT tick, before, hp
FROM (SELECT tick, hp, lag(hp) OVER (ORDER BY tick) AS before FROM player_ticks)
WHERE hp < before AND tick NOT IN (SELECT tick FROM events WHERE category = 'damage' AND who LIKE 'player%')
```

Вбок сдвинулся дальше, чем просили:

```sql
SELECT tick, moved, asked
FROM (SELECT tick, riding, sqrt((x - lag(x) OVER w) ** 2 + (z - lag(z) OVER w) ** 2) AS moved, sqrt(askX ** 2 + askZ ** 2) AS asked
      FROM player_ticks WINDOW w AS (ORDER BY tick))
WHERE moved > asked + 0.01 AND NOT riding
ORDER BY moved - asked DESC
```

Кто был рядом с игроком в миг последнего урона:

```sql
WITH hit AS (SELECT max(tick) AS t FROM events WHERE category = 'damage' AND name = 'hit' AND who LIKE 'player%'),
     last AS (SELECT DISTINCT ON (id) * FROM entity_ticks, hit WHERE tick <= t ORDER BY id, tick DESC)
SELECT last.who, last.hp, round(sqrt((last.x - p.x) ** 2 + (last.y - p.feetY) ** 2 + (last.z - p.z) ** 2), 2) AS dist
FROM last JOIN player_ticks p ON p.tick = last.t WHERE NOT last.gone ORDER BY dist LIMIT 10
```

Какие пути мобы искали дольше всего:

```sql
SELECT tick, who, name, (fields->>'us')::INT AS us, (fields->>'visited')::INT AS visited, fields->>'target' AS target
FROM events WHERE category = 'ai' AND name IN ('path.found', 'path.partial', 'path.none') ORDER BY us DESC LIMIT 20
```

Все причины события, до самых ранних (вместо подзапроса подставь номер):

```sql
WITH RECURSIVE back AS (
  SELECT max(id) AS id, 0 AS depth FROM events WHERE category = 'damage' AND name = 'hit'
  UNION
  SELECT l.cause, depth + 1 FROM back JOIN links l ON l.effect = back.id WHERE depth < 30)
SELECT depth, back.id, coalesce(text, 'older than the recording') AS text
FROM back LEFT JOIN events USING (id) ORDER BY depth, back.id
```

Что чаще всего случалось, по секундам записи:

```sql
SELECT tick // 20 AS second, category, name, count(*) AS n
FROM events GROUP BY ALL ORDER BY n DESC LIMIT 20
```

Какие поля бывают у события:

```sql
SELECT category, name, key, count(*) AS n
FROM events, unnest(json_keys(fields)) AS k(key)
GROUP BY ALL ORDER BY category, name, n DESC
```

Долгие кадры и что было на их тике:

```sql
SELECT f.frame, f.tick, round(ms, 1) AS ms, ticks, screen, string_agg(DISTINCT e.name, ' ') AS events
FROM (SELECT *, (nanos - lag(nanos) OVER (ORDER BY frame)) / 1e6 AS ms FROM frames) f LEFT JOIN events e ON e.tick = f.tick
WHERE ms > 50 GROUP BY ALL ORDER BY ms DESC LIMIT 20
```

Какие нажатия игра отбросила и почему (`DEBUG`, поэтому только в моменте):

```sql
SELECT e.tick, e.fields->>'why' AS why, p.fields->>'key' AS key, p.fields->>'button' AS button
FROM events e JOIN links l ON l.effect = e.id JOIN events p ON p.id = l.cause
WHERE e.category = 'input' AND e.name = 'dropped' AND (p.fields->>'down')::BOOLEAN
ORDER BY e.id
```

Куда делся предмет: каждый перенос, подбор и бросок (имена предметов игровые, алмаз это `emerald`):

```sql
SELECT tick, name, fields->>'item' AS item, fields->>'from' AS "from", fields->>'to' AS "to", fields->>'how' AS how
FROM events WHERE category = 'interact' AND name IN ('move', 'pickup', 'drop', 'tool_broke')
ORDER BY id
```

Что изменилось в мире из-за действий игрока, в том числе потом (вода, поршни, песок):

```sql
SELECT e.id, e.name, e.who, how, was, now, count(*) AS n, min(b.tick) AS "first", max(b.tick) AS "last"
FROM block_changes b JOIN events e ON e.id = b.event
WHERE e.category = 'interact' GROUP BY ALL ORDER BY "first", n DESC LIMIT 40
```

Какие звуки не были слышны и почему:

```sql
SELECT fields->>'name' AS sound, fields->>'why' AS why, count(*) AS n, round(min((fields->>'dist')::DOUBLE), 1) AS nearest
FROM events WHERE category = 'sound' AND name = 'play' AND fields->>'heard' = 'false'
GROUP BY ALL ORDER BY n DESC LIMIT 20
```

Каких тиков в записи не хватает:

```sql
SELECT before + 1 AS first_lost, tick - 1 AS last_lost
FROM (SELECT tick, lag(tick) OVER (ORDER BY tick) AS before FROM player_ticks)
WHERE tick - before > 1
```

Какой мод какой версии:

```sql
SELECT replace(key, 'passport.mods.', '') AS mod, value FROM meta WHERE key LIKE 'passport.mods.%' ORDER BY mod
```
