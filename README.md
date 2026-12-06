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
| **Hana Ben Hmad** | Travail en binôme, **toutes les parties réalisées ensemble** : conception, serveur, client, CORBA, tests, documentation, vidéo |
| **Nour Hbaieb** | Travail en binôme, **toutes les parties réalisées ensemble** : conception, serveur, client, CORBA, tests, documentation, vidéo |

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
- [x] API externe : météo du jour de l'événement (Open-Meteo, appelée par le serveur, testée)
- [ ] Export PDF / QR code — *non implémenté*
- [x] SSL/TLS pour RMI (`--tls`, testé)
- [x] Docker : serveur complet conteneurisé (Dockerfile + compose), testé ([preuve](docs/evidence/docker-run.txt))
- [x] CORBA interopérable : serveur Java (JacORB) ↔ client C++ (omniORB), contrat IDL commun (testé)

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
| CORBA (serveur Java) | JacORB 3.9 + souches `idlj` (JDK 8), exécution sous JDK 17 | Facade IIOP interopérable (`corba/`) |
| CORBA (client non Java) | omniORB 4.3 (C++), `omniidl` | Client C++ qui appelle le serveur Java (`corba/cpp-client/`) |
| SSL/TLS | `javax.rmi.ssl` (JDK), certificat auto-signé | RMI chiffré (`--tls`) |
| API externe | Open-Meteo (HTTP/JSON, sans clé) via `java.net.http` | Météo prévue affichée dans la fiche événement |
| Docker | Docker 29.10 (Dockerfile + compose, testé) | Déploiement du serveur |

## Captures d'écran

Toutes les captures proviennent de l'application réellement exécutée (scénario `--demo`, 4 clients : admin, Alice, Bob, Carol).
Aucun mot de passe n'est visible.

### Interface moderne et animée

Thème refait (dégradés, cartes flottantes avec ombres, onglets modernes) et animations JavaFX natives, sans bibliothèque externe :

* **Notifications flottantes** (toasts) en haut à droite : glissement + fondu, barre de temps, pause au survol, fermeture au clic ;
  l'offre de place reçue en direct par JMS **pulse** pour attirer l'attention ([`Banner.java`](client/src/main/java/com/eventmaster/client/ui/Banner.java)).
* **Bouton flottant « cloche »** en bas à droite avec pastille du nombre de notifications non lues (rebond à l'arrivée d'une nouvelle).
* **Écran de connexion** : dégradé, bulles qui flottent lentement, carte qui apparaît en fondu.
* **Transitions** : fondu à chaque changement d'onglet et de fiche, barre de places qui se remplit en douceur, boutons qui se soulèvent au survol
  ([`Motion.java`](client/src/main/java/com/eventmaster/client/ui/Motion.java), thème dans [`style.css`](client/src/main/resources/style.css)).

![Connexion](docs/images/20-interface-pro-connexion.png)
![Notifications flottantes](docs/images/21-interface-pro-notifications-flottantes.png)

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

## Comprendre le code : comment chaque technologie est utilisée

Cette section explique, avec les extraits réels du projet, **ce que fait chaque technologie et pourquoi on l'a choisie**.

### 1. Java RMI — appeler le serveur comme une méthode locale

**Principe** : le client manipule une interface Java (`EventService`) ; RMI transporte l'appel vers le serveur et renvoie
le résultat (ou une exception). Les objets échangés (`EventDTO`, `ReservationDTO`…) sont des `record` **sérialisables**.

| Étape | Code | Fichier |
|---|---|---|
| Contrat partagé | `public interface EventService extends Remote { ReservationDTO reserve(String token, long eventId) throws RemoteException, BusinessException; … }` | `common/…/EventService.java` |
| Export + publication | `UnicastRemoteObject.exportObject(impl, 0)` puis `registry.rebind("EventMasterService", stub)` | `server/…/ServerMain.java` |
| Recherche côté client | `LocateRegistry.getRegistry(host, port).lookup("EventMasterService")` → **stub** | `client/…/net/Backend.java` |
| Appel | `backend.call(s -> s.reserve(token, eventId))` | `client/…/ui/CatalogueTab.java` |

**Pourquoi RMI ici ?** Réserver est une opération **synchrone** : l'utilisateur veut un résultat immédiat (confirmée /
complet). Une erreur métier (`BusinessException` avec un code comme `EVENT_FULL`) traverse le réseau et déclenche le
bon message dans l'interface.

**Sécurité** : chaque méthode protégée reçoit un jeton ; `EventServiceImpl` vérifie la session puis le rôle
(`auth.requireAdmin(token)`) **côté serveur** — un client modifié ne peut pas se donner des droits.

### 2. JDBC + transactions — ne jamais vendre deux fois la dernière place

**Principe** : toute la cohérence repose sur la base. Une réservation est *une transaction* qui fait tout ou rien :

```java
db.tx(c -> {
    EventDTO e = Dao.Events.lock(c, eventId);            // SELECT ... FOR UPDATE : un seul à la fois par événement
    requireBookable(e);                                   // publié ? pas commencé ?
    if (Dao.Events.tryTake(c, eventId) == 0)              // UPDATE ... WHERE reserved < capacity
        throw new BusinessException(EVENT_FULL, "Événement complet : …");
    long id = Dao.Reservations.insert(c, userId, eventId);
    Dao.Notifications.insert(c, userId, eventId, "RESERVATION_CONFIRMED", …);   // outbox, même transaction
    return Dao.Reservations.find(c, id).orElseThrow();
});                                                       // COMMIT (ou ROLLBACK si exception)
```

`tryTake` est un `UPDATE events SET reserved = reserved + 1 WHERE id = ? AND status = 'PUBLISHED' AND reserved < capacity` :
la base garantit **atomiquement** qu'un seul des deux clients simultanés obtient la dernière place. Même si le code était
faux, `CHECK (reserved <= capacity)` et `UNIQUE (user_id, event_id, active)` empêcheraient l'état invalide.

### 3. JNDI — retrouver les ressources JMS sans les coder en dur

**Principe** : le code ne crée jamais `new ActiveMQConnectionFactory(...)`. Il interroge un **annuaire** :

```java
Context ctx = new InitialContext(env);                       // env = jndi.properties (+ URL du broker)
ConnectionFactory cf = (ConnectionFactory) ctx.lookup("ConnectionFactory");
Topic  topic = (Topic)  ctx.lookup("EventsTopic");           // → eventmaster.events
Queue  queue = (Queue)  ctx.lookup("NotificationsQueue");    // → eventmaster.notifications
```

`messaging/src/main/resources/jndi.properties` associe les noms logiques aux vrais noms (`topic.EventsTopic=eventmaster.events`).
Changer de broker ou renommer une destination = modifier ce fichier, **pas le code**. Les lookups sont visibles dans le
journal : `[JNDI] lookup('EventsTopic') OK -> topic eventmaster.events`.

### 4. JMS — notifier de façon asynchrone, sans bloquer personne

**Principe** : après une opération validée, le serveur **publie un message** et continue. Les clients abonnés le reçoivent
quand ils le peuvent.

| | Topic `eventmaster.events` | Queue `eventmaster.notifications` |
|---|---|---|
| Qui reçoit | **tous** les clients connectés | **un seul** : le destinataire |
| Contenu | disponibilité d'un événement (public) | offre, confirmation, annulation… (privé) |
| Mécanisme | abonnement simple | consommateur avec **sélecteur** `userId = 4` |

```java
// Client (NotificationSubscriber) : écoute asynchrone, hors thread JavaFX
queueConsumer = session.createConsumer(res.notificationsQueue, "userId = " + userId);
queueConsumer.setMessageListener(m -> dispatch(m, onPrivate));
// Interface : le callback JMS est rebasculé sur le thread graphique
backend.startJms(m -> Platform.runLater(() -> onPrivate(m)), …);
```

**Fiabilité (point fort du projet)** : la notification est d'abord écrite en base *dans la transaction métier*
(table `notifications`, `published_at = NULL`) ; elle n'est publiée en JMS **qu'après le COMMIT**. Si le broker est
arrêté, la ligne reste « non publiée » et un job la **republie** au retour du broker. Chaque message porte un `msgId`
(UUID) identique en base et dans JMS, ce qui permet au client d'ignorer les doublons.

### 5. JavaFX — une interface qui ne se fige jamais

- **Aucun appel réseau sur le thread graphique** : `Async.run(() -> backend.call(…), onSuccess, onError)` exécute l'appel
  dans un `Task` et rappelle `onSuccess` sur le thread JavaFX.
- **Messages d'erreur lisibles** : `Backend.describe(Throwable)` transforme `ConnectException`, `BusinessException`, etc.
  en phrases claires (« Serveur injoignable… », « Événement complet… »).
- **Mise à jour en direct** : un message JMS déclenche le rechargement (via RMI) des réservations, de la liste d'attente
  et des notifications ; la base reste la **source de vérité**.
- **Anti-course** : chaque rafraîchissement du catalogue porte un numéro de séquence ; une réponse tardive n'écrase pas une
  plus récente.

### 6. Le scénario « dernière place » expliqué pas à pas

| # | Événement | Ce que fait le système |
|---|---|---|
| 1 | Alice et Bob réservent (capacité 2) | 2 transactions ; `reserved = 2` ; 2 messages JMS « confirmée » |
| 2 | Carol réserve | `tryTake` renvoie 0 → `EVENT_FULL` (aucune écriture) |
| 3 | Carol rejoint l'attente | entrée `WAITING`, position 1 (FIFO par identifiant) |
| 4 | Alice annule | une seule transaction : réservation `CANCELLED`, `reserved` −1, **puis offre à Carol** (`OFFERED`, `reserved` +1, expire dans 60 s) |
| 5 | Commit réussi | le dispatcher publie `WAITLIST_OFFER` sur la Queue → Carol voit le bandeau **sans rafraîchir** |
| 6 | Carol accepte à temps | `OFFERED` → `ACCEPTED` + réservation `CONFIRMED` dans la même transaction |
| 7 | (variante) Carol ne répond pas | le job d'expiration passe l'offre à `EXPIRED`, libère la place et l'offre au suivant |

### 7. Où lire le code en premier ?

1. [`EventService.java`](common/src/main/java/com/eventmaster/common/service/EventService.java) — le contrat complet client/serveur.
2. [`BookingService.java`](server/src/main/java/com/eventmaster/server/service/BookingService.java) — règles métier, transactions, liste d'attente.
3. [`NotificationDispatcher.java`](server/src/main/java/com/eventmaster/server/service/NotificationDispatcher.java) — publication après commit, reprise (outbox).
4. [`JndiResources.java`](messaging/src/main/java/com/eventmaster/messaging/JndiResources.java) et [`NotificationSubscriber.java`](messaging/src/main/java/com/eventmaster/messaging/NotificationSubscriber.java) — JNDI et JMS côté client.
5. [`MainView.java`](client/src/main/java/com/eventmaster/client/ui/MainView.java) — liaison JMS ↔ interface.
6. [`BookingServiceTest.java`](server/src/test/java/com/eventmaster/server/BookingServiceTest.java) et [`RmiJmsIntegrationTest.java`](server/src/test/java/com/eventmaster/server/RmiJmsIntegrationTest.java) — la preuve que tout cela fonctionne.

### Glossaire rapide

| Terme | Signification dans EventMaster |
|---|---|
| **Stub** | proxy généré côté client qui envoie l'appel RMI au serveur |
| **Registry** | annuaire RMI (port 1099) où le serveur publie `EventMasterService` |
| **Outbox** | table `notifications` : on écrit d'abord en base, on publie ensuite en JMS |
| **Sélecteur JMS** | filtre `userId = N` : seul le bon utilisateur consomme son message |
| **FIFO** | premier arrivé, premier servi (liste d'attente) |
| **Offre** | place mise de côté pour un temps limité ; ce n'est pas encore une réservation |

## CORBA : interopérabilité avec un langage autre que Java (C++)

Le même métier que RMI est exposé en **CORBA/IIOP** à partir d'un **contrat IDL neutre**
([corba/idl/EventMaster.idl](corba/idl/EventMaster.idl)). Un client **C++ (omniORB)** appelle le serveur **Java (JacORB)** :
deux langages, deux ORB de fournisseurs différents, un seul protocole (GIOP/IIOP).

```
 client C++ (omniORB)                                         serveur Java (JacORB, JDK 17)
 EventMasterSK.cc (omniidl)  ── GIOP/IIOP :2809 ──▶  EventServiceCorba (servant) ─▶ EventServiceImpl ─▶ BookingService ─▶ JDBC
          ▲                                                  ▲                          (même objet métier que RMI)
          └──────────────── même fichier IDL ────────────────┘ souches Java (idlj)
```

* **Pas de logique dupliquée** : le servant `EventServiceCorba` ne fait que convertir DTO ⇄ structures IDL
  (`Mapper`) et `BusinessException` ⇄ exception IDL `BusinessError` ; transactions, rôles et JMS restent ceux du serveur.
* **Choix d'interopérabilité** : dates en texte ISO-8601 et statuts en `string` (pas de `LocalDateTime`/`enum` Java sur le fil).
* **Bootstrap** : le serveur écrit son **IOR** dans `corba/run/eventmaster.ior` ; le client le lit (`file://`, `IOR:…`).
* Le serveur CORBA est **optionnel** (`--corba-port`), RMI/JMS/JavaFX sont inchangés.

Lancement (preuve réelle : [docs/evidence/corba-interop.txt](docs/evidence/corba-interop.txt)) :

```bash
mvn -DskipTests package
scripts/run-server-corba.sh [adresse-annoncée]          # ou scripts
un-server-corba.bat ; écrit corba/run/eventmaster.ior
# client C++ (Linux ou WSL ; sudo apt install g++ make pkg-config omniidl libomniorb4-dev)
corba/cpp-client/run.sh corba/run/eventmaster.ior [email] [mot de passe]
```

Le client C++ fait : `ping`, `listCategories`, `listEvents`, un `login` raté (exception IDL `BusinessError` capturée en C++),
`login`, `reserve`, `myReservations`, puis `stats` refusé (rôle USER → `FORBIDDEN`, contrôlé côté serveur).

**Sous WSL2** : le client WSL doit joindre Windows. Lancer le serveur avec l'adresse de l'hôte vue depuis WSL
(`ip route | grep default`, ex. `scripts/run-server-corba.sh 172.24.144.1`), car cette adresse est inscrite dans l'IOR.
Pour régénérer les souches Java après modification de l'IDL : `corba/generate-stubs.sh` (nécessite `idlj`, présent dans le JDK 8 ;
le code généré est versionné car le JDK 17 n'a plus d'`idlj`).

**Limites** : pas de Naming Service ni de TLS (IOR par fichier, IIOP en clair) ; les `string` CORBA sont négociées en Latin-1 avec
JacORB (le client C++ demande la conversion UTF-8 locale : `nativeCharCodeSet`). Un client Python (omniORBpy) est possible avec le même IDL
(`omniidl -bpython`) mais n'a pas été exécuté ici : omniORBpy n'est pas installable sur cette machine (pas de paquet Windows, plus de paquet Ubuntu 26.04).

## Fonctionnalités avancées : API externe, SSL/TLS et Docker

**RMI sur SSL/TLS** (option `--tls`, serveur et client) : le Registry et l'objet distant utilisent `SslRMIServerSocketFactory` /
`SslRMIClientSocketFactory` ; le trafic (dont le mot de passe au `login`) est chiffré. Certificat auto-signé de démonstration :

```bash
EM_TLS_PASSWORD=choisir-un-mot-de-passe scripts/gen-tls.sh            # crée certs/ (ignoré par Git)
java -Djavax.net.ssl.keyStore=certs/server.p12 -Djavax.net.ssl.keyStorePassword=$EM_TLS_PASSWORD      -jar server/target/eventmaster-server.jar --tls
java -Djavax.net.ssl.trustStore=certs/truststore.p12 -Djavax.net.ssl.trustStorePassword=$EM_TLS_PASSWORD      -jar client/target/eventmaster-client.jar --tls
```

Test automatique : `TlsRmiTest` (appel chiffré réel ; un client sans SSL est refusé). Limites : certificat auto-signé (en production,
une autorité de certification) ; JMS (OpenWire) et CORBA/IIOP restent en clair.

**API externe (Open-Meteo)** : la fiche d'un événement affiche la **météo prévue le jour J** (ex. « Couvert, 11 à 19 °C, pluie 4 % »).
Le client appelle `weatherForecast(eventId)` en RMI ; c'est le **serveur** qui interroge l'API publique
[Open-Meteo](https://open-meteo.com) (géocodage de la ville puis prévision), met le résultat en cache 30 min et ne transmet
que le nom de ville et la date (aucune donnée personnelle, pas de clé d'API). Ville configurable : `-Dem.weather.city=Sfax`.
L'opération existe aussi dans l'IDL CORBA. Si l'API est injoignable ou la date hors des 16 jours de prévision, l'interface affiche
un message clair et le reste de l'application fonctionne. Tests : `WeatherServiceTest` (réponses simulées, sans réseau).

**Docker** : [Dockerfile](Dockerfile) (build multi-étapes, utilisateur non root) et
[docker/docker-compose.yml](docker/docker-compose.yml) déploient le serveur complet (RMI, broker JMS, H2 persistant, CORBA) :

```bash
docker compose -f docker/docker-compose.yml up --build -d
java -jar client/target/eventmaster-client.jar          # client JavaFX sur l'hôte → localhost:1099
```

## Vidéo de présentation (2 min 46)

Fichier fourni à part (trop lourd pour Git) : `docs/video/EventMaster_demo.mp4`. Contenu : présentation du problème, architecture,
**démonstration réelle** de 4 clients JavaFX (capture d'écran, rien n'est simulé), **client C++ ↔ serveur Java en CORBA**, preuves
(31 tests, Docker, TLS, API météo) et conclusion. Elle se régénère entièrement depuis le dépôt :

```bash
python scripts/make_slides.py                                   # diapositives (lit docs/evidence/)
powershell -File docs/video/tts.ps1                             # voix off depuis docs/video/narration.txt
# enregistrer la démo : serveur sur base vierge + ffmpeg -f gdigrab ... + client --demo, puis
python scripts/build_video.py                                   # montage (ffmpeg)
```

## Tests

```bash
mvn test        # 31 tests, ~50 s
```

Résultat réellement obtenu : **31 tests, 0 échec** (dont 3 tests CORBA, 1 test TLS et 4 tests API météo ; la sortie archivée ci-dessous date d'avant leur ajout) ([docs/evidence/tests-output.txt](docs/evidence/tests-output.txt)).

| Domaine | Test |
|---|---|
| Concurrence | 20 clients / 1 place → 1 seule réservation ; 40 clients / 16 threads / 5 places → exactement 5 |
| Règles métier | double réservation refusée, annulation unique, droits sur les réservations, capacité ≥ réservé, validation |
| Liste d'attente | ordre FIFO, offre, acceptation, refus, expiration → suivant, hausse de capacité, annulation d'événement |
| RMI | vrai Registry + stub : scénario complet 3 clients, autorisations admin/utilisateur, jeton invalide |
| JNDI | lookup réussi de la ConnectionFactory, du Topic et de la Queue |
| JMS | notification privée reçue **uniquement** par son destinataire ; Topic reçu par tous ; reprise après arrêt du broker |
| CORBA | vrais appels GIOP/IIOP (souches idlj → servant JacORB → métier) : catalogue, erreurs IDL, réservation, refus « complet », rôles |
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
├── corba/                   CORBA interopérable : idl/EventMaster.idl, souches Java (gen/), servant + ORB JacORB,
│                            cpp-client/ (client C++ omniORB), generate-stubs.sh
├── client/                  JavaFX : ClientApp/Launcher, ui/ (écrans), net/ (Backend RMI+JMS, Async), demo/
├── docker/                  docker-compose.yml (broker ActiveMQ, non testé)
├── docs/                    architecture.md, images/ (captures), evidence/ (preuves d'exécution)
└── scripts/                 lancement, montage vidéo, génération des preuves
```

## Répartition du travail

Hana Ben Hmad et Nour Hbaieb ont travaillé **ensemble sur l'ensemble du projet** (programmation en binôme : une personne écrit,
l'autre relit et teste, puis les rôles s'inversent). Les commits sont poussés depuis le compte GitHub de l'équipe.

| Périmètre | Réalisé par |
|---|---|
| Conception, architecture, choix des technologies | Hana et Nour, ensemble |
| Client JavaFX (écrans, notifications, admin) | Hana et Nour, ensemble |
| Serveur RMI, services métier, JDBC, concurrence | Hana et Nour, ensemble |
| JMS / JNDI, tests d'intégration | Hana et Nour, ensemble |
| CORBA interopérable (IDL, JacORB, client C++), TLS, Docker, API météo | Hana et Nour, ensemble |
| README, vidéo, préparation de l'entretien | Hana et Nour, ensemble |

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
- Pas de génération PDF/QR ; TLS limité à RMI (JMS et CORBA en clair) ; pas de Naming Service CORBA.

## Licence

Projet pédagogique — à compléter selon les règles de l'établissement.
