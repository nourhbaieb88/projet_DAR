// Client CORBA C++ (omniORB) pour EventMaster : prouve l'interoperabilite avec le serveur Java (JacORB).
// Les souches (EventMasterSK.cc / EventMaster.hh) sont generees par omniidl a partir du MEME fichier IDL
// que celui compile en Java. Usage : ./em_client <fichier-IOR | IOR:... | corbaloc:...> [email] [mot de passe]
#include "EventMaster.hh"
#include <iostream>
#include <fstream>
#include <sstream>
#include <cstdlib>
#include <string>

using namespace std;

static string readIor(const string& arg) {
    if (arg.rfind("IOR:", 0) == 0 || arg.rfind("corbaloc:", 0) == 0) return arg;
    ifstream f(arg);
    if (!f) { cerr << "Impossible de lire le fichier IOR : " << arg << endl; exit(2); }
    stringstream ss; ss << f.rdbuf();
    string s = ss.str();
    while (!s.empty() && isspace((unsigned char)s.back())) s.pop_back();
    return s;
}

static void line(const char* t) { cout << "\n=== " << t << " ===" << endl; }

int main(int argc, char** argv) {
    if (argc < 2) { cerr << "usage: " << argv[0] << " <fichier-IOR|IOR:...> [email] [mot de passe]" << endl; return 2; }
    string email = argc > 2 ? argv[2] : "alice@eventmaster.local";
    string password = argc > 3 ? argv[3] : "Demo2026!";
    try {
        // Sur le fil CORBA, les string sont en Latin-1 (jeu negocie avec JacORB) ; on demande a omniORB
        // de convertir vers/depuis UTF-8 pour que les accents s'affichent correctement dans le terminal.
        const char* orbOpts[][2] = { {"nativeCharCodeSet", "UTF-8"}, {0, 0} };
        CORBA::ORB_var orb = CORBA::ORB_init(argc, argv, "omniORB4", orbOpts);
        CORBA::Object_var obj = orb->string_to_object(readIor(argv[1]).c_str());
        eventmaster::EventService_var svc = eventmaster::EventService::_narrow(obj);
        if (CORBA::is_nil(svc)) { cerr << "Reference CORBA invalide (pas un EventService)" << endl; return 1; }

        line("ping (C++ -> Java)");
        CORBA::String_var pong = svc->ping();
        cout << "ping() = " << pong << endl;

        line("catalogue public : listCategories + listEvents");
        eventmaster::StringSeq_var cats = svc->listCategories();
        cout << "categories :";
        for (CORBA::ULong i = 0; i < cats->length(); i++) cout << " [" << cats[i] << "]";
        cout << endl;
        eventmaster::EventSeq_var events = svc->listEvents("", "", "");
        for (CORBA::ULong i = 0; i < events->length(); i++) {
            const eventmaster::Event& e = events[i];
            cout << "  #" << e.id << " " << e.title << " | " << e.location << " | " << e.startsAt
                 << " | " << e.reserved << "/" << e.capacity << " | " << e.status << endl;
        }

        if (events->length() > 0) {
            line("API externe Open-Meteo appelee par le serveur Java (meteo du jour de l'evenement)");
            try {
                eventmaster::WeatherInfo_var w = svc->weatherForecast(events[0].id);
                cout << w->city << " le " << w->date << " : " << w->description << ", " << w->tempMin << " a "
                     << w->tempMax << " C, pluie " << w->rainProbability << " % (source " << w->source << ")" << endl;
            } catch (const eventmaster::BusinessError& ex) {
                cout << "meteo indisponible : " << ex.code << " - " << ex.message << endl;
            }
        }

        line("erreur metier -> exception IDL BusinessError");
        try {
            svc->login(email.c_str(), "mot-de-passe-incorrect");
            cout << "ERREUR : le login aurait du echouer" << endl;
        } catch (const eventmaster::BusinessError& ex) {
            cout << "BusinessError capturee en C++ : code=" << ex.code << " message=" << ex.message << endl;
        }

        line("login + reservation + mes reservations");
        eventmaster::Session_var s = svc->login(email.c_str(), password.c_str());
        cout << "connecte : " << s->user.name << " (" << s->user.role << "), jeton de session recu" << endl;

        if (events->length() > 0) {
            CORBA::LongLong target = events[0].id;
            for (CORBA::ULong i = 0; i < events->length(); i++)
                if (events[i].reserved < events[i].capacity) { target = events[i].id; break; }
            try {
                eventmaster::Reservation_var r = svc->reserve(s->token, target);
                cout << "reservation " << r->reference << " " << r->status << " pour \"" << r->eventTitle << "\"" << endl;
            } catch (const eventmaster::BusinessError& ex) {
                cout << "reserve refuse : " << ex.code << " - " << ex.message << endl;
            }
        }
        eventmaster::ReservationSeq_var mine = svc->myReservations(s->token);
        cout << mine->length() << " reservation(s) :" << endl;
        for (CORBA::ULong i = 0; i < mine->length(); i++)
            cout << "  " << mine[i].reference << " | " << mine[i].eventTitle << " | " << mine[i].status << endl;

        line("controle de role cote serveur (USER ne peut pas lire les stats)");
        try {
            eventmaster::StatsInfo_var st = svc->stats(s->token);
            cout << "stats : " << st->events << " evenements (compte ADMIN)" << endl;
        } catch (const eventmaster::BusinessError& ex) {
            cout << "refuse comme prevu : " << ex.code << " - " << ex.message << endl;
        }

        svc->logout(s->token);
        cout << "\nOK : client C++ <-> serveur Java via CORBA/IIOP" << endl;
        orb->destroy();
    } catch (const CORBA::Exception& ex) {
        cerr << "Exception CORBA : " << ex._name() << endl;
        return 1;
    }
    return 0;
}
