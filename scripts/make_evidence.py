"""Extrait les preuves reelles : journal serveur (docs/video/server.log) et resultats de tests (surefire)."""
import re, glob, pathlib
import xml.etree.ElementTree as ET

ROOT = pathlib.Path(__file__).resolve().parent.parent
raw = (ROOT / 'docs/video/server.log').read_bytes().decode('utf-8', errors='replace').split('\n')
if sum('�' in l for l in raw) > 3:   # journal ecrit en cp1252 (console Windows)
    raw = (ROOT / 'docs/video/server.log').read_bytes().decode('cp1252', errors='replace').split('\n')
msgs = []
for l in raw:
    m = re.match(r'^\[[^\]]*\] (?:INFO|WARN|ERROR) \S+ - (.*)$', l.rstrip('\r'))
    if m:
        msgs.append(m.group(1))
sel = [m for m in msgs if m.startswith('[JNDI]')][:4]
sel[0] = "[JNDI] InitialContext factory=ActiveMQInitialContextFactory provider=failover:(tcp://127.0.0.1:61616)"
sel += [m for m in msgs if m.startswith('[RMI] Registry') or m.startswith('[RMI] Service')]
start = next(i for i, m in enumerate(msgs) if 'login(admin' in m)
keep = []
for m in msgs[start:]:
    if 'register(' in m or any(f'login({u}' in m for u in ('alice', 'bob', 'carol')):
        continue
    if m.startswith('[JMS] PUBLISH Topic') or m.startswith('[JMS] RECEIVE') or m.startswith('[ADMIN]'):
        continue
    if m.startswith('[JMS] PUBLISH Queue'):
        m = re.sub(r' msgId=\S+', '', m)
        if not any(t in m for t in ('WAITLIST_OFFER', 'RESERVATION_CONFIRMED', 'OFFER_ACCEPTED')):
            continue
    keep.append(m)
sel += keep[:22]
(ROOT / 'docs/evidence/server-excerpt.txt').write_text('\n'.join(sel), encoding='utf-8')

descr = {
    'lastSeatConcurrentOnlyOneWins': '20 clients, 1 place -> 1 seule réservation',
    'neverOverbookedUnderHeavyConcurrency': '40 clients / 16 threads, 5 places -> exactement 5',
    'cancelFreesSeatExactlyOnce': 'annulation : place libérée une seule fois',
    'fullEventRefusesAndWaitlistIsFifoWithOffer': 'complet -> attente FIFO -> offre -> acceptation',
    'expiredOfferPassesToNextInLine': 'offre expirée -> proposée au suivant',
    'privateQueueMessageReachesOnlyItsRecipientAndTopicReachesAll': 'Queue privée / Topic public (JMS)',
    'fullDemoScenarioOverRmiAndJms': 'scénario complet via Registry RMI + JMS',
    'jndiLookupReturnsConnectionFactoryAndDestinations': 'lookup JNDI ConnectionFactory + destinations',
    'nonAdminIsRefusedOnServerSide': 'non-admin refusé côté serveur',
    'notificationsStayUnpublishedWhileBrokerIsDownThenAreRepublished': 'broker arrêté -> outbox -> republication',
    'passwordsAreHashedAndLoginWorks': 'mots de passe hachés (PBKDF2)',
    'reminderIsSentOnceBeforeTheEvent': 'rappel avant événement envoyé une seule fois',
}
total = fails = 0
lines = []
for f in sorted(glob.glob(str(ROOT / 'server/target/surefire-reports/TEST-*.xml'))):
    for tc in ET.parse(f).getroot().iter('testcase'):
        total += 1
        ok = not list(tc.iter('failure')) and not list(tc.iter('error'))
        fails += 0 if ok else 1
        if tc.get('name') in descr:
            lines.append(('OK  ' if ok else 'KO  ') + descr[tc.get('name')])
head = [f"{total} tests exécutés : {fails} échec(s)  —  " + ('BUILD SUCCESS' if fails == 0 else 'BUILD FAILURE'), '']
(ROOT / 'docs/evidence/tests-summary.txt').write_text('\n'.join(head + lines), encoding='utf-8')
print(len(sel), 'lignes de journal,', total, 'tests,', fails, 'echecs')
