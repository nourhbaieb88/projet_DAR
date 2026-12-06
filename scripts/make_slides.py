"""Genere les diapositives de la video (docs/video/slides/*.png, 1920x1080) avec Pillow.
Les textes techniques (sortie du client C++, preuves) sont lus dans docs/evidence : rien n'est invente.
Usage : python scripts/make_slides.py
"""
import pathlib
from PIL import Image, ImageDraw, ImageFont

ROOT = pathlib.Path(__file__).resolve().parent.parent
OUT = ROOT / "docs" / "video" / "slides"
OUT.mkdir(parents=True, exist_ok=True)
F = pathlib.Path("C:/Windows/Fonts")
W, H = 1920, 1080


def font(size, bold=False, mono=False):
    name = ("consolab.ttf" if bold else "consola.ttf") if mono else ("segoeuib.ttf" if bold else "segoeui.ttf")
    return ImageFont.truetype(str(F / name), size)


INK, MUTED, INDIGO = (30, 27, 75), (71, 85, 105), (79, 70, 229)


def gradient(c1, c2):
    img = Image.new("RGB", (W, H))
    px = img.load()
    for y in range(H):
        for x in range(W):
            t = (x / W * 0.6 + y / H * 0.4)
            px[x, y] = tuple(int(c1[i] + (c2[i] - c1[i]) * t) for i in range(3))
    return img


def chip(d, x, y, text, fill=(255, 255, 255), ink=INK, size=34):
    f = font(size, True)
    w = d.textlength(text, font=f)
    d.rounded_rectangle((x, y, x + w + 44, y + 54), 27, fill=fill)
    d.text((x + 22, y + 6), text, font=f, fill=ink)
    return x + w + 44 + 18


def box(d, xy, title, lines, color, fill=(255, 255, 255), tsize=30, lsize=24, mono=False):
    d.rounded_rectangle(xy, 18, fill=fill, outline=color, width=4)
    x, y = xy[0] + 18, xy[1] + 12
    d.text((x, y), title, font=font(tsize, True), fill=INK)
    y += tsize + 14
    for ln in lines:
        d.text((x, y), ln, font=font(lsize, mono=mono), fill=MUTED)
        y += lsize + (14 if lsize >= 26 else 9)


def arrow(d, a, b, color, label=None, dashed=False, lw=5):
    d.line((a, b), fill=color, width=lw)
    import math
    ang = math.atan2(b[1] - a[1], b[0] - a[0])
    for s in (-0.45, 0.45):
        d.line((b, (b[0] - 22 * math.cos(ang + s), b[1] - 22 * math.sin(ang + s))), fill=color, width=lw)
    if label:
        mx, my = (a[0] + b[0]) / 2, (a[1] + b[1]) / 2
        f = font(24, True)
        w = d.textlength(label, font=f)
        d.rounded_rectangle((mx - w / 2 - 12, my - 18, mx + w / 2 + 12, my + 18), 18, fill=color)
        d.text((mx - w / 2, my - 18), label, font=f, fill=(255, 255, 255))


def title(d, text, sub=None):
    d.text((70, 28), text, font=font(54, True), fill=INK)
    if sub:
        d.text((72, 100), sub, font=font(28), fill=MUTED)


# ------------------------------------------------------------------ 1. titre
img = gradient((55, 48, 163), (99, 102, 241))
d = ImageDraw.Draw(img)
d.text((146, 190), "EventMaster", font=font(150, True), fill="white")
d.text((148, 360), "Plateforme distribuée de réservation intelligente d'événements", font=font(46), fill=(224, 231, 255))
d.text((148, 480), "Le problème", font=font(34, True), fill=(199, 210, 254))
for i, t in enumerate(["Deux personnes veulent la dernière place : une seule doit l'obtenir.",
                       "Si l'événement est complet : liste d'attente équitable (FIFO) et offre limitée dans le temps.",
                       "Chaque client est prévenu en direct, sans rafraîchir l'écran."]):
    d.text((148, 535 + i * 56), "•  " + t, font=font(38), fill="white")
x = 146
for t in ["Java RMI", "CORBA (C++)", "JMS · ActiveMQ", "JNDI", "JDBC · H2", "JavaFX", "TLS", "Docker", "API Open-Meteo"]:
    x = chip(d, x, 790, t, size=30)
d.text((146, 915), "Hana Ben Hmad  ·  Nour Hbaieb", font=font(44, True), fill="white")
d.text((146, 985), "Développement d'applications réparties — LSI 3 — Faculté des Sciences de Sfax — 2026-2027",
       font=font(30), fill=(199, 210, 254))
img.save(OUT / "slide-1-titre.png")

# ------------------------------------------------------------------ 2. architecture
img = Image.new("RGB", (W, H), (248, 250, 252))
d = ImageDraw.Draw(img)
title(d, "Architecture : qui parle à qui, avec quelle technologie")
box(d, (400, 130, 1520, 220), "JNDI : annuaire des ressources JMS (jndi.properties)",
    ["lookup de ConnectionFactory · EventsTopic · NotificationsQueue (serveur ET clients)"], (217, 119, 6), (255, 247, 220), 28, 23)
for i, n in enumerate(["Alice", "Bob", "Carol"]):
    box(d, (60, 270 + i * 150, 440, 400 + i * 150), f"Client JavaFX : {n}", ["Stub RMI + listener JMS", "Appels hors du thread UI"], INDIGO, tsize=28, lsize=23)
box(d, (60, 740, 440, 890), "Client C++ (omniORB)", ["Souches générées depuis l'IDL", "Langage ≠ Java : interopérable"], (13, 148, 136), tsize=28, lsize=23)
box(d, (700, 270, 1250, 740), "Serveur EventMaster (Java 17)",
    ["Registry RMI :1099 (TLS optionnel)", "Facade CORBA/IIOP :2809 (JacORB)", "", "BookingService : réservation, annulation,",
     "  liste d'attente FIFO, offres expirantes", "  (transaction + verrou de ligne)", "AuthService : PBKDF2, rôles côté serveur",
     "NotificationDispatcher : outbox → JMS", "WeatherService : appel API externe"], INDIGO, (238, 240, 255), 30, 23)
arrow(d, (440, 400), (700, 400), INDIGO, "RMI")
arrow(d, (440, 815), (700, 650), (13, 148, 136), "CORBA / IIOP")
box(d, (1530, 270, 1870, 450), "Base H2 (JDBC)", ["users, events, reservations,", "waitlist, notifications", "CHECK / UNIQUE"], (15, 118, 110), tsize=28, lsize=22)
arrow(d, (1250, 360), (1530, 360), (15, 118, 110), "JDBC")
box(d, (1530, 520, 1870, 720), "ActiveMQ :61616", ["Topic : annonces publiques", "Queue : messages privés", "sélecteur userId = N"], (190, 18, 60), tsize=28, lsize=22)
arrow(d, (1250, 620), (1530, 620), (190, 18, 60), "JMS publish")
box(d, (1530, 790, 1870, 930), "API externe Open-Meteo", ["météo du jour de l'événement", "HTTPS / JSON, sans clé"], (234, 88, 12), tsize=26, lsize=22)
arrow(d, (1250, 700), (1530, 850), (234, 88, 12), "HTTPS")
d.text((70, 960), "Docker : le serveur complet est conteneurisé (Dockerfile + compose).  RMI : appels synchrones.  JMS : notifications asynchrones.",
       font=font(28), fill=MUTED)
d.text((70, 1005), "CORBA : même métier, contrat IDL neutre, clients dans d'autres langages.", font=font(28), fill=MUTED)
img.save(OUT / "slide-2-architecture.png")

# ------------------------------------------------------------------ 3. CORBA
img = Image.new("RGB", (W, H), (15, 23, 42))
d = ImageDraw.Draw(img)
d.text((70, 24), "CORBA interopérable : client C++ (omniORB) → serveur Java (JacORB)", font=font(50, True), fill="white")
d.text((72, 92), "Un seul contrat IDL, deux langages, deux ORB de fournisseurs différents, protocole GIOP/IIOP", font=font(28), fill=(148, 163, 184))
idl = ["// EventMaster.idl (extrait)", "module eventmaster {", "  struct Event { long long id;",
       "    string title; string startsAt; ... };", "  exception BusinessError {", "    string code; string message; };",
       "  interface EventService {", "    EventSeq listEvents(...);",
       "    WeatherInfo weatherForecast(in long long id);", "    Reservation reserve(in string tok, ...);", "    ...", "  };", "};"]
d.rounded_rectangle((60, 150, 740, 150 + 50 + len(idl) * 34), 16, fill=(30, 41, 59))
d.text((84, 160), "IDL commun", font=font(28, True), fill=(165, 180, 252))
for i, ln in enumerate(idl):
    d.text((84, 205 + i * 34), ln, font=font(22, mono=True), fill=(226, 232, 240))
y0 = 205 + len(idl) * 34 + 40
for i, t in enumerate(["idlj → souches Java  → servant JacORB", "omniidl → souches C++ → client omniORB", "Le servant délègue au même métier que RMI"]):
    d.text((70, y0 + i * 48), "•  " + t, font=font(30, True), fill=(110, 231, 183))
out = (ROOT / "docs" / "evidence" / "corba-interop.txt").read_text(encoding="utf-8")
body = out.split("----- sortie du client C++ -----\n", 1)[1].split("\n----- journal", 1)[0].strip("\n").splitlines()
keep = []
for ln in body:
    if ln.startswith("  #") and not ln.startswith("  #5"):
        continue
    if ln.startswith("categories"):
        continue
    keep.append(ln)
body = [ln for i, ln in enumerate(keep) if not (ln == "" and i > 0 and keep[i - 1] == "")]
d.rounded_rectangle((770, 150, 1870, 1040), 16, fill=(2, 6, 23), outline=(51, 65, 85), width=3)
d.text((794, 160), "$ ./em_client eventmaster.ior      (Ubuntu / WSL2, C++)", font=font(24, True, True), fill=(250, 204, 21))
y = 205
for ln in body:
    col = (226, 232, 240)
    if ln.startswith("==="):
        col = (125, 211, 252)
    elif "BusinessError" in ln or "refuse" in ln:
        col = (252, 165, 165)
    elif ln.startswith("OK"):
        col = (134, 239, 172)
    elif "Open-Meteo" in ln:
        col = (253, 186, 116)
    d.text((794, y), ln[:100], font=font(19, mono=True), fill=col)
    y += 30
assert y < 1040, y
img.save(OUT / "slide-3-corba.png")

# ------------------------------------------------------------------ 4. preuves
img = Image.new("RGB", (W, H), (248, 250, 252))
d = ImageDraw.Draw(img)
title(d, "Preuves réelles d'exécution", "Tout ce qui est annoncé a été exécuté et archivé dans docs/evidence/")
box(d, (60, 160, 940, 560), "31 tests automatiques, 0 échec (mvn test)",
    ["BookingServiceTest      17  20 clients / 1 place -> 1 seule",
     "RmiJmsIntegrationTest     6  Registry + broker + JNDI + JMS",
     "CorbaInteropTest          3  vrais appels IIOP, erreurs IDL",
     "TlsRmiTest                1  RMI chiffre, client en clair refuse",
     "WeatherServiceTest        4  API externe : cache, panne",
     "", "Tests run: 31, Failures: 0, Errors: 0  BUILD SUCCESS"], (22, 163, 74), tsize=32, lsize=24, mono=True)
dock = (ROOT / "docs" / "evidence" / "docker-run.txt").read_text(encoding="utf-8").splitlines()
sel = [l for l in dock if l.startswith(("[BOOT] base", "[RMI] Service", "[CORBA] ORB", "RMI ping", "login ="))]
box(d, (980, 160, 1860, 560), "Docker : serveur complet dans un conteneur", [s.split(" - ")[0].split(", IOR")[0] for s in sel] + ["", "docker compose -f docker/docker-compose.yml up --build"], (37, 99, 235), tsize=32, lsize=22, mono=True)
box(d, (60, 600, 940, 960), "Sécurité : SSL/TLS pour RMI",
    ["Option --tls : Registry et objet distant chiffrés", "(SslRMIServerSocketFactory / ClientSocketFactory)", "Certificat auto-signé généré par scripts/gen-tls.sh",
     "Le mot de passe du login ne circule plus en clair"], (124, 58, 237), tsize=32, lsize=28)
box(d, (980, 600, 1860, 960), "API externe : Open-Meteo",
    ["Le serveur interroge l'API publique (géocodage + prévision)", "Météo du jour J affichée dans la fiche de l'événement", "Cache 30 min ; erreur claire si l'API est injoignable",
     "Aussi disponible via CORBA (vu depuis le client C++)"], (234, 88, 12), tsize=32, lsize=28)
d.text((70, 1000), "Interface JavaFX validée par la démonstration réelle de la vidéo ; broker arrêté → notifications conservées en base puis republiées.", font=font(26), fill=MUTED)
img.save(OUT / "slide-4-preuves.png")

# ------------------------------------------------------------------ 5. conclusion
img = gradient((55, 48, 163), (99, 102, 241))
d = ImageDraw.Draw(img)
d.text((146, 110), "En résumé", font=font(100, True), fill="white")
rows = [("Java RMI", "appels distants synchrones (+ SSL/TLS)"), ("CORBA", "IDL + JacORB, client C++ interopérable"),
        ("JMS · ActiveMQ", "notifications asynchrones Topic + Queue"), ("JNDI", "annuaire des ressources, aucun nom en dur"),
        ("JDBC · H2", "transactions, aucune sur-réservation"), ("JavaFX", "interface réactive, 4 clients simultanés"),
        ("Docker · API Open-Meteo", "déploiement du serveur, météo de l'événement")]
for i, (a, b) in enumerate(rows):
    y = 270 + i * 82
    chip(d, 146, y, a, size=34)
    d.text((620, y + 4), b, font=font(40), fill="white")
d.text((146, 890), "Valeur ajoutée : réservation concurrente sûre, liste d'attente avec offre expirante,", font=font(36), fill=(224, 231, 255))
d.text((146, 940), "notifications en direct, statistiques, interopérabilité multi-langages.", font=font(36), fill=(224, 231, 255))
d.text((146, 1010), "Hana Ben Hmad  ·  Nour Hbaieb   —   projet réalisé ensemble", font=font(36, True), fill="white")
img.save(OUT / "slide-5-conclusion.png")
print("slides ok")
