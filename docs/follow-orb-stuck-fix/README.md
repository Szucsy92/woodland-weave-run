# Follow mód: az orb beragadásának javítása

Dátum: 2026-11-29 · Érintett fájlok: `app/src/main/java/com/woodlandweave/run/sim/Simulation.kt`, `app/src/test/java/com/woodlandweave/run/SimulationTest.kt`
A változás diffje: [`follow-orb-stuck-fix.diff`](follow-orb-stuck-fix.diff) (`git apply`-jal alkalmazható a repo gyökerében).

## Tünet
Follow módban az orb időnként megállt egy törzsnél, a játékos utolérte (near-catch lencsehatás ismétlődve), és az orb nem indult tovább.

## Gyökérok
1. **Zárt szűkület.** A kikerülő kormányzás (`stepFollowOrb`) minden törzset külön kezelt, a két törzs közti rés járhatóságát nem vizsgálta. Ha két törzs clearance-ellipszise (`collisionRadii + FOLLOW_CLEAR`) átfedte egymást, az orb beleszaladt a résbe, és az ellipszisek metszéspontjában (cusp) ragadt: onnan minden irány valamelyik ellipszisen belülre vezet.
2. **Hatástalan kitörés.** A `wedge` ellenőrzés (0,5 mp-enként) `orbDart`-tal, lassú `foSnap` forgatással próbált kitörni, de `keepOrbOutOfTrunksOnce` minden lépésben visszaírta az irányt (`foh += … * 0,6`). Az orb pozíciója ezért percekig nem változott, a wedge pedig 0,5 mp-enként újra és újra tüzelt.

## Változtatás
- Új konstansok: `FOLLOW_PINCH_SLACK = 0.8`, `FOLLOW_PINNED = 0.15`, `FOLLOW_OBS_MAX = 96`.
- A kormányzás a pályafolyosóban lévő törzseken kívül **pinch-falakat** is kezel: két törzs, amelyek között nincs járható rés, egy közös körként (középpont a két törzs között, sugár d/2 + max(r)) számít akadálynak. Ha az orb már a körön belül van, a falat kihagyja.
- Új `orbFreeRun` + `orbEscape`: 72 irányból a valós szabad futás (a kemény ellipszishez mérve) alapján választ kitörési irányt. Ha az orb gyakorlatilag áll (`moved < FOLLOW_PINNED * expected`), az irányt azonnal beállítja. A `wedge` és a `loop` ezt használja, az `orbDart` csak a near-catch-nél maradt.
- Új tesztek: `followOrbLeavesTheCuspBetweenTwoTrunks`, `followOrbGoesRoundAClosedGap`.

## Mérés
A Kotlin-fordító nem volt elérhető, ezért a Follow-logika hű Python-portján (`sim/port.py` = eredeti, `sim/port2.py` = javított) mértem. A port hash-e egyezik a repo teszt-konstansaival. 75 mp-es futások, 30 seed/nehézség, az orb nyomvonalát követő szimulált futóval (`POLICY=trail`):

| Nehézség | Beragadási esemény | Állóidő |
|---|---|---|
| EASY | 656 → 0 | 350 s → 2,4 s |
| NORMAL | 533 → 1 | 288 s → 4,6 s |
| HARD | 453 → 3 | 243 s → 4,8 s |

A pinch-fal küszöbét kalibráltam: `SLACK=1,3` esetén az orb telítetten kanyarodott az idő 4,0%-ában (eredeti 1,1%), `0,8` esetén 1,9%-ban, így a beragadás szinte teljesen megszűnt, a pálya mégis alig lett kanyarosabb.

## Ismert korlátok
- Ritka (HARD-on kb. 5 futásból 1) 0,5–0,9 mp-es megtorpanás marad, mielőtt az orb kitör.
- A korábban beragadó orb "segítette" a játékost. Most az orb halad, ezért HARD-on a maximális tempónál (kb. 45 mp után) nehezebb tartani. Hangolható: `FOLLOW_PINCH_SLACK`, `FOLLOW_TURN_RATE`.
- A Kotlin-tesztek lokálisan nem futottak le a javítás készítésekor: futtasd a `./gradlew testDebugUnitTest`-et.

## Reprodukálás (`sim/`)
```
cd docs/follow-orb-stuck-fix/sim
PORT=port  POLICY=trail python3 bench.py 30   # eredeti
PORT=port2 POLICY=trail python3 bench.py 30   # javított
PORT=port2 python3 scen.py                    # a két célzott forgatókönyv
```

> Megjegyzés (v11): az itt leírt `orbFreeRun` / `orbEscape` és a pinch-falak azóta kikerültek a kódból; a kitörést az `orbPlanEscape` (rácsos Dijkstra) és a `followEscapePath` végzi. A tesztek közül a `FollowBehaviorTest` az aktuális. Lásd: `docs/follow-orb-motion-model/README.md`.
