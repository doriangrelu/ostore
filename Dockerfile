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

# L'API n'est pas authentifiée avant le jalon M5 (ADR-0008) : OStore n'écoute que sur 127.0.0.1 par défaut, ce qui
# rendrait le conteneur injoignable. Le port n'est donc ouvert à l'intérieur du conteneur que pour être publié :
# toujours le lier à une interface de confiance (-p 127.0.0.1:8080:8080), jamais à Internet.
ENV SERVER_ADDRESS=0.0.0.0

EXPOSE 8080
VOLUME ["/app/data"]

ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/ostore.jar"]
