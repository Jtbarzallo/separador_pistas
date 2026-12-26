# Bitácora — Separador de Pistas JAT

> 📌 **Regla fija de Jorge (24 dic 2026), para todas las aplicaciones:** estar siempre a la vanguardia.
> En cada cambio: hacer lluvia de ideas, buscar mejoras en cualquier aspecto (no solo las que pide Jorge), avisarle y proponerle innovaciones. Lo propuesto se anota en la lista de mejoras y lo hecho, aquí.

Cada cambio, de lo más nuevo a lo más antiguo. Antes de cada cambio se revisa esta bitácora y MEJORAS.md.

---

## 26 dic 2026 — 🎺 Trompetas y violines por separado
**Pedido de Jorge:** en «Abrázame» (Alejandro Fernández) las trompetas y los violines salen juntos en «Otros». Quiere cada uno por su lado.

**Lluvia de ideas → elegido:** un segundo motor que trabaja solo sobre «Otros» y saca los vientos; lo que queda son los violines y lo demás. Es el modelo «17_HP-Wind_Inst» de Ultimate Vocal Remover (Anjok07 y aufr33, licencia MIT). **Descartado:** el modelo de 53 instrumentos (pide 16 GB de memoria de video), servicios en internet (pago y privacidad) y hacerlo sobre la canción entera (medido peor).

**Más liviano:** 223 → 58 MB sin perder calidad; memoria 1240 → 510 MB con pedazos más cortos; las partes en silencio se saltan. No va dentro de la app: se baja una sola vez (modelos/vientos.onnx), así cada actualización no pesa más.

**Medido en la PC, con trompeta, violín y guitarra inventados y pasando por los dos motores:** trompeta de 4,3 a 7,1 dB de limpieza; violín de −4,7 a 2,5 dB. Se cuela un poco de uno en otro. Falta medir el tiempo en el Redmi.

**Respaldo:** archivo «Vientos …m4a» en Descargas/JAT8D/Grabaciones separadas, junto a las seis pistas, que no se tocan. Los dos sonidos sumados dan exactamente «Otros».

**Checklist**
- [x] Lluvia de ideas, licencia y lista de mejoras
- [x] Cuentas en Java iguales a las del programa original (pruebas/ProbarBandas.java)
- [x] Botón con explicación, aviso de los MB y de datos del celular
- [x] Lista de espera guardada; se detiene y sigue donde iba
- [x] Partitura de trompetas y de violines; llegan solas a Tablaturas JAT
- [x] Prueba de punta a punta en Android simulado
- [ ] Falta: que Jorge lo pruebe con «Abrázame»

## 26 dic 2026 — 🎸 Una sola tablatura con los instrumentos que elijas
**Pedido de Jorge:** no lee partituras. En cada canción manda un instrumento distinto (en «Ingrato Amor», voz y guitarra; en otras, el teclado) y quiere escoger cuáles van, para aprenderlos en una sola tablatura.

**Lluvia de ideas → elegido:** usar los mismos botones «Solo»: lo que se oye es lo que se aprende. Debajo, un botón verde que dice qué va a juntar. Se escribe una sola hoja con todos desde el mismo compás y se abre en Tablaturas JAT, que la vuelve tocable con una guitarra. **Descartado:** juntar hojas ya hechas (pueden empezar en distinto compás) y otra lista de casillas (repetía los botones).

**Se manda solo (segundo pedido del mismo día):** al terminar de separar, la app escucha los instrumentos y deja sus notas dentro del archivo de la guitarra (caja «free» al final, que los reproductores saltan). Tablaturas JAT ya lee ese archivo: ahí sale «🎚 Escoger instrumentos». Primero termina de separar toda la lista de espera, para no hacerla más lenta. También manda las canciones que ya estaban separadas. **Descartado:** avisar de una app a otra en segundo plano (Android y Xiaomi lo bloquean).

**Más liviano:** lo que ya se escuchó se guarda un tiempo, así probar otra combinación es rápido; si la hoja ya existe, se usa.

**Límites:** es un borrador: la app se equivoca en algunas notas. La batería no entra (no tiene notas para tocar). Necesita Tablaturas JAT 1.0.30 o más nueva.

**Respaldo:** la hoja queda en Descargas/SeparadorJAT/Partituras y la tablatura en Descargas/ReproductorJAT/Tablaturas.

**Checklist**
- [x] Lluvia de ideas y lista de mejoras
- [x] Botón con explicación; si no se eligió nada, dice cómo
- [x] Si uno se va a otra app mientras escribe, se abre al volver
- [x] Prueba en computadora: 30 canciones inventadas (pruebas/ProbarJuntas.java)
- [x] Prueba de punta a punta en Android simulado (pruebas/probar_app.py)
- [ ] Falta: que Jorge lo pruebe con «Ingrato Amor»

---

## 25 dic 2026 — 🎓 Aprender a tocarla
**Pedido de Jorge:** no entiende las partituras; quiere tablaturas o aprender paso a paso.

**Decisión:** no repetir otra app: Tablaturas JAT ya hacía tablaturas; allí se hizo la lección paso a paso. Aquí va el botón «🎓 Aprender a tocarla» en la tarjeta Guitarra: abre esa canción allá (extra «clave») y, si no hay tablatura, la hace sola.

**Checklist**
- [x] Botón con su explicación; si falta Tablaturas JAT o es vieja, ofrece descargarla
- [x] Aviso debajo de las partituras para quien no las lee
- [ ] Pendiente: pasar al Separador el oído de guitarra afinado en Tablaturas (rasgueo: 421 → 452 notas bien de 600)

---

## 25 dic 2026 — ⚡ Más rápido, lista de espera que no se pierde y partitura de cada pista
**Reporte de Jorge:** eligió unas 20 canciones y en toda la noche se separó una. Pidió acelerar la separación y partitura de las demás pistas. No entendió el botón "Agregar un archivo XML": **nunca suponer que entiende; decir para qué sirve cada cosa**.

**Causas en el código:** (1) la lista de espera vivía solo en la memoria: si Android cerraba la app, se perdía; (2) la separación corría con prioridad "de fondo", que Android manda a los núcleos lentos; (3) el motor pedía mucha memoria, motivo típico de cierre. No se confirmó cuál pasó esa noche: para eso está el menú "❓ Por qué se cerró la app".

**Lluvia de ideas → elegido:** transformada de Fourier 64×64 y dos señales por cada compleja; fijar lo que no depende de la canción (24 800 → 1 700 pasos); atención de a 2 cabezas; cruce entre pedazos de 1/8 en vez de 1/4. **Descartado:** modelo de menos pistas (perdería guitarra y teclado), servidor en internet (costo y privacidad), 8 bits (baja la calidad).

**Medido en la PC (mismo resultado: diferencia de −72 dB, no se oye):** 5,9 → 4,4 s por pedazo; memoria 848 → 356 MB; motor 136 → 63 MB; con el cruce de 1/8 hay cerca de 14 % menos pedazos. Falta medir en el Redmi.

**Checklist**
- [x] Motor nuevo dentro de la app (assets/seis.onnx): ya no se descarga aparte. Cómo se hizo: herramientas/
- [x] Lista de espera guardada; sigue al abrir la app, al reabrirla Android o con el vigilante de cada 15 min; segundo intento si falla; motivo escrito
- [x] Descansa si el celular pasa de 43 °C
- [x] Elegir varias, avance "Canción 3 de 20", permiso de batería explicado
- [x] Partitura de voz, bajo, batería (nuevo: Bateria.java), teclado, guitarra y otros; las 6 de una vez
- [x] Botón y textos de partituras explicados
- [ ] Falta: medir en el Redmi

**Respaldo:** pistas y partituras quedan en Descargas, como siempre. La lista de espera se guarda en la app (no en Descargas): si se desinstala, se vuelve a elegir.

---

## 24 dic 2026 (4) — 🎸🎹 Partitura de guitarra y de piano
**Pedido de Jorge:** la de voz y bajo le sirve, pero sería mejor guitarra o piano.

**Lluvia de ideas → elegido:** Basic Pitch (Spotify, Apache 2.0): lee varias notas a la vez y pesa 230 KB; va dentro de la app y no usa internet. Guitarra en un pentagrama; piano en dos (mano derecha e izquierda); nombre del acorde arriba. Voz y bajo se conserva.

**Medido con 5 canciones inventadas, con sonidos de guitarra y piano, ya separadas en pistas (notas en su lugar exacto del compás):**
| Canción | Guitarra | Piano |
|---|---|---|
| punteo | 97 de 97 (sobra 1) | |
| arpegio | 124 de 128 (sobran 38) | |
| arpegio + piano | 152 de 160 (sobran 93: son del piano) | 221 de 309 |
| rasgueo + piano | 420 de 600 | 448 de 702 |
| piano solo | | 134 de 174 |

Acordes: 189 de 200 medios compases contando cada canción una vez. Pulso exacto en las cinco.

**Decisión:** el separador reparte el piano entre teclado, guitarra y otros; por eso la partitura de piano junta las tres (es todo el acompañamiento para tocar en piano).

**Checklist**
- [x] Varias.java (arma las notas) y Notas.java (acordes, dos pentagramas, nombres de acordes)
- [x] Botones: Guitarra, Piano, Voz y bajo
- [x] Pruebas en el Android simulado con respuesta conocida
- [x] Arreglado en la pantalla de punteo (venía de la 1.0.11): al marcar después de mover con ±0,1 s, la línea volvía al sitio anterior y la marca quedaba corrida
- Ojo: .gitignore excluye *.onnx y *.mp3; los que van en el repositorio se agregan con `git add -f`
- [ ] Falta: oírla con una canción de Jorge; en música real va a fallar más que en la inventada

---

## 24 dic 2026 (3) — 🌊 Onda con lupa y varias partes marcadas
**Pedido de Jorge:** poner la canción exactamente donde empieza el punteo era difícil con la barra y los saltos de 5 s; y al marcar otra parte se borraba la primera. Probó dos muestras y aprobó la segunda.

**Lluvia de ideas → elegido:** arrastrar la onda bajo una línea fija; suena al arrastrar; imán al inicio de la nota; nota anterior/siguiente; ±0,1 s; repetir 4 s; barra con toda la canción; todas las marcas que quiera, cada una con su duración.

**Checklist**
- [x] Golpes.java: inicio de cada nota. Con respuesta conocida: 92 a 98 % de las notas del punteo, error de 2 a 3 ms
- [x] Onda.kt: onda, barra de toda la canción y Tocador (posición exacta; reemplaza MediaPlayer)
- [x] Aprende de todas las partes juntas. Medido con 10 guitarras inventadas: tramos de punteo bien encontrados 11 % sin marcas, 42 % con una de 4 s (como antes), 72 % con tres, 84 % con todas. La limpieza del sonido sube poco (de 0,4 a 1,7 dB con tres): falta mejorarla
- [x] "Aquí falló" también marca partes con duración. Las marcas de antes se siguen leyendo
- [x] Respaldo: las marcas se guardan dentro de los .m4a de punteo y rasgueo al cerrar, sin esperar a separar otra vez
- [ ] Falta: probar en el Redmi con "No Te Vayas Nunca"

---

## 24 dic 2026 (2) — 🎧 Varias pistas a la vez y punteo/rasgueo sin esperar
**Reporte de Jorge (Redmi, "No Te Vayas Nunca"):** "Punteo y rasgueo" llevaba más de una hora en 0 %. Pidió poder oír dos o más pistas a la vez.

**Causa del 0 %:** todo iba en una sola fila; el punteo esperaba a que terminaran las canciones que se estaban separando en 6 pistas, y la pantalla decía "0 %" en vez de "En espera".

**Checklist**
- [x] Dos filas en VozService: el punteo (corto) trabaja aunque se esté separando otra canción
- [x] Si algo espera, lo dice y detrás de cuál canción; el avance se ve con palabras y botón "Detener" aparte
- [x] "Solo" se puede marcar en varias pistas: suenan juntas; "Suenan: Voz + Guitarra"; botón "Oír todas"
- [x] De paso: al detener una canción avisaba "lista" (no lo estaba); y pedirla otra vez enseguida podía perderse
- [x] Pruebas nuevas: 2 y 3 pistas juntas; punteo que termina mientras se separa otra canción
- [ ] Falta: confirmar en el Redmi

---

## 24 dic 2026 — 🤖 Seis pistas con Demucs, canciones, pistas y partituras en un solo lugar
**Pedido de Jorge:** cambiar la separación de voz y guitarra por la de todas las pistas (Demucs), y poder ver las canciones, sus pistas y sus archivos XML.

**Lluvia de ideas → elegido:** guardar en el mismo formato y carpeta de JAT 8D (una sola separación sirve para las dos apps); seguir sacando la guitarra para Tablaturas JAT; escribir la partitura en el celular (Notas.java) con el pulso de la batería; ver la partitura dentro de la app sin internet (OpenSheetMusicDisplay, licencia BSD).
**Quitado:** el modelo aparte de voz (MDX, 67 MB) y "Voces con WiFi": ya no hacen falta. Las voces y guitarras que ya existían NO se borran.

**Checklist**
- [x] Seis.kt: motor de JAT 8D; sigue donde quedó si se detiene; usa el modelo de guitarra que ya estaba bajado
- [x] Pantallas: lista (Todas · Separadas · Partituras) y canción (tocar, Solo, Callar, partituras, guitarra)
- [x] Partitura de voz y bajo en .mxl; agregar XML propios; ver, abrir en MuseScore y enviar
- [x] Pruebas con respuesta conocida (música libre): bajo 120 de 120 notas; voz 104 de 116; ritmo del bajo exacto
- [x] Prueba completa en Android simulado, en cada compilación (pruebas/probar_app.py)
- [ ] Falta: probar en el Redmi con canciones reales. Con una canción real el pulso y el bajo salieron bien; el ritmo de la voz es aproximado

**Respaldo:** pistas en Descargas/JAT8D/Grabaciones separadas, guitarra en Descargas/ReproductorJAT/Guitarras, partituras en Descargas/SeparadorJAT/Partituras.

---

## 6 dic 2026 — 🎼 Punteo / Rasgueo
**Pedido de Jorge:** en "No te vayas nunca" (José Luis Perales) la guitarra separada tiene dos guitarras: una puntea y otra rasguea. Separándolas a mano (en el chat) se vio que el punteo va agudo (Si4–Re6) y el rasgueo grave (Mi3–La3): cuando entra el punteo, los agudos se duplican frente a los graves. Jorge dijo que hacerlo a mano con cada canción es molesto y eligió de la lluvia de ideas: 1 (automático), 2 (enseñar un ejemplo), 3 (revisar lados primero) y 10 (botón "aquí falló").

**Qué hace:** PunteoRasgueo.kt — 1ª pasada mide agudos/graves en cada ventana (FFT 4096, salto 512), decide los tramos con punteo (umbral automático = 1,8 × la mediana, o aprendido del 📌 ejemplo), aprende el sonido del rasgueo en los tramos sin punteo y, en los tramos con punteo, le resta ese sonido (desde 380 Hz, o desde la nota aprendida del ejemplo). Si cada guitarra está a un lado (diferencia de agudos entre lados > 1,5 veces) separa por lados. Revision.kt — pantalla para escuchar Punteo/Rasgueo/Guitarra, marcar ejemplo y fallos, y volver a separar.

**Checklist:** 1) MEJORAS.md y bitácora revisadas ✔ 2) probar el método en el chat con la canción real ✔ (v3 aprobada por Jorge: "está mejor") 3) código nuevo sin tocar la separación de voz/guitarra ✔ 4) respaldo: pistas en Descargas + ajustes dentro del .m4a ✔ 5) subir a GitHub ✔ 6) compilar en Actions 7) Jorge prueba en el celular

**Respaldo:** las pistas quedan en Descargas/ReproductorJAT/Punteos y /Rasgueos. Los ajustes (ejemplo, fallos, tramos) se guardan en la app y también dentro de las mismas pistas (caja "free" del .m4a): si se reinstala la app, se leen de ahí.

---

## 6 dic 2026 — v1: la separación sale del Reproductor
**Pedido de Jorge:** el Mixer DJ del Reproductor mezclaba bien al principio y empezó a cortarse cuando comenzó a separar voces y guitarra. Pidió una app aparte que haga lo mismo, y dejar la separación del Reproductor apagada.

**Qué hace:** lista la música del celular (misma consulta que el Reproductor), separa voz y guitarra con el código copiado del Reproductor, guarda en Descargas/ReproductorJAT con el mismo nombre y clave. 📶 Voces con WiFi con WorkManager. Botón para abrir el Reproductor.

**Antes (proyecto descartado):** primera idea con Flutter + servidor Python/Demucs. Se descartó porque el celular ya separa bien con los modelos ONNX del Reproductor.

**Checklist:** 1) MEJORAS.md ✔ 2) código de separación copiado sin cambios (solo el paquete) ✔ 3) pantalla nativa ✔ 4) workflow con registro de errores ✔ 5) subir a GitHub (cuando exista el repo) 6) compilar y que Jorge pruebe

**Respaldo:** las pistas quedan en Descargas/ReproductorJAT (fuera de la app). El ajuste de WiFi se vuelve a prender con un toque.

## 20 dic 2026 — 🔴 Ícono nuevo: sello de cera
- Ícono cambiado al sello de cera de JAT (dibujado por código, liviano): cera gruesa con relieve, brillo y burbujas; símbolo de la app en metal cromado. Colores por tipo: rojo = música, verde oscuro = estudio, azul = trabajo, negro = herramientas.
- Archivos: res/drawable/jat_sello_bg.xml, jat_sello_fg.xml, mipmap-anydpi-v26/jat_sello.xml y PNG por densidad (si es Android); .ico / favicon / sello.png según el programa. Los íconos viejos quedan sin usar.
