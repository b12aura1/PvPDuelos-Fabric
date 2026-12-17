# PvPDuelos Fabric

Mod visual para TryPvP en Minecraft Java 26.3. Incluye colas, perfiles, parties, poses y pantalla VS. La selección de modalidad y los cambios del kit usan los controles que ofrece el servidor.

## Compilar

Necesitas JDK 25 y conexión a internet para la primera compilación. El proyecto incluye Gradle Wrapper.

En PowerShell, desde la raíz del proyecto:

```powershell
.\gradlew.bat :client:build
```

En Linux o macOS:

```sh
sh ./gradlew :client:build
```

El JAR se genera en `client/build/libs/`.

## Instalar y usar

1. Crea una instancia de Minecraft Java 26.3 con Java 25 y Fabric Loader 0.20.1 o posterior.
2. Instala Fabric API 0.169.4 y Player Animation Library 1.3.0 para Minecraft 26.3.
3. Copia el JAR de PvPDuelos a la carpeta `mods` de la instancia.
4. Entra al lobby de TryPvP y pulsa **K** o usa la espada de la cola. Desde **Inicio → Editor de kits** puedes elegir y ordenar un kit. En **Inicio → Ajustes** puedes cambiar los efectos y el volumen de la interfaz.

Mod Menu 21.0.3 y OneConfig 1.11.2 para Minecraft 26.3 son opcionales. Ambos permiten abrir los ajustes del mod.

## Mapa del código

El código Java está en `client/src/main/java/net/pvpduelos/client/`:

- `DuelsClient.java`: punto de entrada del mod. Carga los ajustes y registra la tecla, el HUD y la red.
- `ClientSettings.java`: ajustes del jugador, guardados en `config/pvpduelos-client.json`.
- `menu/`: todo lo que depende del servidor.
  - `TryPvPBridge.java` enlaza los menús con los diálogos, inventarios y avisos de TryPvP. `Session.java` conserva el estado hasta la desconexión.
  - `Menus.java` decide qué pantalla abre la tecla **K** y dibuja el HUD.
  - `DuelPanel.java` es la base de todas las pantallas: animaciones, barra lateral y tarjetas. Cada pantalla vive en su propio archivo (`LobbyScreen`, `ModesScreen`, `PartyScreen`, `ProfileScreen`, `KitScreen`, `StaffScreen`…).
- `hud/`: lo que se dibuja sobre el juego: búsqueda de partida, pantalla VS, HUD de combate, resultados y notificaciones.
- `ui/`: utilidades de dibujo sin estado del servidor: `UiKit` (formas, texto y colores), partículas, sonidos, insignias de rango, emblemas de modo y el escenario de skins con sus poses.
- `mixin/`: integración con el renderizado de Minecraft, los diálogos y los inventarios del servidor.

Los iconos, las texturas, las fuentes y los clips de animación están en `client/src/main/resources/assets/pvpduelos/`.
