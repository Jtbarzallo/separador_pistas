# **Separador de Pistas JAT**

App Android que separa en el celular, sin servidor:

- 🎤 **La voz del artista** (modelo MDX-Net "Kim Vocal 2", 67 MB)
- 🎸 **La guitarra** (modelo HT-Demucs 6 pistas, 136 MB)

Los modelos se bajan **una sola vez** (desde los Releases del Reproductor JAT); después todo funciona sin internet.

## ¿Por qué una app aparte?

Antes la separación corría dentro del **Reproductor JAT** y le quitaba procesador y memoria a la música:
el Mixer DJ se cortaba. Ahora el Reproductor **solo lee** lo que esta app separa.

## Dónde guarda (respaldo)

| Pista | Carpeta | Nombre |
|---|---|---|
| Voz | `Descargas/ReproductorJAT/Voces` | `Voz <clave> - <canción>.m4a` |
| Guitarra | `Descargas/ReproductorJAT/Guitarras` | `Guitarra <clave> - <canción>.m4a` |

La `<clave>` es la misma que calcula el Reproductor (FNV-1a de `carpeta/archivo`), así el
Reproductor encuentra las pistas solas. Los archivos quedan aunque se desinstale cualquiera de las dos apps.

## Uso

1. Abre la app y da permiso para ver tu música.
2. En cada canción toca **🎤 Voz: separar** o **🎸 Guitarra: separar**. Sigue en segundo plano (notificación con avance). Toca el botón naranja para cancelar.
3. **📶 Voces con WiFi**: separa sola la voz de todas tus canciones cuando hay WiFi y batería.
4. **🎵 Reproductor** abre el Reproductor JAT → 🎸 Acordes → «Solo voz + guitarra».

> Mientras separa, el celular trabaja mucho: mejor no usar el Mixer DJ al mismo tiempo.

## Compilar

Cada cambio en `android/` compila solo en **Actions** y publica la APK en **Releases** (`SeparadorPistasJAT.apk`).
Si falla, el error queda en la rama `registro-compilacion` (archivo `errores.txt`).

---
JanOceans · JAT – Jorge Andrés Toledo · Cuenca, Ecuador · diciembre 2026
