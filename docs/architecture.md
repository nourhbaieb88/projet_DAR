# EventMaster — architecture, règles métier et préparation à l'entretien

## 1. Modules

| Module | Rôle | Classes clés |
|---|---|---|
| `common` | Contrat client/serveur | `EventService` (interface `Remote`), DTO `record` sérialisables, `BusinessException` (code d'erreur) |
| `messaging` | JNDI + JMS | `JndiResources` (lookup), `NotificationPublisher`, `NotificationSubscriber`, `EventMessage` |
| `server` | Métier, RMI, JDBC | `ServerMain`, `EventServiceImpl`, `BookingService`, `AuthService`, `Dao`, `NotificationDispatcher`, `BackgroundJobs` |
| `corba` | Interopérabilité CORBA/IIOP (IDL, souches idlj, ORB JacORB) | `EventMaster.idl`, `EventServiceCorba` (servant), `Mapper`, `CorbaServer`, `cpp-client/` |
| `client` | JavaFX | `ClientApp`/`Launcher`, `ui/*Tab`, `net/Backend` (stub RMI + JMS), `net/Async` |

Dépendances : `client → common, messaging` ; `server → common, messaging` ; `common` et `messaging` sont indépendants.

## 2. Flux d'une réservation

```
JavaFX (thread FX)         Task (thread I/O)            Serveur                         Base / Broker
 clic « Réserver »  ──────▶ backend.call(reserve) ─RMI─▶ EventServiceImpl.reserve
                                                          ├─ AuthService.require(token)
                                                          └─ BookingService.reserve
                                                               BEGIN
                                                               SELECT … FOR UPDATE (événement)   ─▶ H2
                                                               contrôles (publié, futur, doublon)
                                                               UPDATE events SET reserved=reserved+1
                                                                 WHERE id=? AND reserved<capacity
                                                               INSERT reservation + notification (outbox)
                                                               COMMIT
                                                          └─ dispatcher.eventChanged()  (APRÈS commit)
                                                               publie la Queue privée + le Topic public ─▶ ActiveMQ
 mise à jour UI  ◀──────── callback onSucceeded ◀──────── ReservationDTO (réponse RMI synchrone)
 bandeau « en direct » ◀── Platform.runLater ◀── MessageListener JMS (thread JMS) ◀── Broker
```

## 3. Concurrence : pourquoi la dernière place n'est jamais attribuée deux fois

1. **Transaction** JDBC par opération (`Database.tx` : commit ou rollback).
2. **Verrou de ligne** `SELECT … FOR UPDATE` sur l'événement : les opérations sur un même événement sont sérialisées.
3. **Mise à jour conditionnelle atomique** `reserved < capacity` : même sans verrou, un seul `UPDATE` peut réussir.
4. **Contraintes** de dernière ligne : `CHECK (reserved <= capacity)`, `UNIQUE (user_id, event_id, active)` (une seule
   réservation active par utilisateur ; `active` vaut 1 puis `NULL` à l'annulation).
5. L'annulation est un `UPDATE … WHERE status='CONFIRMED'` : la place n'est libérée qu'**une fois**.

Preuves : `lastSeatConcurrentOnlyOneWins`, `neverOverbookedUnderHeavyConcurrency`, `cancelFreesSeatExactlyOnce`
(`server/src/test/java/.../BookingServiceTest.java`).

## 4. Liste d'attente et offres expirantes

```
WAITING ──(place libérée, premier de la file)──▶ OFFERED ──accepter──▶ ACCEPTED  (→ réservation CONFIRMED)
   │                                                 ├──refuser──▶ DECLINED  (→ place proposée au suivant)
   └──quitter──▶ LEFT                                └──délai dépassé──▶ EXPIRED (→ place proposée au suivant)
```

- Ordre **FIFO strict** (par identifiant d'inscription).
- Une offre **n'est pas une réservation** : mais la place est **mise de côté** (`reserved` l'inclut) pour que personne ne
  puisse la « voler » pendant le délai.
- L'expiration est traitée par un job serveur (toutes les 2 s) **et** à l'acceptation tardive.
- Une hausse de capacité par l'administrateur déclenche aussi des offres.

## 5. JMS : Topic, Queue, JNDI

| Destination (nom JNDI → nom physique) | Type | Contenu | Consommation |
|---|---|---|---|
| `EventsTopic` → `eventmaster.events` | Topic | annonce de disponibilité (aucune donnée personnelle) | tous les clients connectés |
| `NotificationsQueue` → `eventmaster.notifications` | Queue persistante | notification privée (offre, confirmation…) | sélecteur `userId = N` : seul le destinataire |

- **JNDI** (`messaging/src/main/resources/jndi.properties`) : provider ActiveMQ ; le code ne connaît que les noms
  `ConnectionFactory`, `EventsTopic`, `NotificationsQueue`. Les lookups sont journalisés (`[JNDI] lookup(...) OK`).
- **Doublons** : chaque message porte un `msgId` UUID (le même que la ligne en base). Le client ignore un `msgId` déjà
  affiché, et l'historique est rechargé depuis la base (source de vérité).
- **Producteur** : la session reste ouverte tant que le publisher vit (le message est envoyé avant toute fermeture).
- **Version** : `javax.jms` (ActiveMQ 5.19.1), cohérente entre broker et client.

### Si le broker tombe
1. Les notifications sont **écrites en base dans la transaction métier** (table `notifications`, `published_at = NULL`).
2. La publication JMS a lieu **après le commit** ; si elle échoue, la ligne reste non publiée.
3. Un job (toutes les 5 s) **republie** les lignes en attente dès que le broker revient (test
   `notificationsStayUnpublishedWhileBrokerIsDownThenAreRepublished`).
4. Côté client, le transport `failover:` d'ActiveMQ **se reconnecte et se réabonne** automatiquement ; la barre d'état
   indique « broker injoignable, reconnexion… ».
5. Dans tous les cas, l'historique des notifications est lisible via RMI : rien n'est perdu.

## 6. Sécurité

- Mots de passe : **PBKDF2-HMAC-SHA256**, sel aléatoire, 120 000 itérations, comparaison en temps constant.
- Jetons de session aléatoires (256 bits), expiration 8 h ; **rôles contrôlés côté serveur** (`requireAdmin`).
- Requêtes SQL **paramétrées** (pas d'injection), validation de toutes les entrées métier.
- Aucun secret dans Git ; mots de passe de démonstration surchargeables (`.env.example`).
- Les notifications privées ne transitent jamais par le Topic public.
- Non implémenté : TLS (RMI/JMS en clair sur le réseau local), limitation de débit.

## 7. Interface réactive

Tout appel RMI/JMS/JDBC s'exécute dans `Async.run` (`javafx.concurrent.Task` sur un pool de threads daemon).
Les résultats reviennent sur le thread JavaFX ; les callbacks JMS passent par `Platform.runLater`. Les requêtes de
catalogue portent un numéro de séquence : une réponse tardive n'écrase jamais une plus récente.

## 8. Questions d'entretien — réponses courtes

**RMI synchrone vs JMS asynchrone ?** RMI : l'appelant attend la réponse (réserver, annuler) et reçoit une exception
métier en cas de refus. JMS : le serveur publie sans attendre les clients ; les clients traitent plus tard, même s'ils ne
sont pas connectés au moment de l'envoi (Queue persistante).

**Rôle du Registry ?** Annuaire RMI : `rebind("EventMasterService", stub)` côté serveur, `lookup` côté client pour obtenir
le **stub** (proxy) qui sérialise l'appel vers l'objet distant exporté (`UnicastRemoteObject.exportObject`).

**Topic vs Queue ?** Topic : diffusion à tous les abonnés (annonces publiques). Queue : un message est consommé par un seul
consommateur ; avec le sélecteur `userId = N`, par son destinataire (notifications privées).

**Rôle de JNDI ?** Découpler le code des ressources : le lookup retrouve la `ConnectionFactory` et les destinations
configurées dans `jndi.properties` ; changer de broker ou renommer une destination ne demande aucune modification du code.

**Comment éviter la sur-réservation ?** Voir §3 : transaction + verrou de ligne + `UPDATE` conditionnel + `CHECK`.
Un compteur en mémoire seul serait faux dès qu'il y a plusieurs serveurs ou un redémarrage.

**Pourquoi une transaction ?** Réserver = décrémenter la capacité + créer la réservation + créer la notification : tout ou
rien. Sans transaction, un échec au milieu laisserait une place perdue ou une réservation sans place.

**Et si le broker tombe ?** Voir §5 (outbox + republication + reconnexion `failover`).

**Comment éviter les doublons de messages ?** `msgId` unique par notification (même clé en base et dans JMS) ; le client
ignore un `msgId` déjà vu. Les opérations métier elles-mêmes sont idempotentes grâce aux contraintes (`UNIQUE`,
annulation conditionnelle).

**Comment l'interface reste-t-elle réactive ?** Voir §7.

**Pourquoi le serveur publie-t-il APRÈS le commit ?** Pour ne jamais annoncer une opération qui serait annulée par un
rollback ; l'outbox garantit qu'une opération validée finit toujours par être notifiée.
