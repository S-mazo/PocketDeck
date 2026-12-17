# PocketDeck — Stream Deck local de bolsillo para Windows 10 y Android

**PocketDeck** conecta un teléfono Android con un agente de Windows para controlar el audio, la reproducción y accesos configurados en el PC desde una red local. La conexión con el agente usa TLS y emparejamiento mediante QR. No se necesita una cuenta en la nube para esta comunicación.

1. **App Android (`app/`)** — Escrita en **Kotlin + Jetpack Compose + Material 3**, diseñada para uso cómodo con una mano: controles multimedia con carátula y selector de sesiones, volumen maestro y mezclador por aplicación, salidas de audio activas con 2 accesos rápidos favoritos, perfiles configurables («Música», «Noche», «Reunión»), botones personalizables del Deck y temas/fondos propios.
2. **Agente Windows 10 (`windows-agent/`)** — Escrito en **Rust**, se ejecuta en segundo plano desde la **bandeja del sistema** con consumo mínimo de RAM y CPU en reposo. Controla sesiones multimedia (WinRT GSMTC), volumen maestro y por aplicación (Core Audio COM) y cambio verificado de salida predeterminada (`IPolicyConfig`).

> **Estado del proyecto:** PocketDeck está en preparación para su primera publicación. La vista previa de Android utiliza datos simulados cuando no hay un PC conectado. Las funciones dependen del dispositivo, de la configuración de Windows y de las aplicaciones multimedia instaladas. La revisión de seguridad y algunas pruebas físicas siguen en curso.

> **Seguridad:** empareja únicamente dispositivos de confianza, utiliza una red privada y no expongas el puerto del agente a Internet. El agente puede controlar el PC y ejecutar acciones que configures. Consulta [SECURITY.md](SECURITY.md) para reportar problemas.

| Componente | Código | Compilación documentada |
|---|---|---|
| Android | [`app/`](app/) | Gradle / Android Studio |
| Agente de Windows | [`windows-agent/`](windows-agent/) | Rust / Cargo |

Las capturas y descargas se añadirán cuando se hayan preparado y verificado. Consulta [THIRD_PARTY.md](THIRD_PARTY.md) para los avisos de recursos de terceros y los elementos pendientes de revisión.

---

## 1. Compatibilidad de Windows 10 y versión mínima

### Cómo comprobar tu compilación de Windows 10 (`winver`)
1. Presiona **`Win + R`**.
2. Escribe **`winver`** y pulsa **Enter**.
3. Anota la **Versión** (por ejemplo `22H2`) y la **Compilación del SO** (por ejemplo `19045.xxxx`).

### Compilación mínima por función

| Función | API de Windows utilizada | Compilación mínima de Windows 10 | Comportamiento si no está disponible |
| :--- | :--- | :--- | :--- |
| Volumen maestro y silencio | Core Audio (`IMMDeviceEnumerator`, `IAudioEndpointVolume`) | **10240** (1507) | Muestra advertencia y mantiene operativos los demás controles. |
| Mezclador por aplicación | Core Audio (`IAudioSessionManager2`, `ISimpleAudioVolume`) | **10240** (1507) | Si ninguna app emite audio o no expone sesión, muestra lista vacía sin afectar el volumen general. |
| Cambio de salida predeterminada | COM `IPolicyConfig` encapsulada + verificación posterior | **10240 – 19045** (1507–22H2) | Si `IPolicyConfig` falla o Windows no confirma el cambio, informa el motivo y conserva la última salida confirmada. |
| Sesiones multimedia (título, artista, carátula, play/pausa, siguiente/anterior) | WinRT `GlobalSystemMediaTransportControls` (GSMTC) | **17763** (1809) | Si la compilación es inferior a `17763`, desactiva solo controles multimedia e informa la versión requerida; audio, salidas y botones siguen funcionando. |
| Notificaciones del sistema | Windows 10 Toast (`winrt-notification`) | **14393** (1607) | Si el usuario silencia notificaciones (Asistente de concentración), el agente sigue funcionando en silencio en la bandeja. |

### Detalle técnico: `IPolicyConfig` y aplicaciones con salida asignada manualmente
- **Interfaz no documentada encapsulada:** Windows 10 no ofrece una API Win32 pública para cambiar el dispositivo de reproducción predeterminado. El módulo aislado `policy_config` dentro de `windows-agent/src/windows_audio.rs` encapsula `CLSID_PolicyConfigClient` (`{870af99c-171d-4f9e-af0d-e63df40c2bc9}`) e `IPolicyConfig` (`{f8679f50-850a-41cf-9c72-430f290290c8}`) aplicando el cambio en los roles `eConsole`, `eMultimedia` y `eCommunications`. Inmediatamente después vuelve a consultar `IMMDeviceEnumerator::GetDefaultAudioEndpoint` para **confirmar** que Windows aplicó el cambio.
- **Apps con salida individual en Windows 10 (build 17134 / 1803+):** Si fijaste manualmente una salida para una app específica (por ejemplo Discord o un juego) en **Configuración → Sistema → Sonido → Preferencias de dispositivo y volumen de la aplicación**, Windows 10 **respeta esa asignación fija** aunque cambies la salida predeterminada desde PocketDeck. Para que dicha aplicación siga los cambios globales del Deck o de tus perfiles, selecciona **«Predeterminado»** para esa app en los ajustes de sonido de Windows.

---

## 2. Compilar e instalar el agente de Windows 10 (Rust)

### Requisitos previos en Windows 10
1. Instala **Visual Studio Build Tools 2022** con la carga de trabajo **«Desarrollo para el escritorio con C++»** (incluye Windows 10 SDK).
2. Instala **Rust** desde [https://rustup.rs](https://rustup.rs) (toolchain `x86_64-pc-windows-msvc`).

### Compilación en modo release (optimizado para baja RAM/CPU)
Abre PowerShell dentro de la carpeta exportada del proyecto:

```powershell
cd windows-agent
cargo build --release
```

El ejecutable final quedará en:
`windows-agent\target\release\pocketdeck-agent.exe`

### Instalador para Windows

El instalador permite elegir la carpeta de destino y activar opcionalmente **Iniciar PocketDeck con Windows**. También explica la integración opcional con SteelSeries Sonar e incluye un enlace oficial; no instala Sonar automáticamente. La instalación es por usuario y conserva los datos de `%APPDATA%\PocketDeck` al desinstalar. El menú Inicio incluye **Reparar PocketDeck**, que vuelve a abrir el instalador para restaurar los archivos.

Para compilar el instalador desde el código, construye primero el agente en modo release y ejecuta Inno Setup 7 sobre `windows-agent/installer/PocketDeck.iss`. El archivo resultante se genera en `windows-agent/target/installer/`.

### Instalación y arranque opcional con Windows
Si prefieres usar el ejecutable independiente sin instalador, sigue estos pasos:

1. Copia `pocketdeck-agent.exe` a una carpeta fija, por ejemplo:
   `C:\Users\<TU_USUARIO>\AppData\Local\Programs\PocketDeck\pocketdeck-agent.exe`
2. Ejecútalo con doble clic: aparecerá el **icono de PocketDeck en la bandeja del sistema** (junto al reloj).
3. *(Opcional)* Para iniciarlo automáticamente al encender el PC:
   - Presiona `Win + R`, escribe `shell:startup` y pulsa Enter.
   - Crea ahí un acceso directo apuntando a `pocketdeck-agent.exe`.
4. En la bandeja de Windows, haz clic derecho en PocketDeck y elige **Abrir configuración de PocketDeck**. En **Aplicaciones**, autoriza una app del menú Inicio o selecciona un .exe local. Puedes renombrarla o quitar su permiso sin desinstalarla. En Android, edita un botón del Deck y selecciona **Abrir aplicación**.

---

## 3. Configurar el Firewall de Windows (solo Red Privada)

Por defecto, el agente escucha en el puerto TCP `8443` sobre una dirección IPv4 privada. Una dirección privada por sí sola no identifica una red de confianza: comprueba la interfaz y utiliza además el firewall de Windows.

### Paso A: Verifica que tu Wi‑Fi esté marcada como Red Privada
Ve a **Configuración → Red e Internet → Wi‑Fi → Propiedades de la red** y selecciona **Privada** (no Pública).

### Paso B: Permite solo el ejecutable del agente en el perfil Privado

Comprueba si ya existe una regla para PocketDeck y evita duplicarla. En PowerShell como administrador, ajusta la ruta si instalaste el agente en otra carpeta:

```powershell
$agentPath = Join-Path $env:LOCALAPPDATA "Programs\PocketDeck\pocketdeck-agent.exe"
New-NetFirewallRule `
  -DisplayName "PocketDeck Local TLS (Red Privada)" `
  -Direction Inbound `
  -Program $agentPath `
  -Protocol TCP `
  -LocalPort 8443 `
  -RemoteAddress LocalSubnet `
  -Profile Private `
  -Action Allow
```

> Nunca abras esta regla para el perfil `Public` ni reenvíes puertos en tu router.

---

## 4. Compilar la app Android y generar una APK de prueba con Android Studio

### Opción A: Con Android Studio (interfaz gráfica)
1. Descomprime el proyecto exportado y ábrelo en **Android Studio** (**File → Open** seleccionando la carpeta raíz donde está `settings.gradle.kts`).
2. Espera a que finalice la sincronización de Gradle (**Gradle Sync**).
3. Para generar la APK de prueba:
   - Ve al menú superior **Build → Build Bundle(s) / APK(s) → Build APK(s)**.
   - Al terminar, haz clic en **locate** en la notificación inferior. La APK estará en:
     `app/build/outputs/apk/debug/app-debug.apk`
4. Transfiere `app-debug.apk` a tu celular Android (por cable USB o red local) e instálala (activa «Instalar apps desconocidas» solo para tu gestor de archivos), o presiona **Run ▶** con depuración USB activada.

### Opción B: Desde terminal (Windows/macOS/Linux)
```bash
./gradlew assembleDebug
```

En esta copia falta `gradlew.bat`. En PowerShell para Windows, con Java y el SDK de Android configurados, se ha utilizado:

```powershell
java -classpath gradle/wrapper/gradle-wrapper.jar org.gradle.wrapper.GradleWrapperMain :app:assembleDebug
```

---

## 5. Emparejamiento por código QR y revocación de dispositivos

### Emparejar tu celular Android
1. Conecta el PC con Windows 10 y el celular Android a la **misma red Wi‑Fi privada**.
2. En Windows 10, haz **clic derecho** en el icono de PocketDeck en la bandeja del sistema y elige **«Mostrar QR de emparejamiento»**.
   - Se generará un **código QR de un solo uso** (válido por 120 segundos) junto con la **huella SHA‑256 del certificado TLS** de tu PC.
3. En la app Android, entra en la pestaña **PC**, pulsa **«Escanear QR con la cámara»** (o pega el enlace `pocketdeck://pair?...`) y apunta al código en pantalla.
4. La app Android:
   - Verifica que la IP sea de red privada.
   - Fija (**certificate pinning**) la huella SHA‑256 incluida en el QR. Esto ayuda a detectar un certificado distinto después de escanear un QR auténtico; no sustituye la confianza en el QR ni una red confiable.
   - Canjea el código de un solo uso y guarda el token Bearer cifrado con **Android Keystore (AES‑256‑GCM)**.

### Revocar un celular desde Windows
1. Haz clic derecho en el icono de PocketDeck en la bandeja de Windows.
2. Ve a **Dispositivos emparejados → Revocar último teléfono emparejado**.
3. Windows cierra de inmediato el WebSocket con código `4401` y borra el hash del dispositivo en `%APPDATA%\PocketDeck\paired_devices.json`. La app Android mostrará **«Dispositivo revocado»** y bloqueará cualquier nuevo comando hasta volver a emparejar con un QR nuevo.

---

## 6. Cómo medir consumo de RAM y CPU en reposo (Windows 10)

Con `pocketdeck-agent.exe` ejecutándose en segundo plano y sin ningún teléfono enviando comandos:

### Desde el Administrador de tareas
1. Presiona `Ctrl + Shift + Esc` → pestaña **Detalles**.
2. Busca `pocketdeck-agent.exe` y observa las columnas **CPU** (debería marcar `00` en reposo) y **Memoria (espacio de trabajo privado activo)** (esperado: ~6–16 MB).

### Desde PowerShell (muestra promedio de 30 segundos en reposo)
```powershell
$proc = Get-Process pocketdeck-agent
$cpu1 = $proc.CPU
Start-Sleep -Seconds 30
$proc.Refresh()
$cpu2 = $proc.CPU
$ramMB = [math]::Round($proc.PrivateMemorySize64 / 1MB, 2)
$cpuPct = [math]::Round((($cpu2 - $cpu1) / (30 * [Environment]::ProcessorCount)) * 100, 3)
Write-Host "PocketDeck en reposo -> RAM privada: $ramMB MB | CPU promedio (30s): $cpuPct%"
```

---

## 7. Desinstalación limpia

### En Windows 10
1. Haz clic derecho en el icono de la bandeja y pulsa **Salir de PocketDeck**.
2. Elimina `pocketdeck-agent.exe` (y el acceso directo en `shell:startup` si lo creaste).
3. Elimina la carpeta de datos y certificados locales: `%APPDATA%\PocketDeck`.
4. Elimina la regla del firewall (PowerShell como Administrador):
   ```powershell
   Remove-NetFirewallRule -DisplayName "PocketDeck Local TLS (Red Privada)"
   ```

### En Android
- Mantén presionado el icono de **PocketDeck** → **Desinstalar**. Al desinstalar se borran automáticamente la base de datos Room local, las preferencias y la clave cifrada en Android Keystore.

---

## 8. Plan de pruebas reproducibles

### Pruebas automatizadas ejecutadas en este entorno (JVM + Robolectric)
Puedes volver a ejecutarlas en cualquier momento con:

```bash
./gradlew :app:testDebugUnitTest
```

Incluyen:
- **`AudioAndMediaControlTest.kt`**: pausa/reanudación, canción siguiente/anterior, cambio de sesión multimedia (Spotify ↔ Edge), ajuste y límites de volumen general, silencio/reactivación, volumen por aplicación, cambio entre dos salidas de audio y preservación del **último estado confirmado** cuando una salida está desconectada o falla.
- **`ProfilesAndDeckTest.kt`**: creación, persistencia local en Room y aplicación completa de perfiles («Música» y «Noche»), además de reordenamiento y ejecución de botones personalizados del Deck.
- **`ConnectionAndSecurityTest.kt`**: servidor local `MockWebServer` probando:
  - **Rechazo de un teléfono sin emparejar o revocado (`HTTP 401`)** sin entrar en bucles de reconexión.
  - **Reconexión automática** tras corte de red y resincronización del último estado confirmado.
  - Validación de red privada (acepta RFC1918, bloquea IPs públicas/metadatos).
  - Verificación de huella TLS SHA‑256 y persistencia cifrada de credenciales.
- **`PocketDeckRobolectricTest.kt`**: prueba de interfaz Compose en Robolectric verificando banner de modo simulado, botones táctiles de Play/Pausa, Silencio, salidas favoritas y aplicación de perfiles.

### Pruebas automatizadas del agente Rust (ejecutar en tu PC con Cargo)
```powershell
cd windows-agent
cargo test
```
Verifican el canje único del QR (rechaza reutilización), rechazo de tokens no emparejados y revocados, filtro de red privada RFC1918, lista blanca de aplicaciones y compatibilidad del protocolo JSON.

### Pruebas físicas obligatorias en tu PC con Windows 10 y celular Android
Algunas funciones requieren comprobaciones adicionales en cada combinación de Windows, dispositivo Android y hardware de audio:
1. **Multimedia real:** Abre Spotify y YouTube en Edge; cambia de sesión desde el celular y prueba Pausar, Reanudar, Siguiente y Anterior comprobando título, artista y carátula.
2. **Audio real y salidas físicas:** Ajusta el volumen y silencio desde el celular y verifica el icono de sonido de Windows; luego cambia volumen con el teclado/mouse en Windows y confirma que el celular lo refleja en ~1 s. Alterna entre tus 2 salidas físicas favoritas (ej. Parlantes ↔ Audífonos) y desconecta los audífonos USB para confirmar que Android reporta el error y conserva la última salida válida.
3. **Perfiles:** Aplica «Música» y «Noche» y verifica salida + volumen reales.
4. **Reconexión Wi‑Fi:** Apaga y vuelve a encender el Wi‑Fi del celular (o reinicia `pocketdeck-agent.exe`) y confirma que el indicador pasa de «Reconectando…» a «Conectado (TLS)».
5. **Rechazo de teléfono no emparejado / revocado:** Revoca tu celular desde la bandeja de Windows e intenta pulsar cualquier botón: debe mostrar «Dispositivo revocado» y no modificar el audio de Windows.
6. **Consumo en reposo:** Ejecuta el script de PowerShell de la sección 6 durante 30 segundos en reposo.


## Accesos de Windows y Mini Sonar

- En Windows abre el icono de bandeja de PocketDeck y entra a **Aplicaciones**
  para autorizar las que el teléfono puede abrir.
- En **Accesos táctiles** puedes crear un botón, ordenar varios pasos de apertura
  y asignarle un GIF local. Android lo muestra en **Accesos de Windows** mientras
  está conectado al PC. Los botones que ya existían en Android siguen separados.
- Para **Forzar cierre…**, abre primero la aplicación si es de Microsoft Store,
  elige su proceso en la lista y confirma la ruta exacta. La acción puede perder
  trabajo sin guardar y el acceso puede requerir editarse tras actualizar la app.
- Se admiten GIF de hasta 256 × 256 px y 1 MiB, sujetos a un límite de fotogramas.
  Se animan en Android 9 o posterior; Android 7 y 8 muestran el primer fotograma.
- **Inicio → Volumen de Windows → Mini Sonar** controla por separado el volumen y el mute de las
  salidas virtuales Gaming, Media, Aux y Chat que SteelSeries GG tenga activas.
  No modifica el enrutamiento a parlantes o audífonos ni los efectos de GG.

- **Inicio → Botones del Deck → Editar → Cambiar icono** ofrece un buscador
  sobre 56 iconos integrados, con búsqueda en español sin importar los acentos.
- En **Audio → Salidas de audio**, asigna cada salida al botón **A**, **B** o
  **C**. Aparecerá en **Inicio → Salidas favoritas**. En **Audio → Accesos
  de Inicio** puedes restablecer cada ranura a su selección automática.
  Si las tres están disponibles, las sugerencias son Sonar Chat, Gaming y Media.
  Asignar un favorito no altera el audio; tocarlo en Inicio sí cambia la
  salida predeterminada de Windows.

Los accesos nuevos usan la conexión TLS existente y el emparejamiento del
teléfono. El protocolo acepta un identificador de macro aprobado en el PC,
no rutas de archivos, PIDs o comandos que vengan del teléfono.


## Mando multimedia de Android

Con un PC real conectado, entra en **Audio → Mando multimedia de Android**
y actívalo. Android publica la canción y los controles de Windows como una
sesión remota, sin reproducir audio en el teléfono. Una pulsera compatible
puede usar los controles multimedia del sistema, pero la compatibilidad
depende del modelo y de la app que la conecta al teléfono. Para desactivarlo,
usa el mismo interruptor o la notificación de PocketDeck.


## Deck del celular en Windows

Con PocketDeck 1.3 y el agente actualizado, abre la app de Android y conéctala
al PC ya emparejado. En Windows, **Deck del celular** muestra los botones que
ya tenías, su orden y el tipo de acción. La lista se actualiza al agregar, editar,
mover o borrar botones en Android. Los perfiles y las acciones de esos botones
se siguen configurando y usando en el celular. Las macros de Windows se siguen
creando en **Accesos táctiles** y aparecen en Android como **Accesos de Windows**.

El PC conserva la última lista recibida de cada teléfono autorizado. Se
sincronizan solo nombres, etiquetas, tipo y orden de los botones; no se copian
perfiles, archivos, rutas de ejecutables ni comandos desde el celular.


## Licencia

El código de PocketDeck se distribuye bajo [GNU GPL versión 3 únicamente](LICENSE) (`GPL-3.0-only`). Los recursos de terceros conservan sus propias licencias y atribuciones; consulta [THIRD_PARTY.md](THIRD_PARTY.md). La revisión de compatibilidad de las dependencias sigue pendiente.
