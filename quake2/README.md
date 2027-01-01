# Quake II pro Android

Engine [Yamagi Quake II](https://github.com/yquake2/yquake2) s rendererem OpenGL ES 3, dotykovým ovládáním
a načtením hry přímo z telefonu. Data hry součástí nejsou, potřebuješ vlastní kopii.

## Jak hru načíst

1. Zkopíruj do telefonu složku s hrou, třeba `Quake2`, nebo obraz CD. Důležitý je soubor `baseq2/pak0.pak`.
2. V aplikaci ťukni na **Vybrat složku s hrou** a složku otevři. Dole potvrď **Použít tuto složku** a **Povolit**.
3. Aplikace si soubory najde i v podsložkách a zkopíruje je k sobě (asi 200 MB). Pak ťukni na **HRÁT**.

Přímo složku Download Android vybrat nedovolí. Přesuň hru do vlastní složky, nebo použij
**Vybrat soubor** (ISO, BIN, ZIP, PAK, samorozbalovací EXE ukázkové verze a záplaty).
Instalátor EXE z GOG v telefonu rozbalit nejde: nainstaluj hru na PC a zkopíruj složku `baseq2`.

**Quake II Enhanced (Steam, GOG):** vyber celou složku s hrou. Použijí se původní data ze složky `baseq2`
a hudba z `rerelease`. Vylepšenou grafiku a nové mise ze složky `rerelease` engine neumí.

## Ovládání

- Levá část displeje je pohyb, pravá rozhlížení. Při držení střelby jde zároveň mířit.
- Tlačítka jdou přemístit a zvětšit, mířit jde i nakláněním telefonu. Funguje herní ovladač.
- V menu se ťuká přímo na položky, posuvníky se táhnou.

## Sestavení

`./priprav.sh` stáhne přesné verze enginu a SDL a použije `patches/`, pak `gradle :app:assembleRelease`
(NDK 27.2.12479018, CMake 3.22.1). Testy jsou v `testy/`, zkušební mapu si vyrábějí samy.

Licence GNU GPL 2 nebo novější, SDL má licenci zlib.
