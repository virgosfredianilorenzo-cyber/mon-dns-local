# Mon DNS local

**Français** · [Español](README.es.md) · [English](README.en.md)

Une application pour Debian 12 et 13 qui fait de votre ordinateur son propre résolveur DNS, grâce à Unbound. Votre PC ne dépend plus du DNS de votre opérateur ni d'un DNS public.

L'application existe en français, en espagnol et en anglais : elle suit la langue de votre session, et passe à l'anglais pour toute autre langue.

![La fenêtre de l'application, DNS local actif](docs/capture.png)

![L'icône en haut à droite du bureau](docs/icone.png)

## Installer

1. [Téléchargez le paquet `.deb`](https://github.com/virgosfredianilorenzo-cyber/mon-dns-local/raw/main/dist/mon-dns-local_0.3.0_all.deb), puis ouvrez un terminal dans le dossier qui le contient.
2. Lancez cette commande, puis tapez votre mot de passe :

   ```
   sudo apt install ./mon-dns-local_0.3.0_all.deb
   ```

3. Ouvrez **Mon DNS local** depuis le menu des applications et cliquez sur **Activer**.

Si une version précédente est déjà installée, la même commande la met à jour sans changer vos réglages.

Selon le bureau, un double-clic sur le fichier `.deb` peut aussi ouvrir un installateur graphique. L'installation seule ne change pas votre DNS : rien ne bouge avant le clic sur « Activer ».

## Utiliser

- **Activer** : l'application vérifie d'abord qu'Unbound répond, puis bascule votre système. En cas d'échec, elle remet tout en place.
- **Revenir comme avant** : votre réglage d'origine est rétabli.
- **Mettre en pause 15 minutes** : utile pour un VPN d'entreprise. La reprise est automatique.
- **Tester** : un bilan en langage simple.

### L'icône dans la barre du bureau

Un petit bouclier montre l'état de votre DNS : vert (actif), gris (inactif), bleu (en pause) ou orange (DNS de secours utilisé). Son menu permet d'activer, de mettre en pause, de revenir comme avant, de tester ou d'ouvrir l'application. Elle démarre avec votre session et se désactive dans la fenêtre.

- **GNOME** a besoin d'une extension fournie par Debian. L'application propose de l'ajouter : cliquez sur « Ajouter », puis fermez et rouvrez votre session.
- **Autres bureaux** : l'icône se place dans la zone de notification de votre barre, là où vous l'avez mise. Essayée sur XFCE et KDE Plasma.

## Choisir entre direct et chiffré

| | Direct (conseillé) | Chiffré |
|---|---|---|
| Qui répond ? | Les serveurs officiels de chaque domaine | Un fournisseur choisi : FDN, Quad9 ou Cloudflare |
| Qui voit toutes vos requêtes DNS ? | Aucun serveur DNS à lui seul, mais votre opérateur peut les lire au passage | Le fournisseur choisi |
| Votre opérateur lit-il vos requêtes DNS ? | Oui, elles circulent en clair | Non |

Dans les deux cas, votre opérateur voit à quelles adresses vous vous connectez ensuite.

## Bon à savoir

- **Wi-Fi d'hôtel ou réseau filtré** : si votre DNS local est bloqué ou détourné, l'application utilise le DNS du réseau, puis réessaie chaque minute. Pendant ce temps, ce réseau voit vos requêtes. Vous pouvez désactiver ce secours.
- **VPN** : les adresses internes d'une entreprise peuvent ne pas répondre. Utilisez la pause.
- **Adresse de la box** : `livebox.home` et les noms semblables peuvent ne plus marcher. Tapez l'adresse chiffrée de la box, souvent `192.168.1.1`.
- **Navigateurs** : un navigateur réglé sur « DNS via HTTPS » contourne votre DNS local. Le test le signale pour Firefox seulement.
- **Docker** : certains conteneurs peuvent passer par un DNS public, car ils n'ont pas accès au `127.0.0.1` de votre PC.

## En cas de souci

Dans un terminal :

```
sudo mon-dns-local desactiver      # revenir au DNS d'origine
mon-dns-local tester               # bilan
journalctl -u unbound -u mon-dns-local-gardien -n 50
```

Pour désinstaller : `sudo apt purge mon-dns-local`. Votre DNS d'origine est rétabli au passage. Unbound reste installé ; `sudo apt autoremove` le retire s'il ne sert plus.

## Pour les curieux

- `src/moteur.py` : toutes les actions sur le système ; `src/interface.py` : la fenêtre ; `src/icone.py` : l'icône de la barre ; `src/langues.py` : les traductions.
- `construire.sh` : fabrique le paquet dans `dist/`.
- `tests/` : essais de bout en bout, joués dans des conteneurs et une machine virtuelle avec un faux Internet. **Ne les lancez pas sur votre PC** : ils modifient la configuration réseau.
- Réglages d'Unbound : `/etc/unbound/unbound.conf.d/mon-dns-local.conf`.

## Version Android

Une version pour téléphones et tablettes (Android 8 ou plus récent) se trouve dans le dossier [`android`](android/README.md), avec son [APK à télécharger](https://github.com/virgosfredianilorenzo-cyber/mon-dns-local/raw/main/android/dist/mon-dns-local-android_0.1.0.apk) et son guide d'installation.

## Licence

Ce projet est sous [licence MIT](LICENSE) : vous pouvez l'utiliser, le modifier et le partager librement, en conservant la mention de licence. Il est fourni sans garantie.
