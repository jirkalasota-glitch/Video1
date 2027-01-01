#!/usr/bin/env python3
"""Vyzkouší celou cestu v emulátoru: výběr složky, načtení hry, hraní dotykem, návrat z pozadí.

Použití: emulator.py slozka_s_daty slozka_na_snimky
"""
import os
import re
import subprocess
import sys
import time
import xml.etree.ElementTree as ET

from PIL import Image, ImageChops

DATA, SNIMKY = sys.argv[1:3]
BALIK = 'cz.jirka.quake2'
os.makedirs(SNIMKY, exist_ok=True)


def adb(*a, bin=False):
    v = subprocess.run(['adb', *a], stdout=subprocess.PIPE, stderr=subprocess.STDOUT, timeout=120).stdout
    return v if bin else v.decode('utf-8', 'replace')


def sh(p):
    return adb('shell', p)


def snimek(jmeno):
    cesta = os.path.join(SNIMKY, jmeno + '.png')
    with open(cesta, 'wb') as f:
        f.write(adb('exec-out', 'screencap', '-p', bin=True))
    return Image.open(cesta).convert('RGB')


def prvky():
    sh('uiautomator dump /sdcard/ui.xml')
    try:
        return list(ET.fromstring(adb('exec-out', 'cat', '/sdcard/ui.xml')).iter('node'))
    except ET.ParseError:
        return []


def tukni(vzor, pokusu=12, povinne=True):
    for _ in range(pokusu):
        for n in prvky():
            if re.fullmatch(vzor, n.get('text') or '', re.I) or re.fullmatch(vzor, n.get('content-desc') or '', re.I):
                a, b, c, d = map(int, re.findall(r'\d+', n.get('bounds')))
                sh(f'input tap {(a + c) // 2} {(b + d) // 2}')
                print('ťuknutí:', vzor)
                time.sleep(1.5)
                return True
        time.sleep(1)
    if povinne:
        konec(f'na displeji není {vzor}')
    return False


def konec(proc):
    snimek('chyba')
    print(adb('logcat', '-d', '-t', '400'))
    sys.exit('CHYBA: ' + proc)


def cekej(vzor, sekund):
    for _ in range(sekund):
        log = adb('logcat', '-d', '-s', 'quake2')
        if re.search(vzor, log):
            return
        if 'FATAL' in adb('logcat', '-d', '-s', 'AndroidRuntime', 'DEBUG'):
            konec('aplikace spadla')
        time.sleep(1)
    konec(f'v logu hry není {vzor}')


def rozdil(a, b):
    r = ImageChops.difference(a, b).convert('L').resize((64, 32))
    return sum(r.getdata()) / (64 * 32)


adb('logcat', '-c')
print(adb('install', '-r', 'app/build/outputs/apk/release/app-release.apk'))
sh('mkdir -p /sdcard/Quake2')
adb('push', os.path.join(DATA, 'baseq2'), '/sdcard/Quake2/')
sh('settings put secure immersive_mode_confirmations confirmed')

# 1. výběr složky přes systémovou aplikaci Soubory
sh(f'am start -W -n {BALIK}/.Uvod')
time.sleep(2)
snimek('1-uvod')
tukni('Vybrat složku s hrou')
if not tukni('Quake2', 4, False):
    tukni('Show roots')
    tukni('(Android SDK|sdk_|AOSP).*')
    tukni('Quake2')
snimek('2-vyber')
tukni('USE THIS FOLDER')
tukni('ALLOW')
tukni('OK')
snimek('3-nacteno')

# 2. hra: rovnou do zkušební mapy
slozka = f'/sdcard/Android/data/{BALIK}/files'
if 'pak0.pak' not in sh(f'ls {slozka}/baseq2'):
    konec('hra se nezkopírovala')
with open('/tmp/autoexec.cfg', 'w') as f:
    f.write('alias d1 "map test"\n')
adb('push', '/tmp/autoexec.cfg', f'{slozka}/baseq2/autoexec.cfg')
tukni('HRÁT')
cekej('Zkusebni mistnost', 60)
time.sleep(4)
a = snimek('4-hra')
w, h = a.size
if w < h:
    konec('hra není na šířku')

# 3. ovládání
sh(f'input swipe {w * 6 // 10} {h // 2} {w * 4 // 10 + w // 20} {h // 2} 500')
time.sleep(1)
b = snimek('5-rozhlednuti')
if rozdil(a, b) < 3:
    konec('tah vpravo neotáčí pohledem')
sh(f'input swipe {w // 6} {h * 7 // 10} {w // 6} {h * 4 // 10} 1200')
time.sleep(1)
c = snimek('6-chuze')
if rozdil(b, c) < 2:
    konec('páka nehýbe hráčem')

# 4. pozadí a návrat: musí být otevřené menu a hra živá
sh('input keyevent KEYCODE_HOME')
time.sleep(2)
pid = sh(f'pidof {BALIK}:hra').strip()
sh(f'am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n {BALIK}/.Uvod')
time.sleep(3)
if not pid or sh(f'pidof {BALIK}:hra').strip() != pid:
    konec('hra na pozadí spadla')
d = snimek('7-navrat')
print(sh(f'dumpsys activity activities | grep -E "topResumed|ResumedActivity"'))
print('HOTOVO')
