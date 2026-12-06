# Image du serveur EventMaster (RMI + JMS embarque + JDBC/H2 + CORBA optionnel).
# Build : docker build -t eventmaster-server .      (le client JavaFX n'est pas construit ici)
FROM maven:3.9-eclipse-temurin-17 AS build
WORKDIR /src
COPY pom.xml .
COPY common/pom.xml common/pom.xml
COPY corba/pom.xml corba/pom.xml
COPY messaging/pom.xml messaging/pom.xml
COPY server/pom.xml server/pom.xml
COPY client/pom.xml client/pom.xml
COPY common common
COPY corba corba
COPY messaging messaging
COPY server server
RUN mvn -q -B -pl server -am -DskipTests package

FROM eclipse-temurin:17-jre
WORKDIR /app
COPY --from=build /src/server/target/eventmaster-server.jar app.jar
RUN useradd -r -u 1001 em && mkdir /data && chown em /data
USER em
VOLUME /data
# 1099 Registry RMI, 1100 objet RMI, 61616 broker JMS, 2809 CORBA/IIOP
EXPOSE 1099 1100 61616 2809
ENV JAVA_OPTS=""
ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -Dem.rmi.object.port=1100 -Djava.rmi.server.hostname=${EM_PUBLIC_HOST:-localhost} -jar app.jar --db /data/eventmaster --corba-port 2809 --corba-host ${EM_PUBLIC_HOST:-localhost} --corba-ior /data/eventmaster.ior \"$@\"", "--"]
CMD []
