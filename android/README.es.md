# Mon DNS local, versión para Android

[Français](README.md) · **Español** · [English](README.en.md)

Una aplicación para teléfonos y tabletas Android que convierte el dispositivo en su propio resolutor DNS, gracias a Unbound. Deja de depender del DNS de su operador y de cualquier DNS público. La aplicación está en español, francés e inglés, según el idioma del dispositivo.

![La pantalla de la aplicación, con el DNS local activo](docs/capture.es.png)

> **Estado de las pruebas (0.2.0).** La aplicación ha superado todas las pruebas en un teléfono simulado con Android 9 y un Internet simulado, y un primer usuario confirmó que la versión 0.1.0 funciona en su dispositivo. Faltan por comprobar las distintas versiones de Android, las tabletas y el efecto sobre la batería.

Se necesita **Android 8 o posterior**.

## Instalar

1. Desde el teléfono o la tableta, [descargue el APK](https://github.com/virgosfredianilorenzo-cyber/mon-dns-local/raw/main/android/dist/mon-dns-local-android_0.2.0.apk) y ábralo.
2. Android le pide que autorice a su navegador a instalar aplicaciones: acepte, vuelva atrás y toque **Instalar**.
3. Abra **Mon DNS local** y toque **Activar**. Android muestra una solicitud de conexión VPN: acéptela.

Si ya tiene instalada una versión anterior, el mismo archivo la actualiza y conserva sus ajustes.

La instalación por sí sola no cambia nada: su DNS sigue igual hasta que toque «Activar».

Google Play Protect puede mostrar una advertencia, porque la aplicación no procede de Play Store. Además, Google implanta en 2027 una verificación de los desarrolladores: instalar aplicaciones fuera de Play Store exigirá entonces pasos adicionales.

## ¿Por qué una «VPN»?

Es la única manera de cambiar de DNS que Android permite a una aplicación. En este caso, la VPN no sale del dispositivo:

- solo entran en ella las consultas DNS; el resto del tráfico sigue su camino habitual;
- no se envía nada a un servidor VPN;
- no oculta su dirección ni cifra su navegación.

A cambio, aparece una pequeña llave en la parte superior de la pantalla y **no puede usar otra VPN al mismo tiempo**.

## Usar

- **Activar**: la aplicación comprueba primero que Unbound encuentra sitios reales y después cambia el dispositivo. Si algo falla, no se modifica nada.
- **Volver a como estaba**: vuelve a usarse el DNS de la red.
- **Pausar 15 minutos**: por ejemplo, para usar otra VPN. Si otra VPN sigue activa al terminar la pausa, la aplicación no la interrumpe y permanece detenida.
- **Probar**: un diagnóstico en lenguaje sencillo.
- También puede añadir un botón **DNS local** al panel de ajustes rápidos.

Después de reiniciar el dispositivo, el DNS local vuelve a activarse solo.

## Elegir entre directo y cifrado

| | Directo (recomendado) | Cifrado |
|---|---|---|
| ¿Quién responde? | Los servidores oficiales de cada dominio | Un proveedor a elegir: FDN, Quad9 o Cloudflare |
| ¿Quién ve todas sus consultas DNS? | Ningún servidor DNS por sí solo, pero su operador puede leerlas al pasar | El proveedor elegido |
| ¿Lee su operador sus consultas DNS? | Sí, circulan sin cifrar | No |

En ambos casos, su operador ve a qué direcciones se conecta después.

## Conviene saber

- **DNS privado de Android**: si está configurado con un proveedor concreto, evita la aplicación, que se lo indica. Elija «Automático» o «Desactivado» en los ajustes de red.
- **Navegadores**: un navegador cuyo «DNS seguro» esté configurado con un proveedor concreto también evita el DNS local. La aplicación no puede detectarlo.
- **Wi-Fi de hotel o red filtrada**: si el DNS local está bloqueado, la aplicación usa el DNS de la red y vuelve a intentarlo por sí sola. Mientras tanto, esa red ve sus consultas. Puede desactivar este respaldo.
- **Bloquear conexiones sin VPN**: no active este ajuste de Android para esta aplicación, porque cortaría Internet.
- **Dirección del router**: los nombres como `livebox.home` pueden dejar de funcionar. Escriba la dirección numérica del router, a menudo `192.168.1.1`.
- **Cambiar de idioma**: la aplicación sigue el idioma del dispositivo y usa el inglés si ese idioma no está traducido. A partir de Android 13, puede elegir otro idioma solo para ella en Ajustes, Aplicaciones, Mon DNS local, Idioma.
- **Batería**: la aplicación solo trabaja cuando se consulta un sitio o cambia la red. Todavía no se ha medido el consumo real.
- **La aplicación se detiene sola**: algunos fabricantes cierran las aplicaciones en segundo plano. En Ajustes, Aplicaciones, Mon DNS local, Batería, elija «Sin restricciones».

Para desinstalarla, proceda como con cualquier otra aplicación: el dispositivo vuelve a usar de inmediato el DNS de la red.

## Para los curiosos

- `app/`: la aplicación, en Java, sin bibliotecas externas. `ServiceDns` lo dirige todo, `Relais` lee y crea los paquetes DNS y `Moteur` inicia Unbound.
- `app/res/values*/textes.xml`: los textos, un archivo por idioma (`values` para el inglés, `values-fr`, `values-es`).
- `moteur/compiler-unbound.sh`: compila Unbound, OpenSSL y Expat a partir de sus fuentes verificadas.
- `construire.sh`: crea el APK en `dist/`. Se necesitan el SDK y el NDK de Android. Sin clave de firma, produce un APK de prueba.
- `tests/`: pruebas del relé en un PC y pruebas completas en un emulador, con un Internet simulado. **No las ejecute en su PC de uso diario**: modifican la configuración de red.

## Licencia

La aplicación se distribuye con la [licencia MIT](../LICENSE), igual que la versión para Debian. El APK contiene también [Unbound (BSD), OpenSSL (Apache 2.0) y Expat (MIT)](LICENCES-TIERCES.txt), cuyas licencias son compatibles.
