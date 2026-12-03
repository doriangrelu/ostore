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

COPY --chown=ostore:ostore ostore-server/target/ostore-server-*.jar /app/ostore.jar

USER ostore

# Écoute sur toutes les interfaces du conteneur, même sécurité coupée (OStore se replierait sinon sur 127.0.0.1 et
# deviendrait injoignable). Sécurité active par défaut (ADR-0008) : fournir l'émetteur des jetons
# (SPRING_SECURITY_OAUTH2_RESOURCESERVER_JWT_ISSUER_URI) ; coupée (OSTORE_SECURITY_ENABLED=false), ne publier le port
# que sur une interface de confiance (-p 127.0.0.1:8080:8080).
ENV SERVER_ADDRESS=0.0.0.0

EXPOSE 8080
VOLUME ["/app/data"]

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/ostore.jar"]
