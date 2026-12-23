# Historial de cambios

## 1.8.4 — 2026-12-22

- Android: los perfiles de audio permiten elegir entre la salida general de Windows o la salida de Sonar para todos los canales (Gaming, Chat, Media y Aux), con volúmenes independientes por canal.
- Android: al aplicar un perfil se resuelve la salida por nombre si el identificador guardado ya no existe y se actualiza el perfil; el editor preselecciona la salida correcta.
- Android: arranque en frío más rápido al reemplazar Moshi/reflexión por `org.json` en el almacén seguro de credenciales, manteniendo el formato guardado.
- Android: 45 pruebas unitarias aprobadas; combinación Android 1.8.4 + agente Windows 1.7.0 probada en un teléfono físico.

## Sin publicar

- Android oculta los controles de Sonar cuando el PC no reporta funciones de Sonar disponibles, sin borrar la configuración guardada.

- El instalador explica la integración opcional con SteelSeries Sonar y permite abrir su página oficial.

- Se añadió un instalador de Windows por usuario con carpeta configurable, inicio automático opcional, reparación y desinstalación.

- Se preparó el proyecto Android y el agente Windows en un repositorio local conjunto.
- Se añadieron límites de conexiones, espera y tamaño de mensajes al servidor local; se admiten solicitudes HTTP fragmentadas.
- Se reforzó la gestión de revocaciones y conexiones simultáneas de dispositivos.
- Android informa si no puede guardar de forma segura la credencial de un emparejamiento.
- Se preserva el registro anterior de dispositivos si falla su actualización y se rechaza un registro dañado.
- En Windows, la identidad TLS se protege con permisos restringidos y se rechazan rutas de enlace o archivos con enlaces duros.
- Se adoptó GPL-3.0-only para el código y se añadieron los avisos de las fuentes tipográficas incluidas.

Las versiones anteriores y sus fechas no se han reconstruido a partir de un historial verificable.
