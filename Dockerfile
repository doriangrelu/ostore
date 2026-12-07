# Image d'exécution d'OStore (docs/guide/deploiement.md).
#
# Le jar est construit avant l'image (./mvnw -B package, voir .github/workflows/docker.yml) : l'image ne contient
# que le JRE et le jar, ce qui la garde petite et son build rapide.
#
#   ./mvnw -B -ntp -DskipTests package
#   docker build -t ostore .
FROM eclipse-temurin:25-jre

# Utilisateur sans privilèges ; /app/data reçoit les blobs du driver FileSystem par défaut (./data/blobs).
RUN useradd --system --uid 10001 --no-create-home ostore \
    && mkdir -p /app/data \
    && chown ostore:ostore /app/data

WORKDIR /app

# Jar copié : celui de ./mvnw package par défaut, ou celui d'une release (--build-arg JAR=dist/ostore-server-0.1.0.jar).
ARG JAR=ostore-server/target/ostore-server-*.jar
COPY --chown=ostore:ostore ${JAR} /app/ostore.jar

USER ostore

# Écoute sur toutes les interfaces du conteneur, même sécurité coupée (OStore se replierait sinon sur 127.0.0.1 et
# deviendrait injoignable). Sécurité active par défaut (ADR-0008) : fournir l'émetteur des jetons
# (SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_ISSUER_URI) ; coupée (OSTORE_SECURITY_ENABLED=false), ne publier le port
# que sur une interface de confiance (-p 127.0.0.1:8080:8080).
ENV SERVER_ADDRESS=0.0.0.0

EXPOSE 8080
VOLUME ["/app/data"]

# Sonde de disponibilité (ADR-0020). L'image n'a ni curl ni wget : requête HTTP écrite à la main avec bash (/dev/tcp),
# sans paquet de plus. Le conteneur est « healthy » quand la base répond. Le démarrage (migrations Flyway) peut durer.
HEALTHCHECK --interval=10s --timeout=3s --start-period=40s --retries=5 \
    CMD ["bash", "-c", "exec 3<>/dev/tcp/127.0.0.1/8080 && printf 'GET /actuator/health/readiness HTTP/1.1\r\nHost: localhost\r\nConnection: close\r\n\r\n' >&3 && head -n 1 <&3 | grep -q ' 200'"]

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/ostore.jar"]
