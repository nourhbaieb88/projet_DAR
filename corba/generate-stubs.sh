#!/bin/bash
# Regenere les souches/squelettes Java a partir de l'IDL (idlj du JDK 8 ; JDK 17 n'a plus d'idlj).
# Le code genere est versionne pour que le build Maven (JDK 17) n'ait pas besoin d'idlj.
cd "$(dirname "$0")" || exit 1
IDLJ="${IDLJ:-idlj}"
rm -rf src/main/java/com/eventmaster/corba/gen
"$IDLJ" -J-Duser.language=en -J-Duser.country=US -J-Dfile.encoding=UTF-8 -fall -td src/main/java \
    -pkgTranslate eventmaster com.eventmaster.corba.gen idl/EventMaster.idl || exit 1
# portabilite : retire la verification d'IOR specifique au JDK 8 (com.sun.corba.*), absente de JacORB/JDK 17
find src/main/java/com/eventmaster/corba/gen -name '*.java' -exec sed -i '/com\.sun\.corba\.se\.impl/d' {} +
