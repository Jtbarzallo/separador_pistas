# Bitácora — Separador de Pistas JAT

> 📌 **Regla fija de Jorge (24 dic 2026), para todas las aplicaciones:** estar siempre a la vanguardia.
> En cada cambio: hacer lluvia de ideas, buscar mejoras en cualquier aspecto (no solo las que pide Jorge), avisarle y proponerle innovaciones. Lo propuesto se anota en la lista de mejoras y lo hecho, aquí.

Cada cambio, de lo más nuevo a lo más antiguo. Antes de cada cambio se revisa esta bitácora y MEJORAS.md.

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
