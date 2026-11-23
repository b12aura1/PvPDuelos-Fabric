# PvPDuelos Fabric

Mod visual de PvPDuelos para Minecraft Java 1.21.11. Incluye el menú de duelos, la selección de modos, los perfiles, las poses animadas y la pantalla VS. El plugin Paper gestiona las partidas, las colas, las arenas y el Elo, y se entrega por separado.

## Compilar

Necesitas JDK 21 y conexión a internet para la primera compilación. El proyecto incluye Gradle Wrapper.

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

1. Crea una instancia de Minecraft Java 1.21.11 con Fabric Loader 0.18.4 o posterior.
2. Instala Fabric API y Player Animation Library 1.1.11 para Minecraft 1.21.11.
3. Copia el JAR de PvPDuelos a la carpeta `mods` de la instancia.
4. Entra a un servidor con el plugin PvPDuelos y pulsa **K** para abrir el menú.

## Mapa del código

El código Java está en `client/src/main/java/net/pvpduelos/client/`:

- `DuelsClient.java`: punto de entrada del mod. Carga los ajustes y registra la tecla, el HUD y la red.
- `ClientSettings.java`: ajustes del jugador, guardados en `config/pvpduelos-client.json`.
- `menu/`: todo lo que depende del servidor.
  - `ServerBridge.java` recibe los mensajes de Paper (canales `pvpduelos:open`, `event`, `state`, `lobby`, `arena_open`, `duel_hud` y `team_hud`) y actualiza `Session.java`, que guarda el estado de la conexión y se vacía al desconectar.
  - `Menus.java` decide qué pantalla abre la tecla **K** y dibuja el HUD.
  - `DuelPanel.java` es la base de todas las pantallas: animaciones, barra lateral y tarjetas. Cada pantalla vive en su propio archivo (`LobbyScreen`, `ModesScreen`, `PartyScreen`, `ProfileScreen`, `KitScreen`, `StaffScreen`…).
- `hud/`: lo que se dibuja sobre el juego: búsqueda de partida, pantalla VS, HUD de combate, resultados y notificaciones.
- `ui/`: utilidades de dibujo sin estado del servidor: `UiKit` (formas, texto y colores), partículas, sonidos, insignias de rango, emblemas de modo y el escenario de skins con sus poses.
- `mixin/`: los tres mixins (desenfoque del menú, poses del modelo y rango sobre el jugador).

Los iconos, las texturas, las fuentes y los clips de animación están en `client/src/main/resources/assets/pvpduelos/`.
