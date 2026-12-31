window.RAPPORT_PARTS = window.RAPPORT_PARTS || [];
window.RAPPORT_PARTS.push(`
<h1 class="chapter" data-toc="Conclusion générale">Conclusion générale</h1>

<h2>Bilan</h2>
<p>Le projet <strong>CampusFlow</strong> a conduit à la réalisation complète d'une plateforme backend microservices de gestion académique des présences, des absences et des justificatifs, en Spring Boot 4.2.0, Spring Cloud 2026.0.0 et Java 17. Les objectifs fixés ont été atteints :</p>
<ul>
  <li><strong>Architecture microservices</strong> : huit services métier autonomes, une base MySQL par service, aucune relation JPA inter-services, configuration centralisée (config-service), découverte Eureka (discovery-service) et passerelle à routage dynamique <code>lb://</code> vérifiée sur les neuf instances enregistrées.</li>
  <li><strong>Communication synchrone réelle</strong> : dix clients OpenFeign, résolution par nom logique, propagation de l'en-tête <code>Authorization</code>, décodage typé des erreurs distantes, timeouts configurables ; utilisés pour valider les séances, les étudiants, les professeurs, les matières et consolider les rapports.</li>
  <li><strong>Communication asynchrone réelle</strong> : exchange topic <code>campusflow.events</code>, trois files durables, trois files de lettres mortes, publication après commit, conversion JSON typée, consommateur idempotent persistant les notifications, consultables par API REST ; test de rejet d'un message invalide vers la DLQ et consultation des notifications en base.</li>
  <li><strong>Sécurité</strong> : JWT HS512 personnalisé avec mots de passe BCrypt, rôles ADMIN / PROFESSOR / STUDENT, filtre à l'entrée de la passerelle, règles déclaratives dans chaque service, contrôles de propriété dans le code métier, propagation du jeton dans les appels Feign et intégration Bearer dans Swagger UI ; cas 401 et 403 vérifiés.</li>
  <li><strong>Fonctionnalités métier</strong> : référentiel académique, séances et emplois du temps, saisie des présences réservée au professeur titulaire, unicité (étudiant, séance), appartenance au groupe, workflow de justificatif (dépôt étudiant, rejet motivé ou approbation par l'administrateur, passage de l'absence en <code>EXCUSED</code>, historique), notifications automatiques, calcul du taux d'absence, signalement « à risque » au-delà de 25 %, statistiques et rapports.</li>
  <li><strong>Vérification</strong> : 310 tests Maven réussis, scénario de démonstration en 20 étapes avec 226 vérifications, campagne de bout en bout avec 252 vérifications, preuves et captures réelles conservées dans le dépôt.</li>
</ul>
<p>Ce projet a permis de mettre en pratique la conception et le développement d'une architecture distribuée complète, depuis le modèle de données et les contrats d'API jusqu'aux mécanismes de fiabilité de la messagerie et au contrôle d'accès en profondeur, en confrontant systématiquement le code à des exécutions réelles.</p>

<h2>Limites</h2>
<ul>
  <li><strong>Périmètre fonctionnel</strong> : conformément aux consignes, aucun frontend n'a été développé ; Swagger UI et les scripts d'automatisation constituent l'interface de démonstration. La pagination des listes n'a pas été mise en place, la volumétrie de démonstration restant réduite.</li>
  <li><strong>Configuration de démonstration</strong> : le secret JWT et les identifiants MySQL/RabbitMQ figurent dans le dépôt de configuration local pour permettre un démarrage immédiat ; en production, ils devraient être fournis par variables d'environnement ou un gestionnaire de secrets. Le CORS est volontairement ouvert à toutes origines, faute de frontend officiel défini.</li>
  <li><strong>Fiabilité « au mieux » de la publication</strong> : un échec de publication RabbitMQ après le commit est journalisé sans annuler l'opération métier ; la confirmation de publication est tracée mais aucune table de messages sortants (outbox) n'assure une reprise automatique.</li>
  <li><strong>Tests d'intégration sur H2</strong> : les tests d'intégration Maven utilisent une base H2 en mémoire et des clients Feign simulés ; le comportement réel de MySQL 8.4, de RabbitMQ 4 et des appels Feign entre services est couvert par la campagne de bout en bout et le scénario de démonstration, exécutés séparément contre l'infrastructure.</li>
  <li><strong>Référentiel des identités</strong> : la cohérence entre un compte et son dossier métier (<code>studentId</code>, <code>professorId</code>) repose sur la validation à la création et sur les contrôles Feign, sans orchestration transactionnelle distribuée (Saga) entre auth-service, student-service et professor-service.</li>
</ul>

<h2>Perspectives</h2>
<ul>
  <li>Développer un frontend (application web) consommant la passerelle et le schéma OpenAPI déjà exposé.</li>
  <li>Externaliser les secrets, restreindre le CORS et adopter un serveur d'autorisation standard (OAuth 2.1 / OIDC) si le besoin d'intégration institutionnelle se confirme.</li>
  <li>Ajouter la pagination et le filtrage des listes, ainsi qu'un cache de lecture pour les référentiels académiques.</li>
  <li>Mettre en place un schéma <em>outbox</em> transactionnel pour garantir la publication des événements, et une supervision (métriques, traces distribuées) pour exploiter les files de lettres mortes.</li>
  <li>Conteneuriser l'ensemble des services (Docker Compose, Kubernetes) et intégrer les campagnes de vérification dans une chaîne d'intégration continue.</li>
</ul>

<h1 class="chapter" data-toc="Bibliographie">Bibliographie</h1>
<ol class="bib">
  <li>Spring, <em>Spring Boot Reference Documentation</em> (version 4.x), https://docs.spring.io/spring-boot/</li>
  <li>Spring, <em>Spring Cloud Reference Documentation</em> (version 2026.0.x), https://spring.io/projects/spring-cloud</li>
  <li>Spring, <em>Spring Cloud Config Reference</em>, https://docs.spring.io/spring-cloud-config/reference/</li>
  <li>Spring, <em>Spring Cloud Netflix — Service Discovery (Eureka)</em>, https://docs.spring.io/spring-cloud-netflix/reference/</li>
  <li>Spring, <em>Spring Cloud Gateway Reference</em>, https://docs.spring.io/spring-cloud-gateway/reference/</li>
  <li>Spring, <em>Spring Cloud OpenFeign Reference</em>, https://docs.spring.io/spring-cloud-openfeign/reference/</li>
  <li>Spring, <em>Spring Data JPA Reference Documentation</em>, https://docs.spring.io/spring-data/jpa/reference/</li>
  <li>Spring, <em>Spring Security Reference</em>, https://docs.spring.io/spring-security/reference/</li>
  <li>Spring, <em>Spring AMQP Reference Documentation</em>, https://docs.spring.io/spring-amqp/reference/</li>
  <li>RabbitMQ, <em>AMQP 0-9-1 Model Explained</em>, https://www.rabbitmq.com/docs/amqp-concepts</li>
  <li>RabbitMQ, <em>Reliability Guide</em> (confirms, returns, mandatory), https://www.rabbitmq.com/docs/reliability</li>
  <li>RabbitMQ, <em>Dead Lettering</em>, https://www.rabbitmq.com/docs/dlx</li>
  <li>Oracle, <em>MySQL 8.4 Reference Manual</em>, https://dev.mysql.com/doc/refman/8.4/en/</li>
  <li>IETF, <em>RFC 7519 — JSON Web Token (JWT)</em> et RFC 7518 (JWA, HMAC-SHA), https://datatracker.ietf.org/doc/html/rfc7519</li>
  <li>JJWT, <em>Java JWT Library — documentation</em>, https://github.com/jwtk/jjwt</li>
  <li>springdoc, <em>springdoc-openapi — Swagger UI</em>, https://springdoc.org/</li>
  <li>JUnit Team, <em>JUnit 5 User Guide</em>, https://junit.org/junit5/docs/current/user-guide/</li>
  <li>Mockito, <em>Mockito Framework Documentation</em>, https://site.mockito.org/</li>
  <li>Apache Maven, <em>Maven — Guides and Documentation</em>, https://maven.apache.org/guides/</li>
  <li>Docker, <em>Docker Documentation — RabbitMQ Official Image</em>, https://hub.docker.com/_/rabbitmq</li>
  <li>M. Fowler, <em>Patterns of Enterprise Application Architecture — Data Transfer Object</em>, https://martinfowler.com/eaaCatalog/dataTransferObject.html</li>
  <li>OWASP, <em>Password Storage Cheat Sheet</em>, https://cheatsheetseries.owasp.org/cheatsheets/Password_Storage_Cheat_Sheet.html</li>
</ol>
<p class="secondary" style="font-size:8pt; margin-top:3mm;">Documentation consultée en décembre 2026. Le dépôt du projet contient l'intégralité du code source, des scripts de vérification et des preuves d'exécution citées dans ce rapport.</p>
`);
