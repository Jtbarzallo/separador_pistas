# Lista de mejoras — Separador de Pistas JAT

Revisar esta lista antes de cada cambio y agregar aquí cada mejora nueva.

## Hechas
- [x] 2026-12-06: v1 — app aparte (pedido de Jorge: el Mixer del Reproductor se cortaba al separar dentro de él). Separa 🎤 voz y 🎸 guitarra con el mismo código del Reproductor (Separador.kt, MdxVoz.java, VozService.kt, VocesWifi.kt); guarda en Descargas/ReproductorJAT/Voces y /Guitarras con la clave que lee el Reproductor; 📶 voces con WiFi; buscar canciones; abrir el Reproductor; firma JanOceans

- [x] 2026-12-06: 🎼 Punteo / Rasgueo (ideas 1, 2, 3 y 10 de la lluvia de ideas): botón por canción cuando la guitarra ya está separada; busca solo los tramos de punteo (agudos que resaltan) y le quita el sonido del rasgueo; 📌 ejemplo para que aprenda; ↔ separa por lados si cada guitarra está a un lado; ⚠ marcar fallos (se coló rasgueo / no hay punteo / falta punteo) y volver a separar. Guarda en Descargas/ReproductorJAT/Punteos y /Rasgueos con los ajustes dentro del .m4a (respaldo)

## Pendientes
- [ ] 🎼 Que el Reproductor JAT y Tablaturas JAT usen las pistas de Punteo / Rasgueo
- [ ] 🎼 Idea 4: opción de pago con un modelo entrenado (Moises "Guitar Parts") si la calidad no alcanza
- [ ] 🎼 Ideas 6 y 7: separar pasando por las notas y los acordes (sirve también para Tablaturas JAT)
- [ ] Botón ⬇ "Actualizar" desde la app (como las otras apps JAT)
- [ ] Separar también batería, bajo, piano y otros (las 6 pistas) y guardarlas
- [ ] 📶 WiFi: favoritas primero (hoy va en orden alfabético; las favoritas están en el Reproductor)
- [ ] Opción "usar menos núcleos" para poder escuchar música mientras separa
