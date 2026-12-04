# Teljesítmény gyenge készüléken

A kinézet és a hang változatlan; csak az fut le, ami látszik, és a terhelés-szabályzó gyorsabban reagál.

- **Intró-előrejelzés** (`introForecastLead`): csak a futó előrejelzett pályájától 16 m-en belüli törzseket vizsgálja (`INTRO_FC_REACH`), és minden második előrejelzési lépést (0,2 s). Kb. 3-5x kevesebb számítás képkockánként az intró alatt, ugyanaz az eredmény (az orb két lépés között a törzs szélességénél jóval kevesebbet mozog).
- **Felbontás-skálázó** (`Scaler`): gyorsabb átlag (0,1), 0,7 s tartós lassulás után lép, a padló 0,8x sűrűség (volt 1,0). Alacsony memóriájú / kevés magos eszköz (`isLowRamDevice`, vagy <=4 mag és <=192 MB memóriaosztály) 1,0-n indul, nem 1,5-ön.
- **Hatás-szintek** (`pp.lite`): 1,5 s tartós lassulás után a legalacsonyabb felbontáson lép: 1 rövidebb fénysugár-menet, 2 nincs DoF/mozgáselmosás, 3 az árnyéktérkép minden 3. képkockán frissül (2 helyett). 8 s könnyű képkocka után egy szintet visszaad.
- Erős eszközön semmi sem lép be: a skálázó csak tartós lassulásra reagál.
