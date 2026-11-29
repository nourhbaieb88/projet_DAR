# EventMaster

> Plateforme Java distribuée de réservation intelligente d'événements : **RMI + JMS + JNDI + JDBC + JavaFX**.

Projet de *Développement d'applications réparties* — LSI 3, Faculté des Sciences de Sfax, 2026-2027.

## Présentation

EventMaster permet de consulter des événements, **réserver** et **annuler** des places, rejoindre une **liste d'attente**
et recevoir des **notifications asynchrones en direct**. Un espace administrateur permet de gérer les événements et de
suivre la fréquentation.

La valeur ajoutée (au-delà d'un simple CRUD de réservations) :

| Fonctionnalité avancée | Ce que l'on peut démontrer |
|---|---|
| **Réservation concurrente sécurisée** | 20 clients se disputent la dernière place : exactement une réservation est confirmée (test automatique). |
| **Liste d'attente FIFO + offre expirante** | Après une annulation, la place est *réservée* pour le premier inscrit avec un délai ; sans réponse l'offre passe au suivant. |
| **Notifications asynchrones (JMS)** | Les clients reçoivent l'offre/confirmation en direct, sans rafraîchir l'écran ; l'historique est conservé en base. |
| **Résilience si le broker tombe** | Les notifications sont écrites en base (outbox) puis republiées automatiquement quand le broker revient (test automatique). |
| **Statistiques de fréquentation** | Taux de remplissage, réservations, annulations, liste d'attente (graphique + tableau). |

## Équipe

| Membre | Responsabilités |
|---|---|
| Membre 1 : **Hana Ben Hmad** | *à compléter avec les tâches réellement réalisées* |
| Membre 2 : *[nom du binôme]* | *à compléter avec les tâches réellement réalisées* |

> Voir [Répartition du travail](#répartition-du-travail).

## Fonctionnalités

Une case n'est cochée que si la fonctionnalité a été **exécutée et vérifiée** (test automatique ou démonstration réelle).

- [x] Catalogue, recherche, filtre par catégorie, tri, fiche détaillée (visiteur sans compte inclus)
- [x] Authentification : inscription, connexion, déconnexion, rôles USER / ADMIN, mots de passe hachés (PBKDF2)
- [x] Création, modification, publication / mise en brouillon, annulation d'événements (admin)
- [x] Réservation et annulation (une place par réservation, annulation une seule fois)
- [x] Protection contre la sur-réservation concurrente (transaction + verrou de ligne + `UPDATE` conditionnel + `CHECK`)
- [x] Liste d'attente FIFO avec offre expirante (acceptation / refus / expiration automatique)
- [x] Notifications JMS asynchrones (Queue privée + Topic public) avec centre de notifications JavaFX
- [x] Historique et statistiques (admin)
- [x] Rappels automatiques avant l'événement (job serveur, testé ; affichés dans le centre de notifications)
- [x] Contrôle des rôles **côté serveur** (testé)
- [ ] Export PDF / QR code — *non implémenté*
- [ ] TLS / SSL — *non implémenté*
- [ ] Docker — `docker/docker-compose.yml` fourni pour le broker, **non testé** (Docker absent de notre machine)
- [ ] CORBA — *non utilisé* (RMI + JMS + JNDI + JDBC suffisent à l'architecture)

## Architecture

![Architecture](docs/images/architecture.png)

```
Client JavaFX ──RMI──▶ Registry :1099 ─▶ EventServiceImpl ─▶ BookingService ──JDBC──▶ H2 (transaction)
                                                       │
                                                       └─ après COMMIT ─▶ NotificationDispatcher
                                                              └─ JMS producer ─▶ Broker ActiveMQ :61616
                                                                     ├─ Queue eventmaster.notifications (privé, sélecteur userId = N)
                                                                     └─ Topic eventmaster.events (public, disponibilité)
Client JavaFX ◀── JMS (MessageListener asynchrone) ◀── Broker        ← les ressources JMS sont trouvées par JNDI
```

* **RMI (synchrone)** : toutes les opérations métier (réserver, annuler, accepter une offre, administrer) passent par le
  service distant `EventService` publié dans le Registry. Le client fait un `lookup`, puis appelle le stub.
* **JMS (asynchrone)** : après le *commit* d'une transaction, le serveur publie un message. Le **Topic**
  `eventmaster.events` diffuse des annonces publiques (aucune donnée personnelle) ; la **Queue**
  `eventmaster.notifications` transporte les messages privés, consommés avec le sélecteur `userId = N`.
  Chaque message a un `msgId` unique (UUID) pour ignorer les doublons.
* **JNDI** : `jndi.properties` configure l'annuaire (provider ActiveMQ). Le serveur **et** les clients font un `lookup`
  de `ConnectionFactory`, `EventsTopic` et `NotificationsQueue` : aucun nom physique de destination dans le code.
* **JDBC (H2)** : persistance transactionnelle ; les contraintes `CHECK`/`UNIQUE` sont la dernière ligne de défense.
* **JavaFX** : appels réseau **hors du thread graphique** (`Task`) ; mises à jour de l'interface via `Platform.runLater`.

Détails, règles métier et réponses aux questions d'entretien : [docs/architecture.md](docs/architecture.md).

## Technologies et versions

| Technologie | Version | Usage |
|---|---|---|
| JDK | 17 (testé : OpenJDK 17.0.2) | Compilation et exécution |
| JavaFX | 17.0.10 | Interface graphique |
| Java RMI | JDK | Appels distants (Registry + service) |
| JMS / Broker | Apache ActiveMQ 5.19.1 (API `javax.jms`) | Topic + Queue, broker embarqué dans le serveur |
| JNDI | `ActiveMQInitialContextFactory` (`jndi.properties`) | Lookup ConnectionFactory / destinations |
| JDBC / Base | H2 2.2.224 (mode fichier) | Persistance (`./data/`) |
| Maven | 3.9.x (testé : 3.9.16, Maven embarqué d'IntelliJ IDEA 2026.2.3) | Build, dépendances |
| Tests | JUnit 5.10.2 | Unitaires, concurrence, intégration RMI/JMS/JNDI |
| Docker | non utilisé / fichier broker non testé | — |

## Captures d'écran

Toutes les captures proviennent de l'application réellement exécutée (scénario `--demo`, 4 clients : admin, Alice, Bob, Carol).
Aucun mot de passe n'est visible.

### Parcours illustré du scénario principal

**0. Quatre clients connectés en même temps** — chaque fenêtre est un client JavaFX indépendant, relié au même serveur
par RMI (barre d'état : `RMI : localhost:1099`, `JMS : connecté`).

![Quatre clients connectés](docs/images/18-vue-quatre-clients-connectes.png)

**1. Connexion / inscription** — formulaire simple, mot de passe masqué, accès « visiteur » (catalogue en lecture seule).

![Connexion](docs/images/01-login.png)

**2. L'administrateur crée un événement de 2 places** — onglet *Administration ▸ Événements* ; le serveur contrôle le rôle
ADMIN, valide les champs, puis un bandeau vert confirme la création.

![Création d'événement](docs/images/10-admin-creation-evenement.png)

![Liste des événements (admin)](docs/images/04-admin-evenements.png)

**3. Catalogue, recherche, filtres et détail** — recherche instantanée, filtre par catégorie, tri (date / titre /
disponibilité), pastille de disponibilité colorée et jauge de remplissage dans la fiche.

![Catalogue](docs/images/02-catalogue.png)

![Fiche détaillée](docs/images/03-event-detail.png)

**4. Alice réserve (appel RMI + transaction JDBC)** — le bandeau jaune est la **notification JMS reçue en direct** ;
l'onglet affiche déjà « Mes réservations (1) » et la fiche indique « 1 place disponible sur 2 ».

![Réservation d'Alice](docs/images/11-alice-reservation-confirmee.png)

**5. Bob réserve : l'événement devient complet** — pastille rouge « Complet », jauge pleine, bouton « Réserver » désactivé.

![Événement complet](docs/images/12-bob-evenement-complet.png)

**6. Carol tente de réserver : refus propre côté serveur** — l'erreur métier `EVENT_FULL` remonte par RMI et est affichée
dans un bandeau (pas de fenêtre bloquante) ; la capacité reste inchangée.

![Refus pour événement complet](docs/images/13-carol-refus-complet.png)

**7. Carol rejoint la liste d'attente (position 1)** — le serveur garantit l'ordre d'arrivée (FIFO).

![Liste d'attente](docs/images/06-liste-attente.png)

**8. Alice annule** — action destructive confirmée par l'utilisateur ; la réservation passe à « Annulée » (historique conservé).

![Mes réservations](docs/images/14-alice-mes-reservations.png)

**9. Carol reçoit l'offre en direct (JMS) avec un compte à rebours** — la place est **réservée pour elle** pendant le délai ;
le bouton « Accepter l'offre » est sélectionné automatiquement.

![Notification JMS](docs/images/07-notification-jms.png)

![Offre avec compte à rebours](docs/images/15-carol-offre-compte-a-rebours.png)

**10. Carol accepte : réservation confirmée** — l'offre passe à « Acceptée », la réservation est créée dans la même transaction.

![Offre acceptée](docs/images/16-carol-offre-acceptee.png)

![Offre acceptée (liste d'attente)](docs/images/08-offre-acceptee.png)

**11. Centre de notifications** — historique persistant (en base) + arrivées en direct ; les non-lues sont marquées « NOUVEAU »
et retrouvées après reconnexion.

![Centre de notifications](docs/images/17-carol-centre-notifications.png)

**12. Espace administrateur : participants, liste d'attente, statistiques** — participants et statuts d'un événement,
file d'attente FIFO, puis cartes de synthèse, graphique de fréquentation et tableau classé par demande.

![Participants et attente](docs/images/04b-admin-participants.png)

![Statistiques](docs/images/04c-admin-statistiques.png)

**13. État final : 4 clients cohérents** — Alice annulée, Bob et Carol confirmés, événement complet (2/2).

![Vue finale](docs/images/19-vue-finale-quatre-clients.png)

### Vue d'ensemble : plusieurs clients et refus

![Plusieurs clients](docs/images/05-deux-clients-et-refus.png)

### Preuves techniques (exécutions réelles)

| Preuve | Contenu | Fichier |
|---|---|---|
| Journal serveur | démarrage du Registry RMI, **lookup JNDI**, appels RMI, publications JMS du scénario | [docs/evidence/server-excerpt.txt](docs/evidence/server-excerpt.txt) |
| Tests + journal (image) | 23 tests OK à gauche, journal à droite | ![Preuves](docs/images/09-preuves-tests-et-journal.png) |
| Sortie complète Maven | `mvn test` : 23 tests, 0 échec | [docs/evidence/tests-output.txt](docs/evidence/tests-output.txt) |
| État de la base | événements, réservations, liste d'attente, notifications (toutes publiées), cohérence `reserved = attendu`, mots de passe hachés | [docs/evidence/db-state.txt](docs/evidence/db-state.txt) |
| Persistance | serveur arrêté puis relancé : mêmes événements, réservation et notifications de Carol | [docs/evidence/persistence.txt](docs/evidence/persistence.txt) |

Schéma d'architecture complet : voir [Architecture](#architecture).

### Correspondance captures ↔ technologies

| Écran / preuve | RMI | JMS | JNDI | JDBC | JavaFX |
|---|:-:|:-:|:-:|:-:|:-:|
| Connexion, catalogue, détail | ✔ | | | ✔ | ✔ |
| Réservation / annulation (étapes 4, 5, 8) | ✔ | ✔ (confirmation) | ✔ (lookup) | ✔ (transaction) | ✔ |
| Refus « complet » (étape 6) | ✔ (exception métier) | | | ✔ (`UPDATE` conditionnel) | ✔ |
| Offre en direct (étape 9) | | ✔ (Queue + sélecteur) | ✔ | ✔ (outbox) | ✔ (`Platform.runLater`) |
| Administration et statistiques | ✔ (rôle ADMIN) | ✔ (Topic) | | ✔ | ✔ |
| Journal serveur | ✔ | ✔ | ✔ | | |

## Prérequis

- **JDK 17** (JavaFX 17 est téléchargé par Maven, aucune installation séparée)
- **Maven 3.9+** (ou IntelliJ IDEA, qui embarque Maven)
- Aucun broker ni base à installer : le serveur embarque **ActiveMQ** et **H2**
- Ports : **1099** (RMI Registry), **61616** (JMS/OpenWire), un port dynamique RMI pour l'objet exporté

## Configuration

- Mots de passe des comptes de **démonstration** : variables optionnelles `EM_ADMIN_PASSWORD`, `EM_DEMO_PASSWORD`
  (voir [.env.example](.env.example)). Aucun secret n'est versionné.
- Serveur : `--port 1099`, `--broker tcp://127.0.0.1:61616`, `--no-broker` (broker externe), `--db ./data/eventmaster`,
  `--offer-seconds 60` (durée d'une offre), `--no-seed` (pas de données de démonstration).
- Client : `--host=localhost --port=1099 --broker=tcp://<host>:61616`.
- Autre machine : démarrer le serveur avec `-Djava.rmi.server.hostname=<ip>` et lancer le client avec `--host=<ip>`.

## Installation et lancement

### En ligne de commande

```bash
git clone <url-du-depot> EventMaster && cd EventMaster
mvn -DskipTests package                  # produit server/target/eventmaster-server.jar et client/target/eventmaster-client.jar
java -jar server/target/eventmaster-server.jar        # terminal 1 : Registry RMI + broker JMS + base
java -jar client/target/eventmaster-client.jar        # terminal 2 : un client JavaFX
java -jar client/target/eventmaster-client.jar        # terminal 3 : un autre utilisateur
```

Sous Windows : `scripts\run-server.bat` puis `scripts\run-client.bat` (à répéter pour chaque utilisateur).

### Avec IntelliJ IDEA

1. *File ▸ Open…* et choisir le `pom.xml` à la racine (*Open as Project*), SDK **17**.
2. Panneau Maven ▸ *Lifecycle ▸ package* (ou `mvn -DskipTests package`).
3. Lancer `com.eventmaster.server.ServerMain` (Run), puis `com.eventmaster.client.Launcher` autant de fois que
   nécessaire (*Allow multiple instances* dans la configuration d'exécution). Utiliser `Launcher` et non `ClientApp` :
   `ClientApp` étend `Application` et exige le module JavaFX sur le *module path*.

### Comptes de démonstration (créés au premier lancement, base vide)

| Rôle | E-mail | Mot de passe par défaut |
|---|---|---|
| Administrateur | `admin@eventmaster.local` | `Admin2026!` |
| Utilisateurs | `alice@`, `bob@`, `carol@eventmaster.local` | `Demo2026!` |

Ces comptes n'existent que pour la démonstration locale ; changez-les via les variables ci-dessus. On peut aussi
créer un compte depuis l'écran de connexion.

## Scénario de démonstration

À la main :

1. Admin : créer un événement de **2 places** (onglet *Administration*).
2. Alice et Bob réservent depuis deux clients.
3. Carol tente de réserver → refus « complet » → elle **rejoint la liste d'attente** (position 1).
4. Alice annule → le serveur libère la place **dans une transaction** et publie un message JMS.
5. Carol reçoit **l'offre en direct** (bandeau + compte à rebours) et l'accepte → réservation confirmée.
6. Admin : participants, liste d'attente, statistiques ; l'état de la base est cohérent
   ([docs/evidence/db-state.txt](docs/evidence/db-state.txt)).

Automatiquement (4 vraies fenêtres pilotées, mêmes boutons et mêmes appels RMI/JMS — rien n'est simulé) :

```bash
java -jar server/target/eventmaster-server.jar --db ./data/demo     # base vierge
java -jar client/target/eventmaster-client.jar --demo
```

## Tests

```bash
mvn test        # 23 tests, ~25 s
```

Résultat réellement obtenu : **23 tests, 0 échec** ([docs/evidence/tests-output.txt](docs/evidence/tests-output.txt)).

| Domaine | Test |
|---|---|
| Concurrence | 20 clients / 1 place → 1 seule réservation ; 40 clients / 16 threads / 5 places → exactement 5 |
| Règles métier | double réservation refusée, annulation unique, droits sur les réservations, capacité ≥ réservé, validation |
| Liste d'attente | ordre FIFO, offre, acceptation, refus, expiration → suivant, hausse de capacité, annulation d'événement |
| RMI | vrai Registry + stub : scénario complet 3 clients, autorisations admin/utilisateur, jeton invalide |
| JNDI | lookup réussi de la ConnectionFactory, du Topic et de la Queue |
| JMS | notification privée reçue **uniquement** par son destinataire ; Topic reçu par tous ; reprise après arrêt du broker |
| Sécurité | mots de passe hachés, contrôle des rôles côté serveur |
| Persistance | [docs/evidence/persistence.txt](docs/evidence/persistence.txt) (arrêt + redémarrage du serveur, mêmes données) |

**Limites connues** : l'interface JavaFX est validée par démonstration réelle (captures + vidéo) et non par des tests
automatisés d'UI.

## Structure du projet

```
EventMaster/
├── pom.xml                  parent Maven
├── common/                  interface RMI EventService, DTO sérialisables (records), BusinessException
├── messaging/               JNDI (JndiResources, jndi.properties), JMS producer/consumer, EventMessage
├── server/                  ServerMain, RMI (EventServiceImpl), BookingService, AuthService, DAO JDBC,
│                            NotificationDispatcher (outbox), jobs périodiques, schema.sql, tests
├── client/                  JavaFX : ClientApp/Launcher, ui/ (écrans), net/ (Backend RMI+JMS, Async), demo/
├── docker/                  docker-compose.yml (broker ActiveMQ, non testé)
├── docs/                    architecture.md, images/ (captures), evidence/ (preuves d'exécution)
└── scripts/                 lancement, montage vidéo, génération des preuves
```

## Répartition du travail

*À compléter par le binôme avec les contributions réelles (les commits GitHub doivent refléter ce tableau).*
Découpage naturel du code, adapté aux deux membres :

| Périmètre | Membre | Commits / PR |
|---|---|---|
| Client JavaFX (écrans, notifications, admin) | *[à renseigner]* | |
| Serveur RMI, services métier, JDBC, concurrence | *[à renseigner]* | |
| JMS / JNDI, tests d'intégration | *[à renseigner]* | |
| README, vidéo, préparation de l'entretien | commun | |

## Dépannage

| Symptôme | Cause / solution |
|---|---|
| « Serveur injoignable » | Le serveur n'est pas démarré, ou le port 1099 est occupé. Vérifier `--port` / `--host`. |
| Client sur une autre machine : `Connection refused` / timeout | Démarrer le serveur avec `-Djava.rmi.server.hostname=<ip>` et ouvrir 1099 + le port RMI dynamique. |
| `JMS : indisponible` dans la barre d'état | Broker non joignable. Avec le broker embarqué, relancer le serveur ; avec Docker : `--no-broker` + `docker compose up`. Les notifications restent en base et sont republiées. |
| `JavaFX runtime components are missing` dans IntelliJ | Lancer `Launcher` (pas `ClientApp`). |
| `Database may be already in use` | Un autre serveur utilise déjà `./data/<base>` : l'arrêter ou changer `--db`. |
| Offre expirée trop vite en démonstration | `--offer-seconds 120`. |

## État et limites

**Terminé et vérifié** : tout ce qui est coché dans [Fonctionnalités](#fonctionnalités).

**Choix / limites assumés** :
- Une place par réservation, une réservation active par utilisateur et par événement.
- Les sessions (jetons) sont en mémoire : un redémarrage du serveur impose de se reconnecter.
- Le broker embarqué n'est pas persistant : en cas de redémarrage du broker, les messages non consommés sont perdus,
  mais **aucune notification n'est perdue** car elle est stockée en base (outbox) et consultable dans l'application.
- Les annonces du Topic (disponibilité) sont *best effort* : elles ne servent qu'à rafraîchir l'affichage.
- Pas de TLS, pas de génération PDF/QR, Docker non validé.

## Licence

Projet pédagogique — à compléter selon les règles de l'établissement.
