# Teljesítmény gyenge készüléken

A kinézet és a hang változatlan; csak az fut le, ami látszik, és a terhelés-szabályzó gyorsabban reagál.

## 8.9.0: a kép az utolsó képekből áll össze (`gl/Weaver.kt`, `gl/PostFx.kt`)

A jelenet továbbra is kicsiben készül, képpontonként egy mintával, de a pontjai képről képre egy kicsit máshová esnek. Két menet rakja össze:

1. **Honnan jött** (`Shaders.wayFs`, a jelenet méretében): minden pontra megmondja, hol volt az előző képen (a mélységből, a kamera mozgásából, a fáknál a szélből is), látszott-e ott egyáltalán, és milyen színek vannak körülötte.
2. **Összerakás** (`Shaders.WEAVE_FS`, a felület méretében): az eddigi képet odébb viszi, a körülötte lévő színek közé szorítja (ettől nem húz csíkot), és ráteszi az új pontokat. Ahol minden egyforma (ég, levegő, árnyék), rögtön kilép.

Ami nem ott van, ahol a mélység mondja (szikra, hó, fénykoszorú, üvegcső), azt a jelenet alfája jelöli (`Stray`): ott csak a friss kép látszik. A saját orb helyét külön tudja.

**Minőség** 832 x 384 pontos jelenetből, 1664 x 768-ra, egy sokszorosan mintavételezett képhez mérve (SSIM, nagyobb a jobb): állva 0,80 -> 0,93; futás közben 0,83 / 0,83 / 0,79 -> 0,85 / 0,86 / 0,83; pályán ugyanannyi, mint volt.

**Költség.** A felskálázás helyére két menet jött, cserébe a jelenet egy mintás, és a középkategóriás telefon felülete 2 helyett 1,5 képpont/dp (`Phone.MODEST_DENSITY`): a képernyőn mérve ez a 8.8.1 képével egyenértékű, 44 %-kal kevesebb pontból. Telefonon még nincs megmérve: a napló `UP` sora mutatja meg, mennyi az összerakás.

**Mélységélesség** minden fokon: négy nézés, képről képre elforgatva, abban a menetben, amely úgyis lefut. A pályákon nincs, ahogy eddig sem.

**A 60 feladása.** Egy A35 (Mali-G68) a létra alján 31 874 képet vitt 0,6 % késővel, aztán egy nehezebb helyen tíz másodperc után 30-ra váltott, és ott is maradt. Most, ha a legalsó fok már 3000 képen át bírta (4 % késő alatt), összesen 40 másodpercnyi baj kell a feladáshoz, és ebből a jó szakaszok levonódnak. A létra alján van egy új fok is (0,5 képpont/dp).

## 8.8.1: az A34 feljön a létra aljáról (`gl/AutoTune.kt`), és nincsenek pöttyös fák

**Mit mutatott a naplója (Galaxy A34, Mali-G68 MC4, 8.8.0):** 60,0 kép másodpercenként, 0,00-0,18 % késéssel, de a létra legalján: a jelenet 499 x 230 képpont (a kijelző képpontjainak huszonketted része), élsimítás nélkül, a legkevesebb növénnyel. Tehát volt tartaléka, csak a játék nem használta ki.

**Miért maradt ott:**
- Az első indulás a film mögött méri ki a telefont, és a világ betöltését is beleszámolta: a betöltés akadásai egyenesen a létra aljára tolták.
- Egyetlen fokért 45 s tiszta futást kért, és csak két futás között próbálhatott. Rövid futásokkal, bekapcsolt naplóval ez fokonként több játékot jelentett.

**Most:**

| Mi | Eddig | Most |
|---|---|---|
| Betöltés a film mögött | beleszámított | nem számít: a mérés akkor kezdődik, amikor minden megvan |
| Az első perc, amíg a telefon a kódot fordítja (frissítés után) | beleszámított | ha maga a szál volt lassú, az nem a kép hibája |
| Jobb fok próbája | a következő futásban, a játékos szeme előtt | az eredmény vagy a szünet panelje mögött: ott a kép áll, amíg eldől (fokonként kb. 1,3 s). Induláskor a film mögött is, de csak egy |
| Mit próbál | mindig a következőt | a még nem próbáltak közepét, így 11 fokból 3-4 próba elég. Ami nem ment, azt megjegyzi, és csak ritkán kérdezi újra |
| Meddig vár | 45 s tiszta futás fokonként | 12 s, ha a fok ellen semmi sem szól; 45 s és egyre több, ha egyszer már nem ment |
| Mivel megy tovább | azzal, ami épp ment | két fokkal olcsóbbal, mint a legjobb, ami állva ment: futás közben több a munka |

A korábban mért értékek elavultak, a telefon egyszer újra méri magát (`perf881`); amelyik a teljes képet bírta, annál nem változik semmi.

Kitalált telefonokon (40 s-os futások, 7 s-os szünetek, a teljes kép 18-75 ms; `AutoTuneTest`): mindegyik három percen belül azon a fokon van, amelyet bír, vagy eggyel mellette; a játékos által látott késő képek aránya az első öt percben 0,3-1,4 % (egy határesetnél 2,7 %), utána 0,2-1,3 %. A létra aljáról az első futás után feljön.

**Ugyanannyi munkából szebb kép az alsóbb fokokon:**
- **Nincs több pöttyös fa.** Eddig a távolság döntött: aki megállt, a 2,5 m-es sávban álló fákat, páfrányokat és a távoli növényeket félig pöttyökből látta, kis képen durván. Most mindegyik magától, egy pillanat alatt (0,2-0,35 s) megy át. Kevesebb fa rajzolódik kétszer.
- **Dúsabb aljnövényzet, mozgó lombok:** a 2-4. szinten a növények 100/90/80 %-a látszik (volt 80/60/60), 32/30/28 m-ig (volt 28/25/25), és a szél a 3. szintig mozgatja a fákat (eddig csak a legszebben).
- **Az orb belseje nem szemcsés** kis képen: 12 lépés 6 helyett, és alig takar valamit a képből.

Szoftveresen mérve (öreg erdő, dűnék; két futás legjobbja): az 5. fok 467/484 -> 460/456 ms, a 7. 384/357 -> 383/357 ms, a 9. 283/263 -> 302/283 ms. Telefonon nem mértem: a naplóban a `fokok` sor mutatja meg, melyik fok mennyi időt kér (docs/run-log.md).

## 8.8.0: a távoli fák egy-egy kép, és semmi sem telik fel menet közben (`gl/TreeCards.kt`, `gl/Dress.kt`)

**Miért ugrott a lomb:** 8.7.0-ig a távolabbi fa egy durvább alak volt kevés, nagy lombkártyával, közelebb érve egyszerre jött meg a többi. Ráadásul a kép lapjainak a felét ezek a távoli fák adták.

**Most:** a telefon induláskor egyszer lefesti a kész fát (minden ágával, gyökerével), és a távoli fa ez a kép, tíz lapon. Csak a színe, a domborulata és az árnyékoltsága van lefestve, a fényt ott kapja meg, ahol áll. Amikor közelebb ér az ember, a valódi fa pont azzal az oldalával kerül a helyére, amelyet a kép mutatott. Ugyanez a páfrányokkal.

| Lapok egy képen (öreg erdő, dűnék, kanyon) | 8.7.0 | 8.8.0 |
|---|---|---|
| Life-like, legszebb fokozat | 114 789, 95 854, 84 779 | 68 220, 57 754, 50 457 |
| Life-like, középső (6.) | 90 865, 90 661, 75 222 | 62 473, 56 503, 46 435 |
| Life-like, legolcsóbb (11.) | 75 606, 75 672, 60 371 | 49 573, 46 193, 36 580 |
| Sima, középső (öreg erdő, dűnék) | 76 669, 91 425 | 46 323, 50 135 |

| Egy kép ideje szoftveres megjelenítővel, ms (öreg erdő, dűnék) | 8.7.0 | 8.8.0 |
|---|---|---|
| Life-like, legszebb | 1077, 904 | 925, 841 |
| Life-like, középső | 445, 397 | 398, 382 |
| Karácsony, legszebb | 1139, 929 | 996, 890 |
| Karácsony, középső | 486, 429 | 383, 400 |
| Sima, legszebb | 823, 818 | 750, 789 |
| Sima, középső | 370, 383 | 357, 373 |

(Több futás legjobbja, felváltva mérve; a gép zaja 5 % körüli. Itt szinte csak a képpontok számítanak, telefonon a lapok is.)

| Mi még | Eddig | Most |
|---|---|---|
| Egy kinézet betöltése (képek, talajok, lombok) | egyszerre, a rajzoló szálon | másik szálon csomagolódik ki, képkockánként egy kis része megy fel; a kinézet váltása lágyan úszik át |
| Ferdén látott talaj, kéreg (anizotróp szűrés) | 16 minta | 4 (közepes GPU-n 2); a képen legfeljebb 8 szint az eltérés a 255-ből, a talaj munkája egyötöddel kevesebb |
| Képek közepes GPU-n | teljes méret | fele méret: negyed annyi memória, a kisebb jelenetben nem látszik |
| Páfrány 12 m-en (gyenge telefonon 7,5 m-en) túl | 72 lap | 2 |
| Karácsonyi égők fénye a talajon | színes foltok a hó fölött, égőnként egy | egy 64 x 64-es fénytérkép, akárhány égő van |
| Vésett kövek fénye | a két legközelebbi | a három legközelebbi: szoftveresen nem mérhető különbség (852/771 és 827/835 ms, 670/666 és 755/664 ms) |

A számok a játék saját rajzolásából, szoftveres megjelenítővel készültek; telefonon nem mértem. A lapok számának csökkenése telefonon többet érhet, mint itt.

## 8.7.0: fényképezett talajok és hó (`docs/real-look.md`)

Ugyanannyi textúrát olvas, mint a rajzolt talajokkal, ezért a sebesség a 8.6.0-éval egyezik (szoftveresen mérve: 1031 és 1055 ms az erdőben, 903 és 868 ms a Gorge-ban). A hónak lett saját képe, az ott 2-8 %-kal több munka. A talajok a memóriából 45 MB-ot kérnek a korábbi 10 helyett. Betöltésnél képkockánként ugyanannyi adat megy fel, mint eddig, csak tovább tart. Telefonon nem mértem.

## 8.6.0: élethű növényzet (`docs/real-look.md`)

Szoftveres mérés, 1664 x 768-as felület, ugyanaz a két hely, a teljes kép ideje:

| Fokozat | Régi kinézet | Élethű |
|---|---|---|
| legszebb (1248 x 576, lite 0) | 684 és 775 ms | 1037 és 1018 ms |
| közepes (832 x 384, lite 2) | 360 és 334 ms | 521 és 496 ms |

A többlet nagyobb része a lombkártyák rajzolása. A megvilágításuk a kártyák sarkain számolódik (`Shaders.CUT_VS`), képpontonként egy textúra és egy szorzás marad: képpontonkénti fénnyel ugyanez 500 ms volt 300 helyett. Telefonon nem mértem.

Gyengébb fokozaton: az aljnövényzet 28, 22, 17, 13 m-ig látszik és 100, 60, 40 %-a van meg; a részletes lomb a ködig vezető út 80, 70, 55, 42, 32 %-áig tart, azon túl kevés, nagy kártya. Ha a telefonnak sok, a beállító a kép méretéből vesz el, ahogy eddig; a teljes visszakapcsolás: Settings > Graphics > Life-like nature.

## 8.5.0: élesebb kép, kevesebb munkából

Kiindulás: a 8.4.0 (1047) két naplója, Galaxy S26 (Xclipse 960) és Galaxy A34 (Mali-G68 MC4).

**Mit mutatott az A34:** 30 fps, a jelenet 585 x 270 képpont, élsimítás nélkül, és így is 20-25 ms egy kép. Ebből 10-12 ms az összeállítás (`FINAL`), amely mindig a teljes 2340 x 1080-as felületen futott: a felbontás levétele ezen nem segített, csak a képet rontotta.

| Mi | Eddig | Most |
|---|---|---|
| Effektek, színek, tónus | a kijelző minden képpontjára | a jelenet méretében (`Q_GRADE`, RGBA8, az alfában a világosság) |
| Nagyítás a kijelzőre | négy pont átlaga: puha, lépcsős | az él mentén, 12 pont világosságából, enyhe élesítéssel (`Shaders.enlarge`); ahol a négy szomszéd egyforma (a kép 50-75 %-a), marad az átlag |
| Fénysugarak | menetelés, átlagolás, összemosás, ráfektetés: 4 menet | könnyített telefonon 2: az átlagolás és az összemosás egy menet, a ráfektetés az összeállításé. A mélység 2 bájt (volt 8), a súly `exp(log)` helyett szorzás |
| Bloom | 5 szint | 460 képpontnál alacsonyabb jelenetnél 4 (két menettel kevesebb, ugyanakkora fényudvar) |
| Élsimítás nélkül (lite 4) | külön célba, aztán másolás | egyenesen a textúrába |
| A szünet gomb üvege | képenként az egész kép összes kicsinyített mása | minden negyedik képnél |
| Rajzfelület közepes GPU-n (`Phone.modest`) | a kijelzőé (legfeljebb 3 képpont/dp) | 2 képpont/dp, a többit a kijelző nagyítja |

**A beállító (`AutoTune`):**
- Az élsimítás megy el utoljára: a nagyítás a puha élből vonalat tud húzni, a lépcsőből nem.
- 30 fps-ről 40 s tiszta futás után próbálja a 60-at, még a szebb kép előtt. Eddig előbb a teljes létrát meg kellett másznia 30-on.
- Közepes GPU-n az első indulás a létra közepén kezd (1,0 képpont/dp, lite 2).
- A költségmérés alatt a teljes képes szakaszok számítanak. Eddig bekapcsolt naplóval az idő 70 %-ában állt a beállító, ezért alig tudott visszalépni.
- Az erdő és a pályák külön emlékeznek. A korábban mért értékek elavultak, a telefon egyszer újra méri magát (`perf85`).

**Ellenőrizve:** ugyanaz a jelenet régi és új lánccal (nappal, éjjel, elmosás, ütés, boost, lencse, pára, üvegpanelek, áttűnés): 10 x 10-es átlagban 0,1-0,6 szint eltérés a 255-ből, különbség csak az éleken. A `textureGather`-es (ES 3.1) és a nélküle futó nagyítás bitre ugyanaz. Telefonon nem mértem: a napló a nagyítást külön sorban írja (`felnagyítás a kijelzőre`).

## 6.2.0: a játék magától áll be a telefonra (`gl/AutoTune.kt`)

- **Mit figyel:** időben érkeznek-e a képek. Rövid ablak (0,8 s): legalább a negyede késik. Hosszú ablak (5 s, kétszer): 6% felett késik. Egy-egy magányos akadás nem számít.
- **Létra:** 12 fok, felbontás (1,5 -> 0,6 képpont/dp) és `pp.lite` (0 -> 4) együtt, mindig olcsóbb. Annyi fokot lép, amennyivel késik.
- **60 / 30:** ha a létra alján sem megy a 60, egyenletes 30, és ahhoz a legjobb kép, amire idő van.
- **Visszaadás:** csak két futás között, 45 s tiszta futás után, egy próba egyszerre. Ha nem válik be (40 s-on, vagy utólag 600 s-on belül), vissza, és a következő próba négyszer annyit vár.
- **Ha a könnyítés nem segít** (nem a kép a lassú): a kép visszakapja a minőségét; ha 12%-nál több késik, egyenletes 30.
- **Mentve** a telefonon (`perf`: at60, at30, held30, wait, waitRate); az első indítás a menüben méri ki.

Szimulált telefonokon, 40 perc, a késő képek aránya a 6. perctől (`AutoTuneTest`): 18 ms-os telefon régen kb. 10%, most 0,4%; 35 ms: 16% -> 0,2% (a régi 66-szor állított ide-oda); 90 ms: 14% -> 0,9%.

**Ugyanaz a kép, kevesebb munka:** a 2x mintázott jelenet és mélysége a feloldás után nem íródik ki a memóriába (`glInvalidateFramebuffer`; képpontonként 16 bájt, 1,5-es sűrűségnél kb. 13 MB képenként), a teljes képet festő menetek törléssel kezdenek (nem olvassák be a régit); a távoli ligetek és a talajdarabok közelről távolra; a teljes ligetek `discard` nélkül. Szoftveresen mérve a pályákon 0-3% (a memória-forgalom ott nem látszik), telefonon nem mértem.

## 6.0.2: a kijelző váltakozó üteme, és két fölösleges talajtöltés

A 6.0.1 első naplójából (Galaxy S26, hét futás):

- **Ugrásszerű gyorsulás.** Az Android érintésre 120 Hz-re kapcsol, pár másodperc múlva vissza 60-ra, hiába kér a játék 60-at. A játék minden képernyőütemre rajzolt, így a futás hol 120, hol 60 kép volt másodpercenként; 60-ról 120-ra váltáskor pedig a lépésközt egyenletesítő kód (`FramePace`) kb. 25 képen át a régi, kétszer akkora lépéssel ment tovább: negyed másodpercig kétszeres sebesség, 0,23 s előreugrás. Most a játék a képernyő ütemét hallgatja (`Choreographer`, `gl/Beat.kt`), és egyenletes 60-at rajzol: 60 Hz-en minden, 120 Hz-en minden második ütemre. A lépés a két ütem közti pontos idő.
- **120 fps kapcsoló** (Graphics, alapból ki): aki a simább képet kéri, állandó 120-at kap; ha a telefon nem bírja (tízből egynél több késik), a futás hátralévő része egyenletes 60.
- **Rajt az eredménytábláról:** a következő kezdőhely talaja ugyanabban a képkockában felülírta a mostaniét, ezért a rajt 25–35 ms-ot várt rá (`Footing.start`).
- **Verseny után az erdős fülre váltva** a háttérben futó visszajátszás nem állt le: a talaj minden képkockában kétszer épült újra (a naplóban 408-szor, 115 MB).

## 6.0.1: ami még kimaradt

- **A tájak talajtextúrái:** egy új tájra érve a játék futás közben, a rajzoló szálon csomagolta ki a JPEG-et (512 × 512, kibontva 1 MB), és egyetlen képkockában küldte fel. Most induláskor, külön szálon csomagolódik ki mind a nyolc, a menüben megy fel, futás közben képkockánként legfeljebb 64 kB (`StagedPicture`, `CourseRenderer.soilsAhead`).
- **A futásnapló maga:** a legfeljebb 400 kB-os fájlt szünetnél és a futás végén a játék szála írta ki; most külön szál. Az első indulás képkockájában a napló első sorai asztali gépen 18–40 ms-ot vittek el; most az app nyitásakor, külön szálon bemelegszik (`RunTrace.warm`).
- **Betöltési napló** az okok kereséséhez: `diag/LoadLog.kt`. A 6.0.3 óta ki van kapcsolva (`LoadLog.ON`), mert a 6.0.2 naplója már tiszta: 120 fps mellett 22 973 képkockából 9 késett, a leghosszabb 34 ms volt.

## 6.0.0: akadás induláskor és menet közben

Az ok: néhány nagy falat egyetlen képkockában töltődött be, sokszor olyasmi, ami még nem is látszott.

| Mi | Eddig | Most |
|---|---|---|
| Pálya váltása (föld, falak, távoli fák) | 5–8 MB egy képkockában | 2,5 ms képkockánként, közben a régi kép marad (`CourseRenderer.Kit`, `GameEngine.aheadWorld`) |
| Barlang | egészben, akkor is, ha messze volt | darabonként, a száj előtt 175 m-től, a legközelebbi előbb (`WildsRenderer.CaveParts`) |
| Fák ablaka | újraszámolva egyben, 3–4-szer másodpercenként | fánként megjegyezve, 0,5 ms-os szeletekben (`GameRenderer.Gathering`) |
| Következő talajdarab | minden irányba | csak arra, amerre megy, és csak ha túl van a közepén (`Footing.forest`) |
| Távoli dombok ugrás után | futás közben is megvárta a kép | futás közben másik szálon készül |
| Pályabemutató | a rajt képkockájában számolta | előre, másik szálon |
| Shaderek első használata | futás közben (tó, vízesés, üveg, láva) | a menüben, képkockánként egy (`gl/Warm.kt`) |
| Lassú kód frissítés után | a futás első másodpercei | a menüben egy láthatatlan próbakör (`sim/Rehearsal.kt`), és `baseline-prof.txt`: a telefon ezt magától, jellemzően töltés közben fordítja le |
| Felbontás emelése | futás közben is | csak futáson kívül |

Mérés asztali gépen, a rajzoló nélkül (a telefon lassabb, az arány számít): a rajt képkockája 15 ms-ról 4–11 ms-ra, egy átlagos képkocka 0,6–0,75 ms, a legnagyobb feltöltés futás közben 30 kB (Racer) és 90 kB (erdő).

A késő képkockák naplója 6.0.1 óta részletes: lásd docs/run-log.md, *Loading and frame times*.

## 5.9.0: akadás és villódzás

Kiindulás: az 5.7.0-978 futásnapló (átlag 16,7 ms, de a képkockák 5 %-a 20–24 ms; a memória 15 másodpercenként fűrészfogban 55 -> 120 MB).

* **Piros villanás.** Az új talajdarab (kb. 40 méterenként) rajzolás közben töltődött fel, az éppen aktív textúraegységre, és kilökte az avar textúráját: egy képkockán át az egész talaj hibás volt. Most saját egységen, előre, nyolc részletben megy fel (`gl/Staged.kt`), és csak készen vált. A váltó képkocka feltöltése kb. 300 KB helyett 10–25 KB.
* **Remegő lépés.** A világ az óra szerint lépett (egyszer 12, egyszer 21 ms), miközben a kép egyenletesen jön. A `gl/FramePace.kt` az ütemet adja lépésnek, az óra csak alig észrevehetően igazítja.
* **Felbontás-szabályzó.** A sikertelen próbálkozás utáni várakozás duplázódik (90 s -> legfeljebb 24 perc): minden próba két újraépítés volt.
* A dombárnyék frissítése, a vulkán lávája is részletekben megy fel; a sprite-ok egy közös tárolóba, nem egymásra; kevesebb képkockánkénti szemét (`Mat`, `aiBlocked`).

Mindez szoftveres mérés és képkocka-összehasonlítás; telefonon nem mértem.

## 6.8.1: fényfoltok és tócsák az erdőben

Kipróbálva, olcsóbb-e, ha kevesebb van belőlük: nem. Mindkettőt képpontonként egy képlet adja, a számuk nem számít. Szoftveres mérés (két hely, a talaj ideje képkockánként): most 59–65 ms, feleannyi fényfolttal 58–75, a zárt lombok alatt az
árnyékminták kihagyásával is 60–66, harmadannyi tócsával 62–74: a különbség a mérés szórásán belül van. Ezért maradtak, ahogy voltak. Az előre lebegő köd négy nagy, átlátszó lapja kikerült (kb. 1 %).

## 6.7.0: a dombok árnyéka a futó módokban

A futó módok talajdarabjára (193 x 193 csomópont) a `HillShade` néhány ezredmásodperc külön szálon, csak új darabnál vagy ha a nap elmozdult; a feltöltés 24 részletben megy. A képponti árnyaló egy szorzással több, mély árnyékban
viszont elmarad a négy árnyéktérkép-minta. A közeli barlangok sziklája (egyenként kb. 5000 háromszög, darabonként kiválogatva) bekerül az árnyéktérképbe. Telefonon nem mértem.

## 5.4.0: a dombok árnyéka a Racerben

A domb nem kerül az árnyéktérképbe: a `HillShade` egyetlen végigmenéssel kiszámolja a pálya minden csomópontjára, milyen magasan áll fölötte a domb árnyéka (577 x 513 csomópont: kb. 10 ms, külön szálon,
csak ha a nap elmozdult). Egy R16F textúra, amelyet a talaj, a sziklák és a fák **csúcspontjai** olvasnak, így pixelenként nincs költsége; ahol mély az árnyék, ott a négy árnyéktérkép-minta is elmarad.
Szoftveres mérés (három kör legjobbjainak átlaga): erdei pálya 372 -> 367 ms (zajon belül), hegyi pálya két helyen 254 -> 269 és 335 -> 312 ms: összességében nem mérhető különbség. A fák továbbra is mind bekerülnek az árnyéktérképbe, mert a fénysugarak abból készülnek.

## 5.3.0: a fák csak a szükséges háromszögekből

A `Geo` egyenletes rácson építi a fákat: a sima, egyenes törzsre ugyanannyi lap jutott, mint egy gyökérre. A `TreeBaker` (a tesztek között, eszköz) előre kiszámolja, mely lapok
formálnak valamit: egyesével veszi ki a sarokpontokat, mindig azt, amelyik a legkevésbé hiányzik, amíg a teljes felület a megadott távolságon belül marad a régitől (a kéreg helyét és a
fény irányát is méri). Ami marad, pontosan a helyén marad. Az eredmény a `resources/world/trees.bin` (110 KB), a `gl/TreeFaces.kt` olvassa; ha a fák alakja változik, és a `TreeBaker`
nem futott le újra, a játék az egész fákat rajzolja, a `TreeFacesTest` pedig elbukik.

| Mi | Lapok előtte | utána | Eltérés |
|---|---|---|---|
| törzs közel (tölgy / fenyő / ős fa) | 1134 / 882 / 1966 | 712 / 579 / 1325 | legfeljebb 2,5 cm |
| törzs a távolban (29 m-től) | ugyanaz | 402 / 366 / 660 | legfeljebb 7 cm, átlag 1 cm |
| törzs az árnyéktérképben | 224 | 82–120 | legfeljebb 6 cm |
| lomb közel | 520 / 400 / 559 | ugyanaz | – |
| lomb a távolban | 520 / 400 / 559 | 283 / 190 / 348 | átlag 6–10 cm, ködben |
| lomb Alacsony minőségen, közel | 1911 / 1600 / 2034 | 1593 / 1102 / 1841 | legfeljebb 10 cm |

Egy képkocka (hat hely, Magas): 86–126 ezer helyett 70–102 ezer háromszög (−18…−29 %), az árnyéktérképben −55 %. Alacsonyon 122–172 ezer helyett 83–107 ezer (−32…−38 %).
A két alak között 29 és 31 m közt pontonként megy át a fa (`uSwap`, `SWAP`). A nyereség a telefon geometriai munkája; a szoftveres mérésben a zajon belül maradt.

Az életlenítés fél felbontáson (kipróbálva 5.2.1-ben) nem került be: ~3 %-ot hozott, és a talaj árnyékszéleit lépcsőssé tette.

## 5.2.1: kisebb képformátum mindenhol

A jelenet és a mélységélesség utáni kép R11F_G11F_B10F (4 bájt/minta, eddig RGBA16F, 8 bájt) minden eszközön, nem csak a könnyítetteken. Mérve nappal, alkonyatkor, éjjel és a Raceren: átlagosan 0,6-1,4 szint eltérés a 255-ből, sáv sehol, hatszoros kontraszttal nézve sem. A nyereség memória-forgalom, ezt csak telefonon lehet mérni.

Kipróbálva (az első 5.3.0-ban jobb alakban került be, a második kimaradt):
- **Egyszerűbb távoli fák** (29 m-től: ritkább törzstő, mellékág nélkül, a lombkaréjok negyedannyi lappal): 25%-kal kevesebb háromszög, a szoftveres mérésben kb. 5% képidő. A sűrű ködben alig látszik; a váltást át kellene tűnéssel takarni.
- **Mélységélesség fél felbontáson:** kb. 3%, de a talajon az árnyékok széle láthatóan lépcsős lesz tőle. Nem ajánlott.

## 5.2.0: egy fény, egy levegő

A mérés és a részletek: `docs/light.md`. Röviden: a köd ugyanott zár, a messzi táj sziluettje egyetlen kis textúra; anyagonként külön, rövidebb shader; a közeli fákban és a talajban nincs `discard`; a ködbe veszett felületre nem számol fényt; a mélységélesség 8 mintás (volt 12).

## 5.0.0: a nagy világ

Mérve a valódi rendererrel (rajzolási hívások és háromszögek, nem telefonon):
- **A talaj** a futó körüli 384 m-es folt, 64 m-es darabokban, csak a látható darabokkal: a kezdő erdőben kb. 130 ezer háromszög egy kép (a 4.2.1-ben 190 ezer volt, mert ott a 200 m-es rács mindig egészben ment ki).
- **A következő folt** külön szálon készül (kb. 0,1 s asztali gépen), 34 m megtétele után kezdődik és 84 m-nél kell, hogy meglegyen: futás közben nem vár rá semmi. A kezdőhely foltja az app indulásakor készül el.
- **Barlang** csak akkor épül meg, ha a közelébe érnek (5 ezer háromszög, kb. 0,05 s asztali gépen, szintén külön szálon), és képkockánként legfeljebb egy kerül a GPU-ra.
- **A talaj shadere** tájanként egy textúrát olvas (az erdőben csak a régit), sziklát csak ott, ahol meredek. Átmenetnél két táj fut egyszerre.
- **Racer köd**: sűrűbb köddel olcsóbb a pálya (a Forest Loop egyik helyén 437 ezer háromszög 0-nál, 346 ezer 30-nál, 167 ezer 100-nál).
- A Racer pályája az erdőből átlépve külön szálon épül; addig az erdő marad a képen.

## 4.0.9: olcsóbb, ugyanaz a kép

- **Csak a látható fák** (a 4.0.8 utáni munka): a képen kívüli fák kimaradnak a rajzolásból (fánként egy dobozos ellenőrzés, a doboz csak a fa-hálók cseréjekor számolódik újra), árnyékot továbbra is vetnek; a közeli fák kerülnek előre (a takart lomb ki sem színeződik); előbb az erdő, aztán a talaj (a talaj csak ott árnyalódik, ahol kilátszik; Ghost alatt a régi sorrend).
- **Shader-mentés** (`GlUtil.binaryDir`): a lefordított programok a cache-be kerülnek (a kulcsban a forrás, a GPU és a driver), a második indítástól nincs fordítási akadás. Driver-frissítés után újrafordít; 300 fájl fölött a mappa ürül.
- **CPU-tipp** (`HintApi31`, Android 12+): a rendszer tudja, mennyi idő jut egy képkockára és mennyi kellett, így időben emeli az órajelet (kevesebb hirtelen lassú képkocka, kevesebb melegedés).
- **Egyenletes 30 fps** (`Scaler.steady30`): ha a legkisebb felbontáson, a legkönnyebb szinten (lite 4) is lassú, a futás 30 fps-en áll (a képernyő is 30 Hz-et kap), ami simább, mint a 40 és 55 közt ugráló kép. 2 percenként megpróbálja a 60-at; ha nem megy, a következő próbáig kétszer annyit vár (legfeljebb 8 percet). A szimuláció 30 fps-en ugyanúgy viselkedik (72 menetes ellenőrzés).
- **Kisebb képformátum** (`PostFx.setPacked`): könnyített eszközön (lite 2-től) a jelenet R11F_G11F_B10F formátumban (4 bájt/minta az RGBA16F 8 bájtja helyett: fele memória-forgalom); a bloom-lánc mindig így. Ahol az eszköz nem tud ebbe rajzolni, marad az RGBA16F.
- **Szemétmentes kapu**: a nappali kapu lyukának számítása (`holeBox`) nem foglal memóriát képkockánként. A használaton kívüli talaj-darabolás kódja törölve.

- **4.0.x (Follow orb):** az új ellenőrzések (sarokba szorulás, a nyílt út preferálása, a kitörés vonala) csak törzsek közelében vagy újratervezéskor futnak, a kitörés irányának keresése csak egy kitörés indulásakor; nincs új képkockánkénti foglalás, és nincs új render-menet, kivéve a Ghost átlátszást (az orbok és fényük még egyszer kirajzolva, csak amíg a Ghost tart).

- **Intró-előrejelzés** (`introForecastLead`): csak a futó előrejelzett pályájától 16 m-en belüli törzseket vizsgálja (`INTRO_FC_REACH`), és minden második előrejelzési lépést (0,2 s). Kb. 3-5x kevesebb számítás képkockánként az intró alatt, ugyanaz az eredmény (az orb két lépés között a törzs szélességénél jóval kevesebbet mozog).
- **Felbontás-skálázó** (`Scaler`): gyorsabb átlag (0,1), 0,7 s tartós lassulás után lép, a padló 0,8x sűrűség (volt 1,0). Alacsony memóriájú / kevés magos eszköz (`isLowRamDevice`, vagy <=4 mag és <=192 MB memóriaosztály) 1,0-n indul, nem 1,5-ön.
- **Hatás-szintek** (`pp.lite`): 1,5 s tartós lassulás után a legalacsonyabb felbontáson lép: 1 rövidebb fénysugár-menet, 2 nincs DoF/mozgáselmosás, 3 az árnyéktérkép minden 3. képkockán frissül (2 helyett). 8 s könnyű képkocka után egy szintet visszaad.
- Erős eszközön semmi sem lép be: a skálázó csak tartós lassulásra reagál.

## Teljes átnézés (kép-azonos megtakarítások)

- **Lit shader:** a lámpa és a helyi fények teljes megvilágítási modellje kimarad, ha a fragment a fény hatósugarán kívül van (a `falloff()` ott pontosan 0, a pocsolya-fény sugara kisebb a hatósugárnál), így a kép bitre ugyanaz. A helyi fény fák általi takarása (`trunkShadow`, 6 henger-teszt) a fényenként korábban kétszer futott a talajon, most egyszer.
- **Hang:** a hurok `AudioTrack`-je energiatakarékos módban fut (ritkább ébresztés, ugyanaz a hang); a hurok és a drón mintánkénti munkája már csak egy aluláteresztő és egy táblázatos limiter.
- Átnézve, már rendben volt: példányok kibocsátása (nincs allokáció, kihagyott árnyék-gyűjtés), módosítatlan sprite-építés, árnyék 2 képkockánként, fénysugár negyedfelbontáson + időbeli újrahasználat, SSAO fél felbontáson, bloom lépcsők, 30 fps menüben.

## A legnagyobb terhelések levétele (gyenge készülék)

A hatás-szintek sorrendje (`pp.lite`, mindig a legalacsonyabb felbontáson, tartós lassulásnál): 1 rövidebb fénysugár-menet és nincs fa-szél, 2 nincs DoF / mozgáselmosás és az ablakon kívüli, csak árnyékot vető fák fele kimarad, 3 árnyék minden 3. képkockán és a köd szélén (az elérés 85%-án túl) minden második fa nem rajzolódik (az árnyékuk marad), 4 nincs MSAA (`PostFx.setMsaa(1)`, a legnagyobb egyedi tétel). Gyenge készülék (kevés memória / mag) már a 2. szinten indul. Könnyű képkockák után (8 s) szintenként visszajön. Az orb hangja és működése nincs szinthez kötve: a szintek csak a képet érintik.

## Finomhangoló csúszkák

A csúszkák közepe (0) a tervezett erősség (1×), +100 a 1,5×. Lefelé az erősség a végtől mért távolság négyzetével esik (-50 → 0,25×), és -100-on pontosan 0: az effekt kikapcsol ("Off"), a hozzá tartozó passzok (bloom, árnyéktérkép, fénysugár, DoF, mozgáselmosás) le sem futnak (küszöb: 0,01). Régi mentett értékek (0,5×) a csúszkán kb. -29%-ra esnek.

## Automatikus beállítás az eszközhöz

A skálázó (felbontás + `pp.lite` szintek) már futás közben az eszközhöz állítja a terhelést; most a tanult szintet meg is jegyzi:

- Egy szint (felbontás, lite) 12 s stabil futás után a `perf` beállításokba kerül; a következő indulás onnan kezd, nem kell minden indításkor akadással újra megtanulnia. Mentés nélkül a gyenge-eszköz becslés (kevés memória / mag) dönt.
- Az indulás utáni 2,5 s (világépítés, shader-bemelegedés) nem számít bele a lassulásba.
- A mentett szint csak kiindulópont: a mentett felbontás fölé 120 s után újra felkapaszkodik, ha az eszköz bírja (pl. lehűlt), és 8 s könnyű képkocka után az effektek is visszajönnek szintenként. Ha romlik a helyzet (hő), újra lejjebb lép.
- A felhasználó csúszkái ettől függetlenül a kívánt erősséget adják; az automatika csak ezen felül vesz el, ha az eszköz nem bírja.

## Fák szele (Tree sway)

A szél a lombok mozgatása a csúcspont-shaderben (3 `sin` csúcspontonként, csak a fő passzban; az árnyék nem követi). CPU-t nem terhel, GPU-n kicsi, de gyenge (csúcspont-kötött) készüléken számít. Beállítás: Settings → "Tree sway" (alapból be). Az első low-end szint (`pp.lite` >= 1) magától is kikapcsolja, mert futás közben nem látszik.

## Menü

A főmenüben a kiválasztott módról egy sor leírás látszik. A Graphics blokk tartalmazza a "Tree sway" kapcsolót és egy állapotsort (`PerfStatus.eased`): "Auto: full quality" vagy "Auto: eased a little to keep it smooth", hogy a gyengébb telefonon lekapcsolt effektek ne hibának tűnjenek. A "Reset to 0" felirata "Reset".

## Indítás és panelek

- Futást csak valódi koppintás indít: a panel melletti oldalsó sávokban (`startTapZone`), nem a panel feletti/alatti részen, nem a képernyő szélén (24 dp: vissza-gesztus) és nem a felső/alsó 15%-ban (értesítési és navigációs sáv). 12 dp-nél többet mozgó ujj (húzás), több ujj vagy 450 ms-nál hosszabb nyomás nem indít. A körbenézés húzása a menüben változatlan.
- Ha a beállítások panel nyitva van, a HUD (táv, iránytű, szünet gomb) nem látszik, így a panel teteje nem lóg bele.

## Takarítás (átnézés)

- Törölve a megtekintő (Gallery) régi, hurok-útvonalas orb-útja (`Route`, `buildRoute`, `routeClearance`) és a tesztje: a megtekintő a menekülő-útvonalat (`fleePath`/`Flee`) használja, a régi kódot már semmi nem hívta.
- Törölve két fölösleges import (`animateColorAsState`, `RunTrace` `abs`).
- `PostFx`: 1 mintánál (MSAA ki) sima renderbuffer, nem 1 mintás multisample (egyes drivereken elutasítja).

## 7.0.0: pályaválasztás a menüben
A telefon naplója szerint egy pálya megépítése 0,3–0,85 s volt; a kártyákon végiglapozva ezek sorban álltak egymás mögött, és amíg épült valami, a játék szála is várt, ha egy már kész pályát kért.

Mérés (asztali JVM, a talaj készítése, bemelegedve; a képek és a talaj bitre azonosak):

| Pálya | Előtte | Utána |
|---|---|---|
| Forest Loop | 521 ms | 223 ms |
| Wave Hopper | 404 ms | 198 ms |
| Gorge Run | 648 ms | 291 ms |
| Canyon Run | 849 ms | 332 ms |
| Mountains | 1148 ms | 504 ms |
| Underground Ascent | 993 ms | 450 ms |
| Rollercoaster | 813 ms | 405 ms |
| Volcano | 978 ms | 381 ms |

Ami segített: `Noise` megjegyzi a rács celláinak sarkait (szálanként), `TerrainBuilder.cut` gyököt von a lassú `hypot` helyett, `mound` tömbbe ír, nem százezer kis objektumba. `CourseWorlds`: egyszerre egy épül, háttérszálon; a továbblapozott kártyáé el sem kezdődik; a kész pálya azonnal megvan; három marad meg. A GPU-ra menüben képkockánként 5 ms-nyi megy (2,5 volt). 120 fps-es beállításnál a menü filmje 60-nal megy. Telefonon ezt még nem mértük.

