# CampusFlow — Checklist finale de conformité (PARTIE 9)

Cette checklist confronte **chaque exigence** de la mission et du cahier des charges CampusFlow à sa réalisation effective dans le dépôt, à sa méthode de vérification et à son **résultat réellement observé**. Elle ne déclare rien « fait » sur la seule base d'une compilation : chaque ligne « ✅ » renvoie à un test automatisé vert ou à une preuve d'exécution réelle.

**Légende** : ✅ Fait et vérifié — ⚠️ Fait avec une réserve documentée — ⏳ En cours / à faire.

**Références des preuves** (toutes issues d'exécutions réelles sur MySQL 8.4, RabbitMQ 4 et les 11 services démarrés) :

- Tests Maven : [`docs/preuves/mvn-test.txt`](preuves/mvn-test.txt) — **310 tests, 0 échec**
- Suite e2e complète : [`docs/preuves/e2e-run.txt`](preuves/e2e-run.txt) — **252 contrôles réussis, 0 échec**
- Scénario de démonstration 20 étapes : [`docs/preuves/demo-run.txt`](preuves/demo-run.txt) et [`docs/preuves/demo-captures.json`](preuves/demo-captures.json) — **226 vérifications réussies, 0 échec**
- Notifications en base : [`docs/preuves/mysql-notifications.txt`](preuves/mysql-notifications.txt) — 10 lignes réelles
- Message mort RabbitMQ : [`docs/preuves/dlq-message.json`](preuves/dlq-message.json)
- Routage via la passerelle : [`docs/preuves/gateway-routing.txt`](preuves/gateway-routing.txt)
- Captures d'écran réelles : [`docs/screenshots/`](screenshots/) (9 Swagger UI, 3 RabbitMQ, 1 Eureka, 5 terminal)
- Scénario Swagger pas-à-pas : [`docs/SCENARIO_DEMO.md`](SCENARIO_DEMO.md)

---

## 1. Cadre technique et versions

| Exigence | Fichier / service concerné | Méthode de vérification | Résultat | Statut |
|---|---|---|---|---|
| Spring Boot **4.2.0** obligatoire | `pom.xml` (`spring-boot-starter-parent` 4.2.0) | Lecture `pom.xml` + build Maven | Build `BUILD SUCCESS` (310 tests) sur Spring Boot 4.2.0 | ✅ |
| Spring Cloud compatible | `pom.xml` (`spring-cloud-dependencies` 2026.0.0) | Build + démarrage des 11 services | Eureka, Gateway, OpenFeign, LoadBalancer opérationnels | ✅ |
| **Java 17** | `pom.xml` (`<java.version>17</java.version>`) | Build avec JDK 17.0.20.1 | Compilation et tests OK | ✅ |
| **Maven** | `pom.xml` multi-modules (15 modules) | `mvn -B test`, `mvn -B -DskipTests package` | `BUILD SUCCESS` | ✅ |
| Base **MySQL** (une base par service) | `config-service/src/main/resources/config-repo/*.yml` | Démarrage réel + requêtes SQL | 8 bases : `campusflow_auth`, `campusflow_student`, `campusflow_professor`, `campusflow_academic`, `campusflow_attendance`, `campusflow_justification`, `campusflow_notification`, `campusflow_report` | ✅ |
| **RabbitMQ** (bus asynchrone réel) | `docker-compose.yml` (`rabbitmq:4-management`), `common-messaging`, `notification-service` | Inspection Management UI + API + files/DLQ | 2 exchanges, 6 files, 6 bindings, consommation réelle, DLQ vérifiée | ✅ |
| Infrastructure reproductible | `docker-compose.yml`, `docker/mysql-init.sql` | `docker compose up -d mysql rabbitmq` | MySQL 8.4 + RabbitMQ 4 (management) démarrés | ✅ |
| **Pas de Frontend** | — | Recherche `package.json`, `*.html`, `*.vue`, `*.tsx` | Aucun fichier frontend dans le dépôt | ✅ |

---

## 2. Architecture microservices

| Exigence | Fichier / service concerné | Méthode de vérification | Résultat | Statut |
|---|---|---|---|---|
| `config-service` (configuration centralisée) | `config-service/` (port 8888), `config-repo/*.yml` | Démo étape 1 : `GET /academic-service/default`, `GET /application/default` | `200`, port 8084 et datasource Academic servis, config commune (JWT, seuil, RabbitMQ, Jackson 2) présente | ✅ |
| `discovery-service` (Eureka) | `discovery-service/` (port 8761) | Démo étape 2 : `GET /eureka/apps` + capture `eureka-dashboard.png` | **9 applications UP** (8 services métier + passerelle) | ✅ |
| `gateway-service` avec routage dynamique via Eureka (`lb://`) | `gateway-service/`, `config-repo/gateway-service.yml` | Démo étape 3 + `terminal-01-gateway-routing.png` | 8 routes `lb://…` ; `GET http://localhost:8080/api/students` → 401 anonyme, 200 avec jeton, données de `student-service` | ✅ |
| Services métier : auth (8081), student (8082), professor (8083), academic (8084), attendance (8085), justification (8086), notification (8087), report (8088) | Modules `*-service/` | Démarrage + Eureka + appels Swagger/API réels | 8 services métier UP et testés (310 tests, 252 e2e, 226 démo) | ✅ |
| Communication synchrone réelle **OpenFeign** | 10 clients Feign (section 3) | Démo étape 12 (nom étudiant résolu, 404 propagé), étape 17 (présence passée `EXCUSED`) | Appels réels inter-services observés et vérifiés | ✅ |
| Communication asynchrone réelle **RabbitMQ** | `common-events`, `common-messaging`, `notification-service` | Démo étapes 13–15 + e2e + `mysql-notifications.txt` | Événement publié, consommé, notification persistée en base et consultable en REST | ✅ |
| **Une base par service**, pas de relation JPA inter-services | `config-repo/*.yml`, entités de chaque service | Revue des entités + tests d'intégration H2 + MySQL réel | Chaque service ne référence que ses propres entités ; les échanges passent par Feign/RabbitMQ | ✅ |
| Aucune donnée simulée / communication factice | Tout le dépôt | Recherche `TODO`, `FIXME`, `UnsupportedOperationException` ; tests sur services réels | Aucune occurrence dans le code principal ; toutes les preuves viennent de services démarrés | ✅ |
| `config-service` non enregistré dans Eureka (choix d'architecture) | `config-service/src/main/resources/application.yml` | `GET /eureka/apps` | 9 apps (sans `CONFIG-SERVICE`) ; les services importent `configserver:http://localhost:8888` | ✅ |

---

## 3. Communication synchrone — OpenFeign

| Exigence / client | Fichier | Utilisation réelle | Vérification | Statut |
|---|---|---|---|---|
| `student-service` → `academic-service` | `student-service/.../client/AcademicClient.java` | Vérification de l'existence du groupe à la création/déplacement d'un étudiant | Test `StudentControllerIT` + e2e | ✅ |
| `professor-service` → `academic-service` | `professor-service/.../client/AcademicClient.java` | Vérification département/matières | Tests `ProfessorService` / `ProfessorControllerIT` | ✅ |
| `academic-service` → `student-service` | `academic-service/.../client/StudentClient.java` | `GET /api/groups/{id}/students` (liste des étudiants d'un groupe) | `AcademicControllerIT` + e2e | ✅ |
| `academic-service` → `professor-service` | `academic-service/.../client/ProfessorClient.java` | Vérification du professeur lors de la création de séance | `SessionServiceTest` + démo étape 9 | ✅ |
| `attendance-service` → `academic-service` | `attendance-service/.../client/AcademicClient.java` | Séance (professeur, groupe, matière, horaire) pour la saisie et la propriété | Démo étapes 11–12 : 403 autre professeur, 400 hors groupe | ✅ |
| `attendance-service` → `student-service` | `attendance-service/.../client/StudentClient.java` | Existence de l'étudiant et appartenance au groupe | Démo étape 12 : 404 étudiant 999, 400 « Alice Dupont … hors groupe » | ✅ |
| `justification-service` → `attendance-service` | `justification-service/.../client/AttendanceClient.java` | Lecture de la présence (Feign `GET /attendance/{id}`) et passage en `EXCUSED` (`PUT /attendance/{id}/excuse`) | Démo étapes 16–17 : 403 propagé, présence 13 `EXCUSED` | ✅ |
| `report-service` → `attendance-service`, `student-service`, `academic-service` | `report-service/.../client/{AttendanceClient,StudentClient,AcademicClient}.java` | Agrégation des statistiques, identités, groupes et matières | Démo étape 19 : rapport global, étudiant 8, période persistée (id 1) | ✅ |
| Propagation du jeton JWT dans les appels Feign | `common-security/.../feign/FeignRequestInterceptor.java` | `Authorization: Bearer …` transmis au service aval | Démo étape 16 : 403 étudiant d'`attendance-service` remonté via `justification-service` | ✅ |
| Traduction des erreurs aval (404/403/400/409) | `common-security/.../feign/CampusflowFeignErrorDecoder.java` | Exception typée par code HTTP aval | Test `CampusflowFeignErrorDecoderTest` (5 tests) + démo étape 12 | ✅ |
| Timeouts Feign centralisés (5000 ms / 10000 ms) | `config-repo/application.yml` | Config servie par `config-service` | Démo étape 1 : `GET /application/default` | ✅ |

---

## 4. Communication asynchrone — RabbitMQ

| Exigence | Fichier / preuve | Méthode de vérification | Résultat | Statut |
|---|---|---|---|---|
| Producteur documenté et réel | `attendance-service/.../service/AttendanceService.java` (publication `attendance.created` après création d'une `ABSENT`), `justification-service/.../service/JustificationService.java` (`justification.decided`) | Démo étape 13 : `POST /api/attendance` `ABSENT` → compteur `ack` de la file +1 | Message publié et acquitté par le consommateur | ✅ |
| Consommateur documenté et réel | `notification-service/.../messaging/NotificationEventConsumer.java`, `.../service/NotificationEventService.java` | Démo étape 15 : `GET /api/notifications/my` et `GET /api/notifications` | Notifications `ABSENCE_RECORDED` (id 7) et `ABSENCE_THRESHOLD_EXCEEDED` (id 8) créées en base | ✅ |
| Exchange | `common-messaging/.../RabbitMqConfig.java`, `common-events/.../EventTopology.java` | API management `GET /exchanges/%2F/campusflow.events` et `campusflow.dlx` | `campusflow.events` (topic, durable) et `campusflow.dlx` (topic, durable) | ✅ |
| Files (3 principales + 3 DLQ) | `RabbitMqConfig.java`, capture `rabbitmq-queues.png` | Démo étape 14 : `GET /queues/%2F` | `notification.attendance.queue`, `notification.attendance-status.queue`, `notification.justification.queue` (chacune 1 consommateur) + 3 `.dlq` durables | ✅ |
| Routing keys et bindings | `EventTopology.java`, capture `rabbitmq-exchanges.png` | Démo étape 14 : `GET /bindings/%2F` | `attendance.created` → `notification.attendance.queue` ; `attendance.status.changed` → `notification.attendance-status.queue` ; `justification.decided` → `notification.justification.queue` ; 3 bindings DLX → DLQ | ✅ |
| Dépendances Maven | `common-messaging/pom.xml` (`spring-boot-starter-amqp`, `spring-rabbit-test` en test) | `mvn test` (`RabbitMqConfigTest`, `EventPublisherTest`, `NotificationMessagingIT`) | 8 + 4 + 6 tests verts | ✅ |
| Format des messages (JSON, enveloppe `eventId`, `occurredAt`, `type`, payload) | `common-events/.../{DomainEvent,AttendanceCreatedEvent,AttendanceStatusChangedEvent,JustificationDecidedEvent}.java` | Revue des classes + sérialisation `Jackson2JsonMessageConverter` testée (`RabbitMqConfigTest`) + événements réels traités | Contenu des notifications reproduit exactement les champs de l'événement (étudiant, séance, date) | ✅ |
| Publication fiable (après commit, confirmations, retours) | `common-messaging/.../EventPublisher.java`, `config-repo/application.yml` (`publisher-confirm-type: correlated`, `publisher-returns: true`, `template.mandatory: true`) | `EventPublisherTest` (4 tests : immédiat, après commit, rollback, panne broker) | Publication après commit uniquement ; aucune publication en cas de rollback | ✅ |
| Gestion des erreurs : retries puis DLQ (pas de requeue infini) | `config-repo/application.yml` (`retry.max-attempts: 3`, `default-requeue-rejected: false`), arguments `x-dead-letter-exchange` / `x-dead-letter-routing-key` | Démo étape 14 : publication d'un payload invalide sur `attendance.created`, attente de la DLQ, lecture du message | Message dans `notification.attendance.dlq` avec `x-death` : `reason: rejected`, `queue: notification.attendance.queue`, `routing-keys: [attendance.created]` ([`dlq-message.json`](preuves/dlq-message.json), capture `rabbitmq-queues-dlq.png`) | ✅ |
| Idempotence (pas de double traitement) | `notification-service/.../entity/Notification.java` (`event_id` unique), `NotificationEventService.java`, `NotificationRepository.java` | `NotificationEventServiceTest` (12 tests) + `NotificationMessagingIT` (6 tests, index unique H2) + e2e (republication du même événement → aucune nouvelle ligne) | Contrainte unique `event_id` ; clés `<uuid>:STUDENT` / `<uuid>:ADMIN` pour une même événement, UUID brut pour `justification.decided` | ✅ |
| Notification **créée en base** et consultable via REST | `campusflow_notification.notifications` | Démo étape 15 + `mysql-notifications.txt` + `swagger-06-notification-my.png` | 10 lignes en base (6 seed + 4 issues de RabbitMQ), consultées par `GET /api/notifications/my` (étudiant) et `GET /api/notifications` (admin) | ✅ |
| Notifications supplémentaires (décisions et changement de statut) | `NotificationEventConsumer.java` (3 listeners : `attendance.created`, `attendance.status.changed`, `justification.decided`) | Démo étape 17 : rejet → id 9 (`JUSTIFICATION_REJECTED`), approbation → id 10 (`JUSTIFICATION_APPROVED`) ; `NotificationEventServiceTest` / `NotificationMessagingIT` pour `attendance.status.changed` | Notifications persistées et visibles du destinataire | ✅ |

---

## 5. Sécurité — JWT custom

| Exigence | Fichier / service concerné | Méthode de vérification | Résultat | Statut |
|---|---|---|---|---|
| **JWT custom** (génération + validation maison) | `common-jwt/.../JwtService.java` (jjwt 0.13.0), `common-security/.../JwtAuthenticationFilter.java` | `JwtServiceTest` (8 tests) + `JwtAuthenticationFilterTest` (3 tests) + décodage réel du jeton (démo étape 5) | En-tête `{"alg":"HS512"}`, claims `sub`, `uid`, `role`, `iat`, `exp` (+ `sid`/`pid`), signature HMAC-SHA avec secret partagé de 72 octets | ✅ |
| `POST /api/auth/register` (inscription) | `auth-service/.../controller/AuthController.java`, `.../service/AuthService.java` | `AuthControllerIT` + e2e | Inscription publique autorisée pour STUDENT (et PROFESSOR), **refusée pour ADMIN** (403) | ✅ |
| `POST /api/auth/login` | `AuthController.java`, `AuthService.java` | Démo étape 5 (200 + jeton, 401 mauvais mot de passe) + `swagger-01-auth-login.png` | `200` avec `token`, `tokenType: Bearer`, `expiresIn: 86400000`, rôle, nom, `studentId`/`professorId` ; `401` sinon | ✅ |
| Mots de passe hachés **BCrypt** | `auth-service/.../config/SecurityConfig.java` (`BCryptPasswordEncoder`), `AuthService.java` (`passwordEncoder.encode` / `matches`), seeders | Revue du code + tests d'intégration auth (login correct/incorrect) | Hachage à l'écriture, vérification BCrypt à la connexion ; aucun mot de passe ni hash dans les réponses | ✅ |
| Rôles **ADMIN / PROFESSOR / STUDENT** | `auth-service/.../entity/Role.java`, `JwtService.java`, `SecurityConfig.java` de chaque service | Démo étape 20 (matrice complète) + `*ControllerIT` | 3 rôles portés par le jeton et les autorisations | ✅ |
| Autorisations par service (`@PreAuthorize` / règles HTTP) | `common-security/.../security/SecurityUtils.java`, `SecurityConfig.java` de chaque service, contrôleurs | Démo étape 20 : 31 vérifications 401/403/200 | Règles conformes à la matrice (section 5.5) | ✅ |
| **Propagation du jeton** (passerelle → services, services → services) | `gateway-service/.../security/JwtAuthenticationGatewayFilter.java`, `common-security/.../feign/FeignRequestInterceptor.java` | `JwtAuthenticationGatewayFilterTest` (7 tests) + démo étape 3 (passerelle) et étape 16 (Feign) | En-tête `Authorization` transmis ; contexte de sécurité propagé par Feign | ✅ |
| **Swagger Bearer** (`Authorize`) sur chaque service | `common-security/.../config/OpenApiConfig.java` (`bearerAuth`, HTTP bearer JWT) | `swagger-02-authorize.png` + exécutions Swagger réelles (captures 01, 03–09) | Bouton Authorize opérationnel sur 8081–8088, jeton collé sans préfixe `Bearer` | ✅ |
| Accès autorisé / refusé testés | Démo étape 20 + tests `*IT` + e2e | Tests réels avec 4 jetons (ADMIN, PROFESSOR 1, PROFESSOR 3, STUDENT 1, STUDENT 8) | 401 sans jeton/jeton invalide, 403 rôle insuffisant ou ressource d'autrui, 200 autorisé | ✅ |
| Mots de passe / secret non exposés dans les réponses | DTO `UserResponse`, `AuthResponse` ; captures | Revue des réponses JSON réelles | Aucun hash ni mot de passe dans les réponses | ✅ |
| `GET /api/auth/validate`, `GET /api/auth/me` | `AuthController.java` | Démo étape 5 | `{valid:true, userId, email, role}` ; profil de l'utilisateur courant | ✅ |
| Gestion des comptes (création/liste/mise à jour/suppression) réservée ADMIN | `AuthController.java`, `SecurityConfig.java` | `AuthControllerIT` + démo étape 4 et étape 20 (13 comptes, 403 pour les autres rôles) | CRUD comptes fonctionnel et protégé | ✅ |

### 5.5 Matrice d'accès vérifiée (démo étape 20 + e2e)

| Action | ADMIN | PROFESSOR | STUDENT |
|---|---|---|---|
| Enregistrer / modifier une présence | ❌ 403 | ✅ si professeur de la séance (sinon 403) | ❌ 403 |
| Lire toutes les présences | ✅ | ❌ 403 | ❌ 403 |
| Lire une présence | ✅ | ✅ si séance du professeur (sinon 403) | ✅ si sa propre présence (sinon 403) |
| Consulter les statistiques globales | ✅ | ✅ | ❌ 403 |
| Consulter l'emploi du temps | ✅ | ✅ | ✅ |
| Déposer un justificatif | ❌ 403 | ❌ 403 | ✅ pour sa propre absence (sinon 403) |
| Approuver / rejeter un justificatif | ✅ | ❌ 403 | ❌ 403 |
| Notifications | ✅ (toutes + filtre `studentId`) | ses notifications | ses notifications uniquement |
| Rapports | ✅ | ❌ 403 | ❌ 403 |
| Comptes utilisateurs | ✅ | ❌ 403 | ❌ 403 |

---

## 6. Fonctionnalités métier

| Exigence | Fichier / service concerné | Méthode de vérification | Résultat | Statut |
|---|---|---|---|---|
| Gestion des **étudiants** (CRUD, recherche, groupe, pagination non requise) | `student-service/` (`StudentController`, `StudentService`, `StudentRepository`) | `StudentControllerIT` (13) + démo étape 8 | Création 201, lecture, mise à jour, affectation de groupe, suppression ; recherche | ✅ |
| Gestion des **professeurs** (CRUD, matières, département) | `professor-service/` | `ProfessorControllerIT` (10) + démo étape 6 | Création/liaison compte, affectation matières | ✅ |
| **Départements, classes, groupes** | `academic-service/` (`DepartmentController`, `ClassController`, `GroupController`) | `AcademicControllerIT` (16) + démo étape 7 | CRUD, `GET /api/groups/{id}/students` via Feign | ✅ |
| **Matières** et affectation professeurs | `SubjectController.java` | `AcademicControllerIT` + démo étape 7 | `PUT /api/subjects/4/professors/3` → 200, `professorIds: [3]` | ✅ |
| **Séances** et détection de conflits (professeur, groupe, salle) | `SessionService.java` | `SessionServiceTest` (18) + démo étape 9 | Conflit → `409` avec message explicite | ✅ |
| **Emploi du temps** (par groupe, par professeur, plage de dates, groupé par jour) | `SessionController.java`, `SessionService.java`, `TimetableResponse.java` | `SessionServiceTest`, `AcademicControllerIT`, démo étape 10, `swagger-05-academic-timetable.png` | `GET /api/sessions/timetable?groupId=&professorId=&from=&to=` → jours, séances, total ; `from > to` → 400 ; groupe inconnu → 404 | ✅ |
| **Présences** : statuts `PRESENT`, `ABSENT`, `LATE`, `EXCUSED` | `attendance-service/.../entity/AttendanceStatus.java`, `AttendanceService.java` | `AttendanceControllerIT` (12) + tests unitaires (28) + démo étapes 11–13 | Statuts enregistrés et restitués | ✅ |
| Le **professeur n'enregistre que pour ses propres séances** | `AttendanceService.java` (`record`, `update`) + Feign `AcademicClient` | Démo étape 12 : professeur 1 sur séance 5 → 403 ; étape 20 : professeur 3 sur séance 1 → 403 | 403 `Professor X is not authorized to record attendance for session Y` | ✅ |
| L'**étudiant ne peut pas modifier son statut** | `AttendanceController.java` (`@PreAuthorize`), `AttendanceService.java` | Démo étape 20 : `PUT /api/attendance/13` jeton étudiant → 403 ; `swagger-08-student-put-forbidden.png` | 403 `Access denied: insufficient permissions for this resource` | ✅ |
| **Pas de doublon** (un enregistrement par étudiant et séance) | `Attendance.java` (contrainte unique), `AttendanceService.java` | Démo étape 12 : doublon → 409 ; `AttendanceControllerIT` | 409 `Attendance already recorded for student 7 and session 5` ; contrainte en base | ✅ |
| Étudiant appartenant au groupe de la séance (Feign) | `AttendanceService.java` | Démo étape 12 : étudiant 1 hors groupe → 400 | 400 `Student Alice Dupont (id 1) does not belong to the group of session 5` | ✅ |
| **Absences et retards** suivis + justification | `AttendanceService.java`, `justification-service/` | `JustificationServiceTest`/`JustificationControllerIT` (24 tests) + démo étapes 16–17 | Seules les absences `ABSENT`/`LATE` sont justifiables ; `EXCUSED` distingue le justifié du non justifié | ✅ |
| **Dépôt d'un justificatif** par l'étudiant (fichier PDF/PNG/JPEG ≤ 5 Mo) | `JustificationController.java`, `JustificationService.java` | Démo étape 16 (201, fichier 97 octets, téléchargement 200, historique) + tests | Un seul dossier `PENDING` par présence (409) ; autre étudiant → 403 | ✅ |
| **Validation / refus** par l'ADMIN, motif de refus obligatoire | `JustificationService.java` (`approve`, `reject`) | Démo étape 17 : rejet sans motif → 400, rejet motivé → 200, approbation → 200, rejeu → 409 | Dossier `REJECTED` ou `APPROVED`, `reviewedBy`, `reviewedAt`, historique horodaté | ✅ |
| Approbation → présence passée en **`EXCUSED`** (inter-services) | `JustificationService.java` + `AttendanceClient.excuse()` | Démo étape 17 : `GET /api/attendance/13` → `EXCUSED`, `justificationId: 3` | Mise à jour réelle côté `attendance-service` | ✅ |
| **Notifications** automatiques (asynchrones) | `notification-service/`, `common-messaging` | Démo étapes 15, 17, 18 + e2e | `ABSENCE_RECORDED`, `ABSENCE_THRESHOLD_EXCEEDED`, `JUSTIFICATION_APPROVED`, `JUSTIFICATION_REJECTED`, `INFO` | ✅ |
| **Taux d'absence automatique** (calculé, pas saisi) | `AttendanceService.java` (`computeStudentStats`) : `presenceRate=(PRESENT+LATE)/total`, `absenceRate=ABSENT/total`, `justifiedAbsenceRate=EXCUSED/total` | Tests unitaires stats (28) + démo étape 18–19 + `swagger-03-attendance-stats.png` | Avant justification : 100 % → après `EXCUSED` : 0 % d'absence injustifiée, `atRisk=false` | ✅ |
| Seuil d'absence centralisé (25 %) et étudiants à risque | `config-repo/application.yml` (`absence-threshold-percent: 25`), `AttendanceService.java` | Démo étape 1 (configuration servie) + étape 19 (`/stats/at-risk` : étudiants 2 et 5 uniquement) | `thresholdPercent: 25`, `atRisk: true` si `absenceRate > 25` | ✅ |
| **Statistiques** (globales, par jour, par groupe, par matière, par étudiant, à risque) | `AttendanceService.java`, `AttendanceController.java` | `AttendanceControllerIT` + démo étape 19 | 13 enregistrements, 6 présents, 1 retard, 4 absents, 2 excusés ; cohérent avec les données réelles | ✅ |
| **Rapports** (global, étudiant, groupe, matières, top absences, période, historique) | `report-service/.../ReportService.java`, `ReportController.java` | `ReportServiceTest`/`ReportControllerIT` (24 tests) + démo étape 19 | Rapport de période persisté (`report_history` id 1) et relisible via `/history/{id}` | ✅ |
| **Rôles de l'étudiant** : consulter ses présences, statistiques, emploi du temps, notifications ; ne voit pas celles des autres | `attendance-service`, `academic-service`, `notification-service` | Démo étape 20 (403 sur présence d'Alice, 200 sur la sienne), étape 18 | Isolation par `studentId` porté par le jeton | ✅ |
| Format d'erreur uniforme `ApiError` | `common-security/.../exception/{ApiError,GlobalExceptionHandler}.java` | Toutes les captures d'erreur réelles (400, 401, 403, 404, 409) | `timestamp`, `status`, `error`, `message`, `path`, `fieldErrors` si validation | ✅ |
| Codes HTTP conformes | `GlobalExceptionHandler.java`, contrôleurs | Tests `*IT` + démo + e2e | 200/201/400/401/403/404/409/503 | ✅ |

---

## 7. Qualité du code et architecture en couches

| Exigence | Fichier / service concerné | Méthode de vérification | Résultat | Statut |
|---|---|---|---|---|
| Architecture en couches : `entity`, `repository`, `service`, `controller`, `dto`, `mapper`, `exception`, `config` | 8 services métier + 4 modules communs | Inventaire des sources (202 fichiers Java principaux) | Couches présentes et séparées dans chaque service | ✅ |
| DTO et mappers (pas d'entités exposées) | `*/dto/*`, `*/mapper/*` | Revue des contrôleurs + tests MockMvc | Réponses via DTO ; mappers dédiés | ✅ |
| Validation des entrées (**Bean Validation**) | `*/dto/*Request.java` (`@NotBlank`, `@Email`, `@NotNull`, `@Positive`, `@FutureOrPresent`, etc.) + `@Valid` dans les contrôleurs | Tests de validation (400 + `fieldErrors`) + démo étape 17 (motif obligatoire) | 400 avec `fieldErrors` détaillés | ✅ |
| Gestion globale des exceptions | `common-security/.../exception/GlobalExceptionHandler.java` | Tests d'intégration + démo (400, 403, 404, 409) | Format `ApiError` homogène | ✅ |
| Pagination | — | Recherche `Pageable` / `Page<` | Non implémentée : jugée non nécessaire pour les volumes du projet (listes filtrées, tris, agrégats) ; exigence « pagination si nécessaire » | ⚠️ |
| Commentaires utiles sur les choix non évidents | `EventPublisher`, `RabbitMqConfig`, `AttendanceService` (publication), `config-repo/application.yml` | Lecture ciblée | Commentaires expliquant les raisons (publication après commit, retry/DLQ, seuil) | ✅ |
| Aucune méthode vide, aucun TODO, aucune simulation | Tous les modules | Recherche `TODO|FIXME|UnsupportedOperationException` + revue | Aucune occurrence ; toutes les fonctionnalités passent par de vrais appels | ✅ |
| Seed reproductible (uniquement si tables vides) | `*/config/*DataSeeder.java` | Redémarrage sur base vide + `demo-run.txt` | 9 comptes, référentiel, 11 présences, 2 justificatifs, 6 notifications créés | ✅ |
| Séparation `application.yml` local / `config-repo` central | `config-service/src/main/resources/config-repo/` | `GET /application/default` (démo étape 1) | Port, datasource et paramètres pilotés par le Config Server | ✅ |

---

## 8. Tests et vérifications réelles

| Exigence | Fichier / preuve | Méthode de vérification | Résultat | Statut |
|---|---|---|---|---|
| Tests **JUnit 5 / Mockito** (unitaires) | 18 classes `*Test.java` | `mvn -B test` | Inclus dans les 310 tests, 0 échec | ✅ |
| Tests d'intégration (**MockMvc**, H2, Feign mocké) | 9 classes `*IT.java` | `mvn -B test` | Inclus dans les 310 tests, 0 échec | ✅ |
| Total tests Maven | [`docs/preuves/mvn-test.txt`](preuves/mvn-test.txt) | `mvn -B test` | **310 tests, 0 échec, 0 erreur** — `BUILD SUCCESS` : common-jwt 8, common-messaging 8, common-security 11, gateway 7, auth 44, student 33, professor 24, academic 46, attendance 40, justification 24, notification 41, report 24 | ✅ |
| Tests d'intégration du consommateur d'événements | `notification-service/.../NotificationMessagingIT.java` | `mvn test` : bean consommateur Spring réel appelé avec les événements, persistance en base H2, sans broker | 6 tests verts (création en base, idempotence par rejeu, contrainte unique). La consommation via **RabbitMQ réel** est vérifiée par les suites e2e et démo sur services démarrés | ✅ |
| Suite de bout en bout complète (services réels + MySQL + RabbitMQ + passerelle) | `scripts/e2e/cf-e2e.mjs`, [`docs/preuves/e2e-run.txt`](preuves/e2e-run.txt) | `node scripts/e2e/cf-e2e.mjs` sur base fraîche | **252 contrôles réussis, 0 échec** | ✅ |
| Scénario de démonstration 20 étapes (services réels, équivalent Swagger) | `scripts/e2e/cf-demo.mjs`, [`docs/preuves/demo-run.txt`](preuves/demo-run.txt) | `node scripts/e2e/cf-demo.mjs` sur base fraîche | **226 vérifications réussies, 0 échec** | ✅ |
| Idempotence RabbitMQ vérifiée en réel | `cf-e2e.mjs` (republication du même événement) | Exécution e2e | Aucune notification dupliquée (contrainte unique `event_id`) | ✅ |
| DLQ vérifiée en réel | `cf-demo.mjs` étape 14 + [`dlq-message.json`](preuves/dlq-message.json) | Publication d'un message invalide | Message mort avec `x-death` (raison `rejected`, file et routing-key d'origine) | ✅ |
| Vérification inter-services réelle (pas seulement unitaire) | Démo étapes 11, 12, 16, 17, 19 | Appels réels via Feign entre services démarrés | Chaque appel Feign a un effet observable (groupe validé, présence `EXCUSED`, rapport agrégé) | ✅ |
| Captures Swagger UI réelles | `docs/screenshots/swagger-0*.png` (9 fichiers) | Exécution des opérations dans Swagger UI (Chrome headless piloté) sur services réels | 200/403 conformes aux attentes | ✅ |
| Captures infrastructure réelles | `eureka-dashboard.png`, `rabbitmq-*.png` | Pages réelles Eureka et RabbitMQ Management | 9 apps UP ; 6 files ; DLQ avec 1 message | ✅ |
| Captures terminal réelles | `terminal-0*.png` (+ `docs/preuves/*.txt`) | Sorties réelles de commandes/scripts | 310 tests, 252 e2e, 226 démo, notifications MySQL, routage | ✅ |

---

## 9. Documentation, rapport académique et livrables

| Exigence | Fichier / emplacement | Méthode de vérification | Résultat | Statut |
|---|---|---|---|---|
| **README GitHub détaillé** (architecture, démarrage, sécurité, RabbitMQ, API, tests, dépannage) | `README.md` | Relecture | Sections 1 à 12, commandes et tableaux de test à jour | ✅ |
| **Swagger UI sur chaque service métier** + Authorize Bearer | 8081–8088 (`/swagger-ui.html`), `OpenApiConfig.java` | Ouverture réelle + captures | Swagger opérationnel sur les 8 services ; `config`/`discovery`/`gateway` sont des services d'infrastructure sans Swagger | ✅ |
| **Scénario de démonstration 20 étapes** avec URL Swagger, méthode, endpoint, JSON, résultat attendu, code HTTP | [`docs/SCENARIO_DEMO.md`](SCENARIO_DEMO.md) | Relecture + comparaison aux captures réelles | 20 étapes détaillées avec extraits JSON réels | ✅ |
| Diagramme d'architecture | `docs/diagrams/architecture.svg`, rapport PDF § 2.1 (figure 2.1) | Relecture du PDF (pagination A4, contrôle visuel) | Inclus dans le rapport (page 3) | ✅ |
| Diagramme UML de classes (≥ 3 entités métier) + explication | `docs/diagrams/uml-domain.svg`, `docs/diagrams/uml-operations.svg`, rapport PDF § 2.4 (figures 2.4 et 2.5) | Relecture du PDF | 13 entités représentées : `User` (auth), `Student`, `Professor`, `Department`/`SchoolClass`/`Group`/`Subject`/`CourseSession`, `Attendance`, `Justification`/`JustificationHistory`, `Notification`, `ReportRecord` ; associations JPA et références logiques distinguées, explication en § 2.4 | ✅ |
| **Rapport académique PDF en français** (page de garde avec Nom/Prénom, Groupe, Établissement, Année 2026/2027, Encadrant ; sommaire ; table des figures ; liste des tableaux ; chapitres 1–5 ; conclusion ; bibliographie) | `docs/RAPPORT_CAMPUSFLOW.pdf` (sources : `docs/report/rapport.html`, `docs/report/parts/01-front.js` … `07-conclusion.js`) | Relecture du PDF généré (42 pages : 1 couverture, 4 pages liminaires i–iv, 37 pages de corps) | 22 figures, 16 tableaux, sommaire et listes des figures/tableaux paginés ; champs Nom/Prénom/Groupe/Établissement/Encadrant laissés vierges (à compléter par l'étudiant), Année universitaire 2026/2027 renseignée | ✅ |
| Captures Swagger réelles dans le rapport (pas de captures inventées) | `docs/screenshots/` | Correspondance capture ↔ figure du rapport | 18 captures réelles issues des services démarrés (9 Swagger UI, 3 RabbitMQ, 1 Eureka, 5 terminal) | ✅ |
| Résultats réels des tests dans le rapport | `docs/preuves/*` | Comparaison rapport ↔ journaux | 310 tests, 252 e2e, 226 démo | ✅ |
| **Dépôt GitHub public** | Dépôt git local (branche `main`, commit initial) | `git remote -v` / page GitHub | Dépôt local initialisé et prêt à être poussé (sans jeton complet ni secret dans `docs/preuves/`) ; la publication nécessite le compte et les identifiants GitHub de l'étudiant (`gh` n'est pas installé sur la machine) | ⏳ |
| Fichier texte de livraison avec lien GitHub public + chemin du PDF | `DELIVRANCE_CAMPUSFLOW.txt` (dans `Bureau/`, hors dépôt) | Relecture | Fichier créé : chemin du PDF, modalités de remise et repères de vérification renseignés ; lien GitHub à compléter après publication | ⏳ |
| Ne pas uploader directement le code source sur Classroom | — | Consigne respectée | Livraison via lien GitHub + PDF uniquement | ✅ |

---

## 10. Contraintes de la mission — respect

| Contrainte | Vérification | Statut |
|---|---|---|
| Ne pas laisser de méthodes vides, de TODO, de fausses communications ou de données codées en dur pour simuler | Recherche `TODO`/`FIXME`/`UnsupportedOperationException` : 0 ; tous les flux passent par Feign/RabbitMQ/MySQL réels ; aucun mock dans le code de production | ✅ |
| Ne pas déclarer un service terminé simplement parce que son code compile | Chaque service est couvert par des tests Maven verts **et** par les suites e2e/démo sur services démarrés | ✅ |
| Ne jamais inventer des captures, des résultats de tests ou des fonctionnalités | Captures et journaux produits par exécution réelle ; aucune donnée de test fabriquée | ✅ |
| Ne pas développer de Frontend | Aucun fichier frontend | ✅ |
| Le PDF du professeur est le document de référence obligatoire | Le PDF de recommandations n'a pas été transmis dans la pièce jointe ; le cahier des charges et la liste de recommandations fournis dans la mission ont servi de référentiel. Un contrôle de conformité ligne à ligne pourra être refait si le PDF est fourni. | ⚠️ |
| Si des concepts obligatoires du module ne figurent pas dans les documents fournis, demander les supports de cours au lieu de supposer | Aucun concept obligatoire non couvert n'a nécessité d'invention ; les choix techniques (Spring Boot 4.2.0 / Spring Cloud 2026.0.0, RabbitMQ via Docker, dépôt local avant GitHub) ont été explicitement validés par l'étudiant | ✅ |
| Ne pas uploader le code source directement sur Classroom | Livraison prévue via dépôt GitHub public + rapport PDF | ✅ |

---

## 11. Points d'attention et écarts documentés

1. **Pagination** non implémentée (l'exigence indiquait « pagination si nécessaire ») : les volumes du projet (quelques dizaines d'enregistrements) ne la justifient pas ; des filtres et tris sont disponibles sur les listes.
2. **Swagger UI** : disponible sur les 8 services métier (8081–8088). Les trois services d'infrastructure (`config-service` 8888, `discovery-service` 8761, `gateway-service` 8080) exposent respectivement leur API REST, leur tableau de bord Eureka et leurs routes, sans Swagger UI.
3. **PDF de recommandations du professeur** non joint à la mission : la conformité a été vérifiée par rapport au cahier des charges et aux recommandations listées dans la mission elle-même.
4. **Publication GitHub** : le dépôt git local est initialisé (branche `main`, commit initial du 29/12/2026 ; `.gitignore` exclut `target/`, journaux, IDE, `node_modules/` ; `docs/preuves/demo-captures.json` est rédigé — jeton tronqué, secret JWT et mots de passe remplacés par `<masque>`). La création du dépôt public et le `git push` nécessitent le compte GitHub de l'étudiant (`gh` n'est pas installé sur la machine).
5. **Environnement d'exécution** : les preuves ont été produites sur Windows avec un MySQL 8.4 portable sur le port **3307** (surcharge `--spring.datasource.url=...` au démarrage des services, le port 3306 étant occupé par un MySQL XAMPP local laissé intact) et un RabbitMQ 4 dans Docker. Le `docker-compose.yml` fournit l'infrastructure équivalente sur le port 3306 pour toute autre machine.
