# Mon DNS local

[Français](README.md) · [Español](README.es.md) · **English**

An app for Debian 12 and 13 that turns your computer into its own DNS resolver, using Unbound. Your PC no longer depends on your internet provider's DNS or on a public DNS service.

> The app's interface is in French. In this guide, button names are given in French, with a translation in brackets.

![The app window, with local DNS active](docs/capture.png)

![The icon at the top right of the desktop](docs/icone.png)

## Install

1. [Download the `.deb` package](https://github.com/virgosfredianilorenzo-cyber/mon-dns-local/raw/main/dist/mon-dns-local_0.2.0_all.deb), then open a terminal in the folder that contains it.
2. Run this command, then type your password:

   ```
   sudo apt install ./mon-dns-local_0.2.0_all.deb
   ```

3. Open **Mon DNS local** from the applications menu and click **Activer** (turn on).

If an earlier version is already installed, the same command updates it and keeps your settings.

On some desktops, double-clicking the `.deb` file also opens a graphical installer. Installing the app does not change your DNS: nothing happens until you click "Activer".

## Use

- **Activer** (turn on): the app first checks that Unbound answers, then switches your system over. If anything fails, it puts everything back.
- **Revenir comme avant** (go back to how it was): restores your original settings.
- **Mettre en pause 15 minutes** (pause for 15 minutes): useful with a company VPN. It resumes automatically.
- **Tester** (test): a check-up in plain language, in French.

### The icon in the desktop bar

A small shield shows the state of your DNS: green (on), grey (off), blue (paused) or orange (backup DNS in use). From its menu you can turn local DNS on, pause it, go back to how it was, run the test or open the app. It starts with your session and can be turned off in the app window.

- **GNOME** needs an extension provided by Debian. The app offers to add it: click **Ajouter** (add), then log out and back in.
- **Other desktops**: the icon appears in your panel's notification area, wherever you have placed it. Tried on XFCE and KDE Plasma.

## Choosing between direct and encrypted

| | Direct (recommended) | Chiffré (encrypted) |
|---|---|---|
| Who answers? | The official servers for each domain | A provider you choose: FDN, Quad9 or Cloudflare |
| Who sees all your DNS queries? | No single DNS server, but your internet provider can read them in transit | The provider you choose |
| Can your internet provider read your DNS queries? | Yes, they travel unencrypted | No |

Either way, your internet provider can see which addresses you then connect to.

## Good to know

- **Hotel Wi-Fi or filtered networks**: if your local DNS is blocked or hijacked, the app uses the network's DNS and tries again every minute. In the meantime, that network sees your queries. You can turn this backup off.
- **VPN**: a company's internal addresses may not respond. Use the pause.
- **Router address**: names such as `livebox.home` may stop working. Type the router's numeric address instead, often `192.168.1.1`.
- **Browsers**: a browser set to use "DNS over HTTPS" bypasses your local DNS. The test only detects this in Firefox.
- **Docker**: some containers may use a public DNS service, because they cannot reach your PC's `127.0.0.1`.

## If something goes wrong

In a terminal:

```
sudo mon-dns-local desactiver      # go back to the original DNS
mon-dns-local tester               # check-up
journalctl -u unbound -u mon-dns-local-gardien -n 50
```

To uninstall: `sudo apt purge mon-dns-local`. This also restores your original DNS. Unbound stays installed; `sudo apt autoremove` removes it if nothing else needs it.

## For the curious

- `src/moteur.py`: everything that acts on the system; `src/interface.py`: the window; `src/icone.py`: the desktop bar icon.
- `construire.sh`: builds the package in `dist/`.
- `tests/`: end-to-end tests, run in containers and a virtual machine with a simulated internet. **Do not run them on your PC**: they change the network configuration.
- Unbound settings: `/etc/unbound/unbound.conf.d/mon-dns-local.conf`.

## Android version

A version for phones and tablets (Android 8 or later) is in the [`android`](android/README.en.md) folder, with its [APK to download](https://github.com/virgosfredianilorenzo-cyber/mon-dns-local/raw/main/android/dist/mon-dns-local-android_0.1.0.apk) and an installation guide.

## Licence

This project is under the [MIT licence](LICENSE): you are free to use, change and share it, as long as you keep the licence notice. It comes with no warranty.
