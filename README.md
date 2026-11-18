# Fidely — cartes de fidélité (Android)

Application Android (Kotlin, Jetpack Compose) pour ranger ses cartes de fidélité et les présenter en caisse.

## Ouvrir et lancer

1. Installer **Android Studio** (version récente) et ouvrir le dossier `CartesFidelite`.
2. Laisser la synchronisation Gradle se terminer (téléchargement des dépendances).
3. Brancher un téléphone (ou un émulateur avec caméra) et lancer le module `app`.

Si Android Studio propose de mettre à jour le plugin Android Gradle ou Kotlin, acceptez : les versions du projet
(AGP 8.7.3, Kotlin 2.0.21, Compose BOM 2024.10.01) sont volontairement anciennes et stables.

Pour générer un APK en ligne de commande : `./gradlew assembleDebug` → `app/build/outputs/apk/debug/`.

## Fonctionnalités

- **Scan** d'un QR code (et aussi des codes-barres courants : EAN, Code 128, etc., très fréquents sur les cartes de fidélité).
- **Stockage local** (base Room) : contenu du code, format, nom de l'enseigne, logo. Aucune donnée n'est envoyée nulle part, hormis la recherche de logo.
- **Recherche de logo par le nom** : dès que vous tapez le nom, l'app interroge **Brandfetch** et propose, pour chaque
  enseigne trouvée, son icône et son logo complet en PNG ; le premier est présélectionné. Vous pouvez en choisir un
  autre, prendre une image de la galerie, ou n'en mettre aucun (les initiales sont alors affichées). Si vous tapez un
  site (ex. `decathlon.fr`), les images de ce domaine sont proposées. Le logo choisi est téléchargé et conservé sur le
  téléphone (fonctionne hors-ligne et dans le widget).
- **Affichage d'une carte** (toucher une carte à l'accueil ou dans le widget) : nom, logo et code en grand sur fond blanc,
  **luminosité écran forcée au maximum** et écran maintenu allumé ; l'état normal est restauré en quittant l'écran.
- **Modifier / supprimer** une carte depuis son écran.
- **Widget d'accueil** « Mes cartes » : mosaïque de **5 colonnes**, défilement vertical pour voir les autres cartes,
  un toucher ouvre directement la carte. Il se met à jour tout seul quand vous ajoutez, modifiez ou supprimez une carte.

## Le widget

Ajout : appui long sur l'écran d'accueil → Widgets → « Cartes de fidélité » → « Mes cartes ».
Il est proposé en 4×3 cases par défaut et redimensionnable. Le nombre de colonnes est fixé à 5 (constante `COLUMNS`
dans `widget/LoyaltyWidget.kt`) ; le nombre de lignes visibles dépend de la hauteur donnée au widget (3 lignes à
partir d'environ 3 cases de haut). Les tuiles font 66 dp de haut (`TileContent`).

## À personnaliser

- **Client ID Brandfetch** (obligatoire pour la recherche de logos, gratuit) : créez-le sur
  <https://developers.brandfetch.com>, puis ajoutez dans `local.properties` (fichier non versionné) :
  `brandfetch.clientId=VOTRE_CLIENT_ID`, et relancez une synchronisation Gradle. Sans client ID, l'app fonctionne
  mais propose uniquement la galerie pour les logos. En intégration continue : variable d'environnement
  `BRANDFETCH_CLIENT_ID`.
- `app/build.gradle.kts` : `applicationId` (`com.example.cartes`) si vous voulez publier l'app.

## Limites connues

- Les conditions d'utilisation de Brandfetch demandent d'afficher les logos directement depuis leur CDN plutôt que de
  les stocker ; l'app les télécharge quand même pour fonctionner hors-ligne et dans le widget (choix assumé, usage
  personnel). Offre gratuite : 500 000 requêtes/mois, 200 requêtes / 5 min par adresse IP.
- Les petits commerces locaux sont parfois absents de Brandfetch : utilisez alors la galerie.
- L'export CSV (Paramètres → Données) ne contient pas les logos : ils sont recherchés à nouveau lors de l'import.
- Les codes-barres 1D sont redessinés à partir de leur contenu : la lecture en caisse dépend du scanner du magasin.

## Structure

```
app/src/main/java/com/example/cartes/
  MainActivity.kt        navigation (accueil, ajout, modification, détail) + ouverture depuis le widget
  CardsApp.kt            client HTTP partagé, chargeur d'images, dépôt de données
  data/                  entité Room, DAO, dépôt (met aussi à jour le widget)
  logo/                  LogoSearch (Brandfetch), LogoStore (téléchargement/stockage), LogoColors (couleur dominante)
  barcode/               BarcodeRenderer (ZXing : redessine le QR code / code-barres)
  scan/                  ScannerView (CameraX + ML Kit)
  ui/                    écrans Compose (Home, AddEdit, Detail) et thème
  widget/                widget Glance (mosaïque 5 colonnes)
```
