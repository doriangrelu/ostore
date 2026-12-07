# Architecture Decision Records

Format [MADR](https://adr.github.io/madr/). Un fichier par décision, numérotation continue, jamais
supprimé : une décision remplacée passe en « Remplacé par ADR-XXXX ».

| ADR | Titre | Statut |
|---|---|---|
| [0001](0001-build-maven-multi-module.md) | Build Maven multi-module | Accepté |
| [0002](0002-clean-architecture-modules.md) | Clean architecture et découpage en modules | Accepté |
| [0003](0003-contract-module.md) | Module contrat : interfaces Spring MVC (Feign, OpenAPI) | Accepté |
| [0004](0004-persistence-technology.md) | Accès aux données : Spring Data JDBC | Accepté |
| [0005](0005-database-migrations.md) | Migrations Flyway PostgreSQL / Oracle | Accepté |
| [0006](0006-transaction-model.md) | Modèle de transaction, versions physiques et purge | Accepté |
| [0007](0007-storage-driver-spi.md) | SPI des drivers de stockage | Accepté |
| [0008](0008-api-authentication.md) | Authentification de l'API et de la console | Accepté |
| [0009](0009-pending-objects-visibility.md) | Visibilité des objets en attente | Accepté |
| [0010](0010-multipart-upload.md) | Upload multipart en v1 (non systématique, JSON), assemblé à la finalisation | Accepté (révisé le 2026-12-04) |
| [0011](0011-test-strategy.md) | Stratégie de tests : TI traversants d'abord | Accepté |
| [0012](0012-trunk-based-development.md) | Trunk-based development | Accepté |
| [0013](0013-http-routing.md) | Routage HTTP : S3 sous `/s3`, REST sous `/api/v1` | Remplacé par ADR-0014 |
| [0014](0014-json-api-only.md) | Une seule API, en JSON : abandon de la compatibilité S3 | Accepté |
| [0015](0015-object-api.md) | API des objets (adressage par identifiant), flux binaires et chemins | Accepté |
| [0016](0016-transaction-api.md) | API des transactions et écritures transactionnelles (création, copie, remplacement) | Accepté |
| [0017](0017-admin-console.md) | Console d'administration Svelte, cliente de l'API publique, désactivable | Accepté |
| [0018](0018-object-size-and-native-storage-operations.md) | Taille maximale des objets, multipart S3 natif et copie native | Accepté |
| [0019](0019-bucket-storage-settings.md) | Réglages de stockage par bucket, drivers décrits et migration des blobs | Accepté |
| [0020](0020-health-probes.md) | Sondes de santé (liveness et readiness) | Accepté |
