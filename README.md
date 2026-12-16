# TITAN TUNNEL

Application Android de tunneling VPN (Kotlin, Jetpack Compose, MVVM, `VpnService`).

## État du projet

Cette base contient l'architecture complète, l'interface, le service VPN, la génération de configuration Xray, les modules d'intégration, l'import de liens et le format `.titan` chiffré.
**Le moteur réseau natif n'est pas inclus** : il faut y brancher un AAR (voir ci-dessous). Le code n'a pas encore été compilé : attendez-vous à corriger quelques erreurs à la première synchronisation Gradle.

## Compiler

**Sur GitHub (sans ordinateur)** : le workflow `.github/workflows/build.yml` compile l'APK à chaque envoi. Onglet *Actions* > dernier run > *Artifacts* > `TitanTunnel-debug-apk`.

**Sur ordinateur** : ouvrir le dossier dans Android Studio (JDK 17) et lancer *Build > Make Project*, ou `gradle assembleDebug` (Gradle 8.9).

En build **debug** sans moteur natif, l'application passe en *mode simulation* : l'interface fonctionne avec un faux trafic, mais rien n'est tunnelisé (journalisé en clair). En release, la connexion échoue avec un message explicite.

## Brancher le moteur

1. Déposer l'AAR (Xray-core via libv2ray/libXray, ou sing-box via libbox) dans `app/libs/`.
2. Dans `core/engine/NativeEngines.kt` : mettre la bonne classe dans `XrayEngine.ENGINE_CLASS`, puis implémenter `start` (config JSON + descripteur TUN + `protect`), `stop` et `totals`.
3. La configuration Xray est générée par `EngineConfigBuilder` (VLESS, VMess, Trojan, Shadowsocks, TLS/uTLS, Reality, WS, gRPC, HTTP upgrade, payload TCP, proxy amont, DoH, routage des intégrations).
4. SSH, UDPGW et Hysteria2 nécessitent des moteurs dédiés (`SshEngine`, sing-box).

## Arborescence

```
app/src/main/java/com/titan/tunnel/
├── TitanApp.kt                  Application, dépôts
├── MainActivity.kt              Permissions, navigation, intents (liens, .titan)
├── core/
│   ├── vpn/                     TitanVpnService, VpnController
│   ├── engine/                  TunnelEngine, XrayEngine, SshEngine, EngineConfigBuilder
│   ├── integration/             Perforce, Grab, Maya, registre
│   ├── config/                  ShareLinkParser, TitanConfigCodec (.titan)
│   ├── model/                   Profile, états, statistiques
│   └── log/                     LogBus (console de logs)
├── data/                        AppSettings, dépôts DataStore
├── ui/
│   ├── theme/                   4 palettes (Ocean Cyan, Emerald Pulse, Sunset Amber, Cobalt Pro)
│   ├── components/              Bouton de connexion animé, cartes
│   ├── screens/                 Accueil, Profils, Journal, Réglages
│   └── MainViewModel.kt
└── util/                        Format, NetProbe, RootDetector
```

## Intégrations

Chaque module (`core/integration/Integrations.kt`) déclare : applications à inclure dans le tunnel, domaines/IP/ports épinglés sur le proxy, et réglages recommandés (keep-alive, MTU).

- **Perforce** : port 1666 (SSL) avec keep-alive TCP court. Ajoutez votre hôte p4 dans Réglages > Intégrations. Dans le tunnel : `P4PORT=ssl:votre-hote:1666`.
- **Grab** et **Maya** : identifiants d'application et domaines par défaut **à vérifier** sur votre appareil, et modifiables via « domaines supplémentaires ». « Maya » est ici l'application de paiement ; pour Autodesk Maya, ajoutez les domaines voulus.

## Limites connues

- Les verrous des fichiers `.titan` (payload, SNI, serveur, données mobiles, anti-root) sont appliqués côté application : ils dissuadent, ils ne protègent pas contre un utilisateur déterminé.
- DoT n'est pas pris en charge par Xray (repli sur DoH/IP, journalisé).
- Le partage de connexion passe par un proxy SOCKS5 authentifié, pas par le partage natif d'Android.
- Pas encore fait : éditeur de profil/payload complet, moteur SSH + UDPGW, anti-sniffer, tests automatisés.
