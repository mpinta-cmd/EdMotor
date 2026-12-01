# EdMotor Automotriz

EdMotor es una aplicación Android para un taller automotriz y su catálogo de repuestos. El cliente puede consultar precios y existencias, hacer un pedido para recoger, reservar una cita y llevar el historial de sus vehículos. El dueño administra el inventario, atiende pedidos y citas, registra mantenimientos y consulta estadísticas del taller.

| Referencia | Versión de entrega |
| --- | --- |
| Aplicación | EdMotor Automotriz **1.0.29**, código de versión **30** |
| Rama | [`edmotor-acceso-invitado`](https://github.com/mpinta-cmd/EdMotor/tree/edmotor-acceso-invitado) |
| Paquete Android | `com.example.edmotor.online` |
| Dispositivo mínimo | Android 7.0, API 24 |
| API de EdMotor | [Servidor piloto en Render](https://edmotor-piloto.onrender.com/api/v1/health) |
| APK de entrega | `EdMotor-Internet-1.0.29.apk` (variante `onlineDebug`, 28,8 MB) |
| Código de la APK | Este commit de la rama, con la versión 1.0.29 |
| Último commit de pruebas de la entrega | [`96d8aaa` · Horarios visibles y ondas del micrófono](https://github.com/mpinta-cmd/EdMotor/commit/96d8aaa) |

**Contenido** · [Probar la app](#probar-edmotor-1029) · [Pantallas y roles](#pantallas-y-roles) · [Datos y arquitectura](#datos-y-arquitectura) · [APIs](#apis) · [Compilar](#compilar-desde-android-studio) · [Pruebas y sustentación](#pruebas-y-sustentación) · [Historial](#historial-de-la-versión)

## Probar EdMotor 1.0.29

1. Instala **`EdMotor-Internet-1.0.29.apk`**, el archivo entregado con el proyecto. La APK usa el piloto por HTTPS y funciona por Wi‑Fi o datos móviles. Si recibiste el código, sigue [Compilar desde Android Studio](#compilar-desde-android-studio) para generar tu APK.
2. Abre EdMotor. **Inicio** muestra de inmediato el catálogo. Prueba **radiador aveo**, toca un resultado y comprueba el precio y las unidades disponibles.
3. Entra a **Tu perfil → Crear perfil** para crear un cliente. Indica el nombre para mostrar, un nombre de usuario y una contraseña. El cliente y el dueño usan **Tu perfil → Iniciar sesión** para entrar a una cuenta existente. Al entrar desde Perfil, la primera pantalla es **Inicio**. Las credenciales de evaluación del dueño se comparten por un canal privado.
4. Para comprobar la separación de datos, crea dos cuentas ficticias, por ejemplo `cliente_demo_a` y `cliente_demo_b`, con vehículos distintos. En **Tu perfil → Cerrar sesión**, cambia de cuenta y revisa **Mi Garaje**, **Citas** e **Historial de fotos**.
5. Para probar el diseño horizontal en un teléfono, activa **Rotación automática** y gira el dispositivo.

La revisión del **30 de noviembre de 2026** confirmó 80 referencias en el piloto. Las existencias se actualizan con los movimientos del taller. La firma del APK entregado se usó para actualizar la instalación de prueba. Para instalar una actualización sobre el mismo paquete, usa el certificado correspondiente a esa instalación.

**SHA-256 de la APK entregada (1.0.29)**

```text
608D2020AB1D632BACE28154538583AA4437B20D0C9DB873D7BA9BB116297EE9
```

## Pantallas y roles

| Rol | Acceso y funciones principales |
| --- | --- |
| **Invitado** | Explora los repuestos y sus fichas, usa búsqueda y filtros, marca favoritos, prepara el carrito y consulta Testigos. El perfil ofrece crear cuenta o iniciar sesión. |
| **Cliente** | Finaliza pedidos, consulta sus compras, califica repuestos entregados, registra vehículos, solicita y consulta citas, confirma el kilometraje y consulta sus mantenimientos. Puede completar su perfil y consultar la ficha del taller. |
| **Dueño** | Registra, edita y desactiva repuestos, ajusta existencias, administra pedidos, citas y mantenimientos, consulta ventas e inventario, gestiona la ficha del taller y puede proteger el inventario con huella. |

La variante en línea sigue la apariencia clara u oscura del dispositivo. Las acciones de edición o confirmación, como editar un repuesto o abrir la ficha del cliente, se presentan en paneles inferiores. Al girar el dispositivo, las pantallas con suficiente espacio distribuyen su contenido en columnas.

### Inicio, búsqueda y ficha del repuesto

- Busca por varias palabras aunque aparezcan separadas, como **radiador aveo**. Combina categoría, **Vehículo y año** y **Solo disponibles**. **Favoritos** aparece cuando has guardado algún repuesto.
- El micrófono escribe lo reconocido en **Buscar repuestos** y actualiza el catálogo. Las ondas muestran cuándo está escuchando y reaccionan a la voz. El dictado admite pausas breves y se detiene al tocar el micrófono otra vez. Según el equipo, Android puede abrir su reconocimiento del sistema.
- La ficha muestra imagen, descripción, referencia, precio en pesos colombianos, existencias y, cuando hay reseñas, promedio y cantidad de valoraciones. Tocar la tarjeta abre el detalle. Al agregar, los controles **− / cantidad / +** permiten ajustar el carrito.
- La búsqueda y la barra inferior se pueden retraer al desplazar el catálogo en vertical cuando hay espacio para hacerlo. En horizontal la navegación se coloca al lado y la ficha presenta la foto junto a la información y los controles.

### Carrito, pedidos y calificaciones

1. Desde el **Carrito** revisa las unidades y pulsa **Ir a pagar**. Si estás como invitado, EdMotor solicita el acceso de cliente. El carrito y los favoritos preparados como invitado pasan a la cuenta en ese teléfono.
2. En **Finalizar compra** revisa el total y elige **Confirmar compra**. La modalidad actual es **Pagar al recoger** en el taller.
3. El servidor comprueba el precio y la disponibilidad, registra el pedido y descuenta las existencias en una sola transacción. Un identificador de solicitud permite recuperar o reintentar una confirmación sin descontar dos veces.
4. El dueño abre **Mi Garaje → Pedidos**. La secuencia habitual es **Por preparar → Listo para recoger → Pagado y entregado**. Al cancelar un pedido que aún está por preparar, el servidor devuelve las unidades al inventario.
5. Al volver a **Inicio** después de la entrega, al cliente le puede aparecer **Califica este repuesto**. También puede calificar o editar la calificación desde **Mis pedidos**. Cada cliente tiene una valoración por repuesto adquirido y entregado. EdMotor muestra el promedio y el número de valoraciones.

### Mi Garaje, kilometraje y mantenimiento

- **Cliente.** Registra vehículos con marca, modelo, año y placa. **Buscar modelos** consulta NHTSA vPIC y permite usar un resultado o escribir el modelo. En cada vehículo puedes consultar citas, odómetro e historial de mantenimiento.
- **Kilometraje y avisos.** El cliente puede confirmar el odómetro y registrar su último cambio de aceite o de correa de distribución, junto con el kilometraje del próximo cambio. El taller también puede registrar esos cambios en un informe. Los avisos indican si el servicio se acerca y pueden pedir al cliente confirmar el odómetro.
- **GPS automático.** Tras confirmar el kilometraje y conceder ubicación precisa, el cliente puede activar el seguimiento en un vehículo. Android ejecuta un servicio de ubicación con una notificación persistente. La distancia se muestra como estimación y el cliente puede corregirla confirmando el dato del tablero. El seguimiento depende de los permisos, la señal y de que Android mantenga el servicio activo. Puede desactivarse desde el vehículo.
- **Dueño.** Puede crear un informe asociado a una cita terminada o registrar el mantenimiento de un vehículo que llegó directamente al taller. Indica el trabajo, la mano de obra, los repuestos y sus costos. Al seleccionar **Descontar del inventario**, se restan únicamente las cantidades de los repuestos elegidos del catálogo.

### Citas y atención del taller

- El cliente entra a **Citas → Solicitar**, selecciona un vehículo, horario y motivo. Puede consultar el calendario, ver su próxima cita, reagendar o cancelar una cita activa. Una reprogramación hecha por el cliente vuelve a revisión del taller.
- El dueño revisa **Solicitudes**, confirma o rechaza, propone otro horario y marca **Terminar cita** cuando el vehículo está listo. El cliente puede consultar el estado y el informe registrado. La agenda usa la zona horaria de Colombia.
- Desde la cita el dueño puede abrir **Perfil del cliente** en una ficha inferior, ver el contacto asociado y elegir **Llamar** o **Mandar mensaje de WhatsApp** cuando hay un número disponible. El perfil permite guardar un teléfono alternativo.
- En horizontal el calendario y la agenda se muestran en dos paneles con desplazamiento independiente cuando el ancho lo permite.

### Perfil, ficha EdMotor y notificaciones

- **Tu perfil** muestra las iniciales o la foto de la cuenta. Permite editar teléfono, teléfono alternativo y nacimiento. El dueño también puede elegir la portada que comparte en la ficha del taller.
- Al deslizar de **Perfil** a **EdMotor**, el cliente puede ver el perfil compartido del taller, llamar, consultar **Acerca de nosotros** y abrir la ubicación en Google Maps. El dueño configura estos datos en **Editar ficha del taller**. Si guardó la población, el mapa muestra la zona real con la etiqueta **Ubicación aproximada**. La vista previa usa cartografía de OpenStreetMap.
- **Pedidos y citas.** El dueño recibe avisos de nuevas solicitudes; el cliente recibe cambios de estado y avisos para recoger. La app consulta el servicio autenticado de notificaciones y muestra avisos de Android. En segundo plano WorkManager programa consultas periódicas con red. El momento de entrega depende de Android y de la conexión.
- **Aceite y correa.** Los avisos de kilometraje pueden abrir el vehículo y pedir al cliente confirmar su lectura.
- **Cumpleaños.** Con la fecha guardada y el permiso habilitado, EdMotor programa un saludo local. Al tocarlo se abre **Perfil**, con la presentación de cumpleaños de la cuenta activa.

### Testigos, cámara y sensores

- **Consultar guía de testigos** permite buscar símbolos del tablero por nombre o sigla y ver posibles causas y acciones orientativas.
- Con el vehículo detenido, abre **Activar cámara** y encuadra los símbolos. **Escanear tablero** compara color y forma del fotograma con la guía en el dispositivo. Usa el manual del vehículo para confirmar la interpretación.
- En **Foto del tablero**, puedes confirmar o elegir el testigo asociado y vincular un vehículo de **Mi Garaje**. Pulsa **Guardar foto**. **Historial de fotos** recupera la imagen, la fecha y su asociación aunque se cierre y vuelva a abrir la app.
- El **acelerómetro** activa indicaciones como **Mantén el celular quieto** y **Listo para escanear**. El **sensor de luz ambiental** muestra **Poca luz ambiental** cuando el entorno dificulta ver el tablero. Android comprueba que el sensor existe y deja de leerlo al salir de la cámara. La captura manual sigue disponible en equipos con sensores limitados.
- La foto del tablero queda en el dispositivo. Las fotos de perfil, de portada y de los productos se gestionan mediante la API de EdMotor.

### Inventario, estadísticas y protección del dueño

- En **Inicio**, **Agregar repuesto** abre el formulario con descripción, categoría, precio, oferta, existencias e imagen. En la ficha, **Editar** actualiza el registro y **Desactivar** retira el producto del catálogo conservando su historial.
- **Estadísticas → Ventas** muestra ingresos cobrados, pedidos pagados, artículos vendidos, valor promedio y totales por período. **Inventario** muestra existencias y referencias agotadas o con poco stock. El dueño puede abrir el detalle de un repuesto desde el inventario.
- **Tu perfil → Huella para Inventario** permite activar la verificación de Android en dispositivos compatibles. **Usar contraseña de EdMotor** ofrece un acceso alternativo para el dueño. El servidor verifica el rol del dueño al recibir operaciones de inventario.

## Datos y arquitectura

El flujo de **Citas** muestra cómo se conectan las capas del proyecto:

```mermaid
flowchart LR
    UI["Pantallas Jetpack Compose"] --> VM["OnlineViewModel"]
    VM --> REP["OnlineAppointmentRepository"]
    REP --> RT["Retrofit"]
    RT --> API["FastAPI"]
    API --> DB["PostgreSQL"]
    VM <--> ROOM["Room · catálogo en caché"]
    UI --> PH["Room · historial de Testigos"]
    UI --> V["Retrofit · NHTSA vPIC"]
```

| Componente | Responsabilidad y ubicación |
| --- | --- |
| **Kotlin y Jetpack Compose** | Pantallas, navegación, estados y adaptación a vertical y horizontal. [Variante en línea](app/src/online/java/com/example/edmotor/online) · [Pantallas y componentes comunes](app/src/main/java/com/example/edmotor/ui) |
| **ViewModel y repositorios** | Coordinan lecturas, sesión y acciones. [OnlineViewModel](app/src/online/java/com/example/edmotor/online/OnlineViewModel.kt) · [Repositorio de citas](app/src/online/java/com/example/edmotor/online/OnlineAppointmentRepository.kt) |
| **Retrofit y JSON** | Comunicación con la API de EdMotor y el catálogo vPIC. [Contrato Android](app/src/online/java/com/example/edmotor/online/OnlineApi.kt) · [Consulta externa](app/src/online/java/com/example/edmotor/online/VehicleModelLookupRepository.kt) |
| **Room y almacenamiento del dispositivo** | Room conserva la copia del catálogo y los registros con JPEG. Carrito y favoritos se guardan en el teléfono por proyecto y perfil. [Repositorio de fotos](app/src/main/java/com/example/edmotor/dashboard/DashboardEvidenceRepository.kt) · [Carrito local](app/src/online/java/com/example/edmotor/online/OnlineCartStore.kt) |
| **Sesión** | El servidor verifica credenciales y roles. Android cifra los datos de sesión con Android Keystore. Al cerrar sesión se limpia el estado de la cuenta activa. [Sesión Android](app/src/online/java/com/example/edmotor/online/OnlineSession.kt) · [Autenticación del servidor](server/edmotor/auth.py) |
| **FastAPI y PostgreSQL** | Cuentas, taller, vehículos, mantenimientos, citas, catálogo, pedidos, calificaciones y avisos. [Servidor](server) · [Migraciones SQL](server/sql) · [Render](render.yaml) |
| **Hardware y tareas Android** | Cámara, acelerómetro, luz ambiental, micrófono, ubicación, biometría y notificaciones. [Testigos](app/src/main/java/com/example/edmotor/dashboard) · [Kilometraje](app/src/main/java/com/example/edmotor/mileage) |

Cuando falla una consulta, la app conserva los datos locales disponibles y permite reintentar. Sin conexión se puede consultar el catálogo en caché y el historial local de Testigos. Los pedidos, el inventario compartido, vPIC y los cambios de citas requieren acceso a sus servicios para completar la operación.

## APIs

### API propia de EdMotor

La API utiliza el prefijo `/api/v1`. El servidor del piloto se ejecuta en Render y usa PostgreSQL. El catálogo activo se puede consultar como invitado. Las operaciones de cuenta, taller e inventario verifican la sesión y los permisos correspondientes.

| Recurso | Rutas principales, relativas a `/api/v1` |
| --- | --- |
| Sesión | `POST /auth/register`, `POST /auth/login`, `GET /auth/me`, `POST /auth/logout` |
| Catálogo y fotos | `GET /products`, `POST /products`, `PUT /products/{id}`, `DELETE /products/{id}`, `POST /products/images` |
| Compra y gestión | `POST /orders/checkout`, `GET /orders`, `GET /orders/requests/{requestId}`, `POST /orders/{id}/decision` |
| Calificaciones | `GET /ratings/eligible`, `PUT /products/{id}/rating` |
| Citas | `GET /appointments`, `POST /appointments`, `PATCH /appointments/{id}`, `DELETE /appointments/{id}` |
| Vehículos y mantenimiento | `GET /vehicles`, `POST /vehicles`, `PATCH /vehicles/{id}/odometer`, `GET /maintenance`, `POST /appointments/{id}/maintenance`, `POST /vehicles/{id}/maintenance` |
| Perfil y taller | `GET /profile`, `PUT /profile`, `GET /workshop-profile`, `PUT /workshop-profile`, `GET /workshop-profile/map` |
| Estadísticas y avisos | `GET /statistics`, `GET /notifications` |

**Para demostrar el CRUD completo, usa Citas.** Desde un cliente con un vehículo de prueba, consulta la lista, solicita una cita, cambia el horario y cancélala. La cancelación de una cita activa ejecuta un borrado en PostgreSQL. En repuestos, la acción `DELETE` desactiva la referencia para mantener el historial del negocio.

### Segunda API · NHTSA vPIC

`GET https://vpic.nhtsa.dot.gov/api/vehicles/GetModelsForMakeYear/make/{marca}/modelyear/{año}?format=json`

Completa el modelo al registrar un vehículo. En **Mi Garaje → Registrar mi vehículo**, prueba **Toyota · 2021 → Buscar modelos → Corolla**. La pantalla muestra carga, resultados, falta de coincidencias y reintento ante errores. El modelo también puede escribirse a mano cuando vPIC carece de una referencia. [Documentación de NHTSA](https://vpic.nhtsa.dot.gov/api/)

## Compilar desde Android Studio

1. Clona la rama de entrega y abre el directorio que contiene `settings.gradle.kts`.

   ```powershell
   git clone --branch edmotor-acceso-invitado https://github.com/mpinta-cmd/EdMotor.git
   cd EdMotor
   ```

2. Usa Android Studio con el SDK de Android **API 37** y un JDK compatible con el Gradle del proyecto. La compilación verificada usó el JetBrains Runtime de Android Studio, Gradle **9.6.0** y Android Gradle Plugin **9.4.1**. Java 11 es el nivel de código fuente y destino del módulo.
3. En **Build Variants** selecciona **`onlineDebug`**. Para ejecutar contra el piloto, configura `EDMOTOR_ONLINE_URL` en las propiedades de Gradle del usuario o pásala al compilar.

   ```powershell
   .\gradlew.bat :app:assembleOnlineDebug '-PEDMOTOR_ONLINE_URL=https://edmotor-piloto.onrender.com/api/v1/'
   ```

   APK de depuración en `app/build/outputs/apk/online/debug/`. También puedes instalarlo desde **Run** sobre un emulador o un dispositivo autorizado.

| Variante | Uso |
| --- | --- |
| `onlineDebug` / `onlineRelease` | Cuentas y datos compartidos mediante la API de EdMotor. Es la variante de entrega. |
| `demoDebug` | Práctica anterior con Room y MockAPI. Configura `EDMOTOR_MOCKAPI_URL`. [Guía de MockAPI](README_MockAPI.md) |
| `privateDebug` | Variante con cuentas y datos locales para practicar. Las variantes tienen instalaciones separadas. |

Para compilar las variantes de práctica en Windows, ejecuta estos comandos.

```powershell
.\gradlew.bat :app:assembleDemoDebug '-PEDMOTOR_MOCKAPI_URL=https://tu-proyecto.mockapi.io/api/v1/'
.\gradlew.bat :app:assemblePrivateDebug
```

Para producir una APK `onlineRelease`, ejecuta `:app:assembleOnlineRelease` con la URL HTTPS correspondiente. Genera la APK firmada con **Build → Generate Signed App Bundle or APK**. Conserva la clave de firma en un lugar privado.

### Ejecutar una instancia local de prueba

1. Desde la raíz del proyecto, prepara el archivo de entorno y define `EDMOTOR_DB_PASSWORD` dentro de `server/.env`.

   ```powershell
   cd server
   if (-not (Test-Path .env)) { Copy-Item .env.example .env }
   ```

2. Levanta FastAPI y PostgreSQL con Docker Compose y prepara el dueño de esa base de prueba. El comando solicita la contraseña de forma interactiva.

   ```powershell
   docker compose up --build -d
   docker compose exec api python -m edmotor.auth bootstrap-owner --username dueno_demo --display-name 'Taller de prueba'
   Invoke-RestMethod 'http://127.0.0.1:8000/health'
   ```

3. Compila `onlineDebug` con `http://10.0.2.2:8000/api/v1/` para emulador. En un celular conectado con ADB, ejecuta `adb reverse tcp:8000 tcp:8000` y usa `http://127.0.0.1:8000/api/v1/`. Para el acceso al piloto usa la URL HTTPS de Render.
4. Crea dos clientes ficticios desde **Tu perfil → Crear perfil**. Registra un vehículo por cuenta y usa estos datos para probar pedidos, cambios de cita y fotografías.

[Guía completa del servidor y conexiones de prueba](README_Online.md)

## Requisitos del proyecto final

| Requisito | Dónde está en EdMotor | Cómo demostrarlo |
| --- | --- | --- |
| **API propia con CRUD remoto** | Servidor FastAPI en Render (`/api/v1`). Repuestos: GET, POST, PUT y DELETE. Citas: GET, POST, PATCH y DELETE. Vehículos: GET, POST y DELETE. La app usa Retrofit, Repository y ViewModel. | Citas: consultar, crear, reagendar y cancelar. Dueño: crear, editar y desactivar un repuesto. |
| **Segunda API externa** | NHTSA vPIC, `GetModelsForMakeYear`, en `VehicleModelLookupRepository`. Sirve para completar el modelo al registrar un vehículo. | **Mi Garaje → Registrar mi vehículo** → **Toyota 2021** → **Buscar modelos**. |
| **Room** | Catálogo sin conexión (`edmotor_online_catalog.db`) e historial de fotos de Testigos (`DashboardEvidenceDatabase`). | Activa modo avión y abre el catálogo. Toma una foto, cierra la app y abre **Historial de fotos**. |
| **Inicio de sesión y multiusuario** | Crear cuenta, iniciar y cerrar sesión. Garaje, citas y fotos dependen de la cuenta activa. | **Cerrar sesión** y entra con otro cliente. |
| **Sensor físico con propósito** | Acelerómetro y sensor de luz en Testigos: "Mantén el celular quieto" y "Poca luz ambiental". GPS para estimar kilometraje en Mi Garaje. | Testigos → mueve el teléfono y observa el aviso. Mi Garaje → seguimiento GPS. |
| **Cámara con fotografía recuperable** | Testigos captura la foto, la vincula a un vehículo y la guarda en el dispositivo. | **Guardar foto** → cerrar la app → **Historial de fotos**. |
| **Robustez** | Carga, listas vacías, errores con reintento, sin conexión, permisos denegados, sensores no disponibles, `requestId` contra envíos duplicados. | Modo avión, compra repetida y permisos denegados. |

## Pruebas y sustentación

En la verificación de 1.0.29 pasaron **120 pruebas unitarias de la variante en línea**, sin fallos. Las cifras de demo, privada, instrumentadas y API son de 1.0.28 y no se volvieron a ejecutar: **58 de demo**, **58 de privada**, **63 pruebas instrumentadas de Android** y **39 de la API**, con **5 subpruebas**. También se comprobó la app en un Infinix y se ejecutaron recorridos de invitado, cliente y dueño contra una base de prueba. Una compra de una unidad redujo el stock de 10 a 9 y el dueño registró el pago y la entrega.

Ejecuta los comandos de Android desde la raíz del proyecto.

```powershell
.\gradlew.bat :app:testOnlineDebugUnitTest :app:testDemoDebugUnitTest :app:testPrivateDebugUnitTest
.\gradlew.bat :app:connectedOnlineDebugAndroidTest
```

Ejecuta las pruebas instrumentadas con un dispositivo o emulador de pruebas. Para la suite de Python, instala `requirements.txt`, `pytest` y `httpx` y ejecuta `python -m pytest -q tests` desde `server/`. Configura `EDMOTOR_TEST_DATABASE_URL`, `EDMOTOR_TEST_URL` y las credenciales del dueño mediante variables de entorno en una instancia desechable. [Configuración de pruebas de API](README_Online.md#verificación-de-los-datos-compartidos)

| Qué demostrar | Recorrido corto |
| --- | --- |
| **CRUD remoto** | Cliente con vehículo → **Citas** → consultar, crear, reagendar y cancelar una cita. Vuelve a abrir la lista para verificar el cambio remoto. |
| **Segunda API** | **Mi Garaje → Registrar mi vehículo** → **Toyota 2021** → **Buscar modelos** → elegir **Corolla**. |
| **Room, cámara y sensor** | **Testigos** → estabilizar el teléfono para observar el acelerómetro → escanear → vincular un vehículo → **Guardar foto** → cerrar, reabrir y abrir **Historial de fotos**. |
| **Multiusuario** | Cambia entre dos clientes con vehículos distintos. Revisa que el garaje, las citas y el historial de fotos correspondan a la cuenta activa. |
| **Compra e inventario** | Cliente confirma un pedido → dueño marca **Listo para recoger** y registra entrega → verifica existencias y el resultado en **Estadísticas**. |
| **Recuperación de red** | Tras cargar el catálogo, desconecta el emulador o celular de prueba, revisa los datos guardados y vuelve a conectar para reintentar la consulta. |
| **Horizontal** | Gira el equipo durante la búsqueda o dentro de una ficha. Revisa la navegación lateral, el detalle, el carrito y los dos paneles de Citas cuando haya ancho suficiente. |

Para la sustentación del proyecto, prepara Android Studio, el teléfono con la APK y las dos cuentas de demostración. La exposición tiene un máximo de cinco minutos y las preguntas y pruebas en vivo se realizan después.

## Historial de la versión

| Commit | Cambio |
| --- | --- |
| Este commit | **1.0.29**: línea de tiempo de cada pedido, navegación que se oculta al desplazarse en todas las páginas, desvanecido de listados, vibración solo en confirmaciones importantes, cancelación de pedidos y eliminación de vehículos desde la cuenta del cliente, y encabezado "Taller" para el dueño. Requiere el servidor de `edmotor-acceso-invitado` con la migración `018`. |
| [`96d8aaa`](https://github.com/mpinta-cmd/EdMotor/commit/96d8aaa) | Verifica el horario visible en Citas y la expansión y desaparición de las ondas del micrófono. Es un cambio de pruebas posterior a la compilación de la APK. |
| [`f4bda58`](https://github.com/mpinta-cmd/EdMotor/commit/f4bda58) | Integra **1.0.28** con navegación lateral y vistas horizontales de catálogo, repuestos, compra, perfiles, Testigos, calendario y estadísticas. |
| [`77ed369`](https://github.com/mpinta-cmd/EdMotor/commit/77ed369) | Refina el diseño visual del catálogo, la compra, las citas y el panel del taller. |
| [`6707c0f`](https://github.com/mpinta-cmd/EdMotor/commit/6707c0f) | Abre **Inicio** al iniciar sesión desde Perfil y muestra una vista real del mapa para ubicaciones por municipio. |
| [`934a5e0`](https://github.com/mpinta-cmd/EdMotor/commit/934a5e0) | Agrega la ficha deslizable de EdMotor y la ubicación editable del taller. |
| [`a8851cb`](https://github.com/mpinta-cmd/EdMotor/commit/a8851cb) | Añade las estadísticas de ventas e inventario del dueño. |
| [`ce93a98`](https://github.com/mpinta-cmd/EdMotor/commit/ce93a98) | Configura el piloto HTTPS en Render para compartir los datos entre dispositivos. |
| [`6eee6a0`](https://github.com/mpinta-cmd/EdMotor/commit/6eee6a0) · [`9ef4d00`](https://github.com/mpinta-cmd/EdMotor/commit/9ef4d00) | Integra la guía de sensores y la captura recuperable de Testigos. |
| [`871dbee`](https://github.com/mpinta-cmd/EdMotor/commit/871dbee) · [`d2b7400`](https://github.com/mpinta-cmd/EdMotor/commit/d2b7400) | Incorpora la consulta externa de modelos y el CRUD remoto de citas. |

[Ver el historial de commits, incluida esta documentación](https://github.com/mpinta-cmd/EdMotor/commits/edmotor-acceso-invitado)
