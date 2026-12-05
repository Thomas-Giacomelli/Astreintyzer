# 📱 Astreintyzer

**Astreintyzer** est une application Android moderne développée en **Jetpack Compose** et **Kotlin**, conçue pour simplifier la gestion et le suivi des périodes d'astreinte et des interventions téléphoniques pour les techniciens.

---

## 🚀 Fonctionnalités principales

### 📋 Gestion des astreintes
- **Gestion des périodes d'astreinte** : Suivi des périodes d'astreinte (par défaut du lundi au lundi sur 7 jours) et affectation par technicien.
- **Multi-utilisateurs** : Création et gestion de plusieurs techniciens d'astreinte (nom, prénom, email).
- **Fin d'astreinte assistée** : Clôture de période avec transition automatique vers la suivante.

### 📞 Détection automatique des appels
- **Surveillance permanente (Foreground Service)** : Détection fiable des appels même après jours d'inactivité, redémarrage téléphone, ou mise en veille profonde.
- **PhoneStateListener natif** : Interception directe des états d'appels (RINGING, OFFHOOK, IDLE) sans dépendre des broadcasts système restreints.
- **Résilience multi-niveaux** : 
  - Service Foreground (type `dataSync|phoneCall`)
  - WorkManager watchdog (toutes les 15 min)
  - AlarmManager keep-alive (toutes les 30 min)
  - Redémarrage auto au boot (`BOOT_COMPLETED`) et MAJ app (`MY_PACKAGE_REPLACED`)

### 🔔 Notifications intelligentes
- **Notification immédiate** à la fin de l'appel (plus de délai de 30s)
- **Full Screen Intent** : Affichage par-dessus l'écran de verrouillage, allumage de l'écran
- **Actions interactives** : "Oui" (ouvre création tâche pré-remplie) / "Non"
- **Son personnalisé** et canal de notification dédié

### 📝 Journalisation des tâches
- **Création/Édition/Suppression** de tâches d'astreinte
- **Champs** : Nature, date/heure (sélecteurs calendrier/heure natifs), durée, déplacement, résolue
- **Import d'appels depuis le journal** : Récupération des appels (entrants/sortants/manqués) de la période, détection des doublons, création tâche pré-remplie
- **Sélecteurs date/heure Material3** natifs (calendrier + heure 24h)

### 📊 Export CSV & Partage
- **Génération CSV** avec arrondi 5 minutes (seuil 2 min) : dates début/fin et durées cohérentes
- **Colonnes** : Date/Heure Appel, Date de fin, Durée Appel, Durée Tâche, Nature, Déplacement nécessaire, Résolue
- **UTF-8 avec BOM** pour compatibilité Excel parfaite
- **Double sauvegarde** : 
  - `files/csv_exports/` → **Sauvegarde permanente** (récupérable même après suppression cache)
  - `cache/csv_exports/` → Partage via FileProvider
- **Email pré-rempli** : Destinataire = email du technicien, sujet/pièce jointe automatiques
- **Notifications de statut** : Succès/Échec envoi avec confirmation que le CSV est sauvegardé localement

### 💾 Persistance & Robustesse
- **Room Database** (KSP) : Stockage local réactif (utilisateurs, périodes, tâches)
- **Sauvegarde CSV permanente** dans `files/csv_exports/` (survit aux nettoyages cache/système)
- **Exemption optimisation batterie** demandée au lancement

### 🔧 Outils intégrés
- **Mode Debug/Simulation** : Notifications test immédiate ou 30s
- **Surveillance d'appels** : Statut temps réel, bouton Démarrer/Arrêter, demande exemption batterie
- **Export GLPI** : Script PowerShell fourni pour création tickets automatisée

---

## 🛠️ Architecture technique

| Couche | Technologies |
|--------|--------------|
| **UI** | Jetpack Compose, Material 3 (Material You), Compose Navigation |
| **Architecture** | MVVM, StateFlow, Coroutines, Repository Pattern |
| **Base de données** | Room Database (KSP), Entités : User, OnCallPeriod, Task |
| **Surveillance appels** | Foreground Service, PhoneStateListener, WorkManager, AlarmManager |
| **Notifications** | NotificationCompat, Full Screen Intent, Canaux dédiés |
| **Partage fichiers** | FileProvider, Double écriture (cache + files permanent) |
| **Build** | Gradle KTS, Version Catalog (libs.versions.toml) |

---

## 📦 Structure du projet

```
astreintyzer/
├── app/
│   ├── src/main/
│   │   ├── java/fr/thomasgiacomelli/astreintyzer/
│   │   │   ├── data/           # Room (Entity, Dao, Database, Repository)
│   │   │   ├── receiver/       # BroadcastReceivers (Call, Boot, NotificationAction)
│   │   │   ├── service/        # CallMonitoringService (Foreground)
│   │   │   ├── ui/             # Compose (ViewModel, Dialogs, Components, Screens)
│   │   │   ├── util/           # Helpers (Alarm, CallLog, Csv, Email, Notification)
│   │   │   ├── worker/         # WorkManager (ServiceWatchdogWorker)
│   │   │   └── MainActivity.kt
│   │   ├── res/                # Resources (XML, Drawable, Values)
│   │   └── AndroidManifest.xml
│   ├── build.gradle.kts
│   └── ExportToGLPI.ps1        # Script PowerShell export vers GLPI
├── gradle/libs.versions.toml
└── build.gradle.kts
```

---

## 🚀 Installation & Lancement

```bash
# Prérequis : Android Studio (Koala+), JDK 17, Android SDK 34+

# 1. Cloner le projet
git clone https://github.com/Thomas-Giacomelli/Astreintyzer.git
cd Astreintyzer

# 2. Ouvrir dans Android Studio
# 3. Build > Make Project (Ctrl+F9)
# 4. Run sur device/émulateur (API 24+)
```

### Permissions requises (demandées au lancement)
- `READ_PHONE_STATE` : Détection appels
- `READ_CALL_LOG` : Import journal appels
- `POST_NOTIFICATIONS` : Notifications (Android 13+)
- `FOREGROUND_SERVICE` + `FOREGROUND_SERVICE_DATA_SYNC` + `FOREGROUND_SERVICE_PHONE_CALL` : Service surveillance
- `REQUEST_IGNORE_BATTERY_OPTIMIZATIONS` : Maintien service actif
- `USE_FULL_SCREEN_INTENT` : Notification par-dessus lock screen
- `RECEIVE_BOOT_COMPLETED` : Redémarrage auto
- `SCHEDULE_EXACT_ALARM` : AlarmManager keep-alive

---

## 📄 Export GLPI (Script PowerShell)

Le fichier `app/ExportToGLPI.ps1` permet d'importer les CSV vers GLPI :

```powershell
# Utilisation
.\ExportToGLPI.ps1                    # Sélection fichier via dialogue
.\ExportToGLPI.ps1 "chemin\fichier.csv"  # Fichier direct
```

**Fonctionnalités** :
- Connexion GLPI (URL, User Token, App Token) avec test
- Popup par tâche : aperçu + boutons "Créer ticket" / "Ignorer"
- Ticket GLPI : Titre `Astreinte - [DATE] - [AGENT]`, Catégorie "Astreinte"
- Description : Date/heure, durée tâche/appel, nature, déplacement, résolue
- Résumé final : tickets créés / ignorés

**Prérequis GLPI** : API REST activée, App Token configuré, User Token par agent.

---

## 👤 Auteur

- **Thomas Giacomelli**
- 📧 E-mail : [giacomelli.thomas@gmail.com](mailto:giacomelli.thomas@gmail.com)
- 🐙 GitHub : [Thomas-Giacomelli/Astreintyzer](https://github.com/Thomas-Giacomelli/Astreintyzer)

---

## 📄 Licence

Ce projet est sous licence **AGPL v3.0**.

---

## 🙏 Remerciements

- Jetpack Compose & Material 3 pour l'UI moderne
- Room/KSP pour la persistance type-safe
- WorkManager pour la fiabilité background
- La communauté Android pour les patterns robustes