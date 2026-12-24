# Mon DNS local

[Français](README.md) · **Español** · [English](README.en.md)

Una aplicación para Debian 12 y 13 que convierte su ordenador en su propio resolutor DNS, gracias a Unbound. Su PC deja de depender del DNS de su operador y de cualquier DNS público.

> La interfaz de la aplicación está en francés. En esta guía, los nombres de los botones aparecen en francés, con su traducción entre paréntesis.

![La ventana de la aplicación, con el DNS local activo](docs/capture.png)

![El icono en la parte superior derecha del escritorio](docs/icone.png)

## Instalar

1. [Descargue el paquete `.deb`](https://github.com/virgosfredianilorenzo-cyber/mon-dns-local/raw/main/dist/mon-dns-local_0.2.0_all.deb) y abra una terminal en la carpeta donde se encuentra.
2. Ejecute este comando y escriba su contraseña:

   ```
   sudo apt install ./mon-dns-local_0.2.0_all.deb
   ```

3. Abra **Mon DNS local** desde el menú de aplicaciones y haga clic en **Activer** (activar).

Si ya tiene instalada una versión anterior, el mismo comando la actualiza sin cambiar sus ajustes.

Según el escritorio, un doble clic en el archivo `.deb` también puede abrir un instalador gráfico. La instalación por sí sola no cambia su DNS: nada se modifica antes de hacer clic en «Activer».

## Usar

- **Activer** (activar): la aplicación comprueba primero que Unbound responde y después cambia el sistema. Si algo falla, lo deja todo como estaba.
- **Revenir comme avant** (volver a como estaba): se restablece su configuración original.
- **Mettre en pause 15 minutes** (pausar 15 minutos): útil para una VPN de empresa. Se reanuda automáticamente.
- **Tester** (probar): un diagnóstico en lenguaje sencillo, en francés.

### El icono en la barra del escritorio

Un pequeño escudo muestra el estado de su DNS: verde (activo), gris (inactivo), azul (en pausa) o naranja (se usa el DNS de respaldo). Su menú permite activar, pausar, volver a como estaba, probar o abrir la aplicación. Se inicia con su sesión y puede desactivarse desde la ventana.

- **GNOME** necesita una extensión incluida en Debian. La aplicación propone añadirla: haga clic en **Ajouter** (añadir) y luego cierre y vuelva a abrir su sesión.
- **Otros escritorios**: el icono aparece en el área de notificación de su barra, esté donde esté. Probado en XFCE y KDE Plasma.

## Elegir entre directo y cifrado

| | Direct (directo, recomendado) | Chiffré (cifrado) |
|---|---|---|
| ¿Quién responde? | Los servidores oficiales de cada dominio | Un proveedor a elegir: FDN, Quad9 o Cloudflare |
| ¿Quién ve todas sus consultas DNS? | Ningún servidor DNS por sí solo, pero su operador puede leerlas al pasar | El proveedor elegido |
| ¿Lee su operador sus consultas DNS? | Sí, circulan sin cifrar | No |

En ambos casos, su operador ve a qué direcciones se conecta después.

## Conviene saber

- **Wi-Fi de hotel o red filtrada**: si su DNS local está bloqueado o desviado, la aplicación usa el DNS de la red y vuelve a intentarlo cada minuto. Mientras tanto, esa red ve sus consultas. Puede desactivar este respaldo.
- **VPN**: es posible que las direcciones internas de una empresa no respondan. Use la pausa.
- **Dirección del router**: los nombres como `livebox.home` pueden dejar de funcionar. Escriba la dirección numérica del router, a menudo `192.168.1.1`.
- **Navegadores**: un navegador configurado con «DNS mediante HTTPS» evita su DNS local. La prueba solo lo detecta en Firefox.
- **Docker**: algunos contenedores pueden usar un DNS público, porque no tienen acceso al `127.0.0.1` de su PC.

## Si algo va mal

En una terminal:

```
sudo mon-dns-local desactiver      # volver al DNS original
mon-dns-local tester               # diagnóstico
journalctl -u unbound -u mon-dns-local-gardien -n 50
```

Para desinstalar: `sudo apt purge mon-dns-local`. Su DNS original se restablece al mismo tiempo. Unbound sigue instalado; `sudo apt autoremove` lo elimina si ya no hace falta.

## Para los curiosos

- `src/moteur.py`: todas las acciones sobre el sistema; `src/interface.py`: la ventana; `src/icone.py`: el icono de la barra.
- `construire.sh`: crea el paquete en `dist/`.
- `tests/`: pruebas de extremo a extremo, ejecutadas en contenedores y en una máquina virtual con un Internet simulado. **No las ejecute en su PC**: modifican la configuración de red.
- Ajustes de Unbound: `/etc/unbound/unbound.conf.d/mon-dns-local.conf`.

## Versión para Android

En la carpeta [`android`](android/README.es.md) hay una versión para teléfonos y tabletas (Android 8 o posterior), con su [APK para descargar](https://github.com/virgosfredianilorenzo-cyber/mon-dns-local/raw/main/android/dist/mon-dns-local-android_0.1.0.apk) y su guía de instalación.

## Licencia

Este proyecto se distribuye con la [licencia MIT](LICENSE): puede usarlo, modificarlo y compartirlo libremente, siempre que conserve el aviso de licencia. Se ofrece sin garantía.
