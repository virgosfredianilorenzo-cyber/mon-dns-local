# Mon DNS local, Android version

[Français](README.md) · [Español](README.es.md) · **English**

An app for Android phones and tablets that turns the device into its own DNS resolver, using Unbound. It no longer depends on your internet provider's DNS or on a public DNS service.

> The app's interface is in French. In this guide, button names are given in French, with a translation in brackets.

![The app screen, with local DNS active](docs/capture.png)

> **Testing so far (0.1.0).** The app passed the full test suite on a simulated phone running Android 9, with a simulated internet, and a first user confirms that it works on their device. The various Android versions, tablets and the effect on battery life still need checking.

You need **Android 8 or later**.

## Install

1. On the phone or tablet, [download the APK](https://github.com/virgosfredianilorenzo-cyber/mon-dns-local/raw/main/android/dist/mon-dns-local-android_0.1.0.apk), then open it.
2. Android asks you to allow your browser to install apps: accept, go back, then tap **Install**.
3. Open **Mon DNS local** and tap **Activer** (turn on). Android shows a VPN connection request: accept it.

Installing the app changes nothing: your DNS stays as it is until you tap "Activer".

Google Play Protect may show a warning, because the app does not come from the Play Store. Google is also introducing developer verification in 2027: installing apps from outside the Play Store will then take extra steps.

## Why a "VPN"?

It is the only way Android lets an app change the DNS. Here, the VPN never leaves the device:

- only DNS queries go into it; all other traffic takes its usual route;
- nothing is sent to a VPN server;
- it does not hide your address or encrypt your browsing.

In return, a small key appears at the top of the screen, and **you cannot use another VPN at the same time**.

## Use

- **Activer** (turn on): the app first checks that Unbound can find real sites, then switches the device over. If anything fails, nothing is changed.
- **Revenir comme avant** (go back to how it was): the network's DNS takes over again.
- **Mettre en pause 15 minutes** (pause for 15 minutes): to use another VPN, for example. If another VPN is still running when the pause ends, the app leaves it alone and stays off.
- **Tester** (test): a check-up in plain language, in French.
- You can also add a **DNS local** button to the quick settings panel.

After the device restarts, local DNS comes back on its own.

## Choosing between direct and encrypted

| | Direct (recommended) | Chiffré (encrypted) |
|---|---|---|
| Who answers? | The official servers for each domain | A provider you choose: FDN, Quad9 or Cloudflare |
| Who sees all your DNS queries? | No single DNS server, but your internet provider can read them in transit | The provider you choose |
| Can your internet provider read your DNS queries? | Yes, they travel unencrypted | No |

Either way, your internet provider can see which addresses you then connect to.

## Good to know

- **Android's Private DNS**: if it is set to a specific provider, it bypasses the app, which tells you so. Choose "Automatic" or "Off" in the network settings.
- **Browsers**: a browser whose "secure DNS" is set to a specific provider also bypasses local DNS. The app cannot detect this.
- **Hotel Wi-Fi or filtered networks**: if local DNS is blocked, the app uses the network's DNS and tries again on its own. In the meantime, that network sees your queries. You can turn this backup off.
- **Block connections without VPN**: do not turn on this Android setting for this app, as it would cut off your internet access.
- **Router address**: names such as `livebox.home` may stop working. Type the router's numeric address instead, often `192.168.1.1`.
- **Battery**: the app only works when a site is looked up or the network changes. Actual battery use has not been measured yet.
- **The app stops by itself**: some manufacturers close apps running in the background. In Settings, Apps, Mon DNS local, Battery, choose "Unrestricted".

To uninstall, proceed as with any other app: the device goes straight back to the network's DNS.

## For the curious

- `app/`: the app, in Java, with no external libraries. `ServiceDns` runs everything, `Relais` reads and builds DNS packets, and `Moteur` starts Unbound.
- `moteur/compiler-unbound.sh`: compiles Unbound, OpenSSL and Expat from their verified sources.
- `construire.sh`: builds the APK in `dist/`. It needs the Android SDK and NDK. Without a signing key, it produces a test APK.
- `tests/`: relay tests on a PC and full tests in an emulator, with a simulated internet. **Do not run them on your everyday PC**: they change the network configuration.

## Licence

The app is under the [MIT licence](../LICENSE), like the Debian version. The APK also contains [Unbound (BSD), OpenSSL (Apache 2.0) and Expat (MIT)](LICENCES-TIERCES.txt), whose licences are compatible.
