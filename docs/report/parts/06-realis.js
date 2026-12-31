window.RAPPORT_PARTS = window.RAPPORT_PARTS || [];
window.RAPPORT_PARTS.push(`
<h1 class="chapter" data-toc="Chapitre 5 — Réalisation et tests"><span class="chnum">Chapitre 5</span>Réalisation et tests</h1>

<p class="lead">Ce chapitre décrit l'environnement de réalisation, l'API REST documentée avec OpenAPI, le scénario de démonstration en 20 étapes exécuté réellement, puis les campagnes de tests automatisés et les vérifications d'infrastructure. Tous les résultats cités proviennent d'exécutions réelles dont les traces sont conservées dans le dossier <code>docs/preuves</code> du dépôt.</p>

<h2>5.1 Environnement et organisation du code</h2>
<p>Le projet est un projet Maven multi-modules (15 modules enfants : quatre bibliothèques communes <code>common-jwt</code>, <code>common-events</code>, <code>common-messaging</code>, <code>common-security</code>, trois services d'infrastructure <code>config-service</code>, <code>discovery-service</code>, <code>gateway-service</code>, et huit services métier). Il comporte <strong>202 fichiers Java</strong> de production, <strong>12 contrôleurs REST</strong>, <strong>10 clients OpenFeign</strong> et <strong>27 classes de test</strong> (18 classes de tests unitaires et 9 classes de tests d'intégration). Le code source est organisé par service et par couche (<code>controller</code>, <code>service</code>, <code>repository</code>, <code>entity</code>, <code>dto</code>, <code>mapper</code>, <code>exception</code>, <code>config</code>, <code>client</code>, <code>messaging</code>) et ne contient ni méthode vide, ni <code>TODO</code>, ni donnée codée en dur simulant une communication.</p>
<p>L'environnement d'exécution local comprend : JDK 17.0.20.1, Maven 3.10.1 (wrapper), une instance <strong>MySQL 8.4.3</strong> dédiée sur le port <strong>3307</strong> (le serveur MySQL XAMPP déjà présent sur le port 3306 n'a pas été modifié ; l'URL de connexion est surchargée au démarrage des services par <code>--spring.datasource.url</code>), et un conteneur Docker <code>campusflow-rabbitmq</code> basé sur l'image <code>rabbitmq:4-management</code> (RabbitMQ 4.4.2, console de gestion sur le port 15672). Les scripts Node.js <code>scripts/e2e/cf-demo.mjs</code> et <code>scripts/e2e/cf-e2e.mjs</code> automatisent respectivement le scénario de démonstration et la campagne de bout en bout ; les captures d'écran ont été réalisées sur l'application en cours d'exécution.</p>

<h2>5.2 API REST et documentation OpenAPI</h2>
<p>Chaque service métier expose sa documentation interactive sur <code>http://localhost:&lt;port&gt;/swagger-ui.html</code> (schéma JSON sur <code>/v3/api-docs</code>), avec un schéma de sécurité <code>bearerAuth</code>. Les trois services d'infrastructure (configuration, découverte, passerelle) ne portent pas d'API métier et n'exposent pas Swagger. Le tableau 5.1 récapitule les contrôleurs et leurs chemins de base.</p>
<div class="tblwrap atomic">
  <div class="tcap"><span class="cap-num">Tableau 5.1</span> — Contrôleurs REST et chemins de base</div>
  <table class="tbl small">
    <thead><tr><th style="width:22%">Contrôleur</th><th style="width:20%">Chemin de base</th><th>Opérations principales</th></tr></thead>
    <tbody>
      <tr><td>AuthController</td><td><code>/api/auth</code></td><td><code>register</code>, <code>login</code>, <code>validate</code>, <code>me</code>, gestion des comptes <code>/users</code> (ADMIN)</td></tr>
      <tr><td>StudentController</td><td><code>/api/students</code></td><td>CRUD, <code>/search</code>, <code>/group/{id}</code>, <code>PUT /{id}/group</code></td></tr>
      <tr><td>ProfessorController</td><td><code>/api/professors</code></td><td>CRUD, <code>/search</code>, <code>/department/{id}</code>, <code>/subject/{id}</code>, <code>PUT /{id}/subjects</code></td></tr>
      <tr><td>DepartmentController</td><td><code>/api/departments</code></td><td>CRUD des départements</td></tr>
      <tr><td>ClassController</td><td><code>/api/classes</code></td><td>CRUD des classes</td></tr>
      <tr><td>GroupController</td><td><code>/api/groups</code></td><td>CRUD des groupes, <code>GET /{id}/students</code> (via student-service)</td></tr>
      <tr><td>SubjectController</td><td><code>/api/subjects</code></td><td>CRUD des matières, <code>/{id}/professors</code> (ajout, retrait, liste)</td></tr>
      <tr><td>SessionController</td><td><code>/api/sessions</code></td><td>CRUD des séances, <code>/timetable</code>, <code>/professor/{id}</code></td></tr>
      <tr><td>AttendanceController</td><td><code>/api/attendance</code></td><td>saisie, lecture, modification, <code>/{id}/excuse</code>, statistiques (<code>/student/{id}/stats</code>, <code>/stats/*</code>), <code>/course</code>, <code>/group</code>, <code>/session</code></td></tr>
      <tr><td>JustificationController</td><td><code>/api/justifications</code></td><td>dépôt multipart, liste, <code>/{id}</code>, <code>/{id}/file</code>, <code>/{id}/history</code>, <code>/{id}/approve</code>, <code>/{id}/reject</code></td></tr>
      <tr><td>NotificationController</td><td><code>/api/notifications</code></td><td>création, <code>/my</code>, <code>/unread-count</code>, <code>/{id}</code>, <code>/{id}/read</code>, <code>/read-all</code></td></tr>
      <tr><td>ReportController</td><td><code>/api/reports</code></td><td><code>/summary</code>, <code>/students/{id}</code>, <code>/groups/{id}</code>, <code>/subjects</code>, <code>/subjects/top-absences</code>, <code>/period</code>, <code>/history</code>, <code>/history/{id}</code></td></tr>
    </tbody>
  </table>
</div>
<p>Les contrôleurs valident les requêtes avec Bean Validation (<code>@Valid</code> sur 11 des 12 contrôleurs ; le contrôleur multipart valide ses paramètres dans le service) et délèguent au <code>GlobalExceptionHandler</code> commun, qui produit des réponses <code>ApiError</code> uniformes : 400 pour une validation ou une règle métier, 401 pour une authentification absente ou invalide, 403 pour un rôle ou une propriété insuffisants, 404 pour une ressource inconnue, 409 pour un conflit (doublon, créneau occupé), 503 lorsqu'un service distant est indisponible. Les figures 5.1 à 5.3 illustrent trois réponses réelles obtenues dans Swagger UI lors du scénario ; la synthèse globale (quatrième réponse) est présentée avec le scénario au § 5.3 (figure 5.4).</p>

<figure class="figure atomic">
  <img class="shot" src="../screenshots/swagger-05-academic-timetable.png" alt="Emploi du temps d'un groupe dans Swagger">
  <figcaption><span class="cap-num">Figure 5.1</span> — Swagger academic-service : emploi du temps du groupe L3-INFO-C (<code>GET /api/sessions/timetable?groupId=4</code>, 200)</figcaption>
</figure>

<figure class="figure atomic">
  <img class="shot" src="../screenshots/swagger-09-professor-sessions.png" alt="Séances d'un professeur dans Swagger">
  <figcaption><span class="cap-num">Figure 5.2</span> — Swagger academic-service : séance du professeur 3 (<code>GET /api/sessions/professor/3</code>, 200) — « Architecture microservices - TP1 », salle D404</figcaption>
</figure>

<figure class="figure atomic">
  <img class="shot" src="../screenshots/swagger-07-justification-approved.png" alt="Justificatifs approuvés dans Swagger">
  <figcaption><span class="cap-num">Figure 5.3</span> — Swagger justification-service : justificatifs au statut <code>APPROVED</code> (<code>GET /api/justifications?status=APPROVED</code>, 200), dont le justificatif n° 3 relatif à l'absence n° 13</figcaption>
</figure>

<h2>5.3 Scénario de démonstration en 20 étapes</h2>
<p>Le scénario complet est décrit pas à pas dans <code>docs/SCENARIO_DEMO.md</code> : pour chaque étape, il indique le service et l'URL Swagger UI à ouvrir, la méthode HTTP, l'endpoint, le corps JSON éventuel, le résultat attendu et le code HTTP, accompagnés des réponses réellement observées. Le script <code>scripts/e2e/cf-demo.mjs</code> rejoue exactement ces 20 étapes contre les services démarrés et vérifie <strong>226 assertions</strong> (toutes réussies, trace dans <code>docs/preuves/demo-run.txt</code>, extrait en figure 5.5). Le scénario part d'un état réinitialisé (huit bases recréées, files RabbitMQ purgées) et s'appuie sur des données de démonstration réelles (8 étudiants, professeurs, départements, matières, classes, groupes, séances, présences et justificatifs initiaux).</p>
<div class="tblwrap atomic">
  <div class="tcap"><span class="cap-num">Tableau 5.2</span> — Les 20 étapes du scénario de démonstration (226 vérifications réussies)</div>
  <table class="tbl small tight">
    <thead><tr><th class="c" style="width:4%">#</th><th style="width:17%">Étape</th><th style="width:12%">Acteur / service</th><th style="width:25%">Endpoint(s)</th><th class="c" style="width:8%">HTTP</th><th style="width:34%">Résultat clé observé</th></tr></thead>
    <tbody>
      <tr><td class="c">1</td><td>Configuration centralisée</td><td>config-service</td><td><code>/academic-service/default</code>, <code>/application/default</code></td><td class="c">200</td><td>Paramètres servis à tous les services</td></tr>
      <tr><td class="c">2</td><td>Découverte Eureka</td><td>discovery-service</td><td><code>/eureka/apps</code></td><td class="c">200</td><td>9 instances enregistrées <code>UP</code></td></tr>
      <tr><td class="c">3</td><td>Routage <code>lb://</code></td><td>gateway</td><td><code>/api/auth/login</code>, <code>/api/students</code>, <code>/api/sessions/timetable</code></td><td class="c">401, 200</td><td>Refus sans jeton, puis 8 étudiants et emploi du temps via la passerelle</td></tr>
      <tr><td class="c">4</td><td>Création admin et règle d'inscription</td><td>ADMIN / auth</td><td><code>POST /api/auth/users</code>, <code>POST /api/auth/register</code></td><td class="c">201, 403</td><td>Inscription publique d'un ADMIN refusée</td></tr>
      <tr><td class="c">5</td><td>Authentification JWT</td><td>auth</td><td><code>/login</code>, <code>/validate</code>, <code>/me</code></td><td class="c">200, 200, 200, 401</td><td>Jeton Bearer, mauvais mot de passe refusé</td></tr>
      <tr><td class="c">6</td><td>Professeur : profil et compte</td><td>ADMIN / professor, auth</td><td><code>POST /api/professors</code>, <code>POST /api/auth/users</code></td><td class="c">201, 201</td><td>Professeur créé et lié à son compte</td></tr>
      <tr><td class="c">7</td><td>Matière, affectation, groupe</td><td>ADMIN / academic</td><td><code>POST /api/subjects</code>, <code>PUT /api/subjects/4/professors/3</code>, <code>POST /api/groups</code></td><td class="c">201, 200, 201</td><td>Matière ARCH affectée au professeur 3, groupe créé</td></tr>
      <tr><td class="c">8</td><td>Étudiants et comptes</td><td>ADMIN / student, auth</td><td><code>POST /api/students</code>, <code>POST /api/auth/users</code>, <code>/login</code></td><td class="c">201, 201, 200</td><td>Étudiants Ines Laurent et Lucas Fontaine créés et connectables</td></tr>
      <tr><td class="c">9</td><td>Séance et conflit de créneau</td><td>ADMIN / academic</td><td><code>POST /api/sessions</code></td><td class="c">201, 409</td><td>Séance créée ; créneau en conflit refusé</td></tr>
      <tr><td class="c">10</td><td>Emploi du temps</td><td>Étudiants, professeur / academic</td><td><code>GET /api/sessions/timetable</code></td><td class="c">200</td><td>Vue par groupe et par professeur</td></tr>
      <tr><td class="c">11</td><td>Présence <code>PRESENT</code></td><td>Professeur titulaire / attendance</td><td><code>POST /api/attendance</code></td><td class="c">201</td><td>Validation Feign de la séance et de l'étudiant</td></tr>
      <tr><td class="c">12</td><td>Règles métier et Feign</td><td>Professeur, étudiants</td><td><code>POST /api/attendance</code></td><td class="c">403, 400, 404, 409</td><td>Professeur non titulaire, mauvais groupe, étudiant inconnu, doublon rejetés</td></tr>
      <tr><td class="c">13</td><td>Absence <code>ABSENT</code> et événement</td><td>Professeur titulaire</td><td><code>POST /api/attendance</code></td><td class="c">201</td><td>Absence de Lucas enregistrée ; événement publié après commit</td></tr>
      <tr><td class="c">14</td><td>Topologie RabbitMQ et DLQ</td><td>Broker</td><td>API management <code>:15672</code></td><td class="c">200</td><td>Exchange, 6 files, bindings ; message invalide rejeté en DLQ</td></tr>
      <tr><td class="c">15</td><td>Notifications asynchrones</td><td>Étudiant, ADMIN</td><td><code>GET /api/notifications/my</code>, <code>/api/notifications</code></td><td class="c">200</td><td>Notification étudiant « Absence enregistrée » + notification ADMIN « Seuil d'absence dépassé »</td></tr>
      <tr><td class="c">16</td><td>Dépôt d'un justificatif</td><td>Étudiant (Lucas)</td><td><code>POST /api/justifications</code>, <code>GET /{id}</code>, <code>/history</code></td><td class="c">201, 409, 403, 200</td><td>Justificatif n° 3 déposé ; doublon et absence d'autrui refusés</td></tr>
      <tr><td class="c">17</td><td>Rejet motivé et approbation</td><td>ADMIN</td><td><code>PUT /{id}/reject</code>, <code>PUT /{id}/approve</code>, <code>GET /api/attendance/13</code></td><td class="c">400, 200, 409, 200</td><td>Rejet sans motif refusé ; dossier 2 rejeté ; dossier 3 approuvé → absence 13 <code>EXCUSED</code> ; notification d'approbation</td></tr>
      <tr><td class="c">18</td><td>Suivi étudiant et notification lue</td><td>Étudiant</td><td><code>GET /api/attendance/student/8/stats</code>, <code>PUT /api/notifications/7/read</code></td><td class="c">200</td><td>Lucas : 1 séance, 1 absence justifiée, taux d'absence 0 %, <code>atRisk = false</code></td></tr>
      <tr><td class="c">19</td><td>Statistiques et rapports</td><td>ADMIN</td><td><code>/api/attendance/stats/*</code>, <code>/api/reports/*</code></td><td class="c">200</td><td>Synthèse globale, étudiants à risque (2 et 5), rapports par groupe, matière, étudiant, période et historique</td></tr>
      <tr><td class="c">20</td><td>Matrice d'accès par rôle</td><td>Tous rôles</td><td>Divers endpoints</td><td class="c">401, 403, 200</td><td>Refus sans jeton, refus entre rôles, accès autorisés</td></tr>
    </tbody>
  </table>
</div>

<p>La figure 5.4 donne la réponse réelle de la synthèse globale à l'issue du scénario ; elle est reproduite ci-dessous pour illustrer le format JSON des réponses.</p>

<figure class="figure atomic">
  <img class="shot" src="../screenshots/swagger-03-attendance-stats.png" alt="Statistiques globales de présence dans Swagger">
  <figcaption><span class="cap-num">Figure 5.4</span> — Swagger attendance-service : synthèse globale des présences (<code>GET /api/attendance/stats/summary</code>, 200) après le scénario — 13 enregistrements, taux d'absence 30,77 %, taux d'absence justifiée 15,38 %, seuil 25 %</figcaption>
</figure>
<pre class="code">{
  <span class="k">"total"</span>: 13, <span class="k">"present"</span>: 6, <span class="k">"late"</span>: 1, <span class="k">"absent"</span>: 4, <span class="k">"excused"</span>: 2,
  <span class="k">"presenceRate"</span>: 53.85, <span class="k">"absenceRate"</span>: 30.77, <span class="k">"justifiedAbsenceRate"</span>: 15.38,
  <span class="k">"thresholdPercent"</span>: 25
}</pre>
<div class="codecap">Réponse réelle de <code>GET /api/attendance/stats/summary</code> après les 20 étapes : les 4 absences injustifiées et les 2 absences justifiées sont distinguées (30,77 % contre 15,38 %).</div>

<figure class="figure atomic">
  <img class="shot term" src="../screenshots/terminal-02-demo-scenario.png" alt="Exécution du scénario de démonstration automatisé">
  <figcaption><span class="cap-num">Figure 5.5</span> — Exécution réelle du scénario de démonstration par <code>scripts/e2e/cf-demo.mjs</code> (extrait) : 226 vérifications réussies, 0 échec</figcaption>
</figure>

<p>La figure 5.5 montre l'exécution réelle du scénario complet par le script d'automatisation.</p>

<h2>5.4 Tests automatisés et vérifications</h2>
<h3>5.4.1 Tests Maven (JUnit 5, Mockito, tests d'intégration)</h3>
<p>La stratégie de test associe des <strong>tests unitaires</strong> (services, mappers et composants techniques avec Mockito) et des <strong>tests d'intégration</strong> (<code>*IT</code>) qui démarrent chaque service avec Spring Boot Test, une base H2 en mémoire, <code>MockMvc</code> et des clients Feign simulés. Le module notification comporte en outre <code>NotificationMessagingIT</code>, qui appelle le bean consommateur avec des événements réels et vérifie la persistance et l'idempotence ; le broker RabbitMQ réel n'y est pas sollicité, car il est vérifié par les campagnes e2e et DLQ décrites ci-dessous. Les modules communs testent le <code>JwtService</code> (génération, claims, expiration, signature invalide), <code>EventPublisher</code> (publication après commit), la configuration RabbitMQ, le décodeur d'erreurs Feign, le filtre JWT et le filtre de la passerelle. La commande <code>mvn -B test</code> exécute <strong>310 tests</strong> sans échec ni erreur (figure 5.6).</p>
<div class="tblwrap atomic">
  <div class="tcap"><span class="cap-num">Tableau 5.3</span> — Répartition des 310 tests Maven par module</div>
  <table class="tbl">
    <thead><tr><th style="width:28%">Module</th><th style="width:44%">Classes de test</th><th class="c">Unitaires</th><th class="c">Intégration</th><th class="c">Total</th></tr></thead>
    <tbody>
      <tr><td>common-jwt</td><td><code>JwtServiceTest</code></td><td class="c">8</td><td class="c">—</td><td class="c">8</td></tr>
      <tr><td>common-messaging</td><td><code>EventPublisherTest</code>, <code>RabbitMqConfigTest</code></td><td class="c">8</td><td class="c">—</td><td class="c">8</td></tr>
      <tr><td>common-security</td><td><code>CampusflowFeignErrorDecoderTest</code>, <code>JwtAuthenticationFilterTest</code>, <code>SecurityUtilsTest</code></td><td class="c">11</td><td class="c">—</td><td class="c">11</td></tr>
      <tr><td>gateway-service</td><td><code>JwtAuthenticationGatewayFilterTest</code></td><td class="c">7</td><td class="c">—</td><td class="c">7</td></tr>
      <tr><td>auth-service</td><td><code>AuthServiceTest</code>, <code>AuthControllerIT</code></td><td class="c">25</td><td class="c">19</td><td class="c">44</td></tr>
      <tr><td>student-service</td><td><code>StudentServiceTest</code>, <code>StudentControllerIT</code></td><td class="c">20</td><td class="c">13</td><td class="c">33</td></tr>
      <tr><td>professor-service</td><td><code>ProfessorServiceTest</code>, <code>ProfessorControllerIT</code></td><td class="c">14</td><td class="c">10</td><td class="c">24</td></tr>
      <tr><td>academic-service</td><td><code>GroupServiceTest</code>, <code>SessionServiceTest</code>, <code>AcademicControllerIT</code></td><td class="c">30</td><td class="c">16</td><td class="c">46</td></tr>
      <tr><td>attendance-service</td><td><code>AttendanceServiceTest</code>, <code>AttendanceControllerIT</code></td><td class="c">28</td><td class="c">12</td><td class="c">40</td></tr>
      <tr><td>justification-service</td><td><code>JustificationServiceTest</code>, <code>JustificationControllerIT</code></td><td class="c">15</td><td class="c">9</td><td class="c">24</td></tr>
      <tr><td>notification-service</td><td><code>NotificationServiceTest</code>, <code>NotificationEventServiceTest</code>, <code>NotificationEventConsumerTest</code>, <code>NotificationControllerIT</code>, <code>NotificationMessagingIT</code></td><td class="c">25</td><td class="c">16</td><td class="c">41</td></tr>
      <tr><td>report-service</td><td><code>ReportServiceTest</code>, <code>ReportControllerIT</code></td><td class="c">14</td><td class="c">10</td><td class="c">24</td></tr>
      <tr><td><strong>Total</strong></td><td class="secondary">27 classes (18 unitaires, 9 intégration)</td><td class="c"><strong>205</strong></td><td class="c"><strong>105</strong></td><td class="c"><strong>310</strong></td></tr>
    </tbody>
  </table>
</div>

<figure class="figure atomic">
  <img class="shot term" src="../screenshots/terminal-04-mvn-tests.png" alt="Résultats de mvn test">
  <figcaption><span class="cap-num">Figure 5.6</span> — Exécution complète de <code>mvn -B test</code> : 310 tests, 0 échec, 0 erreur, <code>BUILD SUCCESS</code></figcaption>
</figure>

<h3>5.4.2 Campagne de bout en bout</h3>
<p>Le script <code>scripts/e2e/cf-e2e.mjs</code> s'exécute contre l'infrastructure réelle (MySQL 3307, RabbitMQ 4, neuf instances Eureka, passerelle) et réalise <strong>252 vérifications</strong>, toutes réussies (trace dans <code>docs/preuves/e2e-run.txt</code>, figure 5.7). Cette campagne complète les tests Maven sur les points qu'un test H2 ne couvre pas :</p>
<ul>
  <li><strong>Topologie RabbitMQ réelle</strong> interrogée via l'API de gestion : existence et durabilité de <code>campusflow.events</code> et <code>campusflow.dlx</code>, des trois files principales et des trois DLQ, arguments <code>x-dead-letter-exchange</code> / <code>x-dead-letter-routing-key</code>, bindings par routing key ;</li>
  <li><strong>Sécurité de bout en bout</strong> : 401 sans jeton ou avec jeton invalide sur la passerelle et sur chaque service, 403 entre rôles et sur les données d'autrui, 201 créé par le rôle autorisé ;</li>
  <li><strong>Flux métier complets</strong> : création des référentiels, saisie des présences par le professeur titulaire, règles Feign (403, 400, 409), dépôt et décision de justificatif, propagations asynchrones ;</li>
  <li><strong>Notifications et rapports</strong> : apparition des notifications consommées depuis RabbitMQ, consultation REST par rôle, génération de rapports et historique.</li>
</ul>
<p>Un contrôle réel de la chaîne de lettres mortes a par ailleurs été exécuté avec un message invalide publié directement sur l'exchange : le message est retrouvé dans <code>notification.attendance.dlq</code> avec un en-tête <code>x-death</code> complet (figure 3.6 et <code>docs/preuves/dlq-message.json</code>).</p>

<figure class="figure atomic">
  <img class="shot term" src="../screenshots/terminal-05-e2e.png" alt="Résultats de la campagne e2e">
  <figcaption><span class="cap-num">Figure 5.7</span> — Campagne de bout en bout <code>scripts/e2e/cf-e2e.mjs</code> : <code>RESULT: 252 passed, 0 failed</code></figcaption>
</figure>

<div class="tblwrap atomic">
  <div class="tcap"><span class="cap-num">Tableau 5.4</span> — Synthèse des campagnes de vérification</div>
  <table class="tbl">
    <thead><tr><th style="width:24%">Campagne</th><th style="width:30%">Périmètre</th><th class="c" style="width:15%">Résultat</th><th>Trace conservée</th></tr></thead>
    <tbody>
      <tr><td>Tests Maven (<code>mvn -B test</code>)</td><td>12 modules testés : unitaires + intégration H2</td><td class="c">310 / 310 réussis</td><td><code>docs/preuves/mvn-test.txt</code> (figure 5.6)</td></tr>
      <tr><td>Scénario de démonstration (20 étapes)</td><td>Parcours Swagger complet, de la configuration aux rapports</td><td class="c">226 / 226 vérifications</td><td><code>docs/preuves/demo-run.txt</code> (figure 5.5)</td></tr>
      <tr><td>Campagne de bout en bout</td><td>Routage, topologie RabbitMQ, sécurité, flux métier, notifications, rapports</td><td class="c">252 / 252 vérifications</td><td><code>docs/preuves/e2e-run.txt</code> (figure 5.7)</td></tr>
      <tr><td>Test de lettre morte</td><td>Message invalide publié sur <code>campusflow.events</code></td><td class="c">1 message en DLQ</td><td><code>docs/preuves/dlq-message.json</code> (figure 3.6)</td></tr>
      <tr><td>Vérifications d'infrastructure</td><td>Eureka, routage gateway, notifications en base MySQL</td><td class="c">Conformes</td><td><code>docs/preuves/gateway-routing.txt</code>, <code>mysql-notifications.txt</code> (figures 2.2, 2.3, 3.5)</td></tr>
    </tbody>
  </table>
</div>

<h2>5.5 Difficultés rencontrées et solutions</h2>
<div class="tblwrap atomic">
  <div class="tcap"><span class="cap-num">Tableau 5.5</span> — Principales difficultés et solutions retenues</div>
  <table class="tbl">
    <thead><tr><th style="width:28%">Difficulté</th><th>Solution retenue et vérification</th></tr></thead>
    <tbody>
      <tr><td>Compatibilité Spring Boot 4.2.0 / Spring Cloud 2026.0.0 et écosystème Jackson 3</td><td>Alignement des versions via le BOM Spring Cloud ; choix explicite de Jackson 2 (<code>spring.http.converters.preferred-json-mapper: jackson2</code>) pour JJWT et springdoc 3.3.1 ; validé par le build complet et les tests</td></tr>
      <tr><td>Sécurité sur deux modèles d'exécution : passerelle WebFlux réactive et services servlet</td><td>Module <code>common-jwt</code> partagé ; filtre global réactif côté passerelle, filtre servlet + <code>SecurityConfig</code> déclaratif côté services ; refus 401/403 homogènes vérifiés par tests et e2e</td></tr>
      <tr><td>Port 3306 déjà occupé par le MySQL XAMPP du poste</td><td>Instance MySQL 8.4.3 portable dédiée sur le port 3307 sans toucher à XAMPP ; URL de datasource surchargée au démarrage des services ; bases créées automatiquement (<code>createDatabaseIfNotExist=true</code>)</td></tr>
      <tr><td>Doublons de notifications en cas de redélivrance RabbitMQ</td><td>Double protection : vérification <code>existsByEventId</code> et index unique <code>uk_notifications_event_id</code> ; identifiants suffixés <code>:STUDENT</code> / <code>:ADMIN</code> ; couvert par <code>NotificationMessagingIT</code> et le test consommateur</td></tr>
      <tr><td>Messages empoisonnés et boucles infinies de retraitement</td><td><code>default-requeue-rejected: false</code>, retry 3 tentatives avec backoff exponentiel, DLX/DLQ par file ; vérifié avec un message invalide réellement routé en DLQ</td></tr>
      <tr><td>Désérialisation JSON des événements sans en-tête de type Java</td><td><code>JacksonJsonMessageConverter</code> en mode <code>INFERRED</code> avec <code>alwaysConvertToInferredType</code> : chaque listener reçoit directement le record attendu ; validé par <code>RabbitMqConfigTest</code> et le flux réel</td></tr>
      <tr><td>Tests d'intégration sans broker RabbitMQ dans la JVM de test</td><td>Les tests d'intégration du consommateur appellent le bean listener avec de vrais événements et H2 ; le broker réel est vérifié séparément par la campagne e2e (API management) et le test DLQ</td></tr>
      <tr><td>Preuves reproductibles et non falsifiées</td><td>Scripts d'automatisation (démo, e2e), captures réalisées sur l'application en cours d'exécution, résultats de tests copiés des sorties réelles ; jetons tronqués dans les captures</td></tr>
    </tbody>
  </table>
</div>

<h2>5.6 Conclusion du chapitre</h2>
<p>La réalisation couvre l'ensemble du cahier des charges backend : API REST documentées et sécurisées, communications synchrones et asynchrones réelles, persistance par service et scénario de démonstration complet. Les trois niveaux de vérification — 310 tests Maven, 252 vérifications de bout en bout et 226 vérifications du scénario de démonstration — convergent vers le même constat : les services démarrent, se découvrent, se routent, se sécurisent et échangent correctement, y compris dans les cas d'erreur (401, 403, 400, 404, 409, 503 et lettre morte).</p>
`);
