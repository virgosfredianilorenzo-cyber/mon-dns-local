# Mon DNS local, version Android

**Français** · [Español](README.es.md) · [English](README.en.md)

Une application pour téléphones et tablettes Android qui fait de l'appareil son propre résolveur DNS, grâce à Unbound. Il ne dépend plus du DNS de votre opérateur ni d'un DNS public. L'application est en français, en espagnol et en anglais, selon la langue de l'appareil.

![L'écran de l'application, DNS local actif](docs/capture.png)

> **État des essais (0.2.0).** L'application a passé les essais complets dans un téléphone simulé sous Android 9, avec un faux Internet, et un premier utilisateur a confirmé que la version 0.1.0 fonctionne sur son appareil. Les différentes versions d'Android, les tablettes et l'effet sur la batterie restent à vérifier.

Il faut **Android 8 ou plus récent**.

## Installer

1. Depuis le téléphone ou la tablette, [téléchargez l'APK](https://github.com/virgosfredianilorenzo-cyber/mon-dns-local/raw/main/android/dist/mon-dns-local-android_0.2.0.apk), puis ouvrez-le.
2. Android vous demande d'autoriser votre navigateur à installer des applications : acceptez, puis revenez en arrière et touchez **Installer**.
3. Ouvrez **Mon DNS local** et touchez **Activer**. Android affiche une demande de connexion VPN : acceptez-la.

Si une version précédente est déjà installée, le même fichier la met à jour et garde vos réglages.

L'installation seule ne change rien : votre DNS ne bouge pas avant « Activer ».

Google Play Protect peut afficher un avertissement, car l'application ne vient pas du Play Store. De plus, Google met en place en 2027 une vérification des développeurs : l'installation d'applications hors Play Store demandera alors des étapes supplémentaires.

## Pourquoi un « VPN » ?

C'est la seule façon de changer de DNS qu'Android laisse à une application. Ici, le VPN ne sort pas de l'appareil :

- seules les questions DNS y entrent, le reste du trafic suit son chemin habituel ;
- rien n'est envoyé à un serveur VPN ;
- il ne cache pas votre adresse et ne chiffre pas votre navigation.

En contrepartie, une petite clé s'affiche en haut de l'écran, et **vous ne pouvez pas utiliser un autre VPN en même temps**.

## Utiliser

- **Activer** : l'application vérifie d'abord qu'Unbound trouve de vrais sites, puis bascule l'appareil. En cas d'échec, rien n'est modifié.
- **Revenir comme avant** : le DNS du réseau reprend sa place.
- **Mettre en pause 15 minutes** : pour utiliser un autre VPN, par exemple. Si un autre VPN tourne encore à la fin de la pause, l'application ne le coupe pas et reste arrêtée.
- **Tester** : un bilan en langage simple.
- Un bouton **DNS local** peut aussi être ajouté au volet des réglages rapides.

Après un redémarrage de l'appareil, le DNS local revient tout seul.

## Choisir entre direct et chiffré

| | Direct (conseillé) | Chiffré |
|---|---|---|
| Qui répond ? | Les serveurs officiels de chaque domaine | Un fournisseur choisi : FDN, Quad9 ou Cloudflare |
| Qui voit toutes vos requêtes DNS ? | Aucun serveur DNS à lui seul, mais votre opérateur peut les lire au passage | Le fournisseur choisi |
| Votre opérateur lit-il vos requêtes DNS ? | Oui, elles circulent en clair | Non |

Dans les deux cas, votre opérateur voit à quelles adresses vous vous connectez ensuite.

## Bon à savoir

- **DNS privé d'Android** : s'il est réglé sur un fournisseur précis, il contourne l'application, qui vous le signale. Choisissez « Automatique » ou « Désactivé » dans les paramètres réseau.
- **Navigateurs** : un navigateur dont le « DNS sécurisé » est réglé sur un fournisseur précis contourne aussi le DNS local. L'application ne peut pas le détecter.
- **Wi-Fi d'hôtel ou réseau filtré** : si le DNS local est bloqué, l'application utilise le DNS du réseau, puis réessaie d'elle-même. Pendant ce temps, ce réseau voit vos requêtes. Vous pouvez désactiver ce secours.
- **Bloquer les connexions sans VPN** : n'activez pas ce réglage d'Android pour cette application, il couperait Internet.
- **Adresse de la box** : `livebox.home` et les noms semblables peuvent ne plus marcher. Tapez l'adresse chiffrée de la box, souvent `192.168.1.1`.
- **Changer de langue** : l'application suit la langue de l'appareil, et passe en anglais si celle-ci n'est pas traduite. À partir d'Android 13, vous pouvez choisir une autre langue pour elle seule dans Paramètres, Applications, Mon DNS local, Langue.
- **Batterie** : l'application ne travaille que lorsqu'un site est demandé ou que le réseau change. La consommation réelle n'a pas encore été mesurée.
- **L'application s'arrête toute seule** : certains fabricants ferment les applications en arrière-plan. Dans Paramètres, Applications, Mon DNS local, Batterie, choisissez « Sans restriction ».

Pour désinstaller, procédez comme pour toute autre application : l'appareil reprend aussitôt le DNS du réseau.

## Pour les curieux

- `app/` : l'application, en Java, sans bibliothèque externe. `ServiceDns` pilote le tout, `Relais` lit et fabrique les paquets DNS, `Moteur` lance Unbound.
- `app/res/values*/textes.xml` : les textes, un fichier par langue (`values` pour l'anglais, `values-fr`, `values-es`).
- `moteur/compiler-unbound.sh` : compile Unbound, OpenSSL et Expat à partir de leurs sources vérifiées.
- `construire.sh` : fabrique l'APK dans `dist/`. Il faut le SDK et le NDK d'Android. Sans clé de signature, il produit un APK d'essai.
- `tests/` : essais du relais sur PC et essais complets dans un émulateur, avec un faux Internet. **Ne les lancez pas sur votre PC de tous les jours** : ils modifient la configuration réseau.

## Licence

L'application est sous [licence MIT](../LICENSE), comme la version Debian. L'APK contient aussi [Unbound (BSD), OpenSSL (Apache 2.0) et Expat (MIT)](LICENCES-TIERCES.txt), dont les licences sont compatibles.
