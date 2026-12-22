# Control de Tráfico

Aplicación Android para registrar aforos vehiculares de forma manual o con apoyo de una cámara. Los registros se guardan localmente por sesión y se pueden exportar o compartir en CSV.

## Funciones

- Conteo manual de motos, mototaxis, autos, taxis, camionetas, combis, microbuses y camiones.
- Conteo automático con YOLO11/LiteRT. El modelo COCO incluido detecta motos, autos, microbuses (clase COCO `bus`) y camiones.
- Conteo por cruce de una línea virtual configurable.
- Historial de sesiones almacenado con Room.
- Exportación de una sesión o de todo el historial a CSV.
- Funcionamiento local; la aplicación no necesita una cuenta ni una clave de API.

Mientras se use COCO, mototaxi, taxi, camioneta y combi se registran manualmente. Los reportes siempre incluyen las ocho categorías. Los registros previos de cúster y bus se conservan como combi y microbús.

## Modelo personalizado de Ayacucho

El orden de clases del checkpoint de detección debe ser `0 MOTO, 1 MOTOTAXI, 2 AUTO, 3 TAXI, 4 CAMIONETA, 5 COMBI, 6 MICROBUS, 7 CAMION`.

Exporta el checkpoint `.pt` de YOLO11 a [LiteRT](https://docs.ultralytics.com/integrations/litert/) en formato de detección sin NMS. La app espera entrada RGB Float32 de 640 × 640 y salida Float32 `[1,12,8400]` con cajas XYWH normalizadas. Por ejemplo:

```text
yolo export model=best.pt format=litert imgsz=640
```

Guarda el archivo exportado en `app/src/main/assets/yolo11_ayacucho.tflite` y recompila. Si ese archivo no está presente, se usa `yolo11n.tflite` con el mapeo COCO.

## Requisitos

- Android Studio con Android SDK 36 instalado.
- JDK compatible con Android Gradle Plugin 9.1.
- Dispositivo o emulador con Android 7.0 (API 24) o superior.
- Cámara física para probar el modo automático.

En Windows, usa preferentemente una ruta sin tildes, por ejemplo `D:\control-trafico`. El proyecto incluye `android.overridePathCheck=true` para permitir la sincronización desde `control-tráfico`, pero el proceso aislado de pruebas de Gradle puede no encontrar sus clases cuando la ruta contiene caracteres no ASCII.

Si todavía no puedes mover la carpeta, puedes ejecutar temporalmente las pruebas desde una unidad virtual:

```powershell
subst T: "D:\control-tráfico"
T:\gradlew.bat testDebugUnitTest
subst T: /D
```

## Compilación

```powershell
.\gradlew.bat testDebugUnitTest
.\gradlew.bat assembleDebug
```

El APK de desarrollo se genera en `app/build/outputs/apk/debug/`.

Para firmar una versión de producción, define estas variables antes de ejecutar `bundleRelease`:

- `KEYSTORE_PATH`
- `STORE_PASSWORD`
- `KEY_ALIAS`
- `KEY_PASSWORD`

Si no están definidas, Gradle permite compilar la variante `release` sin firmar para validación local.

## Estructura

- `ui/`: pantallas Compose y estado de presentación.
- `camera/`: detector TFLite, seguimiento y cruce de línea.
- `data/`: entidades, DAO, base Room y repositorio.
- `util/CsvExporter.kt`: creación, guardado y uso compartido de CSV.
- `assets/yolo11n.tflite`: modelo ejecutado en el dispositivo.

Los aforos y nombres de observadores no se incluyen en las copias de seguridad del sistema. Antes de desinstalar la aplicación, exporta las sesiones que deban conservarse.

En el modo cámara, el indicador cambia de `CARGANDO IA` a `YOLO11 LISTO · N`. El número `N` muestra las detecciones vehiculares del último fotograma analizado. El conteo aumenta cuando el centro de una caja cruza la línea en la dirección seleccionada.
