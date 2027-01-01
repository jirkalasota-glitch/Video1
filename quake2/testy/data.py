#!/usr/bin/env python3
"""Vyrobí vlastní malý pak0.pak s jednou místností a náhradními obrázky.

Slouží jen k testům: žádná data původní hry neobsahuje.
Použití: data.py cilova_slozka   (vznikne cilova_slozka/baseq2/pak0.pak)
"""
import os
import struct
import sys

from PIL import Image, ImageDraw, ImageFont


def paleta():
    barvy = [(i * 17, i * 17, i * 17) for i in range(16)]
    for i in range(16, 255):
        h = (i - 16) // 16
        v = (i % 16 + 1) * 16 - 1
        barvy.append((v if h & 1 or h > 9 else v // 3, v if h & 2 else v // 3, v if h & 4 else v // 3))
    return bytes(x for b in barvy + [(159, 91, 83)] for x in b)


PAL = paleta()


def pcx(sirka, vyska, data):
    hlavicka = struct.pack('<BBBBHHHHHH48sBBHHHH54s', 10, 5, 1, 8, 0, 0, sirka - 1, vyska - 1,
                           sirka, vyska, bytes(48), 0, 1, sirka, 1, 0, 0, bytes(54))
    telo = bytearray()
    for b in data:
        if b >= 0xC0:
            telo.append(0xC1)
        telo.append(b)
    return hlavicka + bytes(telo) + b'\x0c' + PAL


def text(napis, barva=15, pozadi=255, vyska=24, mez=4):
    pismo = ImageFont.load_default(vyska - 6)
    sirka = int(pismo.getlength(napis)) + 2 * mez
    o = Image.new('L', (sirka, vyska), pozadi)
    k = ImageDraw.Draw(o)
    k.fontmode = '1'
    k.text((mez, 1), napis, fill=barva, font=pismo)
    return pcx(sirka, vyska, o.tobytes())


def pismena():
    o = Image.new('L', (128, 128), 255)
    k = ImageDraw.Draw(o)
    k.fontmode = '1'
    pismo = ImageFont.load_default(8)
    for i in range(256):
        x, y = i % 16 * 8, i // 16 * 8
        z = i & 127
        if 32 < z < 127:
            k.text((x + 1, y - 1), chr(z), fill=15 if i < 128 else 60, font=pismo)
        elif z in (13, 3):
            k.rectangle((x + 1, y + 1, x + 6, y + 6), fill=200)
        elif i in (128, 129, 130):
            k.line((x, y + 4, x + 7, y + 4), fill=12)
    return pcx(128, 128, o.tobytes())


def wal(jmeno, a, b):
    casti = []
    for m in range(4):
        n = 64 >> m
        casti.append(bytes(a if (x * 8 // n + y * 8 // n) & 1 else b for y in range(n) for x in range(n)))
    posuny, p = [], 100
    for c in casti:
        posuny.append(p)
        p += len(c)
    return struct.pack('<32sII4I32sIII', jmeno, 64, 64, *posuny, b'', 0, 0, 0) + b''.join(casti)


def mapa():
    r, v = 512, 256
    mini, maxi = (-r, -r, 0), (r, r, v)
    roviny, body, hrany, plochy, uzly, strany, kvadry = [], [], [(0, 0)], [], [], [], []
    svetlo = bytes(150 for _ in range(17 * 17 * 3))

    def rovina(osa, smer, vzdalenost):
        n = [0.0, 0.0, 0.0]
        n[osa] = float(smer)
        roviny.append(struct.pack('<4fi', *n, smer * vzdalenost, osa if smer > 0 else osa + 3))
        return len(roviny) - 1

    texinfo = []
    for osa in range(3):
        s, t = [(1, 2), (0, 2), (0, 1)][osa]
        sv, tv = [0.0] * 4, [0.0] * 4
        sv[s], tv[t] = 0.25, 0.25
        texinfo.append(struct.pack('<8fii32si', *sv, *tv, 0, 0, b'zed' if osa < 2 else b'podlaha', -1))

    poradi = [(osa, horni) for osa in range(3) for horni in (0, 1)]
    for cislo, (osa, horni) in enumerate(poradi):
        smer = -1 if horni else 1
        kde = (maxi if horni else mini)[osa]
        p = rovina(osa, smer, kde)
        u, w = [(1, 2), (2, 0), (0, 1)][osa]
        rohy = [(mini[u], mini[w]), (mini[u], maxi[w]), (maxi[u], maxi[w]), (maxi[u], mini[w])]
        if horni:
            rohy.reverse()
        prvni = len(body)
        for a, b in rohy:
            bod = [0.0] * 3
            bod[osa], bod[u], bod[w] = kde, a, b
            body.append(struct.pack('<3f', *bod))
        prvni_hrana = len(hrany)
        for i in range(4):
            hrany.append((prvni + i, prvni + (i + 1) % 4))
        plochy.append(struct.pack('<HhihhBBBBi', p, 0, prvni_hrana - 1, 4, osa, 0, 255, 255, 255, 0))
        dalsi = cislo + 1 if cislo < 5 else -2          # list 1 = vnitřek
        uzly.append(struct.pack('<iii6hHH', p, dalsi, -1, *mini, *maxi, cislo, 1))

        # kvádr stěny o tloušťce 64
        kmin = [x - 64 for x in mini]
        kmax = [x + 64 for x in maxi]
        if horni:
            kmin[osa] = maxi[osa]
        else:
            kmax[osa] = mini[osa]
        prvni_strana = len(strany)
        for o in range(3):
            for s, h in ((-1, kmin[o]), (1, kmax[o])):
                strany.append(struct.pack('<Hh', rovina(o, s, h), osa))
        kvadry.append(struct.pack('<iii', prvni_strana, 6, 1))

    # roviny jdou po dvojicích, engine hledá opačnou jako ^1: pro test nevadí
    listy = [struct.pack('<ihh6h4H', 1, -1, 0, *mini, *maxi, 0, 0, 0, 6),
             struct.pack('<ihh6h4H', 0, 0, 1, *mini, *maxi, 0, 6, 6, 0)]
    entity = (b'{\n"classname" "worldspawn"\n"message" "Zkusebni mistnost"\n}\n'
              b'{\n"classname" "info_player_start"\n"origin" "0 0 32"\n"angle" "0"\n}\n\0')
    kusy = [
        entity, b''.join(roviny), b''.join(body), struct.pack('<iii', 1, 12, 13) + b'\x01\x01',
        b''.join(uzly), b''.join(texinfo), b''.join(plochy), svetlo, b''.join(listy),
        struct.pack('<6H', *range(6)), struct.pack('<6H', *range(6)),
        b''.join(struct.pack('<HH', *h) for h in hrany),
        b''.join(struct.pack('<i', i) for i in range(1, len(hrany))),
        struct.pack('<9fiii', *mini, *maxi, 0, 0, 0, 0, 0, 6),
        b''.join(kvadry), b''.join(strany), bytes(256),
        struct.pack('<4i', 0, 0, 0, 0), struct.pack('<2i', 0, 0)]
    tabulka, telo, p = b'', b'', 8 + 19 * 8
    for k in kusy:
        tabulka += struct.pack('<ii', p, len(k))
        k += bytes(-len(k) % 4)
        telo += k
        p += len(k)
    return b'IBSP' + struct.pack('<i', 38) + tabulka + telo


def main(cil):
    soubory = {
        'pics/conchars.pcx': pismena(),
        'pics/colormap.pcx': pcx(256, 320, bytes(min(255, x) for _ in range(320) for x in range(256))),
        'pics/conback.pcx': pcx(320, 240, bytes(2 + (y // 16 & 1) for y in range(240) for _ in range(320))),
        'pics/i_health.pcx': text('H', 15),
        'pics/w_blaster.pcx': text('B', 15),
        'pics/ch1.pcx': text('+', 200, vyska=16),
        'textures/zed.wal': wal(b'zed', 9, 6),
        'textures/podlaha.wal': wal(b'podlaha', 75, 70),
        'maps/test.bsp': mapa(),
        'default.cfg': (b'bind ESCAPE "togglemenu"\nbind F9 "load quick"\nbind MOUSE1 "+attack"\n'
                        b'set crosshair 1\n'),
    }
    for j, n in (('game', 'GAME'), ('multiplayer', 'MULTIPLAYER'), ('options', 'OPTIONS'),
                 ('video', 'VIDEO'), ('quit', 'QUIT')):
        soubory[f'pics/m_main_{j}.pcx'] = text(n, 10)
        soubory[f'pics/m_main_{j}_sel.pcx'] = text(n, 15)
    for i in range(15):
        soubory[f'pics/m_cursor{i}.pcx'] = text('>', 200)
    for i in range(10):
        soubory[f'pics/num_{i}.pcx'] = text(str(i), 15, mez=1)
    soubory['pics/quit.pcx'] = text('QUIT?', 15, 3, 48)

    telo, adresar = b'', b''
    for jmeno, data in soubory.items():
        adresar += struct.pack('<56sii', jmeno.encode(), 12 + len(telo), len(data))
        telo += data
    os.makedirs(os.path.join(cil, 'baseq2'), exist_ok=True)
    with open(os.path.join(cil, 'baseq2', 'pak0.pak'), 'wb') as f:
        f.write(b'PACK' + struct.pack('<ii', 12 + len(telo), len(adresar)) + telo + adresar)


main(sys.argv[1])
