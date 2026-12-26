"""Usa el Separador como una persona, en un Android simulado, y guarda capturas."""
import subprocess as sp, re, time, os, sys
import xml.etree.ElementTree as ET
os.makedirs('capturas', exist_ok=True); L = open('capturas/resultado.txt', 'w'); mal = 0
def adb(*a, t=90): return sp.run(['adb', *a], capture_output=True, timeout=t).stdout.decode('utf8', 'replace')
def sh(c, t=90): return adb('shell', c, t=t)
def ok(b, t):
    global mal; mal += not b; s = ('OK  ' if b else 'MAL ') + t; print(s, flush=True); L.write(s + '\n'); L.flush()
def foto(n): open(f'capturas/{n}.png', 'wb').write(sp.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True).stdout)
U = None
def nodos():
    global U
    import uiautomator2                      # lee la pantalla aunque el reloj de la canción se mueva
    for _ in range(4):
        try:
            U = U or uiautomator2.connect(); U.settings['wait_timeout'] = 1
            return list(ET.fromstring(U.dump_hierarchy().encode()).iter('node'))
        except Exception as e: print('pantalla:', e); U = None; time.sleep(2)
    return []
def halla(t):
    t = t.lower(); ns = [(n, (n.get('text', '') + '|' + n.get('content-desc', '')).lower()) for n in nodos()]
    ns = [n for n, x in ns if t in x.split('|')] or [n for n, x in ns if t in x and len(t) > 2]
    if ns: return list(map(int, re.findall(r'\d+', ns[-1 if t == 'más opciones' else 0].get('bounds'))))
def toca(t, baja=0):
    for _ in range(baja + 1):
        b = halla(t)
        if b and b[3] - b[1] > 40: sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(1); return True
        sh('input swipe 100 1500 100 900 400'); time.sleep(.7)
    ok(False, 'no encontré el botón: ' + t); return False
import hashlib, zipfile, io
P = 'ec.jat.separadorpistas'; logs = lambda t: [l for l in adb('logcat', '-d', '-s', 'SEPJAT').splitlines() if t in l]
def espera(f, seg):
    t = time.time()
    while time.time() - t < seg:
        if f(): return True
        time.sleep(3)
    return False
def fin(e, t, v, x):
    foto('falla'); open('capturas/log.txt', 'w').write(''.join(__import__('traceback').format_exception(e, t, v)) + '\n'.join(adb('logcat', '-d', '-s', 'SEPJAT', 'AndroidRuntime').splitlines()[-60:]))
sys.excepthook = lambda e, t, v: fin(e, t, v, 0)
arriba = lambda: [sh('input swipe 540 700 540 1900 200') for _ in range(5)]
for _ in range(40):
    if 'listo' in sh('touch /sdcard/Download/x && rm /sdcard/Download/x && echo listo'): break
    time.sleep(2)
sh('settings put global hide_error_dialogs 1')      # que un tropiezo del simulador no tape la app
time.sleep(8); sh('mkdir -p /sdcard/Music "/sdcard/Music/WhatsApp Audio" "/sdcard/Download/JAT8D/Grabaciones separadas"')
sp.run('ffmpeg -v error -y -stream_loop 3 -i pruebas/alegria.mp3 -t 150 -metadata title="Canción de JAT 8D" -metadata artist="Prueba" -b:a 96k /tmp/otra.mp3', shell=True, check=True)
adb('push', 'pruebas/alegria.mp3', '/sdcard/Music/alegria.mp3'); adb('push', '/tmp/otra.mp3', '/sdcard/Music/otra.mp3'); adb('push', '/tmp/otra.mp3', '/sdcard/Music/WhatsApp Audio/AUD-20261201-WA0001.mp3')
escanea = lambda: sh('content call --uri content://media --method scan_volume --arg external_primary')
for _ in range(15):
    escanea(); time.sleep(4)
    if sh('content query --uri content://media/external/audio/media --projection title:is_music').count('is_music=1') >= 2: break
nodos(); print(adb('install', '-r', 'prueba.apk', t=180)); sh('svc wifi disable; svc data disable'); adb('logcat', '-c')
sh(f'am start -W -n {P}/.MainActivity'); time.sleep(4)
for _ in range(2):
    for n in nodos():
        if n.get('resource-id', '').endswith('permission_allow_button'):
            b = list(map(int, re.findall(r'\d+', n.get('bounds')))); sh(f'input tap {(b[0]+b[2])//2} {(b[1]+b[3])//2}'); time.sleep(2); break
time.sleep(2); foto('1_canciones'); tx = ' '.join(n.get('text', '') for n in nodos()); ok('Himno a la alegría' in tx and tx.count('Canción de JAT 8D') == 1 and tx.count('Sin separar') == 2, 'salen las canciones y no los audios de WhatsApp')
toca('Himno a la alegría'); foto('2_sin_separar'); toca('Separar en 6 pistas'); ok(espera(lambda: halla('Detener'), 60), 'empieza sin bajar nada')
ok(espera(lambda: logs('pedazo 3 de'), 240), 'separa sin internet'); (logs('pedazo') or [0/0]); foto('5_separando'); toca('Detener'); time.sleep(20); n1 = logs('pedazo')[-1]
toca('Separar en 6 pistas'); sh('input keyevent HOME'); ok(espera(lambda: logs('SEPARADA'), 600), 'se detiene, sigue y termina con la app en segundo plano: ' + ' '.join(logs('SEPARADA')[-1:])[-80:])
ok(not logs('pedazo 1 de')[1:], 'no empezó de nuevo'); sh(f'am start -n {P}/.MainActivity'); time.sleep(4); foto('6_pistas'); ok(all(halla(t) for t in ('Voz', 'Batería', 'Teclado', 'Otros')), 'muestra las seis pistas')
f = [x for x in sh('ls "/sdcard/Download/JAT8D/Grabaciones separadas/"').strip().splitlines()]; hue = hashlib.sha1(f'alegria.mp3|{os.path.getsize("pruebas/alegria.mp3")}'.encode()).hexdigest()[:12]
ok(len(f) == 1 and f[0].startswith(f'Pistas {hue}'), f'archivo donde lo busca JAT 8D: {f}'); g = sh('ls /sdcard/Download/ReproductorJAT/Guitarras/').strip(); ok(g.startswith('Guitarra '), 'guitarra donde la busca Tablaturas: ' + g)
def barra(): b = halla('Avance'); return b
def t_(): return next((n.get('text') for n in nodos() if re.match(r'\d+:\d\d / ', n.get('text', ''))), '')
toca('Tocar las pistas'); time.sleep(4); a = t_(); time.sleep(4); b = t_(); ok(a != b and bool(halla('Pausar')), f'suenan las pistas: {a} → {b}')
toca('Solo Voz'); time.sleep(1); foto('7_solo_voz'); ok(bool(halla('Bajo: callada')) and bool(halla('Voz: suena')), 'solo la voz')
toca('Solo Guitarra'); time.sleep(1); foto('7b_dos_juntas'); ok(bool(halla('Suenan: Voz + Guitarra')) and bool(halla('Bajo: callada')), 'dos pistas a la vez'); ok(bool(halla('🎸 Hacer tablatura: Voz + Guitarra')), 'ofrece una sola tablatura con esas dos'); foto('7c_una_sola'); toca('Hacer una sola tablatura', 2); ok(bool(halla('Falta Tablaturas JAT')), 'sin Tablaturas JAT, ofrece descargarla (una sola)'); toca('Ahora no'); arriba(); toca('Solo Batería'); ok(bool(halla('Suenan: Voz + Batería + Guitarra')), 'tres pistas a la vez'); toca('Solo Voz'); ok(bool(halla('Suenan: Batería + Guitarra')), 'quita una y siguen las otras')
toca('Oír todas', 2); ok(bool(halla('Bajo: suena')), 'vuelven todas'); q = barra(); sh(f'input tap {q[0]+(q[2]-q[0])*3//4} {(q[1]+q[3])//2}'); time.sleep(2); c = t_(); ok(c.startswith('0:3'), 'salta: ' + c); toca('Pausar')
toca('Crear partitura de voz y bajo', 5); time.sleep(1); foto('8_escribiendo'); ok(espera(lambda: logs('PARTITURA Himno'), 120), 'escribe la partitura: ' + ' '.join(logs('PARTITURA Himno')[-1:])[-80:]); time.sleep(3)
z = sh('ls /sdcard/Download/SeparadorJAT/Partituras/').strip(); ok(z.startswith(f'Partitura {hue}') and z.endswith('.mxl'), 'archivo: ' + z); adb('pull', '/sdcard/Download/SeparadorJAT/Partituras/' + z, '/tmp/p.mxl')
x = zipfile.ZipFile('/tmp/p.mxl').read('partitura.xml').decode(); r = ET.fromstring(x); ns = [[int(12*(int(n.find('pitch/octave').text)+1)) + dict(C=0, D=2, E=4, F=5, G=7, A=9, B=11)[n.find('pitch/step').text] + int(n.findtext('pitch/alter', '0')) for n in p.iter('note') if n.find('pitch') is not None and 'stop' not in [t.get('type') for t in n.findall('tie')]] for p in r.findall('part')]
import difflib
M = [64,64,65,67,67,65,64,62,60,60,62,64,64,62,62,64,64,65,67,67,65,64,62,60,60,62,64,62,60,60]*2; B = [36,43,36,40,43,38,43,35,36,43,36,40,43,43,38,43]*4
for nom, a, v in (('voz', ns[0], M), ('bajo', ns[-1], B)): k = sum(m.size for m in difflib.SequenceMatcher(None, a, v, False).get_matching_blocks()); ok(k >= .9 * len(v), f'{nom}: {k} de {len(v)} notas correctas en el celular')
open('capturas/alegria.mxl', 'wb').write(open('/tmp/p.mxl', 'rb').read())
foto('9_partituras'); toca('👁 Ver', 3); ok(espera(lambda: logs('PARTITURA DIBUJADA'), 60) and 'DIBUJADA: -1' not in logs('PARTITURA DIBUJADA')[-1], 'se ve la partitura'); time.sleep(2); foto('10_ver'); toca('Más grande'); time.sleep(3); foto('11_grande'); toca('Cerrar partitura')
toca('Enviar', 4); time.sleep(2); foto('12_enviar'); sh('input keyevent 4'); time.sleep(1); toca('Abrir con MuseScore'); time.sleep(1.5); ok(not logs('FATAL'), 'sin MuseScore instalado no se cae')
# piano y guitarra: varias notas a la vez
def hoja(z):
    adb('pull', '/sdcard/Download/SeparadorJAT/Partituras/' + z, '/tmp/v.mxl'); r = ET.fromstring(zipfile.ZipFile('/tmp/v.mxl').read('partitura.xml').decode()); F = set(); ac = []; d0 = dict(C=0, D=2, E=4, F=5, G=7, A=9, B=11)
    for c, m in enumerate(r.find('part').findall('measure')):
        t = u = 0
        for e in m:
            d = int(e.findtext('duration', '0'))
            if e.tag == 'backup': t -= d
            if e.tag == 'harmony': ac.append(e.findtext('root/root-step') + e.find('kind').get('text'))
            if e.tag == 'note':
                if e.find('chord') is None: u = t; t += d
                if e.find('pitch') is not None and 'stop' not in [k.get('type') for k in e.findall('tie')]: F.add((c * 16 + u, 12 * (int(e.findtext('pitch/octave')) + 1) + d0[e.findtext('pitch/step')] + int(e.findtext('pitch/alter', '0'))))
        assert t == 16, f'compás {c + 1} no cuadra: {t}'
    return r, F, ac
def busca(q): return next((l for l in sh('ls /sdcard/Download/SeparadorJAT/Partituras/').splitlines() if q in l), '')
arriba(); toca('Crear partitura de piano', 6); ok(espera(lambda: logs('PARTITURA (piano)'), 120), 'partitura de piano: ' + ' '.join(logs('PARTITURA (piano)')[-1:])[-90:]); time.sleep(3); r2, F2, a2 = hoja(busca('(piano)')); ok(r2.findtext('.//staves') == '2' and len(F2) > 60 and set(a2) <= {'C', 'G', 'Em', 'Am', 'F', 'Dm'} and 'G' in a2, f'dos pentagramas, {len(F2)} notas, acordes {a2}')
arriba(); n0 = len(logs('PARTITURA DIBUJADA')); b_ = [n for n in nodos() if n.get('text') == '👁 Ver']
while len(b_) < 2: sh('input swipe 100 1500 100 1000 400'); time.sleep(.7); b_ = [n for n in nodos() if n.get('text') == '👁 Ver']
foto('21_botones'); k_ = list(map(int, re.findall(r'\d+', b_[-1].get('bounds')))); sh(f'input tap {(k_[0]+k_[2])//2} {(k_[1]+k_[3])//2}'); ok(espera(lambda: len(logs('PARTITURA DIBUJADA')) > n0, 60) and 'DIBUJADA: -1' not in logs('PARTITURA DIBUJADA')[-1], 'se ve la de piano'); time.sleep(2); foto('22_piano'); toca('Cerrar partitura')
# el punteo no espera a que terminen las otras canciones
arriba(); toca('Volver a la lista'); toca('Canción de JAT 8D'); toca('Separar en 6 pistas'); ok(espera(lambda: halla('Separando') or halla('Preparando'), 60), 'otra canción se está separando'); arriba(); toca('Volver a la lista'); toca('Himno a la alegría')
toca('Separar punteo y rasgueo', 6); time.sleep(1); foto('13a_punteo'); ok(espera(lambda: logs('LISTO p Himno'), 120), 'punteo y rasgueo termina: ' + ' '.join(logs('LISTO p')[-1:])[-60:]); ok(not logs('SEPARADA Canción'), 'sin esperar a la otra canción'); time.sleep(3)
ok(sh('ls /sdcard/Download/ReproductorJAT/Punteos/ /sdcard/Download/ReproductorJAT/Rasgueos/').count('.m4a') == 2, 'guarda los dos archivos')
arriba(); toca('Volver a la lista'); toca('Canción de JAT 8D'); toca('Detener'); time.sleep(15); ok('Seis pistas listas: Prueba' not in sh('dumpsys notification --noredact') and 'Seis pistas listas: Canción' not in sh('dumpsys notification --noredact'), 'al detener no dice que está lista'); toca('Volver a la lista'); toca('Himno a la alegría'); [sh('input swipe 100 1500 100 900 400') for _ in range(12)]; time.sleep(1); ok(bool(halla('Escuchar punteo y rasgueo')), 'quedan listos para escuchar')
# onda con lupa: arrastrar, imán, notas, varias marcas, repetir, respaldo y volver a separar
def tp(): x = next((n.get('text') for n in nodos() if re.fullmatch(r'\d+:\d\d,\d', n.get('text', ''))), None); return int(x.split(':')[0]) * 60 + float(x.split(':')[1].replace(',', '.')) if x else -1
toca('Escuchar punteo y rasgueo', 3); ok(espera(lambda: logs('ONDA g lista'), 60), 'dibuja la onda: ' + ' '.join(logs('ONDA g')[-1:])[-30:]); time.sleep(1); foto('17_onda'); o = halla('Onda ampliada'); m = halla('Toda la canción'); yo = (o[1]+o[3])//2; ym = (m[1]+m[3])//2
a = tp(); sh(f'input swipe {o[2]-150} {yo} {o[0]+350} {yo} 900'); time.sleep(1); b = tp(); ok(b > a + 2, f'se arrastra con el dedo: {a} → {b}'); print('imán:', bool(halla('Pegado')))
toca('Nota siguiente'); c = tp(); toca('Nota siguiente'); d = tp(); toca('Nota anterior'); e = tp(); ok(b <= c <= d and abs(e - c) < .15, f'nota siguiente y anterior: {b} {c} {d} {e}'); toca('Una décima después'); ok(.05 < tp() - e < .25, 'mueve una décima'); toca('Una décima antes'); toca('Una décima antes'); toca('Una décima antes')
def marcadas(): return next((n.get('text') for n in nodos() if n.get('text', '').startswith('Partes marcadas')), '')
u1 = tp(); toca('Marcar punteo aquí'); toca('Marcar punteo aquí'); ok(bool(halla('ya está marcada')) and marcadas().endswith(': 1'), 'no marca dos veces lo mismo')
sh(f'input tap {m[0]+(m[2]-m[0])*6//10} {ym}'); time.sleep(1); u2 = tp(); ok(u2 > 18, f'la barra lleva lejos: {u2}'); toca('Marcar punteo aquí'); ok(marcadas().endswith(': 2'), 'dos partes marcadas a la vez'); sh(f'input tap {m[0]+(m[2]-m[0])*8//10} {ym}'); time.sleep(1); toca('Marcar punteo aquí'); ok(marcadas().endswith(': 3'), 'tres partes'); foto('18_marcas')
toca('Repetir 4 segundos'); time.sleep(6); r = tp(); ok(u2 + 3 < r < u2 + 14, f'repite el pedazo: {r}'); foto('18b_repite'); toca('Repetir 4 segundos'); ini = tp(); toca('Tocar'); time.sleep(3); ok(tp() > ini + 1, 'toca desde la línea'); toca('Pausar'); q = tp(); time.sleep(1); ok(abs(tp() - q) < .11, 'pausa')
toca('Más corta 1', 3); toca('Más corta 1'); toca('Borrar la parte 2', 2); ok(marcadas().endswith(': 2') and bool(halla('· 3 s')), 'acorta una y borra otra sin tocar las demás'); foto('19_lista')
toca('Punteo', 0); ok(espera(lambda: logs('ONDA p lista'), 60), 'onda del punteo'); toca('Aquí no hay punteo', 5); time.sleep(1); foto('20_fallo'); sh('input keyevent 4'); time.sleep(3)
def aj():
    z = sh('ls /sdcard/Download/ReproductorJAT/Punteos/').strip().splitlines()[0]; adb('pull', '/sdcard/Download/ReproductorJAT/Punteos/' + z, '/tmp/pu.m4a'); import json; b = open('/tmp/pu.m4a', 'rb').read(); i = b.rfind(b'freeJATAJUSTES'); return json.loads(b[i+14:]) if i > 0 else {}
j = aj(); ok(len(j.get('ejemplos', [])) == 2 and len(j.get('fallos', [])) == 1 and -.02 < j['ejemplos'][0][0] - u1 < .12, f"marca justo en la línea ({u1}) y respaldo dentro del archivo: {j.get('ejemplos')} {j.get('fallos')}"); ok(sp.run(['ffmpeg', '-v', 'error', '-i', '/tmp/pu.m4a', '-f', 'null', '-'], capture_output=True).returncode == 0, 'el archivo sigue sano')
toca('Escuchar punteo y rasgueo', 5); time.sleep(3); ok(marcadas().endswith(': 3'), 'al volver recuerda las marcas'); toca('Volver a separar con estas marcas', 6); ok(espera(lambda: len(logs('LISTO p Himno')) == 2, 120), 'vuelve a separar con las marcas: ' + ' '.join(logs('PUNTEO en')[-1:])[-70:]); j = aj()
ok(any(x[0] <= j['ejemplos'][0][0] + .3 and x[1] >= j['ejemplos'][0][0] + 2.5 for x in j['tramos']), f"lo marcado queda como punteo: {j['tramos'][:4]}"); time.sleep(3)
foto('13_guitarra'); arriba(); toca('Volver a la lista'); toca('Partituras'); tx = ' '.join(n.get('text', '') for n in nodos()); ok('Himno' in tx and 'Canción de JAT 8D' not in tx, 'filtro Partituras'); foto('14_filtro'); toca('Todas')
# lo que separa JAT 8D aparece solo aquí
h2 = hashlib.sha1(f'otra.mp3|{os.path.getsize("/tmp/otra.mp3")}'.encode()).hexdigest()[:12]; adb('pull', '/sdcard/Download/JAT8D/Grabaciones separadas/' + f[0], '/tmp/pk.m4a'); adb('push', '/tmp/pk.m4a', f'/sdcard/Download/JAT8D/Grabaciones separadas/Pistas {h2} - otra.m4a'); escanea(); time.sleep(6)
ok(' '.join(n.get('text', '') for n in nodos()).count('6 pistas') == 2, 'lo que separó JAT 8D aparece solo'); foto('15_lista'); toca('Canción de JAT 8D'); ok(espera(lambda: sh('ls /sdcard/Download/ReproductorJAT/Guitarras/').count('Guitarra ') == 2, 200), 'prepara sola la guitarra para Tablaturas'); arriba(); toca('Volver a la lista')
toca('Más opciones'); foto('16_menu'); toca('Separar de noche'); time.sleep(1); ok('.Noche' in sh(f'dumpsys jobscheduler {P}'), 'trabajo nocturno programado')
sh(f'am force-stop {P}'); sh(f'am start -W -n {P}/.MainActivity'); time.sleep(4); ok(' '.join(n.get('text', '') for n in nodos()).count('6 pistas') == 2, 'al reabrir recuerda todo')
adb('push', 'pruebas/arpegios.mp3', '/sdcard/Music/arpegios.mp3'); sh('am broadcast -a android.intent.action.MEDIA_SCANNER_SCAN_FILE -d file:///sdcard/Music/arpegios.mp3')
for _ in range(6):
    escanea(); time.sleep(5); sh(f'am force-stop {P}'); sh(f'am start -W -n {P}/.MainActivity'); time.sleep(4)
    if halla('Arpegios'): break
else: print(sh('content query --uri content://media/external/audio/media --projection _display_name:title:duration:is_music'))
toca('Arpegios'); toca('Separar en 6 pistas'); ok(espera(lambda: logs('SEPARADA Arpegios'), 300), 'separa la canción de guitarra'); time.sleep(4)
import json; V = {tuple(v) for v in json.load(open('pruebas/arpegios.json'))}; toca('Crear partitura de guitarra', 6); ok(espera(lambda: logs('PARTITURA (guitarra)'), 120), 'partitura de guitarra: ' + ' '.join(logs('PARTITURA (guitarra)')[-1:])[-90:]); time.sleep(3); r3, F3, a3 = hoja(busca('(guitarra)')); ok(len(F3 & V) >= .85 * len(V), f'guitarra: {len(F3 & V)} de {len(V)} notas en su lugar exacto, sobran {len(F3 - V)}'); ok(a3[:4] == ['Am', 'F', 'C', 'G'], f'acordes: {a3}')
[sh('input swipe 100 1500 100 700 300') for _ in range(8)]; time.sleep(1); toca('🎓 Aprender a tocarla', 12); ok(bool(halla('Falta Tablaturas JAT')), 'sin Tablaturas JAT, ofrece descargarla'); toca('Ahora no')
print(adb('install', 'tablaturas.apk', t=200)); foto('25_aprender')
if P.replace('separadorpistas', 'tablaturas') in sh('pm list packages'):
    sh('pm grant ec.jat.tablaturas android.permission.READ_MEDIA_AUDIO'); toca('🎓 Aprender a tocarla'); time.sleep(5); ok('ec.jat.tablaturas' in sh('dumpsys activity activities | grep -i resumed'), 'abre la canción en Tablaturas JAT'); foto('26_tablaturas'); sh('input keyevent 3'); sh(f'am start -W -n {P}/.MainActivity'); time.sleep(2)
arriba(); n0 = len(logs('PARTITURA DIBUJADA')); foto('23_lista'); toca('👁 Ver', 4); ok(espera(lambda: len(logs('PARTITURA DIBUJADA')) > n0, 60), 'se ve la de guitarra'); time.sleep(2); foto('24_guitarra'); toca('Cerrar partitura')
# lo separado llega solo a Tablaturas JAT
ok(espera(lambda: any('MANDADA Arpegios' in l for l in logs('MANDADA')) and any('MANDADA Himno' in l for l in logs('MANDADA')), 300), 'manda solo lo separado: ' + ' | '.join(l[-40:] for l in logs('MANDADA')))
g_ = [l for l in sh('ls /sdcard/Download/ReproductorJAT/Guitarras/').splitlines() if 'alegr' in l.lower() or 'Himno' in l][0]; adb('pull', '/sdcard/Download/ReproductorJAT/Guitarras/' + g_, '/tmp/gu.m4a'); b = open('/tmp/gu.m4a', 'rb').read(); n = int.from_bytes(b[-12:-8], 'big'); x = zipfile.ZipFile(io.BytesIO(b[-12-n:-12])).read('partitura.xml').decode()
ok(b.endswith(b'JATFINH1') and '<part-name>Voz' in x and '<part-name>Bajo' in x, 'las notas van dentro de la guitarra: ' + ', '.join(re.findall('<part-name>(.*?)<', x))); ok(sp.run(['ffmpeg', '-v', 'error', '-i', '/tmp/gu.m4a', '-f', 'null', '-'], capture_output=True).stderr == b'', 'la guitarra sigue sana')
# varios instrumentos en una sola tablatura, de punta a punta
def en_tab(): return 'ec.jat.tablaturas' in sh('dumpsys activity activities | grep -i resumed')
if 'ec.jat.tablaturas' in sh('pm list packages'):
    arriba(); toca('Volver a la lista'); toca('Himno a la alegría'); toca('Hacer una sola tablatura', 2); ok(bool(halla('Elige los instrumentos')), 'sin elegir nada, explica cómo'); foto('33_explica'); toca('Entendido')
    for t in ('Voz', 'Bajo', 'Teclado', 'Batería'): toca('Solo ' + t, 1)
    foto('34_elegidos'); ok(bool(halla('🎸 Hacer tablatura: Voz + Bajo + Teclado')), 'la batería no entra'); toca('Hacer una sola tablatura', 2); time.sleep(1); foto('35_escribe')
    ok(espera(lambda: logs('JUNTAS'), 200), 'escribe los elegidos juntos: ' + ' '.join(logs('JUNTAS')[-1:])[-110:]); time.sleep(6); ok(en_tab() and bool(halla('¿Cómo hago tu pista?')), 'se abre en Tablaturas JAT y pregunta el nivel'); foto('36_nivel')
    toca('Fácil'); ok(espera(lambda: halla('Tu pista final está lista'), 40), 'una sola tablatura'); foto('37_lista'); toca('Ver'); time.sleep(2); foto('38_tablatura'); ok(bool(halla('Voz + Bajo')), 'dice qué instrumentos lleva')
    adb('pull', '/sdcard/Download/SeparadorJAT/Partituras/' + busca('(voz y bajo y teclado)'), '/tmp/j.mxl'); r = ET.fromstring(zipfile.ZipFile('/tmp/j.mxl').read('partitura.xml').decode())
    v = [12 * (int(n.find('pitch/octave').text) + 1) + dict(C=0, D=2, E=4, F=5, G=7, A=9, B=11)[n.find('pitch/step').text] + int(n.findtext('pitch/alter', '0')) for n in r.find('part').iter('note') if n.find('pitch') is not None and 'stop' not in [t.get('type') for t in n.findall('tie')]]
    k = sum(m.size for m in difflib.SequenceMatcher(None, v, M, False).get_matching_blocks()); ok(k >= .9 * len(M), f'la voz va completa en la hoja junta: {k} de {len(M)}')
    # y dentro de Tablaturas se escogen sin volver al Separador
    [sh('input keyevent 4') or time.sleep(1.5) for _ in range(2)]; [sh('input swipe 100 1500 100 900 400') for _ in range(2)]
    if toca('Escoger instrumentos', 8): ok(espera(lambda: halla('Hacer mi pista final'), 30), 'en Tablaturas se escogen los instrumentos'); foto('38b_mesa')
    # otra combinación sale rápido (ya escuchó) y, si uno se va a otra app, se abre al volver
    sh('input keyevent 3'); sh(f'am start -W -n {P}/.MainActivity'); time.sleep(2); arriba(); toca('Solo Bajo', 1); t0 = time.time(); [sh('input swipe 100 1500 100 900 400') or time.sleep(.7) for _ in range(3) if not halla('Hacer una sola tablatura')]; b_ = halla('Hacer una sola tablatura'); sh(f'input tap {(b_[0]+b_[2])//2} {(b_[1]+b_[3])//2}; input keyevent 3'); ok(espera(lambda: len(logs('JUNTAS')) == 2, 60), f'otra combinación: {time.time() - t0:.0f} s'); time.sleep(2); ok(not en_tab(), 'no salta encima de otra app'); sh(f'am start -W -n {P}/.MainActivity'); time.sleep(5); ok(en_tab(), 'al volver se abre la tablatura'); foto('39_vuelve')
    sh('input keyevent 3'); sh(f'am start -W -n {P}/.MainActivity'); time.sleep(2)
else: ok(False, 'Tablaturas JAT no se pudo instalar en el simulador')
arriba()
# las seis partituras de una vez
toca('Volver a la lista'); toca('Himno a la alegría'); toca('Crear las 6 de una vez', 7); time.sleep(2); foto('25_seis'); ok(espera(lambda: logs('de 6') and 'ESCRITAS' in logs('de 6')[-1], 400), 'escribe las seis: ' + ' '.join(logs('ESCRITAS')[-1:])[-30:]); time.sleep(3); foto('26_seis_listas')
z = sh('ls /sdcard/Download/SeparadorJAT/Partituras/'); print(z); ok('(batería)' in z and '(voz)' in z and '(bajo)' in z, 'hay hoja de voz, bajo y batería'); adb('pull', '/sdcard/Download/SeparadorJAT/Partituras/' + busca('(batería)'), 'capturas/bateria.mxl')
for t in ('Entendido',):
    if halla(t): toca(t)
# 🎺 trompetas y violines: una canción sin nada en «Otros», y otra inventada con guitarra, trompeta y violín
import numpy as np
def baja(q): [sh('input swipe 100 1500 100 900 400') or time.sleep(.6) for _ in range(9) if not halla(q)]
arriba(); baja('Separar trompetas'); foto('40_boton'); toca('Separar trompetas'); time.sleep(1); foto('41_aviso'); ok(bool(halla('Falta bajar una pieza')), 'avisa cuánto va a bajar'); toca('Bajar y separar')
ok(espera(lambda: halla('casi en silencio'), 240), 'sin nada que separar, lo dice'); foto('42_silencio'); arriba(); toca('Volver a la lista')
adb('push', 'pruebas/trompeta.mp3', '/sdcard/Music/')
for _ in range(8):
    escanea(); time.sleep(5); sh(f'am force-stop {P}'); sh(f'am start -W -n {P}/.MainActivity'); time.sleep(4)
    if halla('Trompeta y violín'): break
n0 = len(logs('SEPARADA')); toca('Trompeta y violín'); toca('Separar en 6 pistas'); ok(espera(lambda: len(logs('SEPARADA')) > n0, 300), 'separa la canción con trompeta'); time.sleep(3); espera(lambda: logs('MANDADA Trompeta'), 120); time.sleep(2)
arriba(); baja('Separar trompetas'); toca('Separar trompetas'); ok(not halla('Falta bajar'), 'el motor ya no se baja otra vez'); ok(espera(lambda: halla('Separando trompetas'), 60), 'dice cómo va'); foto('43_avance'); toca('Detener trompetas'); time.sleep(8); ok(not logs('VIENTOS'), 'se puede detener')
baja('Separar trompetas'); toca('Separar trompetas'); sh('input keyevent HOME'); ok(espera(lambda: logs('VIENTOS'), 300), 'sigue y termina en segundo plano: ' + ' '.join(logs('VIENTOS')[-1:])[-90:]); sh(f'am start -W -n {P}/.MainActivity'); time.sleep(4)
arriba(); foto('44_siete'); ok(bool(halla('Siete pistas')) and bool(halla('Solo Trompetas')) and bool(halla('Solo Violines y otros')), 'salen trompetas y violines'); toca('Solo Trompetas'); arriba(); toca('Tocar las pistas'); time.sleep(4); a = t_(); time.sleep(3); ok(a != t_(), 'suenan'); foto('45_solo_trompetas'); toca('Pausar'); toca('Oír todas', 2)
D_ = '/sdcard/Download/JAT8D/Grabaciones separadas/'; w = next((l for l in sh(f'ls "{D_}"').splitlines() if l.startswith('Vientos ')), ''); adb('pull', D_ + w, '/tmp/w.m4a')
def son(f, c): return np.frombuffer(sp.run(['ffmpeg', '-v', 'error', '-i', f, '-ac', str(c), '-ar', '16000', '-f', 's16le', '-'], capture_output=True).stdout, '<i2').reshape(-1, c).astype(float)
W = son('/tmp/w.m4a', 2); R = [son(f'pruebas/solo_{q}.mp3', 1)[:, 0] for q in ('trompeta', 'violin')]; L_ = min(len(W), *map(len, R)) - 4000
def par_(a, b): return max(abs(np.dot(a[2000:L_], b[2000 + d:L_ + d])) / np.sqrt(np.dot(a[2000:L_], a[2000:L_]) * np.dot(b[2000 + d:L_ + d], b[2000 + d:L_ + d])) for d in range(-900, 900))
c_ = [[par_(W[:, k], r) for r in R] for k in (0, 1)]; ok(c_[0][0] > .8 and c_[0][0] > c_[0][1] + .3 and c_[1][1] > c_[1][0] + .2, f'parecido: trompetas {c_[0][0]:.2f} con la trompeta y {c_[0][1]:.2f} con el violín; violines {c_[1][1]:.2f} con el violín y {c_[1][0]:.2f} con la trompeta')
ok(espera(lambda: len(logs('MANDADA Trompeta')) == 2, 120), 'vuelve a mandar a Tablaturas con las trompetas'); G_ = '/sdcard/Download/ReproductorJAT/Guitarras/'; adb('pull', G_ + next(l for l in sh(f'ls {G_}').splitlines() if 'Trompeta' in l), '/tmp/gt.m4a'); b = open('/tmp/gt.m4a', 'rb').read(); k = int.from_bytes(b[-12:-8], 'big'); import io
x = zipfile.ZipFile(io.BytesIO(b[-12 - k:-12])).read('partitura.xml').decode(); ok(b.count(b'JATFINH1') == 1 and '<part-name>Trompetas' in x, 'en Tablaturas: ' + ', '.join(re.findall('<part-name>(.*?)<', x)))
baja('Crear partitura de trompetas'); foto('46_partituras'); toca('Crear partitura de trompetas'); ok(espera(lambda: logs('PARTITURA (trompetas)'), 120), 'partitura de trompetas'); time.sleep(3)
arriba(); toca('Volver a la lista'); toca('Himno a la alegría'); time.sleep(1)
# varias canciones: se marcan, Android mata la app a la mitad y la lista sigue
sh('input keyevent 4'); time.sleep(1); sh(f'am force-stop {P}')
for k in (1, 2, 3): sp.run(f'ffmpeg -v error -y -ss {k * 3} -i pruebas/alegria.mp3 -t {11 + k} -metadata title="Lote {k}" -metadata artist="Prueba" -b:a 96k /tmp/lote{k}.mp3', shell=True, check=True); adb('push', f'/tmp/lote{k}.mp3', '/sdcard/Music/')
for _ in range(8):
    escanea(); time.sleep(5); sh(f'am force-stop {P}'); sh(f'am start -W -n {P}/.MainActivity'); time.sleep(4)
    if sh('content query --uri content://media/external/audio/media --projection title').count('Lote') == 3: break
n0 = len(logs('SEPARADA')); foto('27_lista'); toca('Elegir varias'); time.sleep(1); toca('Marcar todas'); time.sleep(1); foto('28_elegir'); ok(bool(halla('Separar 3 canciones')), 'marca solo las que faltan'); toca('Separar 3 canciones'); time.sleep(2); foto('29_bateria'); ok(bool(halla('Que no se detenga')), 'explica cómo evitar que se cierre de noche'); toca('Ahora no'); time.sleep(3); foto('30_panel'); ok(bool(halla('de 3:')), 'dice en qué canción va')
sh('input keyevent HOME'); ok(espera(lambda: len(logs('SEPARADA')) == n0 + 1, 300), 'termina la primera'); time.sleep(3); adb('root'); time.sleep(4); pid = sh(f'pidof {P}').strip(); sh(f'kill -9 {pid}'); time.sleep(1); print('mató', pid)
solo = espera(lambda: len(logs('SEPARADA')) == n0 + 2, 90); print('Android la reabrió sola:', solo); print(chr(10).join(logs('Servicio')[-2:]))
if not solo: sh(f'am start -W -n {P}/.MainActivity')
ok(espera(lambda: len(logs('SEPARADA')) == n0 + 3, 300), 'aunque Android la mate, termina las tres'); sh(f'am start -W -n {P}/.MainActivity'); time.sleep(4); foto('31_listas'); ok(not halla('Detener la lista'), 'al terminar se quita el aviso')
toca('Más opciones'); time.sleep(1); toca('Por qué se cerró'); time.sleep(1); foto('32_porque'); ok(bool(halla('Entendido')) and '•' in ' '.join(n.get('text', '') for n in nodos()), 'dice por qué se cerró'); toca('Entendido')
sh(f'monkey -p {P} --throttle 60 --pct-syskeys 0 --pct-appswitch 0 -s 7 1200', t=300); time.sleep(2)
log = adb('logcat', '-d'); open('capturas/log.txt', 'w').write('\n'.join(l for l in log.splitlines() if 'SEPJAT' in l or 'AndroidRuntime' in l or 'chromium' in l or P in l)[-60000:])
ok(f'Process: {P}' not in log and f'ANR in {P}' not in log, '1200 toques al azar: no se cierra'); L.close(); sys.exit(1 if mal else 0)
