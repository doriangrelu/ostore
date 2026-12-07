# Journal des modifications

Modifications notables d'OStore, par version, générées depuis l'historique Git
([Conventional Commits](https://www.conventionalcommits.org/fr/v1.0.0/)) par [git-cliff](https://git-cliff.org).

## [0.1.0] - 2026-12-07

Première version publique d'OStore, un service de stockage d'objets open source (Apache 2.0) à **API JSON** et à
**transactions** : un fichier déposé *en attente* n'est conservé que si un autre service valide la transaction avant
son expiration ; sinon il est supprimé, métadonnées et contenu compris. Version 0.x : l'API peut encore changer.

### Ce que fait OStore

- **Objets** rangés dans des buckets, désignés par leur identifiant (UUID v7), contenus transmis en flux à mémoire
  bornée, stockés sur disque ou dans un stockage compatible S3 ; métadonnées en PostgreSQL ou Oracle.
- **Une API JSON unique** décrite par OpenAPI, aux sémantiques inspirées de S3 (ETag, `Range`, pagination), sans XML
  ni SigV4 ; le module `ostore-contract` donne ses interfaces Java et ses DTO.
- **Transactions** : dépôt en attente, validation, annulation, prolongation, expiration et purge automatiques.
- **Multipart** : envoi d'un gros fichier en parties parallèles et reprises, à l'initiative du client.
- **Console d'administration** web (désactivée par défaut) : buckets, objets, transactions, drivers.
- **Sécurité** : API authentifiée par jeton OAuth2 (JWT ou opaque), console par connexion OIDC, droits lecture,
  écriture et administration.
- **Exploitation** : image Docker, sondes de santé, plusieurs instances sur une même base, schéma appliqué à part
  (`render-sql`, démarrage en validation), Oracle à deux comptes.

### Jalons

- **M0 — Fondations** : méthode, décisions d'architecture, build, CI et qualité.
- **M1 — Buckets** : socle technique et buckets de bout en bout, sur PostgreSQL et Oracle.
- **M2 — Objets** : SPI de stockage, drivers FileSystem et S3, flux de bout en bout.
- **M3 — Transactions** : dépôt en attente, validation, annulation, expiration et purge ; puis durcissement (M3b).
- **M4 — Console** : console d'administration Svelte, retirable.
- **M5 — Sécurité** : authentification de l'API et de la console.
- **M6 — Multipart** : envoi en parties, depuis l'API et la console.
- **M7 — Exploitation** : sondes, démarrage en validation, Oracle à deux comptes, rendu SQL des migrations.

### Limites connues

- Pas d'artefact Maven publié : le contrat, la SPI et les drivers se construisent depuis le dépôt.
- La console reprend un envoi en parties tant que la page reste ouverte, pas après son rechargement.
- La session de la console vit dans l'instance qui l'a connectée : plusieurs instances demandent une affinité de
  session.

### Guides

[Démarrage rapide](https://github.com/doriangrelu/ostore/blob/v0.1.0/docs/guide/demarrage.md) ·
[Utiliser l'API](https://github.com/doriangrelu/ostore/blob/v0.1.0/docs/guide/api.md) ·
[Transactions](https://github.com/doriangrelu/ostore/blob/v0.1.0/docs/guide/transactions.md) ·
[Envoi en plusieurs parties](https://github.com/doriangrelu/ostore/blob/v0.1.0/docs/guide/multipart.md) ·
[Configuration](https://github.com/doriangrelu/ostore/blob/v0.1.0/docs/guide/configuration.md) ·
[Déploiement](https://github.com/doriangrelu/ostore/blob/v0.1.0/docs/guide/deploiement.md) ·
[Console](https://github.com/doriangrelu/ostore/blob/v0.1.0/docs/console.md)

Image : `ghcr.io/doriangrelu/ostore:0.1.0`. Fichiers joints : jar du serveur et sa somme SHA-256, contrat OpenAPI,
schéma SQL complet PostgreSQL et Oracle.

### Fonctionnalités

- Deliver bucket slice across rest and s3 apis ([6750c91](https://github.com/doriangrelu/ostore/commit/6750c91fc7f39b09dd89877085346a02d46528f1))
- **driver-spi** : Add storage driver spi, conformance kit and filesystem driver ([8dd1465](https://github.com/doriangrelu/ostore/commit/8dd146563bb2a8a997dc2eb84fbee9df91537a82))
- **driver-s3** : Add s3 storage driver ([9fd544d](https://github.com/doriangrelu/ostore/commit/9fd544d81b6e758e2c9222e0432efe4fec938334))
- Deliver object slice with streaming api and asynchronous purge ([9190770](https://github.com/doriangrelu/ostore/commit/919077014337327eb3ddc3e9be349db750cd2256))
- Deliver transactions with pending writes, commit, rollback and expiry ([2a1e361](https://github.com/doriangrelu/ostore/commit/2a1e3618ba596162d08cadb2e5cd3d8e277d9ca8))
- **api-rest** : [**rupture**] Reserve pending objects to their transaction ([6d20e96](https://github.com/doriangrelu/ostore/commit/6d20e962220fcd50303bcec97ada80e100461a57))
- **api-rest** : Bound object size and content type length ([8b38d5f](https://github.com/doriangrelu/ostore/commit/8b38d5f60bab25b0359a2acdb009b3d0e575b870))
- **driver-s3** : Upload large blobs in parts and abort abandoned transfers ([ff94cd5](https://github.com/doriangrelu/ostore/commit/ff94cd51ef1ba92ca9f02feea54891dc4c4abde9))
- **driver-spi** : Copy blobs natively inside the storage backend ([3103475](https://github.com/doriangrelu/ostore/commit/3103475e1875a5089314490f4e3652e1c3b380db))
- **contract** : [**rupture**] List transactions and count the objects of a bucket ([e4da671](https://github.com/doriangrelu/ostore/commit/e4da67104b5422ab2bd705fb5f0143965b39f57e))
- **console** : Serve the Svelte admin console under /console ([bf556ba](https://github.com/doriangrelu/ostore/commit/bf556baf4c0149ce40fa50f7d39b494cc58d9974))
- **console** : Type the console against a versioned OpenAPI specification ([1407188](https://github.com/doriangrelu/ostore/commit/1407188a438e36280f58f9bc6005275f9ead5a80))
- **console** : Bucket and object screens ([d613168](https://github.com/doriangrelu/ostore/commit/d613168a5699192e1edcac8e500474ff22168e7c))
- **console** : Transaction screens ([28a7944](https://github.com/doriangrelu/ostore/commit/28a7944469faa185e4c96b0332393c4bf379c9ab))
- **console** : Dashboard ([8ace835](https://github.com/doriangrelu/ostore/commit/8ace83537a037546a1aa2a2762d508c4fae7b308))
- **contract** : [**rupture**] Expose and choose the storage driver of a bucket ([4a80185](https://github.com/doriangrelu/ostore/commit/4a80185987a7f6e3e24fd4aff40bb9e153e249e1))
- **console** : Show bucket drivers and choose one at creation ([9abff6c](https://github.com/doriangrelu/ostore/commit/9abff6c5c577d59392c65ad9a466e324eb351d0b))
- **contract** : [**rupture**] Describe storage drivers and path layouts ([b54e3d0](https://github.com/doriangrelu/ostore/commit/b54e3d023d519229f3a59aea927c1e2b3fbd7c89))
- **console** : Drivers page ([f5b9af8](https://github.com/doriangrelu/ostore/commit/f5b9af8b18e128ed3537080574879ac5113dad2a))
- **contract** : [**rupture**] Storage settings of a bucket ([c7fa7b6](https://github.com/doriangrelu/ostore/commit/c7fa7b6111a5a4bc7a456935773de66e42dd4918))
- **console** : Edit the storage settings of a bucket ([97c3fc8](https://github.com/doriangrelu/ostore/commit/97c3fc88a93ecf516a877e228802f03d668ab142))
- **storage** : Move existing blobs to new bucket settings ([31b0082](https://github.com/doriangrelu/ostore/commit/31b008204efb794447f134cc75ef01d7aef1fc1a))
- **console** : Follow the blob migration of a bucket ([77c236b](https://github.com/doriangrelu/ostore/commit/77c236b0fabd7106ff568e0a87c5429c5c0e6187))
- **storage** : Migrate blobs on access ([be57d3f](https://github.com/doriangrelu/ostore/commit/be57d3f779623fb8740c734ffee82d629c92c504))
- **console** : Offer the on-access migration mode ([b846714](https://github.com/doriangrelu/ostore/commit/b8467147a0e92c6ccdf0df27ed5e675b3e8468d2))
- **storage** : Tell where the blob of an object is stored ([7e52b27](https://github.com/doriangrelu/ostore/commit/7e52b279d16fded52e309a4ab21f44b1f4c7a267))
- **console** : Show the blob location in the object detail ([f1bfc4c](https://github.com/doriangrelu/ostore/commit/f1bfc4c7e3a90c4bc2e016352af11e4bde59a5da))
- **security** : Authenticate API calls with OAuth2 tokens ([e26b575](https://github.com/doriangrelu/ostore/commit/e26b575374431b80f89ae37b753879537e42d34a))
- **security** : Grant read, write and admin rights from the token ([133b3ff](https://github.com/doriangrelu/ostore/commit/133b3ff67c6c1a57725bf0d848b0f55a532a7ee9))
- **security** : Sign in to the console with OIDC ([0eb554b](https://github.com/doriangrelu/ostore/commit/0eb554b452ea54ec3bf095d342a9cf33223ec15a))
- **console** : Sign in, sign out and hide actions by rights ([9f52d30](https://github.com/doriangrelu/ostore/commit/9f52d306f4eb60bc2f4b94b135f20f10349ce676))
- **console** : Add a content security policy ([bd9ccb1](https://github.com/doriangrelu/ostore/commit/bd9ccb12dc41af89585ec0624ab47fc57699c9ee))
- **transactions** : Record who opens, closes and extends a transaction ([1933a36](https://github.com/doriangrelu/ostore/commit/1933a365480b612298a83f4526891d8bc8b71ccc))
- **console** : Show who acted on a transaction ([c977d59](https://github.com/doriangrelu/ostore/commit/c977d5935e1e1fab37745933abee768491325c26))
- **drivers** : Assemble blobs natively ([570c85d](https://github.com/doriangrelu/ostore/commit/570c85d6e829c689e8c3ba6038fd05d2141b9b8c))
- **objects** : Upload a new object in parts ([d73bb0d](https://github.com/doriangrelu/ostore/commit/d73bb0ddf35b777e1da6c99e6e9e7a4d3841b0bb))
- **objects** : Replace an object in parts ([ce928fa](https://github.com/doriangrelu/ostore/commit/ce928fa6360abd1eae19ea324c612681ac081f37))
- **console** : Upload large files in parts ([c762cf8](https://github.com/doriangrelu/ostore/commit/c762cf8bc0a8e9606a2865809e5cdc7c6088ea41))
- **ops** : Expose liveness and readiness probes ([fc9d43f](https://github.com/doriangrelu/ostore/commit/fc9d43ff5ec2350243d86e02951d9b8adda57d7d))
- **ops** : Validate the schema instead of migrating it on demand ([91fb4f1](https://github.com/doriangrelu/ostore/commit/91fb4f1c555f02e3d707a34983681ca739527c58))
- **ops** : Deploy Oracle with an owner, an application account and synonyms ([8bab044](https://github.com/doriangrelu/ostore/commit/8bab0441a336f4e653d042c44cd5c4616256556b))
- **ops** : Render the migrations as SQL to apply separately ([7245fa2](https://github.com/doriangrelu/ostore/commit/7245fa2a0aeb96638b87a5f680376e05b14358d5))

### Corrections

- **persistence** : Store dates in utc regardless of jvm time zone ([5c94cbe](https://github.com/doriangrelu/ostore/commit/5c94cbe21bae2b14ed2b52b70637e863ce6ac1ca))
- **application** : Lock the target object before replacing or deleting it ([a9d629f](https://github.com/doriangrelu/ostore/commit/a9d629f1dfa162e3e988abb22515b636288ac183))
- **api-rest** : Never let a browser render stored content ([7b1eabd](https://github.com/doriangrelu/ostore/commit/7b1eabdc475e37c47dccbcb8a0be07c56fb4e4db))
- **api-rest** : Answer bad client input with 400 and keep failures traced ([7442b2f](https://github.com/doriangrelu/ostore/commit/7442b2f2eb8a145265dfeedff5e270183716887e))
- **persistence** : Purge blobs safely after a grace delay and a crash ([3a8514b](https://github.com/doriangrelu/ostore/commit/3a8514b1d4b6d241871916bcdb3036246efb9ab7))
- **contract** : Describe success and error responses in OpenAPI ([ec51468](https://github.com/doriangrelu/ostore/commit/ec514684c31c130ffdfc3e013ee9cb2e81dfe528))
- **security** : Validate right values, listen on IPv6 and drop logout ([441140c](https://github.com/doriangrelu/ostore/commit/441140cb65d9165c9ac1df456a88476e2c47a3fc))
- **security** : Keep token calls apart from console sessions ([db9a73e](https://github.com/doriangrelu/ostore/commit/db9a73e9d11f13d323e5dc1c6cacfd2defbcbf59))
- **deploy** : Accept only tokens issued for OStore in the sample ([d8c1082](https://github.com/doriangrelu/ostore/commit/d8c1082efaf89679f05e95ed083007c4de31925a))
- **objects** : Copy and migrate objects uploaded in parts ([a071b5f](https://github.com/doriangrelu/ostore/commit/a071b5ff19e160b006ecfda5413c647a1e801c5d))
- **console** : Abort uploads in parts on failure and cancel ([2187212](https://github.com/doriangrelu/ostore/commit/2187212d298fc9b84455bd07d47e7d8de4338dd9))
- **multipart** : Close only the open part when a streamed assembly stops ([fe561a9](https://github.com/doriangrelu/ostore/commit/fe561a9a98e5962692adac8a4f78e95fa948a9ff))
- **multipart** : Guard upload start and completion list, clarify abort ([8d5f0ad](https://github.com/doriangrelu/ostore/commit/8d5f0ad6a51ddf1c14fc8eec0018c63fe3dba447))
- **contract** : Keep existing OpenAPI operation ids ([f4f583d](https://github.com/doriangrelu/ostore/commit/f4f583da99026e3eebccad087569144ae0f7bdc0))
- **console** : Disable Cancel while an upload in parts completes ([8a894af](https://github.com/doriangrelu/ostore/commit/8a894af739c01b49144f0df109b9cf1390b9895a))
- **ops** : Tolerate a newer schema and explain divergences ([f741aa6](https://github.com/doriangrelu/ostore/commit/f741aa6cf0cdc0991317094b9ce1645eebde2960))
- **ops** : One source for the history table name, runnable guide example ([9ae9733](https://github.com/doriangrelu/ostore/commit/9ae97330a9e5ebc2e1d17314360ee58d1bf9e8fc))
- **ops** : Make the rendered SQL stop at the first error ([f11f577](https://github.com/doriangrelu/ostore/commit/f11f57767e318bbbd9cc4577633e0be130d053de))
- **ops** : Clearer schema refusal and owner schema comment ([db1fc05](https://github.com/doriangrelu/ostore/commit/db1fc0502362b9489eb17553b5475fb10a1e24e3))
- **ops** : Deny exposed actuator endpoints other than health ([663c411](https://github.com/doriangrelu/ostore/commit/663c41104ff546442fe3c6886290b09a4b42b447))
- **ops** : End the rendered Oracle SQL with EXIT ([1c358df](https://github.com/doriangrelu/ostore/commit/1c358df0e4b1402578c76977e69989764165e1ab))
- **release** : Publish the edge image on main pushes ([65a0ea8](https://github.com/doriangrelu/ostore/commit/65a0ea864579313d8c226f37b5c7fa726e530265))

### Performances

- **persistence** : Close transactions without one write per object ([c7a4fb1](https://github.com/doriangrelu/ostore/commit/c7a4fb107ccee3495eaf2b2d8b1f2e0e1f95b34d))

### Remaniements

- Organize classes into typed packages ([2debf55](https://github.com/doriangrelu/ostore/commit/2debf55f2a635c992c869c484ad433ad96a1ecf9))
- **api** : [**rupture**] Expose a single json api and drop s3 protocol support ([084b62c](https://github.com/doriangrelu/ostore/commit/084b62c54b167f50ad7f0826e277ad7aa82ac58a))
- **driver-spi** : [**rupture**] Let a path layout organize blobs ([6d6f3d4](https://github.com/doriangrelu/ostore/commit/6d6f3d440e152ea1ad47447137e2798558fee84d))
- **api** : [**rupture**] Address objects by identifier with a free optional name ([ee03205](https://github.com/doriangrelu/ostore/commit/ee032051ff77bfbb219dea7b4191e6e1de3ea40a))
- **ops** : Share the Oracle Flyway schema rule and rename the deployment IT ([e2281b0](https://github.com/doriangrelu/ostore/commit/e2281b050e77e8c0ce17cfdc2f3f3519f5fdfe22))

### Documentation

- Add project plan, architecture decisions and conventions ([2a12f03](https://github.com/doriangrelu/ostore/commit/2a12f03126601dc7e85e3174ddb93a4f3416ee48))
- **adr** : Accept optional multipart upload for v1 ([01709fa](https://github.com/doriangrelu/ostore/commit/01709fac95ee4caefa45c50693f941d8763645e3))
- Adopt trunk-based development and integration-first testing ([dbd8421](https://github.com/doriangrelu/ostore/commit/dbd84219fbcab9a9f1d88d8a297e59b568012e7d))
- Document http routing and bucket slice conventions ([4da9b7c](https://github.com/doriangrelu/ostore/commit/4da9b7cde4042aa8edafffa573eba695fa44d278))
- Document object api, path layout and streaming rules ([b23c3df](https://github.com/doriangrelu/ostore/commit/b23c3df768a4844b1aedf67896739e1291a34df1))
- Record identifier-based object addressing ([4f3babc](https://github.com/doriangrelu/ostore/commit/4f3babc39756cda7ef9bb980ac5a142518b88870))
- Record transaction api and close milestone m3 ([aab5faf](https://github.com/doriangrelu/ostore/commit/aab5faf396a36ed66705d3af5e968dc4d6c4b5ae))
- Plan the admin console milestone and reorder the roadmap ([a84e01b](https://github.com/doriangrelu/ostore/commit/a84e01b1bb9d1e9df3ae6add6e26bb925c819caa))
- Build console components the shadcn way instead of primevue ([6bddcce](https://github.com/doriangrelu/ostore/commit/6bddcce59486f421a794300e98eed55703226ad2))
- Drive development with superpowers skills ([3222223](https://github.com/doriangrelu/ostore/commit/3222223083712b99efe74348502c1e8d8b7265ec))
- Record review decisions and plan the hardening milestone ([fb2f7f3](https://github.com/doriangrelu/ostore/commit/fb2f7f32d078671ca6c3d39b7bb9ffc7fea8a2f3))
- Close the hardening milestone ([6c4b4b5](https://github.com/doriangrelu/ostore/commit/6c4b4b5a05486b55d289ee44e5fa40c72a71811d))
- Accept the admin console design with Svelte ([afcf0b3](https://github.com/doriangrelu/ostore/commit/afcf0b3d5d8bf46e2a26822cd037a03a0f29e661))
- Mark the contract complements done after the Oracle run ([cfbc81d](https://github.com/doriangrelu/ostore/commit/cfbc81d06bedf457ed8a8565cd05d70106b33e38))
- Mark the typed console client done after CI ([961bda8](https://github.com/doriangrelu/ostore/commit/961bda8f4926fce565805401608c13a4da99d751))
- Mark the bucket and object screens done after CI ([3f0adf6](https://github.com/doriangrelu/ostore/commit/3f0adf652de815ef62e7f96aeb5f85ddd1b3c1ae))
- Mark the transaction screens done after CI ([4acd14a](https://github.com/doriangrelu/ostore/commit/4acd14a150c608d1a86df610d148b8ad9eb62a03))
- Mark the dashboard done after CI ([3a1e189](https://github.com/doriangrelu/ostore/commit/3a1e1892fff7a96d5a419689a9b0a2d876c71284))
- Mark the console CI and documentation done after CI ([b5e6f93](https://github.com/doriangrelu/ostore/commit/b5e6f93607dfe01b578ee306da22da322ada0b58))
- Mark the bucket drivers done after CI ([07d7f2c](https://github.com/doriangrelu/ostore/commit/07d7f2c1210c942d2214992ac6b5d40e78dff060))
- **adr** : Bucket storage settings, described drivers and blob migration ([2f4a805](https://github.com/doriangrelu/ostore/commit/2f4a805ac7284a58e89a01bb6e0f10bb282f79c7))
- Mark the described drivers done after CI ([4540198](https://github.com/doriangrelu/ostore/commit/454019860e45bbc43592c98617449c9a73369b76))
- Mark the bucket storage settings done after CI ([c5d2e93](https://github.com/doriangrelu/ostore/commit/c5d2e939f8adf11ee7fac06470565f05802efb5c))
- Add user guide, contributing and security policy ([090a44a](https://github.com/doriangrelu/ostore/commit/090a44a712d6844f552124e6a0994d5510e5c775))
- **readme** : Present the product ([3ca894f](https://github.com/doriangrelu/ostore/commit/3ca894f577138daebefbde22318450f89baf8f51))
- Remove references to DBA teams ([9f663be](https://github.com/doriangrelu/ostore/commit/9f663becdacb05817b866fbb5ca96c53c50977d7))
- Mark the full blob migration done after CI ([698adaf](https://github.com/doriangrelu/ostore/commit/698adaf67297661614ff842a8367f1ef1103d380))
- Mark the on-access blob migration done after CI ([6752ee2](https://github.com/doriangrelu/ostore/commit/6752ee2e808981f8792a16472eccb5bfda10ba79))
- Mark the blob location done after CI ([ddec639](https://github.com/doriangrelu/ostore/commit/ddec639271e229051341a78af7a3c283c911a3f5))
- **adr** : Decide the authentication of the API and the console ([916e967](https://github.com/doriangrelu/ostore/commit/916e9672834c98b6f95eab80001d1425a1511dd5))
- **security** : Document the secured setup with a sample Keycloak ([2b53754](https://github.com/doriangrelu/ostore/commit/2b53754d4f000f47ee5c1916f8a11430f108e039))
- **multipart** : Design and plan of uploads in parts ([dbfaa15](https://github.com/doriangrelu/ostore/commit/dbfaa15dd37c58b935f2347cfba8c1c643d1f9c4))
- **multipart** : Document uploads in parts ([a27349c](https://github.com/doriangrelu/ostore/commit/a27349c2d7924679bc8010335166cedb8e3c07cc))
- **ops** : Design and plan the operations milestone ([6e46201](https://github.com/doriangrelu/ostore/commit/6e4620174b4d64fedda14cfb942717ab2f5cf52f))
- **ops** : Document the M7 operations milestone ([36ac050](https://github.com/doriangrelu/ostore/commit/36ac0508ea95c6e5043bd1ee9bc6b392c41975b0))
- **ops** : Mark M7 done in the README ([b2a5e48](https://github.com/doriangrelu/ostore/commit/b2a5e48dbb08e5175c41c9781f901da0249fab81))
- **release** : Design and plan the v0.1.0 release milestone ([a5f8201](https://github.com/doriangrelu/ostore/commit/a5f82019f50037355c10a013fcd7f8d0d5c7da74))
- **release** : Changelog and v0.1.0 notes ([782d29a](https://github.com/doriangrelu/ostore/commit/782d29a91638d66d644ec1845714a00c9560303b))
- **release** : Document how to release OStore ([8a3c9b4](https://github.com/doriangrelu/ostore/commit/8a3c9b44a0deb6b8742bf495102b982dd8f48e8f))
- **release** : Correct the failed release procedure ([c76ac86](https://github.com/doriangrelu/ostore/commit/c76ac86db64449a72918f1b09dc331f9682c9b51))

### Build et CI

- Bootstrap maven multi-module project with quality gates ([9fb4ae2](https://github.com/doriangrelu/ostore/commit/9fb4ae261d41485903fdd975401e98ef652481ab))
- Add github actions pipelines and quality metrics ([da48051](https://github.com/doriangrelu/ostore/commit/da480510c36aa9dba0c3c49db8ffc3b71fc9a927))
- Scope the Sonar token and listen on localhost by default ([b00944f](https://github.com/doriangrelu/ostore/commit/b00944f20989c215381037b08922321f36881431))
- **console** : Cache npm, update Node and document the console ([fc5d177](https://github.com/doriangrelu/ostore/commit/fc5d177a2ee7a71c4d7f207d7c3132678df47053))
- **docker** : Publish the image to ghcr.io ([fc4b1c2](https://github.com/doriangrelu/ostore/commit/fc4b1c23fa7f27ddbcf80cd0f6a1dd11bc5e2ef0))
- **release** : Make the image workflow reusable with a given jar ([d2c317e](https://github.com/doriangrelu/ostore/commit/d2c317e23d1dc4cd1188e56223accb945d5d3e6b))
- **release** : Publish a release from a version tag ([8ea93f7](https://github.com/doriangrelu/ostore/commit/8ea93f76a04b30e90da64b2b3b9997590eb383cf))

