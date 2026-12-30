# Fidely — cartes de fidélité (Android)

Application Android (Kotlin, Jetpack Compose) pour ranger ses cartes de fidélité et les présenter en caisse.

## Fonctionnalités

- **Scan** d'un QR code (et aussi des codes-barres courants : EAN, Code 128, etc., très fréquents
  sur les cartes de fidélité),
  avec l'appareil photo ou depuis une image de la galerie (capture d'écran, photo).
- **Stockage local** (base Room) : contenu du code, format, nom de l'enseigne, logo. Aucune donnée n'est envoyée nulle part, hormis la recherche de logo.
- **Recherche de logo par le nom** : dès que vous tapez le nom, l'app interroge **Brandfetch** et propose, pour chaque
  enseigne trouvée, son icône et son logo complet en PNG ; le premier est présélectionné. Vous pouvez en choisir un
  autre, prendre une image de la galerie, ou n'en mettre aucun (les initiales sont alors affichées). Si vous tapez un
  site (ex. `decathlon.fr`), les images de ce domaine sont proposées. Le logo choisi est téléchargé et conservé sur le
  téléphone (fonctionne hors-ligne et dans le widget).
- **Affichage d'une carte** (toucher une carte à l'accueil ou dans le widget) : nom, logo et code en grand sur fond blanc,
  **luminosité écran forcée au maximum** et écran maintenu allumé ; l'état normal est restauré en quittant l'écran.
- **Modifier / supprimer** une carte depuis son écran.
- **Épingler** une carte (depuis son écran, ou par un appui long sur l'accueil) : elle passe dans la
  section
  « Épinglées », tout en haut. L'ordre du widget ne change pas.
- **Exporter / importer** toutes les cartes depuis les paramètres : un fichier ZIP avec un CSV
  lisible dans un tableur et
  les logos. Soldes, dates, épingles, consultations et historique sont restitués à l'identique.
- **Deux widgets d'accueil**, « Cartes de fidélité » (mosaïque) et « Cartes temporaires » (liste de
  tickets) : défilement
  vertical, un toucher ouvre directement la carte. Ils se mettent à jour tout seuls quand vos cartes
  changent.

### Cartes et billets temporaires

Chèques cadeaux, places de cinéma, festivals, musées, transports… Les onglets « Toutes », «
Fidélité » et
« Temporaires » apparaissent sur l'accueil dès la première carte temporaire.
L'onglet affiché à l'ouverture se choisit dans les paramètres.

- Montant dans la devise de son choix (ou nombre d'entrées, de trajets) et date d'expiration, tous
  deux facultatifs.
- Type « Autre » à préciser librement.
- Utilisations partielles avec solde restant, historique et annulation.
- Archivage automatique d'une carte épuisée, ou le lendemain de son expiration ; restauration
  possible.
- Suppression définitive d'une carte archivée, à la main ou après un délai à choisir dans les
  paramètres (30 jours, 3 mois, 6 mois, période personnalisée ; jamais par défaut).
- Plusieurs billets sur une même carte (5 places de cinéma, deux concerts d'un festival…) : un code
  à la fois, groupes, description libre (place, heure, porte…) et billets utilisés un par un. Des cartes
  existantes se regroupent par un appui long.
- Carnets de chèques cadeaux : un code par chèque, un montant commun, le solde total du carnet et
  des chèques utilisés un par un, en une seule fois.
- Widget dédié : les prochaines à expirer en premier, avec leur date et leur solde.

## Les widgets

Ajout : appui long sur l'écran d'accueil → Widgets → « Fidely », puis choisir selon l'aperçu.
Les deux widgets sont proposés en 4×2 cases par défaut et redimensionnables. Appui long sur un
widget → Paramètres, ou Paramètres de l'application → Widgets, pour
le régler : colonnes, tri et noms ne concernent que les cartes de fidélité ; fond et nombre de
cartes valent pour les deux.

## Structure

```
app/src/main/java/com/vincentb/fidely/
  MainActivity.kt        navigation (accueil, ajout, modification, détail) + ouverture depuis le widget
  CardsApp.kt            client HTTP partagé, chargeur d'images, dépôt de données
  data/                  entité Room, DAO, dépôt (met aussi à jour le widget)
  logo/                  LogoSearch (Brandfetch), LogoStore (téléchargement/stockage), LogoColors (couleur dominante)
  barcode/               BarcodeRenderer (ZXing : redessine le QR code / code-barres)
  scan/                  ScannerView (CameraX), BarcodeDecoder (ZXing)
  ui/                    écrans Compose (Home, AddEdit, Detail, Settings, About) et thème
  widget/                widgets Glance (mosaïque des cartes de fidélité, liste des cartes temporaires)
```

## Licence

Copyright (C) 2026 Vincent B

Fidely est un logiciel libre : vous pouvez le redistribuer et/ou le modifier selon les termes de la
licence publique
générale GNU (GPL) version 3, publiée par la Free Software Foundation. Il est distribué dans
l'espoir d'être utile,
mais **sans aucune garantie**. Le texte complet est dans le fichier [LICENSE](LICENSE).

Les bibliothèques utilisées (licences Apache 2.0 et MIT) sont listées dans l'application :
Paramètres → À propos de
Fidely → Licences open source. Les logos des enseignes appartiennent à leurs propriétaires
respectifs.
