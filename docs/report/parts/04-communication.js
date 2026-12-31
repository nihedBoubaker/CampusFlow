window.RAPPORT_PARTS = window.RAPPORT_PARTS || [];
window.RAPPORT_PARTS.push(`
<h1 class="chapter" data-toc="Chapitre 3 — Communication synchrone et asynchrone"><span class="chnum">Chapitre 3</span>Communication synchrone et asynchrone</h1>

<p class="lead">CampusFlow combine deux modes de communication complémentaires. <strong>OpenFeign</strong> est utilisé lorsque la réponse d'un autre service est nécessaire pour décider ou enrichir une réponse (vérifier qu'un étudiant appartient au groupe d'une séance, qu'un professeur est titulaire d'une séance, récupérer les statistiques pour un rapport). <strong>RabbitMQ</strong> est utilisé pour propager un fait métier déjà validé sans bloquer l'appelant : l'absence enregistrée ou la décision sur un justificatif déclenche une notification persistée par notification-service. Ce chapitre décrit les deux mécanismes tels qu'ils sont implémentés et vérifiés.</p>

<h2>3.1 Communication synchrone avec OpenFeign</h2>
<h3>3.1.1 Clients déclarés</h3>
<p>Dix interfaces <code>@FeignClient</code> sont réparties dans six services appelants. Chaque client cible un service par son nom logique Eureka (<code>attendance-service</code>, <code>academic-service</code>, etc.) ; aucune URL n'est codée en dur, la résolution passe par le registre et le LoadBalancer de Spring Cloud. Le tableau 3.1 recense les clients, leurs méthodes et leur finalité.</p>
<div class="tblwrap atomic">
  <div class="tcap"><span class="cap-num">Tableau 3.1</span> — Les dix clients OpenFeign de CampusFlow</div>
  <table class="tbl small">
    <thead><tr><th style="width:23%">Client (appelant → cible)</th><th style="width:36%">Méthodes appelées</th><th>Finalité</th></tr></thead>
    <tbody>
      <tr><td><code>attendance</code> → academic<br><code>AcademicClient</code></td><td><code>GET /api/sessions/{id}</code></td><td>Récupérer la séance (professeur titulaire, matière, groupe, date) avant toute saisie ou modification de présence</td></tr>
      <tr><td><code>attendance</code> → student<br><code>StudentClient</code></td><td><code>GET /api/students/{id}</code></td><td>Vérifier l'existence de l'étudiant et son appartenance au groupe de la séance</td></tr>
      <tr><td><code>justification</code> → attendance<br><code>AttendanceClient</code></td><td><code>GET /api/attendance/{id}</code><br><code>PUT /api/attendance/{id}/excuse</code></td><td>Vérifier l'absence à justifier (et son propriétaire) ; à l'approbation, marquer l'absence <code>EXCUSED</code></td></tr>
      <tr><td><code>academic</code> → professor<br><code>ProfessorClient</code></td><td><code>GET /api/professors/{id}</code></td><td>Vérifier l'existence du professeur lors de l'affectation d'une matière ou d'une séance</td></tr>
      <tr><td><code>academic</code> → student<br><code>StudentClient</code></td><td><code>GET /api/students/group/{groupId}</code></td><td>Lister les étudiants d'un groupe</td></tr>
      <tr><td><code>professor</code> → academic<br><code>AcademicClient</code></td><td><code>GET /api/subjects/{id}</code></td><td>Vérifier les matières rattachées à un professeur</td></tr>
      <tr><td><code>student</code> → academic<br><code>AcademicClient</code></td><td><code>GET /api/groups</code><br><code>GET /api/groups/{id}</code></td><td>Lister les groupes et vérifier l'existence du groupe lors d'une affectation</td></tr>
      <tr><td><code>report</code> → academic<br><code>AcademicClient</code></td><td><code>GET /api/groups/{id}</code><br><code>GET /api/subjects/{id}</code></td><td>Valider et nommer les groupes et matières dans les rapports</td></tr>
      <tr><td><code>report</code> → attendance<br><code>AttendanceClient</code></td><td><code>/stats/summary</code>, <code>/stats/by-group</code>, <code>/stats/by-subject</code>, <code>/stats/by-student</code>, <code>/stats/at-risk</code>, <code>/student/{id}/stats</code>, <code>/student/{id}</code></td><td>Consolider les statistiques et le relevé de présences d'un étudiant pour les rapports</td></tr>
      <tr><td><code>report</code> → student<br><code>StudentClient</code></td><td><code>GET /api/students/{id}</code><br><code>GET /api/students/group/{groupId}</code></td><td>Identifier un étudiant et les membres d'un groupe dans les rapports</td></tr>
    </tbody>
  </table>
</div>

<h3>3.1.2 Résolution, propagation du jeton et gestion des erreurs</h3>
<p>Les appels Feign sont configurés dans la configuration commune avec un délai de connexion de <code>5000 ms</code> et un délai de lecture de <code>10000 ms</code>. Deux composants de <code>common-security</code> encadrent chaque appel :</p>
<ul>
  <li><code>FeignRequestInterceptor</code> recopie l'en-tête <code>Authorization</code> de la requête HTTP entrante dans la requête Feign sortante. L'utilisateur d'origine reste ainsi authentifié auprès du service cible, qui applique ses propres règles de rôle et de propriété. Sans cet intercepteur, l'appel serait anonyme et rejeté en 401. Ce mécanisme est particulièrement visible dans le flux de justificatif : l'étudiant appelle justification-service avec son jeton, qui interroge attendance-service avec ce même jeton ; attendance-service vérifie alors que l'absence appartient bien à cet étudiant. À l'approbation, le jeton relayé est celui de l'administrateur, ce qui autorise l'appel <code>PUT /excuse</code>, réservé au rôle ADMIN.</li>
  <li><code>CampusflowFeignErrorDecoder</code> convertit les réponses d'erreur du service distant en exceptions locales typées : 400 → <code>RemoteBadRequestException</code>, 401 → <code>RemoteUnauthorizedException</code>, 403 → <code>RemoteForbiddenException</code>, 404 → <code>RemoteResourceNotFoundException</code>, 409 → <code>RemoteConflictException</code>, et toute autre erreur (5xx, service indisponible) → <code>RemoteServiceUnavailableException</code>. Le message métier renvoyé par le service distant (champ <code>message</code> de l'objet d'erreur) est conservé. Ces exceptions héritant des exceptions locales correspondantes, le <code>GlobalExceptionHandler</code> les traduit automatiquement en 400, 401, 403, 404, 409 ou 503.</li>
</ul>
<div class="note">
  <span class="nt">Exemples réels de validation croisée</span>
  <p>• Un professeur qui tente de saisir une présence pour la séance d'un collègue est arrêté par attendance-service après l'appel Feign à academic-service : <em>« Professor 3 is not authorized to record attendance for session 5 »</em> (403).</p>
  <p>• Un étudiant rattaché à un autre groupe que celui de la séance est refusé après l'appel Feign à student-service : <em>« Student … does not belong to the group of session … »</em> (400).</p>
  <p>• Un étudiant qui tente de déposer un justificatif pour l'absence d'un autre étudiant reçoit le refus renvoyé par attendance-service via justification-service : <em>« A student can only consult their own attendance records »</em> (403).</p>
  <p>• Une deuxième saisie pour le même couple (étudiant, séance) est refusée en 409 : <em>« Attendance already recorded for student … and session … »</em>.</p>
</div>

<h2>3.2 Communication asynchrone avec RabbitMQ</h2>
<h3>3.2.1 Dépendances et configuration</h3>
<p>La dépendance <code>spring-boot-starter-amqp</code> est portée par le module commun <code>common-messaging</code>, utilisé par les producteurs (attendance-service, justification-service) et par le consommateur (notification-service). Les paramètres RabbitMQ sont centralisés dans <code>application.yml</code> : hôte, port et identifiants (<code>localhost:5672</code>, utilisateur <code>campusflow</code> surchargeable par variables d'environnement <code>RABBITMQ_*</code>), délai de connexion 5 s, <em>publisher confirms</em> corrélés (<code>correlated</code>), <em>publisher returns</em> activés et <code>template.mandatory: true</code>. Côté consommateurs : acquittement automatique, <code>default-requeue-rejected: false</code> et une politique de <em>retry</em> (3 tentatives, intervalle initial 500 ms, multiplicateur 2, intervalle maximal 2000 ms).</p>

<h3>3.2.2 Topologie RabbitMQ</h3>
<p><code>RabbitMqConfig</code> (module <code>common-messaging</code>) déclare par code le exchange topic durable <code>campusflow.events</code>, le exchange de lettres mortes <code>campusflow.dlx</code> et les trois files durables du consommateur, chacune liée à une routing key unique et configurée avec <code>x-dead-letter-exchange</code> et <code>x-dead-letter-routing-key</code> vers sa propre file de lettres mortes. Les noms sont centralisés dans <code>EventTopology</code> (module <code>common-events</code>) afin d'éviter toute divergence entre producteurs et consommateur.</p>

<figure class="figure atomic">
  <img class="diagram" src="../diagrams/rabbitmq-topology.svg" alt="Topologie RabbitMQ de CampusFlow">
  <figcaption><span class="cap-num">Figure 3.1</span> — Topologie RabbitMQ : producteurs, exchange <code>campusflow.events</code>, trois files durables, consommateur et chaîne de lettres mortes</figcaption>
</figure>

<div class="tblwrap atomic">
  <div class="tcap"><span class="cap-num">Tableau 3.2</span> — Échanges, files, routing keys et files de lettres mortes</div>
  <table class="tbl small fixed">
    <thead><tr><th style="width:20%">Événement</th><th style="width:18%">Routing key</th><th style="width:24%">File principale (durable)</th><th style="width:22%">File de lettres mortes</th><th style="width:16%">Producteur</th></tr></thead>
    <tbody>
      <tr><td><code>Attendance<wbr>Created<wbr>Event</code></td><td><code>attendance.<wbr>created</code></td><td><code>notification.<wbr>attendance.<wbr>queue</code></td><td><code>notification.<wbr>attendance.<wbr>dlq</code></td><td>attendance-<wbr>service</td></tr>
      <tr><td><code>Attendance<wbr>Status<wbr>Changed<wbr>Event</code></td><td><code>attendance.<wbr>status.<wbr>changed</code></td><td><code>notification.<wbr>attendance-<wbr>status.<wbr>queue</code></td><td><code>notification.<wbr>attendance-<wbr>status.<wbr>dlq</code></td><td>attendance-<wbr>service</td></tr>
      <tr><td><code>Justification<wbr>Decided<wbr>Event</code></td><td><code>justification.<wbr>decided</code></td><td><code>notification.<wbr>justification.<wbr>queue</code></td><td><code>notification.<wbr>justification.<wbr>dlq</code></td><td>justification-<wbr>service</td></tr>
    </tbody>
  </table>
</div>
<p>Les figures 3.2 et 3.3 montrent la console de gestion RabbitMQ : l'exchange <code>campusflow.events</code> et le exchange de lettres mortes <code>campusflow.dlx</code> sont présents, et les six files (trois files principales avec leurs arguments DLX/DLK et trois DLQ) sont en état <code>running</code>.</p>

<figure class="figure atomic">
  <img class="shot w122" src="../screenshots/rabbitmq-exchanges.png" alt="Exchanges RabbitMQ">
  <figcaption><span class="cap-num">Figure 3.2</span> — Console RabbitMQ : l'exchange topic durable <code>campusflow.events</code> et le exchange de lettres mortes <code>campusflow.dlx</code></figcaption>
</figure>

<figure class="figure atomic">
  <img class="shot w122" src="../screenshots/rabbitmq-queues.png" alt="Files RabbitMQ">
  <figcaption><span class="cap-num">Figure 3.3</span> — Console RabbitMQ : les trois files durables du consommateur (arguments DLX/DLK visibles) et leurs trois files de lettres mortes</figcaption>
</figure>

<h3>3.2.3 Producteurs et publication après commit</h3>
<p>Les producteurs n'écrivent jamais directement dans RabbitMQ : ils passent par <code>EventPublisher.publishAfterCommit(event)</code>. Si une transaction est active, l'envoi est enregistré comme <code>TransactionSynchronization</code> et exécuté dans <code>afterCommit()</code> ; le message n'est donc émis que si l'écriture en base est réellement validée, ce qui évite qu'un consommateur reçoive un événement dont la donnée a été annulée. Le message est publié sur <code>campusflow.events</code> avec la routing key de l'événement, un identifiant de corrélation égal à <code>eventId</code>, l'en-tête <code>messageId = eventId</code>, le type de contenu <code>application/json</code> (UTF-8). Une <code>AmqpException</code> est journalisée sans faire échouer la requête HTTP, la transaction étant déjà commitée (comportement « au mieux », assumé et documenté).</p>
<ul>
  <li><strong>attendance-service</strong> publie <code>AttendanceCreatedEvent</code> uniquement lorsqu'une présence est créée avec le statut <code>ABSENT</code>. L'événement contient l'identité de l'étudiant, la séance, la matière, le groupe, la date, le statut et, calculés au moment de l'écriture, le taux d'absence de l'étudiant, le seuil configuré (25 %) et l'indicateur <code>atRisk</code>.</li>
  <li><strong>attendance-service</strong> publie <code>AttendanceStatusChangedEvent</code> uniquement lors d'une transition d'un autre statut vers <code>ABSENT</code> (par exemple <code>LATE</code> → <code>ABSENT</code>). Les autres transitions, y compris le passage à <code>EXCUSED</code> après approbation d'un justificatif, ne génèrent pas d'événement de statut.</li>
  <li><strong>justification-service</strong> publie <code>JustificationDecidedEvent</code> à l'approbation ou au refus d'un justificatif, avec l'identifiant du justificatif, de l'absence, de l'étudiant, la décision (<code>APPROVED</code> ou <code>REJECTED</code>) et l'éventuel motif de refus.</li>
</ul>

<h3>3.2.4 Format des messages</h3>
<p>Les événements sont des <code>record</code> Java immuables définis dans <code>common-events</code> ; ils implémentent l'interface <code>DomainEvent</code> (<code>eventId()</code>, <code>routingKey()</code>). Comme chaque file n'est liée qu'à un seul type d'événement, le convertisseur <code>JacksonJsonMessageConverter</code> est configuré avec <code>setTypePrecedence(INFERRED)</code> et <code>setAlwaysConvertToInferredType(true)</code> : le JSON est désérialisé directement vers le type attendu par la méthode <code>@RabbitListener</code>, sans en-tête de type Java propriétaire. Le tableau 3.3 décrit les champs de chaque événement.</p>
<pre class="code"><span class="k">public interface</span> DomainEvent { String eventId(); String routingKey(); }

<span class="k">public record</span> AttendanceCreatedEvent(String eventId, Long attendanceId, Long studentId, String studentName,
    Long sessionId, String sessionTitle, Long subjectId, Long groupId, LocalDate sessionDate,
    String status, <span class="k">boolean</span> atRisk, <span class="k">double</span> absenceRate, <span class="k">double</span> thresholdPercent, Instant occurredAt) <span class="k">implements</span> DomainEvent {}

<span class="k">public record</span> AttendanceStatusChangedEvent(String eventId, Long attendanceId, Long studentId, String studentName,
    Long sessionId, String sessionTitle, LocalDate sessionDate, String previousStatus, String newStatus,
    Long justificationId, <span class="k">boolean</span> atRisk, <span class="k">double</span> absenceRate, <span class="k">double</span> thresholdPercent, Instant occurredAt) <span class="k">implements</span> DomainEvent {}

<span class="k">public record</span> JustificationDecidedEvent(String eventId, Long justificationId, Long attendanceId, Long studentId,
    JustificationDecision decision, String rejectionReason, Instant occurredAt) <span class="k">implements</span> DomainEvent {}</pre>
<div class="codecap">Extrait réel de <code>common-events</code> : contrat des trois événements (champs sérialisés en JSON, dates ISO-8601).</div>

<div class="tblwrap atomic">
  <div class="tcap"><span class="cap-num">Tableau 3.3</span> — Champs des événements et utilisation par le consommateur</div>
  <table class="tbl small">
    <thead><tr><th style="width:24%">Événement</th><th style="width:44%">Champs portés</th><th>Règle côté notification-service</th></tr></thead>
    <tbody>
      <tr><td><code>AttendanceCreatedEvent</code></td><td><code>eventId</code>, <code>attendanceId</code>, <code>studentId</code>, <code>studentName</code>, <code>sessionId</code>, <code>sessionTitle</code>, <code>subjectId</code>, <code>groupId</code>, <code>sessionDate</code>, <code>status</code>, <code>atRisk</code>, <code>absenceRate</code>, <code>thresholdPercent</code>, <code>occurredAt</code></td><td>Ignoré si <code>status ≠ ABSENT</code>. Sinon notification STUDENT <code>ABSENCE_RECORDED</code> ; si <code>atRisk = true</code>, notification ADMIN <code>ABSENCE_THRESHOLD_EXCEEDED</code> avec le taux et le seuil</td></tr>
      <tr><td><code>AttendanceStatusChangedEvent</code></td><td><code>eventId</code>, <code>attendanceId</code>, <code>studentId</code>, <code>studentName</code>, <code>sessionId</code>, <code>sessionTitle</code>, <code>sessionDate</code>, <code>previousStatus</code>, <code>newStatus</code>, <code>justificationId</code>, <code>atRisk</code>, <code>absenceRate</code>, <code>thresholdPercent</code>, <code>occurredAt</code></td><td>Traité uniquement si <code>newStatus = ABSENT</code> et <code>previousStatus ≠ ABSENT</code> ; mêmes notifications que ci-dessus</td></tr>
      <tr><td><code>JustificationDecidedEvent</code></td><td><code>eventId</code>, <code>justificationId</code>, <code>attendanceId</code>, <code>studentId</code>, <code>decision</code> (<code>APPROVED</code>/<code>REJECTED</code>), <code>rejectionReason</code>, <code>occurredAt</code></td><td>Notification STUDENT <code>JUSTIFICATION_APPROVED</code> ou <code>JUSTIFICATION_REJECTED</code> (motif inclus en cas de refus)</td></tr>
    </tbody>
  </table>
</div>

<h3>3.2.5 Consommateur, idempotence et persistance</h3>
<p><code>NotificationEventConsumer</code> expose trois méthodes <code>@RabbitListener</code>, une par file, qui délèguent à <code>NotificationEventService</code>. Pour une absence, le service crée une notification destinée à l'étudiant (titre « Absence enregistrée ») avec l'identifiant d'événement suffixé <code>:STUDENT</code> ; lorsque l'étudiant dépasse le seuil d'absence, il crée en plus une notification destinée à l'administration avec le suffixe <code>:ADMIN</code> (titre « Seuil d'absence dépassé »). Pour une décision de justificatif, la notification étudiante porte l'<code>eventId</code> brut et rappelle le numéro du justificatif, le passage de l'absence en <code>EXCUSED</code> ou le motif du refus.</p>
<p>L'<strong>idempotence</strong> repose sur deux niveaux : avant insertion, <code>existsByEventId</code> vérifie qu'aucune notification ne porte déjà cet identifiant (y compris pour la variante <code>:ADMIN</code>) ; au niveau base, l'index unique <code>uk_notifications_event_id</code> sur <code>event_id</code> interdit tout doublon. Un message redélivré par RabbitMQ (redémarrage du consommateur, échec réseau, nouvelle tentative après <em>retry</em>) est donc traité sans effet de bord. Les notifications sont créées avec <code>read = false</code> et consultables par l'API REST <code>/api/notifications</code> : <code>/my</code> pour l'utilisateur courant, <code>/unread-count</code>, <code>PUT /{id}/read</code>, <code>PUT /read-all</code>. La figure 3.4 montre la réponse réelle de <code>GET /api/notifications/my</code> pour l'étudiant Lucas Fontaine après le scénario de démonstration : on y reconnaît la notification d'approbation du justificatif n° 3 et la notification d'absence enregistrée, toutes deux produites par RabbitMQ.</p>

<figure class="figure atomic">
  <img class="shot" src="../screenshots/swagger-06-notification-my.png" alt="Notifications de l'étudiant via Swagger">
  <figcaption><span class="cap-num">Figure 3.4</span> — Swagger notification-service : notifications persistées de l'étudiant, produites par les événements RabbitMQ (absence enregistrée, justificatif approuvé)</figcaption>
</figure>

<figure class="figure atomic">
  <img class="shot term" src="../screenshots/terminal-03-mysql-notifications.png" alt="Table notifications dans MySQL">
  <figcaption><span class="cap-num">Figure 3.5</span> — Vérification en base (<code>campusflow_notification</code>) : les notifications 7 à 10 issues des événements du scénario, avec <code>event_id</code> et indicateur <code>read</code></figcaption>
</figure>

<h3>3.2.6 Gestion des erreurs, retry et files de lettres mortes</h3>
<p>Lorsqu'un message échoue dans un listener, la politique de <em>retry</em> le réessaie jusqu'à trois tentatives (500 ms puis 1000 ms, plafonné à 2000 ms). Après le dernier échec, comme <code>default-requeue-rejected</code> vaut <code>false</code>, le message est rejeté sans être remis en file : il est alors routé par le broker vers la file de lettres mortes associée, via <code>campusflow.dlx</code> et l'en-tête <code>x-death</code>, qui conserve la raison du rejet, la file et l'exchange d'origine. Ce comportement protège le consommateur contre une boucle infinie sur un message empoisonné.</p>
<p>Le mécanisme a été vérifié en conditions réelles : un message volontairement invalide (<code>ceci-n-est-pas-un-evenement-json</code>) publié sur <code>campusflow.events</code> avec la routing key <code>attendance.created</code> a été rejeté puis retrouvé dans <code>notification.attendance.dlq</code> (figure 3.6), avec dans l'en-tête <code>x-death</code> la raison <code>rejected</code>, la file <code>notification.attendance.queue</code> et la routing key d'origine <code>attendance.created</code> ; les confirmations et retours du broker sont journalisés avec l'<code>eventId</code>. Côté producteur, ils sont traités par les callbacks de <code>RabbitTemplateCustomizer</code>.</p>

<figure class="figure atomic">
  <img class="shot w122" src="../screenshots/rabbitmq-queues-dlq.png" alt="File de lettres mortes RabbitMQ">
  <figcaption><span class="cap-num">Figure 3.6</span> — Console RabbitMQ après le test d'erreur : la file <code>notification.attendance.dlq</code> contient le message invalide rejeté (1 message prêt)</figcaption>
</figure>

<div class="tblwrap atomic">
  <div class="tcap"><span class="cap-num">Tableau 3.4</span> — Synthèse : communication synchrone et asynchrone</div>
  <table class="tbl tight">
    <thead><tr><th style="width:20%">Critère</th><th style="width:40%">OpenFeign (synchrone)</th><th>RabbitMQ (asynchrone)</th></tr></thead>
    <tbody>
      <tr><td>Besoin couvert</td><td>Décider avant d'écrire, enrichir une réponse, valider les références croisées</td><td>Propager un fait métier déjà validé (absence, décision) vers les notifications</td></tr>
      <tr><td>Couplage temporel</td><td>L'appelant attend la réponse ; indisponibilité → erreur 503</td><td>Découplé : le producteur n'attend pas le consommateur</td></tr>
      <tr><td>Déclencheurs</td><td>Chaque opération métier qui a besoin d'une donnée distante (10 clients)</td><td>Création d'absence, transition vers <code>ABSENT</code>, décision de justificatif</td></tr>
      <tr><td>Fiabilité</td><td>Timeouts 5 s / 10 s, exceptions typées, propagé du jeton</td><td>Publication après commit, retry 3 tentatives, DLQ, idempotence <code>event_id</code></td></tr>
      <tr><td>Consommateur</td><td>Le service appelé, via son API REST sécurisée</td><td><code>NotificationEventConsumer</code> (3 listeners), notifications persistées en base</td></tr>
      <tr><td>Vérification</td><td>Scénario 20 étapes, tests e2e (401/403/400/409), 310 tests Maven</td><td>Scénario 20 étapes (notifications 7 à 10), test DLQ réel, e2e (topologie, files, bindings)</td></tr>
    </tbody>
  </table>
</div>

<h2>3.3 Conclusion du chapitre</h2>
<p>Les deux modes de communication répondent à des besoins distincts et sont réellement exercés dans CampusFlow : OpenFeign garantit la cohérence des décisions (le professeur est bien titulaire de la séance, l'étudiant appartient bien au groupe, le justificatif porte bien sur l'absence de son auteur), tandis que RabbitMQ assure la propagation fiable des faits vers les notifications, avec publication après commit, idempotence, nouvelles tentatives et files de lettres mortes. Le chapitre suivant examine la manière dont le jeton et les autorisations traversent ces deux types d'échanges.</p>
`);
