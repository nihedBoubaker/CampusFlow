window.RAPPORT_PARTS = window.RAPPORT_PARTS || [];
window.RAPPORT_PARTS.push(`
<h1 class="chapter" data-toc="Chapitre 2 — Architecture et conception"><span class="chnum">Chapitre 2</span>Architecture et conception</h1>

<h2>2.1 Vue d'ensemble de l'architecture</h2>
<p>CampusFlow est composé de <strong>onze services Spring Boot</strong> exécutables — trois services d'infrastructure et huit services métier — et de <strong>quatre bibliothèques communes</strong> partagées par les services. Toutes les requêtes des clients passent par la passerelle API, qui s'appuie sur le registre Eureka pour résoudre dynamiquement les adresses des services. Chaque service métier est propriétaire exclusif de sa base MySQL ; aucun service n'accède à la base d'un autre.</p>

<figure class="figure atomic">
  <img class="diagram" src="../diagrams/architecture.svg" alt="Architecture microservices de CampusFlow">
  <figcaption><span class="cap-num">Figure 2.1</span> — Architecture microservices de CampusFlow : passerelle, services d'infrastructure, services métier, bases MySQL, broker RabbitMQ, appels synchrones OpenFeign et flux asynchrones</figcaption>
</figure>

<p>Le schéma distingue les deux types de communication entre services. Les <strong>appels synchrones</strong> (flèches pleines, OpenFeign) servent à valider ou enrichir une opération avant de répondre : par exemple attendance-service interroge academic-service pour vérifier la séance et student-service pour vérifier l'étudiant avant d'enregistrer une présence. Les <strong>échanges asynchrones</strong> (flèches en pointillés via RabbitMQ) servent à répercuter un fait métier déjà validé : attendance-service et justification-service publient des événements, notification-service les consomme et persiste les notifications.</p>

<h2>2.2 Configuration centralisée, découverte et routage dynamique</h2>
<p><strong>config-service (port 8888)</strong> est un serveur Spring Cloud Config qui sert les fichiers YAML centralisés : un fichier <code>application.yml</code> commun à tous les services (Jackson, OpenFeign, RabbitMQ, Eureka, Actuator, OpenAPI, paramètres JWT et seuil d'absence) et un fichier <code>&lt;service&gt;.yml</code> par service (port, nom applicatif, base de données). Chaque service importe cette configuration au démarrage via <code>spring.config.import: configserver:http://localhost:8888</code>, ce qui garantit une configuration homogène (même secret JWT, même zone Eureka, mêmes délais RabbitMQ) sans duplication.</p>
<p><strong>discovery-service (port 8761)</strong> est le serveur Eureka : chaque service s'y enregistre et publie son état de santé. La figure 2.3 montre les neuf instances enregistrées (huit services métier et la passerelle), toutes en état <code>UP</code>.</p>
<p><strong>gateway-service (port 8080)</strong> est la passerelle Spring Cloud Gateway (WebFlux). Elle déclare huit routes qui associent un préfixe de chemin à un service résolu par Eureka (<code>lb://auth-service</code>, <code>lb://student-service</code>, etc.) avec un cache de résolution de 5 secondes. Elle applique enfin un filtre global de sécurité (<code>JwtAuthenticationGatewayFilter</code>, ordre −100) qui exige un jeton Bearer valide pour toute requête non publique, rejette les autres en 401 et transmet l'identité décodée (<code>X-User-Id</code>, <code>X-User-Email</code>, <code>X-User-Role</code>) aux services. Les chemins publics sont <code>/api/auth/login</code>, <code>/api/auth/register</code>, <code>/api/auth/validate</code>, les requêtes <code>OPTIONS</code> (pré-vol CORS) et <code>/actuator/**</code>.</p>

<figure class="figure atomic">
  <img class="shot term" src="../screenshots/terminal-01-gateway-routing.png" alt="Vérification du routage via la passerelle">
  <figcaption><span class="cap-num">Figure 2.2</span> — Vérification réelle de la passerelle : refus 401 sans jeton, connexion 200, puis lecture des étudiants et des notifications à travers les routes <code>lb://</code></figcaption>
</figure>

<figure class="figure atomic">
  <img class="shot" src="../screenshots/eureka-dashboard.png" alt="Tableau de bord Eureka avec neuf instances UP">
  <figcaption><span class="cap-num">Figure 2.3</span> — Tableau de bord Eureka : les neuf instances de CampusFlow sont enregistrées et en état <code>UP</code></figcaption>
</figure>

<div class="tblwrap atomic">
  <div class="tcap"><span class="cap-num">Tableau 2.1</span> — Services, rôles, ports et bases de données</div>
  <table class="tbl">
    <thead><tr><th style="width:21%">Service</th><th class="c" style="width:9%">Port</th><th style="width:40%">Rôle</th><th>Base MySQL (port 3307)</th></tr></thead>
    <tbody>
      <tr><td>config-service</td><td class="c">8888</td><td>Configuration centralisée (Spring Cloud Config)</td><td class="secondary">—</td></tr>
      <tr><td>discovery-service</td><td class="c">8761</td><td>Registre de découverte (Eureka Server)</td><td class="secondary">—</td></tr>
      <tr><td>gateway-service</td><td class="c">8080</td><td>Passerelle API : routage <code>lb://</code>, filtre JWT, CORS</td><td class="secondary">—</td></tr>
      <tr><td>auth-service</td><td class="c">8081</td><td>Comptes, rôles, connexion et émission du JWT</td><td><code>campusflow_auth</code></td></tr>
      <tr><td>student-service</td><td class="c">8082</td><td>Dossiers étudiants et affectation aux groupes</td><td><code>campusflow_student</code></td></tr>
      <tr><td>professor-service</td><td class="c">8083</td><td>Dossiers professeurs, départements et matières</td><td><code>campusflow_professor</code></td></tr>
      <tr><td>academic-service</td><td class="c">8084</td><td>Départements, classes, groupes, matières, séances, emploi du temps</td><td><code>campusflow_academic</code></td></tr>
      <tr><td>attendance-service</td><td class="c">8085</td><td>Présences, absences, retards, statistiques et taux d'absence</td><td><code>campusflow_attendance</code></td></tr>
      <tr><td>justification-service</td><td class="c">8086</td><td>Dépôt des justificatifs, workflow d'approbation / refus, historique</td><td><code>campusflow_justification</code></td></tr>
      <tr><td>notification-service</td><td class="c">8087</td><td>Consommation des événements, notifications persistées et API REST</td><td><code>campusflow_notification</code></td></tr>
      <tr><td>report-service</td><td class="c">8088</td><td>Rapports et statistiques consolidés, historique des rapports de période</td><td><code>campusflow_report</code></td></tr>
    </tbody>
  </table>
</div>

<h2>2.3 Choix technologiques</h2>
<p>Le projet cible les versions demandées dans le cahier des charges : <strong>Spring Boot 4.2.0</strong> et une version de <strong>Spring Cloud compatible</strong> (2026.0.0), sous <strong>Java 17</strong>. Spring Boot 4 s'appuie par défaut sur Jackson 3 ; pour rester compatible avec les bibliothèques utilisées (JJWT, springdoc-openapi) et conserver les annotations Jackson 2, la configuration commune force l'usage de Jackson 2 via <code>spring.http.converters.preferred-json-mapper: jackson2</code>. Le tableau 2.2 récapitule les versions effectivement employées.</p>
<div class="tblwrap atomic">
  <div class="tcap"><span class="cap-num">Tableau 2.2</span> — Technologies et versions du projet</div>
  <table class="tbl">
    <thead><tr><th style="width:27%">Composant</th><th style="width:25%">Version</th><th>Usage</th></tr></thead>
    <tbody>
      <tr><td>Spring Boot</td><td>4.2.0</td><td>Services web, JPA, validation, sécurité, AMQP, Actuator</td></tr>
      <tr><td>Spring Cloud</td><td>2026.0.0</td><td>Config, Eureka, Gateway, OpenFeign, LoadBalancer</td></tr>
      <tr><td>Java (JDK)</td><td>17 (17.0.20.1)</td><td>Langage et exécutable des services</td></tr>
      <tr><td>Apache Maven</td><td>3.10.1 (wrapper)</td><td>Projet multi-modules (15 modules), build et tests</td></tr>
      <tr><td>MySQL</td><td>8.4.3</td><td>Huit bases, une par service métier (port 3307)</td></tr>
      <tr><td>RabbitMQ</td><td>4.4.2 (image Docker <code>rabbitmq:4-management</code>)</td><td>Broker AMQP, exchange topic, DLX / DLQ, console de gestion</td></tr>
      <tr><td>springdoc-openapi</td><td>3.3.1</td><td>Swagger UI et schéma OpenAPI par service</td></tr>
      <tr><td>JJWT</td><td>0.13.0</td><td>Signature et analyse des jetons JWT (HS512)</td></tr>
      <tr><td>Spring Security</td><td>7.x (via Spring Boot 4.2.0)</td><td>Filtres JWT, autorisation des requêtes, BCrypt</td></tr>
      <tr><td>JUnit 5 / Mockito / H2</td><td>via Spring Boot 4.2.0</td><td>Tests unitaires, tests d'intégration Spring Boot</td></tr>
      <tr><td>Docker Desktop</td><td>—</td><td>Hébergement du conteneur RabbitMQ 4</td></tr>
    </tbody>
  </table>
</div>

<h2>2.4 Modèle de données et diagramme de classes</h2>
<p>Le modèle relationnel comporte <strong>treize entités</strong> réparties dans les huit bases. La règle « une base par service, aucune relation JPA inter-services » conduit à deux familles de liens, distinguées sur les diagrammes : les <strong>associations JPA</strong> (traits pleins, directionnels, avec multiplicités) à l'intérieur d'une même base, et les <strong>références logiques</strong> (traits pointillés) qui relient un identifiant local à une entité détenue par un autre service. Une référence logique n'est jamais résolue par jointure : elle est validée à l'écriture et enrichie à la lecture par les clients OpenFeign.</p>

<figure class="figure atomic">
  <img class="diagram" src="../diagrams/uml-domain.svg" alt="Diagramme de classes UML du domaine : utilisateurs et référentiel académique">
  <figcaption><span class="cap-num">Figure 2.4</span> — Diagramme de classes UML (partie 1) : comptes, identités et référentiel académique — associations JPA et références logiques inter-services</figcaption>
</figure>

<p>La figure 2.4 présente les entités <strong>User</strong> (auth-service), <strong>Student</strong> (student-service), <strong>Professor</strong> (professor-service) et le référentiel de academic-service : <strong>Department</strong>, <strong>SchoolClass</strong>, <strong>Group</strong>, <strong>Subject</strong> et <strong>CourseSession</strong>. À l'intérieur du référentiel académique, les associations JPA sont riches : un département regroupe des classes et des matières ; une classe contient des groupes ; une séance (<code>CourseSession</code>) rattache une matière et un groupe à un créneau (date, heure de début, heure de fin, salle) et à un professeur. Un compte <code>User</code> porte le rôle (ADMIN, PROFESSOR, STUDENT) et, selon ce rôle, une référence logique <code>studentId</code> ou <code>professorId</code> vers le dossier métier correspondant. Un <code>Student</code> référence logiquement son groupe (<code>groupId</code>) et un <code>Professor</code> son département (<code>departmentId</code>) et ses matières (<code>subjectIds</code>).</p>

<figure class="figure atomic">
  <img class="diagram" src="../diagrams/uml-operations.svg" alt="Diagramme de classes UML : présences, justificatifs, notifications et rapports">
  <figcaption><span class="cap-num">Figure 2.5</span> — Diagramme de classes UML (partie 2) : présences, justificatifs, notifications, rapports et énumérations — toutes les références inter-services sont logiques</figcaption>
</figure>

<p>La figure 2.5 regroupe les entités des services opérationnels et les énumérations partagées au niveau du modèle : <strong>Attendance</strong> (attendance-service), <strong>Justification</strong> et <strong>JustificationHistory</strong> (justification-service), <strong>Notification</strong> (notification-service) et <strong>ReportRecord</strong> (report-service). Trois choix de conception méritent d'être soulignés :</p>
<ul>
  <li><strong>Dénormalisation maîtrisée de la présence.</strong> <code>Attendance</code> conserve <code>sessionId</code>, mais aussi <code>subjectId</code>, <code>groupId</code> et <code>sessionDate</code> copiés de la séance au moment de la saisie. Les statistiques (par groupe, par matière, par étudiant) sont ainsi calculées localement sans appel réseau, et l'historique reste exact même si la séance est modifiée ultérieurement. La contrainte unique <code>(student_id, session_id)</code> interdit les doublons.</li>
  <li><strong>Cycle de vie du justificatif.</strong> <code>Justification</code> porte la référence logique <code>attendanceId</code>, le motif, le fichier joint (<code>fileName</code>, <code>contentType</code>, <code>fileSize</code>, <code>fileData</code> en <code>byte[]</code>), le statut (<code>PENDING</code>, <code>APPROVED</code>, <code>REJECTED</code>), le décideur (<code>reviewedBy</code>, <code>reviewedAt</code>) et l'éventuel motif de refus (<code>rejectionReason</code>). Chaque action (soumission, approbation, refus) est tracée dans <code>JustificationHistory</code> avec son auteur.</li>
  <li><strong>Idempotence des notifications et historisation des rapports.</strong> <code>Notification</code> reçoit un identifiant d'événement <code>eventId</code> soumis à un index unique (<code>uk_notifications_event_id</code>), garantissant qu'un même message RabbitMQ redelivré n'est jamais traité deux fois. <code>ReportRecord</code> n'historise que les rapports de période (type <code>PERIOD</code>), dont la charge utile JSON est conservée dans <code>payload</code>.</li>
</ul>

<div class="tblwrap atomic">
  <div class="tcap"><span class="cap-num">Tableau 2.3</span> — Entités par service et contraintes principales</div>
  <table class="tbl">
    <thead><tr><th style="width:19%">Service (base)</th><th style="width:33%">Entités</th><th>Contraintes et points clés</th></tr></thead>
    <tbody>
      <tr><td>auth <code>campusflow_auth</code></td><td><code>User</code></td><td>Email unique (<code>uk_users_email</code>), rôle, <code>studentId</code>/<code>professorId</code> logiques, <code>enabled</code>, horodatages</td></tr>
      <tr><td>student <code>campusflow_student</code></td><td><code>Student</code></td><td><code>groupId</code> logique (validé via academic-service)</td></tr>
      <tr><td>professor <code>campusflow_professor</code></td><td><code>Professor</code></td><td><code>subjectIds</code> (table <code>professor_subjects</code>), <code>departmentId</code> logique</td></tr>
      <tr><td>academic <code>campusflow_academic</code></td><td><code>Department</code>, <code>SchoolClass</code>, <code>Group</code>, <code>Subject</code>, <code>CourseSession</code></td><td>Nom de classe unique, couple (nom, classe) unique pour les groupes, code matière unique ; associations JPA <code>@ManyToOne</code> / <code>@ElementCollection</code></td></tr>
      <tr><td>attendance <code>campusflow_attendance</code></td><td><code>Attendance</code></td><td>Unique (<code>student_id</code>, <code>session_id</code>) ; statut <code>PRESENT</code>, <code>ABSENT</code>, <code>LATE</code>, <code>EXCUSED</code> ; <code>justificationId</code> logique ; <code>recordedBy</code></td></tr>
      <tr><td>justification <code>campusflow_justification</code></td><td><code>Justification</code>, <code>JustificationHistory</code></td><td><code>attendanceId</code> logique unique, statut <code>PENDING</code>/<code>APPROVED</code>/<code>REJECTED</code>, fichier stocké en base, historique <code>SUBMITTED</code>/<code>APPROVED</code>/<code>REJECTED</code></td></tr>
      <tr><td>notification <code>campusflow_notification</code></td><td><code>Notification</code></td><td>Index unique sur <code>event_id</code>, destinataire (<code>STUDENT</code>/<code>ADMIN</code>), type, <code>read</code>, <code>readAt</code></td></tr>
      <tr><td>report <code>campusflow_report</code></td><td><code>ReportRecord</code></td><td>Type <code>PERIOD</code>, période, charge utile JSON, auteur et date de génération</td></tr>
    </tbody>
  </table>
</div>

<h2>2.5 Architecture en couches</h2>
<p>Chaque service métier applique la même organisation en couches, ce qui rend le code homogène et testable. Les échanges entre couches se font par objets immuables (DTO <code>record</code>) ou entités JPA, sans exposer les entités dans les contrôleurs. Le tableau 2.4 résume le rôle de chaque couche.</p>
<div class="tblwrap atomic">
  <div class="tcap"><span class="cap-num">Tableau 2.4</span> — Architecture en couches d'un service métier</div>
  <table class="tbl">
    <thead><tr><th style="width:22%">Couche / package</th><th>Responsabilité</th></tr></thead>
    <tbody>
      <tr><td><code>controller</code></td><td>Exposition REST, validation Bean Validation (<code>@Valid</code>), codes HTTP, délégation au service ; 12 contrôleurs au total</td></tr>
      <tr><td><code>dto</code> / <code>mapper</code></td><td>Requêtes et réponses typées (records), conversion entité ↔ DTO, séparation du contrat d'API et du modèle de persistance</td></tr>
      <tr><td><code>service</code></td><td>Règles métier, contrôles de propriété, transactions (<code>@Transactional</code>), appels Feign, publication d'événements</td></tr>
      <tr><td><code>repository</code></td><td>Interfaces Spring Data JPA, requêtes dérivées et requêtes d'agrégation</td></tr>
      <tr><td><code>entity</code></td><td>Entités JPA, contraintes de colonnes, énumérations métier, horodatages <code>Instant</code></td></tr>
      <tr><td><code>client</code></td><td>Interfaces OpenFeign vers les autres services (10 clients)</td></tr>
      <tr><td><code>exception</code></td><td>Exceptions métier et <code>GlobalExceptionHandler</code> renvoyant un objet <code>ApiError</code> structuré (horodatage, statut, message, chemin, erreurs de champs)</td></tr>
      <tr><td><code>config</code> / <code>messaging</code></td><td><code>SecurityConfig</code>, filtre JWT, topologie RabbitMQ, convertisseur JSON, publication après commit</td></tr>
    </tbody>
  </table>
</div>
<p>Le flux d'une requête suit toujours le même chemin : la passerelle authentifie et route vers le service cible ; le filtre JWT du service reconstruit l'utilisateur et ses rôles ; le contrôleur valide la requête ; le service applique les règles métier, interroge si besoin les services distants par OpenFeign, persiste dans sa base puis, pour les faits pertinents, publie un événement après validation de la transaction ; le mapper retourne enfin un DTO. Les erreurs sont centralisées par le <code>GlobalExceptionHandler</code>, qui traduit chaque exception métier en code HTTP cohérent (400, 401, 403, 404, 409).</p>

<h2>2.6 Conclusion du chapitre</h2>
<p>L'architecture retenue isole clairement les domaines (une base par service, aucune jointure inter-services), tout en assurant la cohérence par des appels synchrones ciblés et des événements asynchrones. Les services partagent une infrastructure commune (configuration, découverte, passerelle) et des bibliothèques transverses (JWT, sécurité, événements, messagerie) qui évitent la duplication de code. Le chapitre suivant détaille les deux mécanismes de communication et leur comportement en cas d'erreur.</p>
`);
