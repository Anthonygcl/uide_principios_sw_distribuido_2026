# Aprendizaje Autónomo 2 — Juego cliente–servidor con TCP/UDP y protocolo JSON

**Estudiante:** Anthony Gonzalo Criollo Lasso · **Universidad:** UIDE
**Asignatura:** Principios de Sistemas de Software Distribuido · **Docente:** Flavio Eduardo López Vasco

**Video de demostración:** `ENLACE_AL_VIDEO` *(reemplazar por el enlace del video)*

---

## 1. Descripción

Juego de adivinanzas **«Adivina el personaje»** con arquitectura cliente–servidor en Java.

* El **servidor** guarda 10 personajes; cada uno tiene **4 frases** (pistas) y **una imagen**.
* El **cliente** (interfaz gráfica Swing) se conecta, envía su nombre y recibe la **imagen y la primera frase** de un personaje. La imagen llega **pixelada** y se va aclarando con cada pista (`more`), de modo que la imagen también es una pista.
* El jugador tiene **1 minuto** para acertar **3 personajes distintos**. Puede usar tres comandos:

| Comando | Qué hace |
|---|---|
| `guess` | Intenta adivinar el personaje de la frase actual (se escribe el nombre). |
| `more`  | Pide otra frase del mismo personaje (máximo 4). |
| `next`  | Cambia a otro personaje sin sumar puntos. |

* Al acertar se **revela la imagen completa** del personaje y aparece uno nuevo.
* Si acierta los 3 a tiempo, el servidor envía la **imagen de felicitación**; si se acaba el minuto, la **imagen de derrota**.
* Al terminar la partida el servidor **pregunta si se quiere seguir jugando**. Si la respuesta es no, cierra la conexión de **ese cliente** y **sigue disponible** para los demás.
* Hay **puntaje** (a más intentos, menos puntos) y un **marcador** que se muestra al empezar y al terminar. El marcador es **persistente**: se guarda en `leaderboard.json` y se recarga cuando el servidor arranca.
* La versión **UDP** es reducida: el cliente envía su nombre y el servidor responde con una imagen.

La comunicación usa un **protocolo JSON** propio (sección 6). Las imágenes viajan dentro del JSON codificadas en **base64**.

### Capturas

| Primera pista (imagen pixelada) | Tercera pista (imagen más nítida) |
|---|---|
| ![pista 1](docs/captura-pista1.png) | ![pista 3](docs/captura-pista3.png) |

| Acierto (se revela el personaje) | Victoria |
|---|---|
| ![acierto](docs/captura-acierto.png) | ![victoria](docs/captura-victoria.png) |

| Derrota por tiempo | Cliente UDP |
|---|---|
| ![derrota](docs/captura-derrota.png) | ![udp](docs/captura-udp.png) |

---

## 2. Lista de verificación de requisitos

| # | Requisito | Estado | Dónde |
|---|---|:---:|---|
| 1 | Juego completo TCP en la carpeta `tcp/` | ✅ | `tcp/` |
| 2 | Versión reducida UDP en la carpeta `udp/` (cliente envía nombre, servidor responde con imagen) | ✅ | `udp/` |
| 3 | Carpeta `img/` con imágenes, incluidas felicitación y derrota | ✅ | `img/congratulations.png`, `img/defeat.png` |
| 4 | Host y puerto por defecto `localhost:8080` (configurables) | ✅ | `Protocol.DEFAULT_HOST/PORT`, `-Phost`, `-Pport` |
| 5 | Servidor con personajes, 4 frases e imagen por personaje | ✅ | `tcp/src/main/resources/characters.json`, `img/` |
| 5b | El servidor envía una imagen junto con la frase y el cliente muestra ambas | ✅ | `question` / `hint` con `image` (pixelada, más nítida por pista) |
| 6 | Cliente con interfaz gráfica | ✅ | `common/.../ui/ClientGui.java` |
| 7 | Comandos `guess`, `more`, `next` | ✅ | `ClientHandler.dispatch()` |
| 8 | 1 minuto para acertar 3 frases/personajes distintos | ✅ | `GameSession` + timeout del socket |
| 9 | Victoria → imagen de felicitación · derrota → imagen de derrota | ✅ | `ClientHandler.endGame()` |
| 10 | Al terminar pregunta si continuar; si no, cierra a ese cliente y el servidor sigue disponible | ✅ | `continue_prompt` / `continue` / `bye` |
| 11 | Protocolo JSON con tipos, campos del payload y mensajes de error | ✅ | `Protocol.java` y sección 6 |
| 12 | Puntaje (más intentos = menos puntos) | ✅ | `GameSession.worth()` |
| 13 | Marcador al inicio y/o al final | ✅ | `welcome` (inicio) y `game_over` (final) |
| 14 | Marcador persistente (puntos extra) | ✅ | `Leaderboard` → `leaderboard.json` |
| 15 | Configuración Gradle y ejecución con Gradle (TCP/UDP, cliente/servidor) | ✅ | `build.gradle`, `tcp/build.gradle`, `udp/build.gradle`, wrapper |
| 16 | README con descripción, checklist, ejecución, UML y protocolo con ejemplos y errores | ✅ | este archivo |
| 17 | Video de demostración (preferible con servidor remoto en una VM) | ⬜ | *pendiente: añadir el enlace arriba* |

---

## 3. Estructura del proyecto

```
Autonomo2/
├── build.gradle            Configuración común (Java 11, UTF-8)
├── settings.gradle         Módulos: common, tcp, udp
├── gradlew, gradlew.bat    Gradle Wrapper (no hace falta instalar Gradle)
├── README.md
├── img/                    Imágenes: 10 personajes + congratulations.png + defeat.png
├── docs/                   Diagramas UML (.mmd y .png) y capturas
├── common/                 Código compartido por TCP y UDP
│   └── src/main/java/common/
│       ├── protocol/       Protocol (tipos, errores, validación), ProtocolException
│       ├── util/           ImageUtil (base64), LineReader (líneas con límite), Log
│       └── ui/             ClientGui, PicturePanel, OutputPanel (interfaz Swing)
├── tcp/                    Juego completo
│   └── src/main/
│       ├── java/tcp/server/   GameServer, ClientHandler, GameSession, GameCharacter,
│       │                      CharacterRepository, Leaderboard, ImageEffects
│       ├── java/tcp/client/   GameClient
│       └── resources/characters.json
└── udp/                    Versión reducida
    └── src/main/java/udp/{server/UdpGameServer, client/UdpGameClient}
```

---

## 4. Requisitos y ejecución con Gradle

**Requisitos:** Java 11 o superior (`java -version`). No hace falta instalar Gradle: el *wrapper* (`gradlew`) lo descarga la primera vez. La interfaz gráfica requiere un entorno con pantalla.

> En Windows usa `gradlew.bat` en lugar de `./gradlew`. En Linux/macOS, si hace falta: `chmod +x gradlew`.

Ejecuta **siempre desde la raíz del proyecto** (donde está `build.gradle`): así el servidor encuentra la carpeta `img/` y crea `leaderboard.json`.

### Juego completo — TCP

```bash
# Terminal 1: servidor (puerto 8080 por defecto)
./gradlew runTcpServer

# Terminal 2: cliente con interfaz gráfica (localhost:8080 por defecto)
./gradlew runTcpClient
```

### Versión reducida — UDP

```bash
# Terminal 1: servidor
./gradlew runUdpServer

# Terminal 2: cliente
./gradlew runUdpClient
```

### Cambiar host y puerto

```bash
./gradlew runTcpServer -Pport=9000
./gradlew runTcpClient -Phost=192.168.1.50 -Pport=9000

./gradlew runUdpServer -Pport=9000
./gradlew runUdpClient -Phost=192.168.1.50 -Pport=9000
```

> **Windows PowerShell:** si el valor tiene puntos (una IP), ponlo entre comillas para que no se parta: `.\gradlew.bat runTcpClient "-Phost=192.168.1.50"`.

Opciones extra del servidor TCP: `-Pimg=ruta/a/img` (carpeta de imágenes) y `-Pboard=archivo.json` (dónde se guarda el marcador).

### Servidor remoto (máquina virtual)

1. En la VM: `./gradlew runTcpServer` (queda escuchando en el puerto 8080 hasta que se detenga con `Ctrl+C`).
2. Abrir el puerto: `sudo ufw allow 8080/tcp` (y `8080/udp` para la versión UDP).
3. En VirtualBox, adaptador de red en **Adaptador puente** (o reenvío de puertos). Ver la IP de la VM con `ip a`.
4. En el equipo cliente: `./gradlew runTcpClient -Phost=IP_DE_LA_VM`.

### Compilar sin ejecutar

```bash
./gradlew build
```

---

## 5. Cómo se juega

1. Escribe tu nombre (1–20 caracteres: letras, números, espacio, `_`, `.`, `-`) y pulsa **Entrar al juego**.
2. Aparecen las reglas, el marcador, la primera frase y la imagen (muy pixelada). La cuenta atrás de 60 s arranca en ese momento.
3. En el campo de texto escribe el nombre del personaje y pulsa **Adivinar** (o Enter). También se pueden escribir los comandos `more` y `next`, o usar sus botones.
   Cada `more` muestra otra frase y una imagen más nítida (6 → 12 → 24 → 48 celdas por lado).
4. Al acertar se **revela la imagen completa** del personaje (se mantiene 2 s) y aparece uno nuevo. Con 3 aciertos se gana.
5. Al terminar se muestra la imagen de victoria o derrota y el marcador; luego elige **Sí** o **No** para seguir jugando.

Las respuestas no distinguen mayúsculas, tildes ni signos (`spiderman!` = `Spider-Man`) y se aceptan alias (`Hombre Araña`, `Bruce Wayne`, `Diana`…).

### Puntaje

Cada personaje vale **100 puntos**, que bajan con cada intento:

```
puntos = 100 − 20 × (respuestas equivocadas) − 10 × (pistas extra pedidas con more)      mínimo 10
```

Si se gana, se suma además **1 punto por cada segundo que sobró** (bonus de tiempo). Si se pierde, solo cuentan los personajes ya acertados. El marcador ordena por puntaje (mayor primero), luego por quien ganó y luego por menor tiempo; muestra los 10 mejores.

Ejemplo: aciertas el 1.º a la primera (100), el 2.º tras pedir 1 pista y fallar 1 vez (70), el 3.º a la primera (100) con 57 s de sobra → 270 + 57 = **327 puntos**.

---

## 6. Diseño y UML

**Decisiones principales**

* **Un hilo por cliente** (`ClientHandler`): varios jugadores a la vez sin bloquearse.
* **El minuto lo controla el servidor** con el *timeout* del socket (`SO_TIMEOUT`): mientras se juega, cada lectura espera como máximo el tiempo restante, así que la derrota llega justo a los 60 s aunque el cliente no envíe nada.
* **Reglas separadas de la red:** `GameSession` no conoce sockets ni JSON (usa un reloj inyectable), lo que facilita probarla.
* **Máquina de estados** por conexión (`AWAIT_HELLO → PLAYING → AWAIT_CONTINUE`): un comando válido en el momento equivocado recibe `INVALID_STATE`.
* **Validación estricta:** todo mensaje se valida (JSON, `type`, campos y tipos) y recibe un `error` descriptivo; el servidor nunca se cae por un mensaje malformado. Líneas de más de 4096 caracteres se rechazan; la conexión inactiva fuera de partida se cierra a los 120 s.
* **Persistencia del marcador:** JSON en disco, escritura atómica (archivo temporal + renombrado), acceso `synchronized`.

### Diagrama de clases — servidor

```mermaid
classDiagram
    direction TB

    class GameServer {
        -port : int
        +run()
        +main(args)
    }
    class ClientHandler {
        -state : State
        -playerName : String
        +run()
        -dispatch(msg) boolean
        -endGame()
    }
    class GameSession {
        +NEEDED = 3
        +TIME_LIMIT_SECONDS = 60
        +start()
        +guess(answer) GuessOutcome
        +more() String
        +next()
        +checkExpired() boolean
        +worth() int
    }
    class CharacterRepository {
        +load(imgDir) CharacterRepository
        +all() List~GameCharacter~
    }
    class GameCharacter {
        -name : String
        -phrases : List~String~
        -imageBytes : byte[]
        +matches(answer) boolean
    }
    class Leaderboard {
        +add(entry) int
        +topJson(n) JSONArray
    }
    class Entry {
        -name : String
        -score : int
        -won : boolean
        -seconds : int
    }
    class UdpGameServer {
        +run()
        -handle(packet) byte[]
    }

    GameServer --> CharacterRepository : carga
    GameServer --> Leaderboard : comparte
    GameServer ..> ClientHandler : crea 1 hilo por cliente
    ClientHandler --> GameSession : 1 por partida
    ClientHandler --> Leaderboard : registra puntajes
    GameSession o-- GameCharacter : elige 3 distintos
    CharacterRepository *-- GameCharacter
    Leaderboard *-- Entry
```

### Diagrama de clases — cliente y código común

```mermaid
classDiagram
    direction TB

    class Listener {
        <<interface>>
        +onName(name)
        +onGuess(text)
        +onMore()
        +onNext()
        +onContinue(again)
        +onClose()
    }
    class ClientGui {
        +setMode(Mode)
        +println(text)
        +setImage(image)
        +startCountdown(seconds)
    }
    class PicturePanel
    class OutputPanel
    class GameClient {
        -readLoop(socket)
        -handle(msg)
    }
    class UdpGameClient {
        -exchange(name)
    }
    class Protocol {
        <<utility>>
        +DEFAULT_PORT = 8080
        +message(type, payload) JSONObject
        +error(code, text) JSONObject
        +parse(line) JSONObject
        +requireString(payload, key, max) String
        +requireName(payload) String
    }
    class ProtocolException {
        -code : String
        +getCode() String
    }
    class ImageUtil {
        <<utility>>
        +toJson(name, bytes) JSONObject
        +decode(json) BufferedImage
    }
    class LineReader {
        +readLine() String
        +discardPartial()
    }

    GameClient ..|> Listener
    UdpGameClient ..|> Listener
    GameClient --> ClientGui : usa
    UdpGameClient --> ClientGui : usa
    ClientGui *-- PicturePanel
    ClientGui *-- OutputPanel
    ClientGui ..> Listener : notifica al usuario
    Protocol ..> ProtocolException : lanza
```

### Diagrama de secuencia — una partida TCP

```mermaid
sequenceDiagram
    autonumber
    participant C as Cliente (GUI)
    participant S as Servidor (ClientHandler)
    C->>S: hello {name}
    S-->>C: welcome {reglas, marcador}
    S-->>C: question {frase 1, imagen oculta}
    loop hasta 3 aciertos o 60 s
        alt pide otra pista
            C->>S: more
            S-->>C: hint {frase n}
        else intenta adivinar
            C->>S: guess {answer}
            S-->>C: result {correct, points, imagen si acierta}
            S-->>C: question {nuevo personaje}
        else cambia de personaje
            C->>S: next
            S-->>C: question {nuevo personaje}
        end
    end
    S-->>C: game_over {won, score, imagen victoria o derrota, marcador}
    S-->>C: continue_prompt
    C->>S: continue {continue: true | false}
    alt true
        S-->>C: question (nueva partida)
    else false
        S-->>C: bye (se cierra este cliente, el servidor sigue activo)
    end
    Note over C,S: Cualquier mensaje inválido recibe {type:"error", payload:{code, message}} y la partida continúa
```

Los mismos diagramas, en PNG, están en [`docs/`](docs/): `uml-servidor.png`, `uml-cliente.png` y `uml-secuencia.png`.

---

## 7. Protocolo JSON

### 7.1 Formato general

Todo mensaje es un objeto JSON con dos campos:

```json
{ "type": "<tipo>", "payload": { ...campos propios del tipo... } }
```

* **TCP:** un mensaje por línea (JSON Lines), codificado en UTF-8 y terminado en `\n`. En la red cada mensaje va en **una sola línea**; en este documento se muestra con saltos solo para leerlo mejor. Tamaño máximo de un mensaje del cliente: 4096 caracteres.
* **UDP:** un mensaje por datagrama (máximo 65 507 bytes).
* `type` es obligatorio (texto). `payload` debe ser un objeto; si falta se toma como `{}`.

**Objeto imagen** (dentro de `payload.image`):

| Campo | Tipo | Descripción |
|---|---|---|
| `name` | string | Nombre del archivo. En `question`/`hint` es neutro (`"clue-1.png"`…`"clue-4.png"`) para no delatar al personaje; al acertar es el real, p. ej. `"spiderman.png"` |
| `format` | string | Formato, p. ej. `"png"` |
| `encoding` | string | Siempre `"base64"` |
| `data` | string | Bytes de la imagen en base64 |

**Entrada del marcador** (elementos de `payload.leaderboard`): `{ "rank": 1, "name": "Ana", "score": 359, "won": true, "found": 3, "seconds": 0, "date": "2026-12-08T15:36:31" }`

### 7.2 Mensajes del cliente al servidor

| `type` | Campos de `payload` | Cuándo se puede enviar |
|---|---|---|
| `hello` | `name` *(string, 1–20: letras, números, espacio, `_`, `.`, `-`)* | Al conectarse (una sola vez) |
| `guess` | `answer` *(string, 1–100)* | Durante la partida |
| `more` | *(vacío)* | Durante la partida |
| `next` | *(vacío)* | Durante la partida |
| `continue` | `continue` *(booleano `true`/`false`)* | Tras `continue_prompt` |
| `quit` | *(vacío)* | En cualquier momento; el servidor responde `bye` y cierra |

### 7.3 Mensajes del servidor al cliente

| `type` | Campos de `payload` | Descripción |
|---|---|---|
| `welcome` | `message`, `timeLimitSeconds`, `needed`, `totalHints`, `leaderboard[]` | Respuesta a `hello`: reglas y marcador inicial |
| `question` | `round`, `needed`, `hint`, `totalHints`, `phrase`, `image`, `worth`, `score`, `remainingSeconds` | Nuevo personaje (frase 1 + imagen muy pixelada). `worth` = puntos que daría acertar ahora |
| `hint` | `hint`, `totalHints`, `phrase`, `image`, `worth`, `remainingSeconds` | Respuesta a `more`: otra frase y la imagen más nítida |
| `result` | `correct`, `points`, `score`, `found`, `needed`, `remainingSeconds`, `message` y: si acierta → `character`, `image`; si falla → `worth` | Respuesta a `guess` |
| `game_over` | `won`, `reason` (`"completed"`/`"timeout"`), `score`, `timeBonus`, `found`, `needed`, `elapsedSeconds`, `rank`, `message`, `image`, `leaderboard[]`, `answer` *(solo en derrota: personaje pendiente)* | Fin de la partida con imagen de victoria o derrota |
| `continue_prompt` | `message` | Pregunta si se quiere jugar otra vez |
| `bye` | `message` | Despedida; el servidor cierra la conexión de ese cliente |
| `error` | `code`, `message` | Cualquier error (ver 7.5) |
| `image` *(solo UDP)* | `message`, `image` | Respuesta a `hello` en la versión UDP |

### 7.4 Ejemplos reales (TCP)

Las imágenes se abrevian con `...`; el marcador se recorta a una entrada.

**Inicio**

```json
C→S  {"type":"hello","payload":{"name":"Anthony"}}
S→C  {"type":"welcome","payload":{"message":"¡Hola, Anthony! Adivina el personaje a partir de su imagen y sus frases.","timeLimitSeconds":60,"needed":3,"totalHints":4,"leaderboard":[{"rank":1,"name":"Ana","score":359,"won":true,"found":3,"seconds":0,"date":"2026-12-08T15:36:31"}]}}
S→C  {"type":"question","payload":{"round":1,"needed":3,"hint":1,"totalHints":4,"phrase":"Crecí en una isla escondida donde solo viven mujeres guerreras.","image":{"name":"clue-1.png","format":"png","encoding":"base64","data":"iVBORw0KGgoAAAANSUhE..."},"worth":100,"score":0,"remainingSeconds":60}}
```

**Otra pista (imagen más nítida), fallo y cambio de personaje**

```json
C→S  {"type":"more"}
S→C  {"type":"hint","payload":{"hint":2,"totalHints":4,"phrase":"Mi madre es la reina Hipólita y mi nombre de princesa es Diana.","image":{"name":"clue-2.png","format":"png","encoding":"base64","data":"iVBORw0KGgoAAAANSUhE..."},"worth":90,"remainingSeconds":60}}

C→S  {"type":"guess","payload":{"answer":"nadie"}}
S→C  {"type":"result","payload":{"correct":false,"points":0,"score":0,"found":0,"needed":3,"remainingSeconds":60,"message":"Incorrecto, sigue intentando","worth":70}}

C→S  {"type":"next"}
S→C  {"type":"question","payload":{"round":1,"needed":3,"hint":1,"totalHints":4,"phrase":"Construí mi primera armadura en una cueva, con chatarra.","image":{"name":"clue-1.png","format":"png","encoding":"base64","data":"iVBORw0KGgoAAAANSUhE..."},"worth":100,"score":0,"remainingSeconds":60}}
```

**Acierto** (incluye la imagen del personaje)

```json
C→S  {"type":"guess","payload":{"answer":"Iron Man"}}
S→C  {"type":"result","payload":{"correct":true,"points":100,"score":100,"found":1,"needed":3,"remainingSeconds":60,"character":"Iron Man","message":"¡Correcto! Era Iron Man (+100 puntos)","image":{"name":"ironman.png","format":"png","encoding":"base64","data":"iVBORw0KGgoAAAANSUhE..."}}}
```

**Fin de la partida: victoria**

```json
S→C  {"type":"game_over","payload":{"won":true,"reason":"completed","score":359,"timeBonus":59,"found":3,"needed":3,"elapsedSeconds":0,"rank":2,"message":"¡Felicidades, Anthony! Adivinaste los 3 personajes. Puntaje: 359","image":{"name":"congratulations.png","format":"png","encoding":"base64","data":"iVBORw0KGgoAAAANSUhE..."},"leaderboard":[{"rank":1,"name":"Ana","score":359,"won":true,"found":3,"seconds":0,"date":"2026-12-08T15:36:31"}]}}
S→C  {"type":"continue_prompt","payload":{"message":"¿Quieres jugar otra vez? Responde con {\"continue\": true} o {\"continue\": false}"}}
C→S  {"type":"continue","payload":{"continue":false}}
S→C  {"type":"bye","payload":{"message":"¡Gracias por jugar, Anthony!"}}
```

**Fin de la partida: derrota por tiempo** (llega sola a los 60 s, aunque el cliente no envíe nada)

```json
S→C  {"type":"game_over","payload":{"won":false,"reason":"timeout","score":100,"timeBonus":0,"found":1,"needed":3,"elapsedSeconds":60,"rank":3,"message":"Se acabó el tiempo. Adivinaste 1 de 3. Puntaje: 100","answer":"Batman","image":{"name":"defeat.png","format":"png","encoding":"base64","data":"iVBORw0KGgoAAAANSUhE..."},"leaderboard":[ ... ]}}
```

### 7.5 Mensajes de error

Formato: `{"type":"error","payload":{"code":"<CÓDIGO>","message":"<texto para el usuario>"}}`.
Tras un error **la conexión sigue abierta y la partida continúa** (salvo `MESSAGE_TOO_LONG` y `SERVER_BUSY`, que cierran la conexión).

| `code` | Cuándo ocurre | Ejemplo de mensaje enviado → respuesta |
|---|---|---|
| `BAD_JSON` | La línea no es JSON válido | `hola esto no es json` → `{"type":"error","payload":{"code":"BAD_JSON","message":"El mensaje no es un JSON válido: A JSONObject text must begin with '{' at 1 [character 2 line 1]"}}` |
| `MISSING_FIELD` | Falta `type` o un campo obligatorio | `{"type":"hello","payload":{}}` → `{"type":"error","payload":{"code":"MISSING_FIELD","message":"Falta el campo 'name'"}}` |
| `INVALID_FIELD` | Campo con tipo o valor inválido (nombre con símbolos, `payload` que no es objeto, `continue` que no es booleano…) | `{"type":"hello","payload":{"name":"<b>"}}` → `{"type":"error","payload":{"code":"INVALID_FIELD","message":"El nombre debe tener de 1 a 20 caracteres: letras, números, espacio, '_', '.' o '-'"}}` |
| `UNKNOWN_TYPE` | El `type` no existe | `{"type":"volar"}` → `{"type":"error","payload":{"code":"UNKNOWN_TYPE","message":"Tipo de mensaje desconocido: 'volar'"}}` |
| `INVALID_STATE` | Comando válido pero en mal momento | `{"type":"guess","payload":{"answer":"x"}}` antes de `hello` → `{"type":"error","payload":{"code":"INVALID_STATE","message":"El comando 'guess' no es válido ahora (no hay una partida en curso). Estado actual: AWAIT_HELLO"}}` |
| `NO_MORE_HINTS` | `more` cuando ya se vieron las 4 frases | `{"type":"more"}` (5.ª vez) → `{"type":"error","payload":{"code":"NO_MORE_HINTS","message":"Ya viste las 4 frases de este personaje"}}` |
| `NO_MORE_CHARACTERS` | `next` sin otro personaje disponible | `{"type":"error","payload":{"code":"NO_MORE_CHARACTERS","message":"No hay otro personaje disponible"}}` |
| `MESSAGE_TOO_LONG` | Mensaje de más de 4096 caracteres (TCP) o 2048 bytes (UDP) | `{"type":"error","payload":{"code":"MESSAGE_TOO_LONG","message":"El mensaje supera los 4096 caracteres; se cierra la conexión"}}` |
| `SERVER_BUSY` | Hay 50 clientes conectados | `{"type":"error","payload":{"code":"SERVER_BUSY","message":"Servidor lleno, intenta más tarde"}}` |
| `IMAGE_TOO_LARGE` | *(UDP)* La imagen no cabe en un datagrama | `{"type":"error","payload":{"code":"IMAGE_TOO_LARGE","message":"La imagen no cabe en un datagrama UDP (...)"}}` |
| `SERVER_ERROR` | Fallo interno inesperado | `{"type":"error","payload":{"code":"SERVER_ERROR","message":"Error interno del servidor"}}` |

Ejemplo de `INVALID_STATE` durante la partida: enviar `hello` por segunda vez →
`{"type":"error","payload":{"code":"INVALID_STATE","message":"El comando 'hello' no es válido ahora (ya te presentaste). Estado actual: PLAYING"}}`

### 7.6 Estados de la conexión TCP

| Estado | Comandos aceptados | Siguiente estado |
|---|---|---|
| `AWAIT_HELLO` | `hello`, `quit` | `hello` → `PLAYING` |
| `PLAYING` | `guess`, `more`, `next`, `quit` | 3 aciertos o 60 s → `AWAIT_CONTINUE` |
| `AWAIT_CONTINUE` | `continue`, `quit` | `continue:true` → `PLAYING` · `continue:false` → conexión cerrada |

### 7.7 Protocolo UDP (versión reducida)

UDP no tiene conexión: cada datagrama es independiente y puede perderse. Solo existe un mensaje de petición.

```json
C→S  {"type":"hello","payload":{"name":"Anthony"}}
S→C  {"type":"image","payload":{"message":"¡Hola, Anthony! Tu imagen es: ironman.png","image":{"name":"ironman.png","format":"png","encoding":"base64","data":"iVBORw0KGgoAAAANSUhE..."}}}
```

El mismo nombre recibe siempre la misma imagen. Errores posibles: `BAD_JSON`, `MISSING_FIELD`, `INVALID_FIELD`, `UNKNOWN_TYPE` (cualquier tipo distinto de `hello`), `MESSAGE_TOO_LONG`, `IMAGE_TOO_LARGE`, `SERVER_ERROR`. Ejemplo:

```json
C→S  {"type":"guess","payload":{"answer":"x"}}
S→C  {"type":"error","payload":{"code":"UNKNOWN_TYPE","message":"El servidor UDP solo entiende 'hello' (recibido: 'guess')"}}
```

**Limitaciones de UDP que se tuvieron en cuenta:** el cliente espera la respuesta 2 s y **reintenta hasta 3 veces** si el datagrama se pierde; el tamaño del datagrama no puede pasar de ~64 KB, por eso las imágenes son pequeñas (≈ 5–8 KB) y el servidor comprueba el tamaño antes de enviar.

---

## 8. Pruebas realizadas

Se probó con un cliente de prueba por sockets (JSON a mano) y con la interfaz gráfica:

* Todos los códigos de error del protocolo (JSON inválido, campos faltantes o inválidos, tipo desconocido, estado inválido, 5.ª pista, mensaje demasiado largo).
* Partida ganada (puntaje, bonus de tiempo, imagen de felicitación) y derrota por tiempo recibida a los 60,0 s **sin que el cliente enviara nada**.
* Varios clientes al mismo tiempo; tras `continue:false` o `quit` el servidor sigue aceptando nuevos clientes.
* Persistencia: se detuvo y reinició el servidor y el marcador se recargó desde `leaderboard.json`.
* UDP: respuesta con imagen, errores, y cliente con el servidor apagado (3 reintentos y aviso).

---

## 9. Créditos

Los 10 personajes (Spider-Man, Batman, Iron Man, Superman, Thor, Hulk, Capitán América, Harry Potter, Katniss Everdeen y Mujer Maravilla) son personajes de películas; sus nombres y obras pertenecen a sus respectivos titulares y aquí se usan solo con fines académicos. Las frases del juego son de redacción propia. Las imágenes de `img/` (los 10 personajes, `congratulations.png` y `defeat.png`) fueron obtenidas de internet por el autor y se usan únicamente en este trabajo académico. Fuentes: *[completar: sitio web y fecha de consulta de cada imagen]*. Todas se convirtieron a PNG de 360×360 píxeles.

**Usar otros personajes:** el juego está dirigido por datos. Basta con editar `tcp/src/main/resources/characters.json` (id, nombre, alias aceptados, 4 frases e imagen) y copiar las imágenes a `img/` (PNG **real**, no un JPG o WebP renombrado; cuadradas y de menos de ~40 KB para UDP). No hay que tocar el código Java. Librería JSON: [org.json](https://github.com/stleary/JSON-java) 20231013.
