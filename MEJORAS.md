# Lista de mejoras — Separador de Pistas JAT

Revisar esta lista antes de cada cambio y agregar aquí cada mejora nueva.

## Hechas
- [x] 2026-12-06: v1 — app aparte (pedido de Jorge: el Mixer del Reproductor se cortaba al separar dentro de él). Separa 🎤 voz y 🎸 guitarra con el mismo código del Reproductor (Separador.kt, MdxVoz.java, VozService.kt, VocesWifi.kt); guarda en Descargas/ReproductorJAT/Voces y /Guitarras con la clave que lee el Reproductor; 📶 voces con WiFi; buscar canciones; abrir el Reproductor; firma JanOceans

- [x] 2026-12-06: 🎼 Punteo / Rasgueo (ideas 1, 2, 3 y 10 de la lluvia de ideas): botón por canción cuando la guitarra ya está separada; busca solo los tramos de punteo (agudos que resaltan) y le quita el sonido del rasgueo; 📌 ejemplo para que aprenda; ↔ separa por lados si cada guitarra está a un lado; ⚠ marcar fallos (se coló rasgueo / no hay punteo / falta punteo) y volver a separar. Guarda en Descargas/ReproductorJAT/Punteos y /Rasgueos con los ajustes dentro del .m4a (respaldo)
- [x] 2026-12-24: 🤖 las 6 pistas con Demucs, compartidas con JAT 8D; tocar, Solo y Callar; 🎼 partituras MXL (crear, ver, agregar, enviar); 🌙 separar de noche; 🔄 actualizar desde la app; menos núcleos si suena la mezcla
- [x] 2026-12-24: 🎧 Solo en varias pistas a la vez; punteo/rasgueo en su propia fila; aviso claro de "En espera"
- [x] 2026-12-24: 🌊 onda con lupa, imán, nota a nota, repetir y varias partes marcadas en Punteo / Rasgueo
- [x] 2026-12-24: 🎸🎹 partitura de guitarra y de piano, con los acordes escritos
- [x] 2026-12-25: 🎓 botón «Aprender a tocarla» (abre la lección en Tablaturas JAT)

- [x] 2026-12-25: ⚡ motor más rápido y con menos memoria; 📋 elegir varias y lista de espera que no se pierde; 🥁 partitura de cada pista, batería incluida; textos que explican para qué es cada botón

## Pendientes
- [x] 🎸 Una sola tablatura con los instrumentos que se elijan (26 dic, idea de Jorge)
- [x] 🎸 Lo separado llega solo a Tablaturas JAT (26 dic, idea de Jorge)
- [x] 🎺 Trompetas y violines por separado (26 dic, idea de Jorge)
- [ ] 🎺 Separar trompetas de varias canciones de una vez, y de noche (propuesta)
- [ ] 🎸 Limpiar las trompetas que se cuelen en la pista de Guitarra (propuesta)
- [ ] 🎻 Separar los violines del resto (acordeón, coros…) cuando haya un modelo que quepa en el celular (propuesta)
- [ ] 📊 Decir en cada pista cuánto suena («Teclado: casi no suena»), para saber cuáles elegir (propuesta)
- [ ] 🎼 Pasar a la partitura de guitarra el oído afinado en Tablaturas JAT (rasgueo 421 → 452 de 600)
- [ ] 🎼 Partitura solo del punteo (con la pista de punteo ya separada)
- [ ] 🐢 Partitura fácil: solo la melodía y los acordes, para tocar rápido
- [ ] 🎼 Limpiar mejor el punteo aprendiendo las notas de las partes marcadas (hoy mejora más dónde está que lo limpio que suena)
- [ ] 🌊 Llevar la onda con lupa a la pantalla de las seis pistas
- [ ] 🎼 Que el Reproductor JAT y Tablaturas JAT usen las pistas de Punteo / Rasgueo
- [ ] 🎼 Idea 4: opción de pago con un modelo entrenado (Moises "Guitar Parts") si la calidad no alcanza
- [ ] 🎼 Ideas 6 y 7: separar pasando por las notas y los acordes (sirve también para Tablaturas JAT)

## Propuestas de Claude (24 dic 2026, falta que Jorge elija)
- [ ] ▶ Seguir la partitura con una línea mientras suena la canción
- [ ] 📝 Escribir la letra debajo de las notas de la voz
- [ ] 💾 Guardar una mezcla (por ejemplo, sin voz) como canción

## Propuestas de Claude (25 dic 2026)
- [ ] ⚡ Llevar el motor rápido a JAT 8D (en su propio chat)
- [ ] 💾 Guardar una pista suelta como canción de audio (por ejemplo, solo la voz)
