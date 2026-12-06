# Bitácora — Separador de Pistas JAT

Cada cambio, de lo más nuevo a lo más antiguo. Antes de cada cambio se revisa esta bitácora y MEJORAS.md.

---

## 6 dic 2026 — v1: la separación sale del Reproductor
**Pedido de Jorge:** el Mixer DJ del Reproductor mezclaba bien al principio y empezó a cortarse cuando comenzó a separar voces y guitarra. Pidió una app aparte que haga lo mismo, y dejar la separación del Reproductor apagada.

**Qué hace:** lista la música del celular (misma consulta que el Reproductor), separa voz y guitarra con el código copiado del Reproductor, guarda en Descargas/ReproductorJAT con el mismo nombre y clave. 📶 Voces con WiFi con WorkManager. Botón para abrir el Reproductor.

**Antes (proyecto descartado):** primera idea con Flutter + servidor Python/Demucs. Se descartó porque el celular ya separa bien con los modelos ONNX del Reproductor.

**Checklist:** 1) MEJORAS.md ✔ 2) código de separación copiado sin cambios (solo el paquete) ✔ 3) pantalla nativa ✔ 4) workflow con registro de errores ✔ 5) subir a GitHub (cuando exista el repo) 6) compilar y que Jorge pruebe

**Respaldo:** las pistas quedan en Descargas/ReproductorJAT (fuera de la app). El ajuste de WiFi se vuelve a prender con un toque.
