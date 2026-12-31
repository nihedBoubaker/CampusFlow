# CampusFlow — Scénario de démonstration en 20 étapes (Swagger UI)

Ce document décrit le scénario de démonstration complet de la plateforme **CampusFlow**, étape par étape, tel qu'il peut être rejoué depuis les interfaces **Swagger UI** des services. Chaque étape précise :

- le service et l'URL Swagger à ouvrir ;
- la méthode HTTP, l'endpoint et le rôle du jeton à utiliser ;
- le corps de requête JSON (ou `multipart/form-data`) à saisir ;
- le résultat attendu (code HTTP + champs clés) ;
- le **résultat réellement observé**, extrait des captures produites par [`scripts/e2e/cf-demo.mjs`](../scripts/e2e/cf-demo.mjs) lors de la dernière exécution sur une base fraîche (`226` vérifications réussies, `0` échec).

> **Preuves associées**
> - Journal complet de l'exécution : [`docs/preuves/demo-run.txt`](preuves/demo-run.txt)
> - Captures JSON requête/réponse : [`docs/preuves/demo-captures.json`](preuves/demo-captures.json) (jetons tronqués)
> - Captures d'écran réelles : [`docs/screenshots/`](screenshots/) (Swagger UI, Eureka, RabbitMQ, terminal, MySQL)
> - Suite de tests de bout en bout complémentaire (252 contrôles) : [`scripts/e2e/cf-e2e.mjs`](../scripts/e2e/cf-e2e.mjs) et [`docs/preuves/e2e-run.txt`](preuves/e2e-run.txt)

---

## 0. Prérequis et mode opératoire

### 0.1 Services et URLs Swagger

L'infrastructure (MySQL 8.4 sur le port 3306 et RabbitMQ 4 avec l'interface de management sur le port 15672) et les 11 services doivent être démarrés, dans l'ordre : `config-service`, `discovery-service`, les 8 services métier, puis `gateway-service` (voir le README, section 7).

| Service | Port | Swagger UI | Rôle dans le scénario |
|---|---|---|---|
| `config-service` | 8888 | — (API REST `/academic-service/default`, `/application/default`) | Étape 1 |
| `discovery-service` | 8761 | — (tableau de bord http://localhost:8761, API `/eureka/apps`) | Étape 2 |
| `gateway-service` | 8080 | — (passerelle : `http://localhost:8080/api/...`) | Étape 3 |
| `auth-service` | 8081 | http://localhost:8081/swagger-ui.html | Étapes 4, 5, 6, 8 |
| `student-service` | 8082 | http://localhost:8082/swagger-ui.html | Étape 8 |
| `professor-service` | 8083 | http://localhost:8083/swagger-ui.html | Étape 6 |
| `academic-service` | 8084 | http://localhost:8084/swagger-ui.html | Étapes 7, 9, 10 |
| `attendance-service` | 8085 | http://localhost:8085/swagger-ui.html | Étapes 11, 12, 13, 18, 19, 20 |
| `justification-service` | 8086 | http://localhost:8086/swagger-ui.html | Étapes 16, 17 |
| `notification-service` | 8087 | http://localhost:8087/swagger-ui.html | Étapes 15, 17, 18 |
| `report-service` | 8088 | http://localhost:8088/swagger-ui.html | Étape 19 |

Le RabbitMQ Management UI (http://localhost:15672, compte `campusflow` / `campusflow`) est utilisé à l'étape 14 pour observer les exchanges, files et messages morts.

### 0.2 Comptes de démonstration

Le scénario part d'une base **fraîchement réinitialisée** (données du seed uniquement). Il crée ensuite ses propres données pour être entièrement reproductible.

Comptes du seed utilisés :

| Email | Mot de passe | Rôle | Utilisé à l'étape |
|---|---|---|---|
| `admin@campusflow.com` | `Admin@123` | ADMIN | 3, 4, 5, 6, 7, 8, 9, 12 (lecture), 15, 16, 17, 19, 20 |
| `sophie.martin@campusflow.com` | `Prof@123` | PROFESSOR (professorId 1) | 12 (professeur d'une autre séance) |
| `alice.dupont@campusflow.com` | `Student@123` | STUDENT (studentId 1) | 16 (autre étudiante) |
| `lea.bernard@campusflow.com` | `Student@123` | STUDENT (studentId 5) | 17 (destinataire de la notification de rejet) |

Comptes créés pendant le scénario :

| Étape | Email | Mot de passe | Rôle | Identifiants |
|---|---|---|---|---|
| 4 | `demo.admin@campusflow.com` | `Admin@123` | ADMIN | userId 10 |
| 6 | `claire.moreau@campusflow.com` | `Prof@123` | PROFESSOR | userId 11, professorId 3 |
| 8 | `ines.laurent@campusflow.com` | `Student@123` | STUDENT | userId 12, studentId 7 |
| 8 | `lucas.fontaine@campusflow.com` | `Student@123` | STUDENT | userId 13, studentId 8 |

### 0.3 Réinitialiser l'état avant de rejouer

1. Arrêter les services.
2. Supprimer les 8 bases `campusflow_*` (`DROP DATABASE`).
3. Purger les 6 files RabbitMQ (3 files principales + 3 DLQ) si nécessaire.
4. Redémarrer les services : les seeders recréent les données (uniquement si les tables sont vides).

Les identifiants générés (séances, présences, justificatifs, notifications) utilisés dans ce scénario sont ceux d'une base fraîche et d'un déroulement dans l'ordre.

### 0.4 S'authentifier dans Swagger UI (bouton Authorize)

1. Ouvrir par exemple http://localhost:8081/swagger-ui.html.
2. Exécuter `POST /api/auth/login` avec le corps `{"email": "admin@campusflow.com", "password": "Admin@123"}` (aucun jeton requis).
3. Copier la valeur du champ `token` de la réponse (sans le préfixe `Bearer`).
4. Cliquer sur **Authorize**, coller le jeton seul, valider.
5. Chaque Swagger UI (ports 8081 à 8088) partage la même clé de signature : le même jeton est accepté partout. Un jeton obtenu depuis n'importe lequel de ces Swagger UI fonctionne sur les autres.

Les mêmes appels peuvent être envoyés à la passerelle `http://localhost:8080/api/...` avec l'en-tête `Authorization: Bearer <token>`.

### 0.5 Exécution automatisée équivalente

Le script [`scripts/e2e/cf-demo.mjs`](../scripts/e2e/cf-demo.mjs) exécute exactement les appels décrits ci-dessous (sans navigateur) et vérifie les réponses :

```bash
DEMO_OUT=docs/preuves/demo-captures.json node scripts/e2e/cf-demo.mjs
```

Résultat de référence de la dernière exécution : **226 vérifications réussies, 0 échec** (voir `docs/preuves/demo-run.txt`).

### 0.6 Vue d'ensemble

| # | Étape | Service | Méthode | Endpoint | Code(s) attendu(s) |
|---|---|---|---|---|---|
| 1 | Configuration centralisée | config-service | GET | `/academic-service/default`, `/application/default` | 200 |
| 2 | Enregistrement Eureka | discovery-service | GET | `/eureka/apps` | 200 |
| 3 | Routage dynamique `lb://` | gateway | POST/GET | `/api/auth/login`, `/api/students`, `/api/sessions/timetable` | 200, 401, 200, 200 |
| 4 | Création d'un admin et règle d'inscription | auth | POST | `/api/auth/users`, `/api/auth/register` | 201, 403 |
| 5 | Authentification JWT et Authorize | auth | POST/GET | `/api/auth/login`, `/validate`, `/me` | 200, 200, 200, 401 |
| 6 | Profil et compte professeur | professor + auth | POST | `/api/professors`, `/api/auth/users` | 201, 201 |
| 7 | Matière, affectation, groupe | academic | POST/PUT | `/api/subjects`, `/api/subjects/4/professors/3`, `/api/groups` | 201, 200, 201 |
| 8 | Étudiants, comptes et connexions | student + auth | POST | `/api/students`, `/api/auth/users`, `/api/auth/login` | 201, 201, 200 |
| 9 | Séance et détection de conflit | academic | POST | `/api/sessions` | 201, 409 |
| 10 | Emploi du temps | academic | GET | `/api/sessions/timetable` | 200 |
| 11 | Présence `PRESENT` (Feign) | attendance | POST | `/api/attendance` | 201 |
| 12 | Règles métier et Feign | attendance | POST | `/api/attendance` | 403, 400, 404, 409 |
| 13 | Absence `ABSENT` et publication RabbitMQ | attendance | POST | `/api/attendance` | 201 + ack |
| 14 | Topologie RabbitMQ et DLQ | RabbitMQ | GET/POST | API management 15672 | 200 |
| 15 | Notifications réelles (asynchrones) | notification | GET | `/api/notifications/my`, `/api/notifications` | 200 |
| 16 | Dépôt d'un justificatif | justification | POST/GET | `/api/justifications`, `/api/justifications/3`, `/history` | 201, 409, 403, 200 |
| 17 | Rejet motivé et approbation | justification + attendance | PUT/GET | `/reject`, `/approve`, `/api/attendance/13` | 400, 200, 409, 200, 200 |
| 18 | Suivi étudiant et notifications lues | attendance + notification | GET/PUT | `/api/attendance/student/8/stats`, `/api/notifications/7/read` | 200 |
| 19 | Statistiques et rapports | attendance + report | GET | `/api/attendance/stats/*`, `/api/reports/*` | 200 |
| 20 | Matrice d'accès par rôle | attendance, auth, student, report | GET/POST/PUT | divers | 401, 403, 200 |

---

## 1. Étape 1 — Configuration centralisée (config-service)

- **Swagger** : pas de Swagger UI sur `config-service` (service d'infrastructure). Requêtes exécutées directement dans le navigateur ou avec `curl`.
- **Méthode / endpoint** : `GET http://localhost:8888/academic-service/default`
- **Rôle** : aucun (service d'infrastructure).

**Résultat attendu** : `200 OK`, configuration propre à `academic-service` (port 8084, base `campusflow_academic`, JPA) et configuration commune `application.yml`.

**Résultat observé** :

```json
{
  "name": "academic-service",
  "profiles": ["default"],
  "propertySources": [
    {
      "name": "classpath:/config-repo/academic-service.yml",
      "source": {
        "server.port": 8084,
        "spring.datasource.url": "jdbc:mysql://localhost:3306/campusflow_academic?createDatabaseIfNotExist=true&useSSL=false&allowPublicKeyRetrieval=true&serverTimezone=UTC",
        "spring.datasource.username": "campusflow",
        "spring.datasource.driver-class-name": "com.mysql.cj.jdbc.Driver",
        "spring.jpa.hibernate.ddl-auto": "update",
        "spring.jpa.open-in-view": false
      }
    },
    {
      "name": "classpath:/config-repo/application.yml",
      "source": { "...": "configuration commune (Jackson 2, Feign, Eureka, RabbitMQ, JWT, seuil)" }
    }
  ]
}
```

- **Méthode / endpoint** : `GET http://localhost:8888/application/default`
- **Résultat attendu** : `200 OK`, configuration commune servie à tous les services.

**Résultat observé (extrait)** :

```json
{
  "name": "application",
  "profiles": ["default"],
  "propertySources": [
    {
      "name": "classpath:/config-repo/application.yml",
      "source": {
        "spring.http.converters.preferred-json-mapper": "jackson2",
        "spring.cloud.openfeign.client.config.default.connect-timeout": 5000,
        "spring.cloud.openfeign.client.config.default.read-timeout": 10000,
        "spring.rabbitmq.publisher-confirm-type": "correlated",
        "spring.rabbitmq.publisher-returns": true,
        "spring.rabbitmq.template.mandatory": true,
        "spring.rabbitmq.listener.simple.default-requeue-rejected": false,
        "spring.rabbitmq.listener.simple.retry.enabled": true,
        "spring.rabbitmq.listener.simple.retry.max-attempts": 3,
        "eureka.client.service-url.defaultZone": "http://localhost:8761/eureka/",
        "campusflow.security.jwt.expiration-ms": 86400000,
        "campusflow.attendance.absence-threshold-percent": 25
      }
    }
  ]
}
```

> La clé de signature JWT (`campusflow.security.jwt.secret`) et le seuil d'absence (`campusflow.attendance.absence-threshold-percent`) sont définis à un seul endroit dans `config-repo/application.yml`.

---

## 2. Étape 2 — Enregistrement des services (discovery-service / Eureka)

- **Swagger** : pas de Swagger UI sur `discovery-service`. Tableau de bord : http://localhost:8761 (capture réelle : [`docs/screenshots/eureka-dashboard.png`](screenshots/eureka-dashboard.png)).
- **Méthode / endpoint** : `GET http://localhost:8761/eureka/apps` avec l'en-tête `Accept: application/json`
- **Rôle** : aucun.

**Résultat attendu** : `200 OK`, **9 applications** `UP` (les 8 services métier + la passerelle ; `config-service` n'est pas enregistré dans Eureka).

**Résultat observé (extrait)** :

```json
{
  "applications": [
    { "name": "GATEWAY-SERVICE",     "status": "UP", "port": 8080, "instanceId": "localhost:gateway-service:8080" },
    { "name": "AUTH-SERVICE",        "status": "UP", "port": 8081, "instanceId": "localhost:auth-service:8081" },
    { "name": "STUDENT-SERVICE",     "status": "UP", "port": 8082, "instanceId": "localhost:student-service:8082" },
    { "name": "PROFESSOR-SERVICE",   "status": "UP", "port": 8083, "instanceId": "localhost:professor-service:8083" },
    { "name": "ACADEMIC-SERVICE",    "status": "UP", "port": 8084, "instanceId": "localhost:academic-service:8084" },
    { "name": "ATTENDANCE-SERVICE",  "status": "UP", "port": 8085, "instanceId": "localhost:attendance-service:8085" },
    { "name": "JUSTIFICATION-SERVICE","status": "UP", "port": 8086, "instanceId": "localhost:justification-service:8086" },
    { "name": "NOTIFICATION-SERVICE", "status": "UP", "port": 8087, "instanceId": "localhost:notification-service:8087" },
    { "name": "REPORT-SERVICE",      "status": "UP", "port": 8088, "instanceId": "localhost:report-service:8088" }
  ]
}
```

---

## 3. Étape 3 — Passerelle : routage dynamique via Eureka (`lb://`)

La passerelle n'a pas de Swagger UI : les appels passent par `http://localhost:8080/api/...`. Capture réelle des commandes `curl` : [`docs/screenshots/terminal-01-gateway-routing.png`](screenshots/terminal-01-gateway-routing.png) (transcription : [`docs/preuves/gateway-routing.txt`](preuves/gateway-routing.txt)).

### 3.1 Sans jeton → 401

- **Méthode / endpoint** : `GET http://localhost:8080/api/students`
- **Résultat attendu** : `401 Unauthorized` renvoyé par le filtre JWT global de la passerelle.

```json
{
  "timestamp": "2026-12-26T18:03:33.133484800Z",
  "status": 401,
  "error": "Unauthorized",
  "message": "Missing or invalid Authorization header: a Bearer JWT token is required",
  "path": "/api/students"
}
```

### 3.2 Jeton ADMIN via la passerelle

- **Méthode / endpoint** : `POST http://localhost:8080/api/auth/login` → `200 OK` (route `lb://auth-service`)
- **Méthode / endpoint** : `GET http://localhost:8080/api/students` avec `Authorization: Bearer <token admin>` → `200 OK` (route `lb://student-service`)

**Résultat observé (extrait)** : 6 étudiants du seed renvoyés, premier élément :

```json
{
  "id": 1,
  "studentNumber": "ETU001",
  "firstName": "Alice",
  "lastName": "Dupont",
  "email": "alice.dupont@campusflow.com",
  "groupId": 1
}
```

### 3.3 Emploi du temps via la passerelle

- **Méthode / endpoint** : `GET http://localhost:8080/api/sessions/timetable?groupId=1&from=2026-12-14&to=2026-12-18` avec le jeton ADMIN → `200 OK` (route `lb://academic-service`).

**Résultat observé (extrait)** : groupe `L2-INFO-A`, 3 séances réparties sur 3 jours (`MONDAY` 14/12, `WEDNESDAY` 16/12, `FRIDAY` 18/12).

```json
{
  "groupId": 1,
  "groupName": "L2-INFO-A",
  "from": "2026-12-14",
  "to": "2026-12-18",
  "totalSessions": 3,
  "days": [
    { "date": "2026-12-14", "dayOfWeek": "MONDAY",
      "sessions": [ { "id": 1, "title": "Seance 1 - Spring Boot Fundamentals", "subjectCode": "SPRING", "room": "A101", "startTime": "08:00:00", "endTime": "10:00:00" } ] },
    { "date": "2026-12-16", "dayOfWeek": "WEDNESDAY",
      "sessions": [ { "id": 2, "title": "Seance 2 - Spring Data JPA", "subjectCode": "SPRING", "room": "A101", "startTime": "08:00:00", "endTime": "10:00:00" } ] },
    { "date": "2026-12-18", "dayOfWeek": "FRIDAY",
      "sessions": [ { "id": 4, "title": "Seance 1 - Reseaux et Securite", "subjectCode": "RES", "room": "C303", "startTime": "14:00:00", "endTime": "16:00:00" } ] }
  ]
}
```

---

## 4. Étape 4 — Comptes : création d'un administrateur et règle d'inscription

- **Swagger** : http://localhost:8081/swagger-ui.html
- **Jeton** : ADMIN (`admin@campusflow.com`).

### 4.1 Création d'un compte ADMIN

- **Méthode / endpoint** : `POST /api/auth/users`
- **Corps** :

```json
{
  "email": "demo.admin@campusflow.com",
  "password": "Admin@123",
  "firstName": "Demo",
  "lastName": "Admin",
  "role": "ADMIN"
}
```

- **Résultat attendu** : `201 Created`, compte créé (id 10), aucun mot de passe renvoyé.

**Résultat observé (extrait)** :

```json
{
  "id": 10,
  "email": "demo.admin@campusflow.com",
  "firstName": "Demo",
  "lastName": "Admin",
  "role": "ADMIN",
  "enabled": true,
  "createdAt": "2026-12-26T18:03:34.453685700Z"
}
```

### 4.2 L'inscription publique ne peut pas créer d'ADMIN

- **Méthode / endpoint** : `POST /api/auth/register` (sans jeton)
- **Corps** :

```json
{
  "email": "intrus@campusflow.com",
  "password": "Student@123",
  "firstName": "Intrus",
  "lastName": "Test",
  "role": "ADMIN"
}
```

- **Résultat attendu** : `403 Forbidden`.

**Résultat observé** :

```json
{
  "status": 403,
  "error": "Forbidden",
  "message": "Public registration cannot create ADMIN accounts",
  "path": "/api/auth/register"
}
```

---

## 5. Étape 5 — Sécurité : authentification, JWT et Authorize Swagger

- **Swagger** : http://localhost:8081/swagger-ui.html
- **Captures réelles** : [`swagger-01-auth-login.png`](screenshots/swagger-01-auth-login.png) (`POST /api/auth/login` exécuté dans Swagger UI), [`swagger-02-authorize.png`](screenshots/swagger-02-authorize.png) (boîte Authorize avec le jeton Bearer validé).

### 5.1 Connexion

- **Méthode / endpoint** : `POST /api/auth/login`
- **Corps** :

```json
{
  "email": "admin@campusflow.com",
  "password": "Admin@123"
}
```

- **Résultat attendu** : `200 OK`, jeton JWT `Bearer` valable 24 h (`expiresIn` 86400000 ms), rôle `ADMIN`, `userId` 1.

**Résultat observé** :

```json
{
  "token": "eyJhbGciOiJIUzI1NiJ9.<payload>.<signature>",
  "tokenType": "Bearer",
  "expiresIn": 86400000,
  "userId": 1,
  "email": "admin@campusflow.com",
  "role": "ADMIN",
  "firstName": "Admin",
  "lastName": "CampusFlow"
}
```

Le jeton est signé en **HS512** (en-tête décodé `{"alg":"HS512"}`) et porte les claims `sub` (email), `uid`, `role`, `iat`, `exp`. Les jetons STUDENT/PROFESSOR portent en plus `sid` (studentId) ou `pid` (professorId).

### 5.2 Validation du jeton

- **Méthode / endpoint** : `GET /api/auth/validate?token=<token>` (sans en-tête `Authorization`)
- **Résultat attendu** : `200 OK`.

**Résultat observé** :

```json
{
  "valid": true,
  "userId": 1,
  "email": "admin@campusflow.com",
  "role": "ADMIN"
}
```

### 5.3 Profil courant

- **Méthode / endpoint** : `GET /api/auth/me` avec `Authorization: Bearer <token admin>`
- **Résultat attendu** : `200 OK`.

**Résultat observé (extrait)** :

```json
{
  "id": 1,
  "email": "admin@campusflow.com",
  "firstName": "Admin",
  "lastName": "CampusFlow",
  "role": "ADMIN",
  "enabled": true,
  "createdAt": "2026-12-26T17:59:10.450479Z",
  "updatedAt": "2026-12-26T17:59:10.450479Z"
}
```

### 5.4 Mauvais mot de passe

- **Méthode / endpoint** : `POST /api/auth/login` avec `{"email":"admin@campusflow.com","password":"MauvaisMotDePasse!"}`
- **Résultat attendu** : `401 Unauthorized`.

**Résultat observé** :

```json
{
  "status": 401,
  "error": "Unauthorized",
  "message": "Invalid email or password",
  "path": "/api/auth/login"
}
```

---

## 6. Étape 6 — Professeur : profil et compte

### 6.1 Profil professeur

- **Swagger** : http://localhost:8083/swagger-ui.html
- **Méthode / endpoint** : `POST /api/professors` (jeton ADMIN)
- **Corps** :

```json
{
  "employeeNumber": "MOR001",
  "firstName": "Claire",
  "lastName": "Moreau",
  "email": "claire.moreau@campusflow.com",
  "phone": "+33 6 12 34 56 78",
  "departmentId": 1
}
```

- **Résultat attendu** : `201 Created`, professorId 3.

**Résultat observé (extrait)** :

```json
{
  "id": 3,
  "employeeNumber": "MOR001",
  "firstName": "Claire",
  "lastName": "Moreau",
  "email": "claire.moreau@campusflow.com",
  "departmentId": 1,
  "subjectIds": []
}
```

### 6.2 Compte de connexion lié au professeur

- **Swagger** : http://localhost:8081/swagger-ui.html
- **Méthode / endpoint** : `POST /api/auth/users` (jeton ADMIN)
- **Corps** :

```json
{
  "email": "claire.moreau@campusflow.com",
  "password": "Prof@123",
  "firstName": "Claire",
  "lastName": "Moreau",
  "role": "PROFESSOR",
  "professorId": 3
}
```

- **Résultat attendu** : `201 Created`, userId 11, `professorId` 3.

**Résultat observé (extrait)** :

```json
{
  "id": 11,
  "email": "claire.moreau@campusflow.com",
  "role": "PROFESSOR",
  "professorId": 3,
  "enabled": true
}
```

---

## 7. Étape 7 — Référentiel académique : matière, affectation, groupe

- **Swagger** : http://localhost:8084/swagger-ui.html
- **Jeton** : ADMIN.

### 7.1 Création d'une matière

- **Méthode / endpoint** : `POST /api/subjects`
- **Corps** :

```json
{
  "code": "ARCH",
  "name": "Architecture logicielle",
  "description": "Microservices, Spring Cloud et communication distribuee",
  "credits": 4,
  "departmentId": 1
}
```

- **Résultat attendu** : `201 Created`, matière id 4.

**Résultat observé (extrait)** :

```json
{
  "id": 4,
  "code": "ARCH",
  "name": "Architecture logicielle",
  "credits": 4,
  "departmentId": 1,
  "departmentName": "Informatique",
  "professorIds": []
}
```

### 7.2 Affectation du professeur à la matière

- **Méthode / endpoint** : `PUT /api/subjects/4/professors/3` (sans corps)
- **Résultat attendu** : `200 OK`.

**Résultat observé (extrait)** :

```json
{
  "id": 4,
  "code": "ARCH",
  "professorIds": [3]
}
```

### 7.3 Création d'un groupe

- **Méthode / endpoint** : `POST /api/groups`
- **Corps** :

```json
{
  "name": "L3-INFO-C",
  "capacity": 25,
  "classId": 2
}
```

- **Résultat attendu** : `201 Created`, groupe id 4.

**Résultat observé (extrait)** :

```json
{
  "id": 4,
  "name": "L3-INFO-C",
  "capacity": 25,
  "classId": 2,
  "className": "L3 Informatique",
  "classLevel": "L3",
  "departmentId": 1
}
```

---

## 8. Étape 8 — Étudiants : profils, comptes et connexions

### 8.1 Étudiant 1 (Ines Laurent)

- **Swagger** : http://localhost:8082/swagger-ui.html
- **Méthode / endpoint** : `POST /api/students` (jeton ADMIN)
- **Corps** :

```json
{
  "studentNumber": "ETU007",
  "firstName": "Ines",
  "lastName": "Laurent",
  "email": "ines.laurent@campusflow.com",
  "phone": "+33 6 22 33 44 55",
  "dateOfBirth": "2004-05-12",
  "groupId": 4
}
```

- **Résultat attendu** : `201 Created`, studentId 7. La création appelle `academic-service` via Feign pour vérifier l'existence du groupe 4.

**Résultat observé (extrait)** : `{"id": 7, "studentNumber": "ETU007", "firstName": "Ines", "lastName": "Laurent", "groupId": 4, ...}`

- **Méthode / endpoint** : `POST /api/auth/users` sur http://localhost:8081/swagger-ui.html (jeton ADMIN)
- **Corps** :

```json
{
  "email": "ines.laurent@campusflow.com",
  "password": "Student@123",
  "firstName": "Ines",
  "lastName": "Laurent",
  "role": "STUDENT",
  "studentId": 7
}
```

- **Résultat attendu** : `201 Created`, userId 12. **Résultat observé** : `{"id": 12, "email": "ines.laurent@campusflow.com", "role": "STUDENT", "studentId": 7, "enabled": true, ...}`

- **Connexion** : `POST /api/auth/login` avec `{"email":"ines.laurent@campusflow.com","password":"Student@123"}` → `200 OK` :

```json
{
  "token": "eyJ...<tronque>",
  "tokenType": "Bearer",
  "expiresIn": 86400000,
  "userId": 12,
  "email": "ines.laurent@campusflow.com",
  "role": "STUDENT",
  "firstName": "Ines",
  "lastName": "Laurent",
  "studentId": 7
}
```

### 8.2 Étudiant 2 (Lucas Fontaine)

- **Méthode / endpoint** : `POST /api/students` (jeton ADMIN)
- **Corps** :

```json
{
  "studentNumber": "ETU008",
  "firstName": "Lucas",
  "lastName": "Fontaine",
  "email": "lucas.fontaine@campusflow.com",
  "phone": "+33 6 33 44 55 66",
  "dateOfBirth": "2003-11-08",
  "groupId": 4
}
```

- **Résultat attendu** : `201 Created`, studentId 8.
- **Compte** : `POST /api/auth/users` avec `{"email":"lucas.fontaine@campusflow.com","password":"Student@123","firstName":"Lucas","lastName":"Fontaine","role":"STUDENT","studentId":8}` → `201 Created`, userId 13.
- **Connexion** : `POST /api/auth/login` avec `{"email":"lucas.fontaine@campusflow.com","password":"Student@123"}` → `200 OK` :

```json
{
  "token": "eyJ...<tronque>",
  "tokenType": "Bearer",
  "expiresIn": 86400000,
  "userId": 13,
  "email": "lucas.fontaine@campusflow.com",
  "role": "STUDENT",
  "firstName": "Lucas",
  "lastName": "Fontaine",
  "studentId": 8
}
```

> Le jeton STUDENT de Lucas (`studentId` 8) est utilisé aux étapes 16 et 18 ; celui d'Ines (`studentId` 7) aux étapes 10 et 14 (consultation de l'emploi du temps).

---

## 9. Étape 9 — Séance : création et détection de conflit

- **Swagger** : http://localhost:8084/swagger-ui.html
- **Jeton** : ADMIN.
- **Méthode / endpoint** : `POST /api/sessions`
- **Corps** :

```json
{
  "title": "Architecture microservices - TP1",
  "subjectId": 4,
  "groupId": 4,
  "professorId": 3,
  "room": "D404",
  "date": "2026-12-22",
  "startTime": "08:00:00",
  "endTime": "10:00:00"
}
```

- **Résultat attendu** : `201 Created`, séance id 5. `academic-service` vérifie via Feign que le professeur 3 existe et enseigne la matière 4, que le groupe 4 existe, puis détecte les conflits professeur/groupe/salle.

**Résultat observé (extrait)** :

```json
{
  "id": 5,
  "title": "Architecture microservices - TP1",
  "subjectId": 4,
  "subjectCode": "ARCH",
  "subjectName": "Architecture logicielle",
  "groupId": 4,
  "groupName": "L3-INFO-C",
  "professorId": 3,
  "room": "D404",
  "date": "2026-12-22",
  "startTime": "08:00:00",
  "endTime": "10:00:00"
}
```

- **Méthode / endpoint** : `POST /api/sessions` avec le même créneau et le titre `"Seance en conflit"` → `409 Conflict`.

**Résultat observé** :

```json
{
  "status": 409,
  "error": "Conflict",
  "message": "Schedule conflict: professor 3 already teaches session 'Architecture microservices - TP1' (id 5) on 2026-12-22 from 08:00 to 10:00",
  "path": "/api/sessions"
}
```

---

## 10. Étape 10 — Emploi du temps par groupe et par professeur

- **Swagger** : http://localhost:8084/swagger-ui.html
- **Capture réelle** : [`swagger-05-academic-timetable.png`](screenshots/swagger-05-academic-timetable.png) (`GET /api/sessions/timetable?groupId=4` avec le jeton STUDENT de Lucas).

### 10.1 Par groupe (jeton STUDENT d'Ines)

- **Méthode / endpoint** : `GET /api/sessions/timetable?groupId=4&from=2026-12-21&to=2026-12-25`
- **Résultat attendu** : `200 OK`, 1 séance le mardi 22/12.

**Résultat observé (extrait)** :

```json
{
  "groupId": 4,
  "groupName": "L3-INFO-C",
  "from": "2026-12-21",
  "to": "2026-12-25",
  "totalSessions": 1,
  "days": [
    {
      "date": "2026-12-22",
      "dayOfWeek": "TUESDAY",
      "sessions": [
        { "id": 5, "title": "Architecture microservices - TP1", "subjectCode": "ARCH", "groupId": 4, "groupName": "L3-INFO-C", "professorId": 3, "room": "D404", "startTime": "08:00:00", "endTime": "10:00:00" }
      ]
    }
  ]
}
```

### 10.2 Par professeur (jeton PROFESSOR de Claire)

- **Méthode / endpoint** : `GET /api/sessions/timetable?professorId=3&from=2026-12-21&to=2026-12-31`
- **Résultat attendu** : `200 OK`, 1 séance (id 5) le 22/12.

**Résultat observé (extrait)** : `{"professorId": 3, "from": "2026-12-21", "to": "2026-12-31", "totalSessions": 1, "days": [{"date": "2026-12-22", "dayOfWeek": "TUESDAY", "sessions": [{"id": 5, ...}]}]}`

### 10.3 Par groupe (données du seed)

- **Méthode / endpoint** : `GET /api/sessions/timetable?groupId=1&from=2026-12-14&to=2026-12-18`
- **Résultat attendu** : `200 OK`, groupe `L2-INFO-A`, 3 séances (ids 1, 2 et 4).

---

## 11. Étape 11 — Présence : le professeur de la séance enregistre `PRESENT`

- **Swagger** : http://localhost:8085/swagger-ui.html
- **Jeton** : PROFESSOR de Claire (`claire.moreau@campusflow.com`, professorId 3).
- **Méthode / endpoint** : `POST /api/attendance`
- **Corps** :

```json
{
  "studentId": 7,
  "sessionId": 5,
  "status": "PRESENT",
  "note": "Presente et a l'heure"
}
```

- **Résultat attendu** : `201 Created`, présence id 12. `attendance-service` vérifie la propriété de la séance, puis appelle `academic-service` (séance → professeur, groupe, matière) et `student-service` (étudiant → groupe) via OpenFeign pour valider que l'étudiant appartient au groupe de la séance.

**Résultat observé** :

```json
{
  "id": 12,
  "studentId": 7,
  "sessionId": 5,
  "subjectId": 4,
  "groupId": 4,
  "sessionDate": "2026-12-22",
  "status": "PRESENT",
  "note": "Presente et a l'heure",
  "recordedBy": 3,
  "createdAt": "2026-12-26T18:03:38.545678100Z",
  "updatedAt": "2026-12-26T18:03:38.545678100Z"
}
```

- Vérifications complémentaires : `GET /api/attendance/12` (jeton Claire) → `200 OK` ; `GET /api/students/7` (student-service) → groupe 4 ; `GET /api/sessions/5` (academic-service) → professeur 3, groupe 4.

---

## 12. Étape 12 — Règles métier et communication synchrone (OpenFeign)

Toutes les requêtes ci-dessous sont des `POST /api/attendance` sur http://localhost:8085/swagger-ui.html. Elles sont **refusées** et ne modifient aucune donnée.

| Cas | Jeton | Corps | Code | Message observé |
|---|---|---|---|---|
| Professeur d'une autre séance | Sophie Martin (professorId 1) | `{"studentId":7,"sessionId":5,"status":"PRESENT"}` | `403` | `Professor 1 is not authorized to record attendance for session 5` |
| Étudiant hors du groupe de la séance | Claire (professorId 3) | `{"studentId":1,"sessionId":5,"status":"PRESENT"}` | `400` | `Student Alice Dupont (id 1) does not belong to the group of session 5` |
| Étudiant inexistant (vérifié via Feign `student-service`) | Claire | `{"studentId":999,"sessionId":5,"status":"PRESENT"}` | `404` | `Student not found with id 999` |
| Doublon (étudiant 7, séance 5 déjà enregistré à l'étape 11) | Claire | `{"studentId":7,"sessionId":5,"status":"LATE"}` | `409` | `Attendance already recorded for student 7 and session 5` |

**Résultat observé (corps 403, extrait)** :

```json
{
  "status": 403,
  "error": "Forbidden",
  "message": "Professor 1 is not authorized to record attendance for session 5",
  "path": "/api/attendance"
}
```

> Le cas « étudiant hors groupe » prouve l'appel Feign réel à `student-service` (nom « Alice Dupont » résolu) ; le cas « étudiant inexistant » prouve la propagation de l'erreur 404 du service aval via `CampusflowFeignErrorDecoder`.

---

## 13. Étape 13 — Absence : `ABSENT` pour le second étudiant et publication de l'événement

- **Swagger** : http://localhost:8085/swagger-ui.html
- **Jeton** : PROFESSOR de Claire (professorId 3).
- **Méthode / endpoint** : `POST /api/attendance`
- **Corps** :

```json
{
  "studentId": 8,
  "sessionId": 5,
  "status": "ABSENT",
  "note": "Absence non signalee"
}
```

- **Résultat attendu** : `201 Created`, présence id 13. Après validation de la transaction, `attendance-service` publie un événement `attendance.created` sur l'exchange RabbitMQ `campusflow.events` (routing key `attendance.created`) ; `notification-service` le consomme et l'acquitte (compteur `ack` de la file `notification.attendance.queue` incrémenté de 1).

**Résultat observé** :

```json
{
  "id": 13,
  "studentId": 8,
  "sessionId": 5,
  "subjectId": 4,
  "groupId": 4,
  "sessionDate": "2026-12-22",
  "status": "ABSENT",
  "note": "Absence non signalee",
  "recordedBy": 3,
  "createdAt": "2026-12-26T18:03:38.991813800Z",
  "updatedAt": "2026-12-26T18:03:38.991813800Z"
}
```

Acquittement observé sur `notification.attendance.queue` : compteur `ack` incrémenté après la publication (valeur avant/après relevée par `GET http://localhost:15672/api/queues/%2F/notification.attendance.queue`).

---

## 14. Étape 14 — RabbitMQ : exchange, files, routing keys, DLQ et message non traité

- **Outil** : RabbitMQ Management UI http://localhost:15672 (compte `campusflow` / `campusflow`) ou API management `http://localhost:15672/api`.
- **Captures réelles** : [`rabbitmq-queues.png`](screenshots/rabbitmq-queues.png), [`rabbitmq-exchanges.png`](screenshots/rabbitmq-exchanges.png), [`rabbitmq-queues-dlq.png`](screenshots/rabbitmq-queues-dlq.png) ; message mort complet : [`docs/preuves/dlq-message.json`](preuves/dlq-message.json).

### 14.1 Exchanges

| Exchange | Type | Durable | Rôle |
|---|---|---|---|
| `campusflow.events` | `topic` | oui | Exchange principal des événements métier |
| `campusflow.dlx` | `topic` | oui | Dead-letter exchange |

```json
{ "name": "campusflow.events", "type": "topic", "durable": true, "auto_delete": false }
```

### 14.2 Files (6) et arguments

| File | Consommateurs | Arguments |
|---|---|---|
| `notification.attendance.queue` | 1 | `x-dead-letter-exchange: campusflow.dlx`, `x-dead-letter-routing-key: notification.attendance.dlq` |
| `notification.attendance-status.queue` | 1 | `x-dead-letter-exchange: campusflow.dlx`, `x-dead-letter-routing-key: notification.attendance-status.dlq` |
| `notification.justification.queue` | 1 | `x-dead-letter-exchange: campusflow.dlx`, `x-dead-letter-routing-key: notification.justification.dlq` |
| `notification.attendance.dlq` | 0 | — |
| `notification.attendance-status.dlq` | 0 | — |
| `notification.justification.dlq` | 0 | — |

Toutes les files sont durables (`"durable": true`). Extrait observé :

```json
{
  "name": "notification.attendance.queue",
  "durable": true,
  "consumers": 1,
  "messages": 0,
  "arguments": {
    "x-dead-letter-exchange": "campusflow.dlx",
    "x-dead-letter-routing-key": "notification.attendance.dlq",
    "x-queue-type": "classic"
  }
}
```

### 14.3 Bindings

| Source | Routing key | Destination |
|---|---|---|
| `campusflow.events` | `attendance.created` | `notification.attendance.queue` |
| `campusflow.events` | `attendance.status.changed` | `notification.attendance-status.queue` |
| `campusflow.events` | `justification.decided` | `notification.justification.queue` |
| `campusflow.dlx` | `notification.attendance.dlq` | `notification.attendance.dlq` |
| `campusflow.dlx` | `notification.attendance-status.dlq` | `notification.attendance-status.dlq` |
| `campusflow.dlx` | `notification.justification.dlq` | `notification.justification.dlq` |

### 14.4 Message invalide → retries → DLQ

- **Méthode / endpoint** : `POST http://localhost:15672/api/exchanges/%2F/campusflow.events/publish`
- **Corps** :

```json
{
  "properties": { "content_type": "application/json", "delivery_mode": 2 },
  "routing_key": "attendance.created",
  "payload": "ceci-n-est-pas-un-evenement-json",
  "payload_encoding": "string"
}
```

- **Résultat attendu** : `200 OK` avec `"routed": true`, puis après les 3 tentatives de retry (configuration `spring.rabbitmq.listener.simple.retry.max-attempts: 3` et `default-requeue-rejected: false`), le message est rejeté et routé vers `notification.attendance.dlq` (`messages` ≥ 1).

**Message mort observé** (lecture via `POST /api/queues/%2F/notification.attendance.dlq/get` avec `ackmode: ack_requeue_false`) :

```json
{
  "payload": "ceci-n-est-pas-un-evenement-json",
  "properties": {
    "headers": {
      "x-death": [
        {
          "count": 1,
          "reason": "rejected",
          "queue": "notification.attendance.queue",
          "routing-keys": ["attendance.created"],
          "exchange": "campusflow.events"
        }
      ]
    }
  }
}
```

Après consommation du message mort (`ack_requeue_false`), la DLQ est vide (`messages: 0`).

---

## 15. Étape 15 — Notification réelle : création asynchrone et consultation REST

- **Swagger** : http://localhost:8087/swagger-ui.html
- **Capture réelle** : [`swagger-06-notification-my.png`](screenshots/swagger-06-notification-my.png) (`GET /api/notifications/my` avec le jeton Lucas) ; stockage MySQL : [`terminal-03-mysql-notifications.png`](screenshots/terminal-03-mysql-notifications.png) et [`docs/preuves/mysql-notifications.txt`](preuves/mysql-notifications.txt).

### 15.1 Notification de l'étudiant Lucas

- **Méthode / endpoint** : `GET /api/notifications/my` (jeton STUDENT de Lucas)
- **Résultat attendu** : `200 OK`, une notification `ABSENCE_RECORDED` pour l'étudiant 8, créée par la consommation de l'événement `attendance.created`.

**Résultat observé** :

```json
[
  {
    "id": 7,
    "recipientRole": "STUDENT",
    "studentId": 8,
    "type": "ABSENCE_RECORDED",
    "title": "Absence enregistrée",
    "message": "Une absence a été enregistrée pour Lucas Fontaine lors de la séance 'Architecture microservices - TP1' du 2026-12-22.",
    "read": false,
    "createdAt": "2026-12-26T18:03:39.238643Z",
    "eventId": "9ecad879-fdbb-4d83-9124-cd20af81fa84:STUDENT"
  }
]
```

### 15.2 Notification des administrateurs (seuil dépassé)

- **Méthode / endpoint** : `GET /api/notifications` (jeton ADMIN)
- **Résultat attendu** : `200 OK`, une nouvelle notification `ABSENCE_THRESHOLD_EXCEEDED` (id 8) adressée aux ADMIN : Lucas a 100 % d'absences injustifiées pour un seuil de 25 %.

**Résultat observé (premier élément)** :

```json
{
  "id": 8,
  "recipientRole": "ADMIN",
  "type": "ABSENCE_THRESHOLD_EXCEEDED",
  "title": "Seuil d'absence dépassé",
  "message": "L'étudiant Lucas Fontaine (id 8) a un taux d'absence injustifiée de 100.0% (seuil autorisé : 25.0%).",
  "read": false,
  "createdAt": "2026-12-26T18:03:39.247366Z",
  "eventId": "9ecad879-fdbb-4d83-9124-cd20af81fa84:ADMIN"
}
```

> Le même événement `attendance.created` produit deux notifications d'idempotence distinctes (`<uuid>:STUDENT` et `<uuid>:ADMIN`), ce qui permet au consommateur de traiter l'événement pour chaque destinataire sans doublon en cas de re-livraison.

### 15.3 Contrôles complémentaires

- Ines Laurent (étudiante 7, sans absence) : `GET /api/notifications/my` → `[]` (aucune notification).
- ADMIN : `GET /api/notifications?studentId=8` → notification id 7 de Lucas.
- `GET /api/notifications/unread-count` : jeton Lucas → `1` non lue ; jeton ADMIN → `3` non lues (2 du seed + l'alerte de seuil id 8).

---

## 16. Étape 16 — Justificatif : dépôt par l'étudiant pour sa propre absence

- **Swagger** : http://localhost:8086/swagger-ui.html
- **Jeton** : STUDENT de Lucas (studentId 8, userId 13).

### 16.1 Dépôt

- **Méthode / endpoint** : `POST /api/justifications` en `multipart/form-data`
- **Champs** :

| Champ | Type | Valeur |
|---|---|---|
| `attendanceId` | texte | `13` |
| `reason` | texte | `Rendez-vous medical` |
| `file` | fichier | certificat PDF valide (97 octets dans le script) |

- **Résultat attendu** : `201 Created`, justificatif id 3 au statut `PENDING`. `justification-service` vérifie la propriété de l'absence via l'appel Feign `GET /api/attendance/13` à `attendance-service` (jeton étudiant propagé), puis contrôle le statut (`ABSENT` ou `LATE`) et l'absence de dossier `PENDING` existant.

**Résultat observé** :

```json
{
  "id": 3,
  "attendanceId": 13,
  "studentId": 8,
  "reason": "Rendez-vous medical",
  "fileName": "certificat.pdf",
  "contentType": "application/pdf",
  "fileSize": 97,
  "status": "PENDING",
  "createdAt": "2026-12-26T18:03:58.205730200Z",
  "updatedAt": "2026-12-26T18:03:58.205730200Z"
}
```

### 16.2 Doublon → 409

- **Méthode / endpoint** : `POST /api/justifications` avec `attendanceId=13`, `reason=Doublon`, fichier `certificat2.pdf`
- **Résultat attendu** : `409 Conflict`.

**Résultat observé** : `{"status": 409, "error": "Conflict", "message": "A justification is already pending for attendance 13", "path": "/api/justifications"}`

### 16.3 Téléchargement du fichier et historique

- `GET /api/justifications/3/file` (jeton Lucas) → `200 OK`, contenu binaire du PDF déposé.
- `GET /api/justifications/3/history` (jeton Lucas) → `200 OK` :

```json
[
  {
    "id": 4,
    "justificationId": 3,
    "action": "SUBMITTED",
    "performedBy": 13,
    "comment": "Justificatif soumis : Rendez-vous medical",
    "createdAt": "2026-12-26T18:03:58.208739Z"
  }
]
```

### 16.4 Un étudiant ne peut pas consulter le justificatif d'un autre

- `GET /api/justifications/3` avec le jeton STUDENT d'Alice (studentId 1) → `403 Forbidden`.
- **Résultat observé** : `{"status": 403, "error": "Forbidden", "message": "A student can only consult their own justifications", "path": "/api/justifications/3"}`

### 16.5 Un étudiant ne peut pas déposer un justificatif pour l'absence d'un autre

- `POST /api/justifications` avec le jeton STUDENT d'Alice et `attendanceId=13` → `403 Forbidden`.
- **Résultat observé** : `{"status": 403, "error": "Forbidden", "message": "A student can only consult their own attendance records", "path": "/api/justifications"}`

> Ce message est celui renvoyé par `attendance-service` (appel Feign `GET /api/attendance/13` avec le jeton d'Alice) et propagé tel quel par `justification-service` via `CampusflowFeignErrorDecoder`.

### 16.6 Dossiers en attente (ADMIN)

- `GET /api/justifications?status=PENDING` (jeton ADMIN) → `200 OK`, 2 dossiers : id 3 (Lucas, absence 13) et id 2 (Lea, absence 8, déposé dans le seed).

---

## 17. Étape 17 — Décisions ADMIN : rejet motivé du dossier 2, approbation du dossier 3

- **Swagger** : http://localhost:8086/swagger-ui.html (décisions) et http://localhost:8085/swagger-ui.html (contrôle de la présence 13).
- **Jeton** : ADMIN.
- **Capture réelle** : [`swagger-07-justification-approved.png`](screenshots/swagger-07-justification-approved.png) (`GET /api/justifications?status=APPROVED`).

### 17.1 Rejet sans motif → 400

- **Méthode / endpoint** : `PUT /api/justifications/2/reject`
- **Corps** : `{}`

**Résultat observé** :

```json
{
  "status": 400,
  "error": "Bad Request",
  "message": "Validation failed for one or more fields",
  "path": "/api/justifications/2/reject",
  "fieldErrors": {
    "rejectionReason": "rejectionReason is required when rejecting a justification"
  }
}
```

### 17.2 Rejet motivé du dossier 2 → 200

- **Méthode / endpoint** : `PUT /api/justifications/2/reject`
- **Corps** : `{"rejectionReason": "Certificat non conforme"}`

**Résultat observé (extrait)** :

```json
{
  "id": 2,
  "attendanceId": 8,
  "studentId": 5,
  "status": "REJECTED",
  "reviewedBy": 1,
  "reviewedAt": "2026-12-26T18:03:58.561319800Z",
  "rejectionReason": "Certificat non conforme"
}
```

La présence 8 (Lea Bernard, `ABSENT`) reste `ABSENT`. L'événement `justification.decided` est publié ; la notification de rejet arrive dans la boîte de Lea (étudiante 5) :

```json
{
  "id": 9,
  "recipientRole": "STUDENT",
  "studentId": 5,
  "type": "JUSTIFICATION_REJECTED",
  "title": "Justificatif rejeté",
  "message": "Votre justificatif n°2 a été rejeté. Motif : Certificat non conforme",
  "read": false,
  "createdAt": "2026-12-26T18:03:58.638347Z",
  "eventId": "f466aff7-225a-4a3d-bab1-0b2410367876"
}
```

### 17.3 Rejouer un dossier déjà traité → 409

- **Méthode / endpoint** : `PUT /api/justifications/2/approve`
- **Résultat observé** : `{"status": 409, "error": "Conflict", "message": "Justification 2 has already been processed (status: REJECTED)", "path": "/api/justifications/2/approve"}`

### 17.4 Approbation du dossier 3 → 200 et présence passée en `EXCUSED`

- **Méthode / endpoint** : `PUT /api/justifications/3/approve` (sans corps)

**Résultat observé (extrait)** :

```json
{
  "id": 3,
  "attendanceId": 13,
  "studentId": 8,
  "status": "APPROVED",
  "reviewedBy": 1,
  "reviewedAt": "2026-12-26T18:03:58.793075700Z"
}
```

- **Contrôle inter-service** : `GET /api/attendance/13` (jeton ADMIN) → `200 OK`, statut passé à `EXCUSED` avec `justificationId` 3 :

```json
{
  "id": 13,
  "studentId": 8,
  "sessionId": 5,
  "subjectId": 4,
  "groupId": 4,
  "sessionDate": "2026-12-22",
  "status": "EXCUSED",
  "note": "Absence non signalee",
  "recordedBy": 3,
  "justificationId": 3,
  "createdAt": "2026-12-26T18:03:38.991814Z",
  "updatedAt": "2026-12-26T18:03:58.776174Z"
}
```

> `justification-service` a appelé `attendance-service` (`PUT /api/attendance/13/excuse` via OpenFeign) pour marquer l'absence comme justifiée, puis a publié l'événement `justification.decided` (routing key `justification.decided`) qui a produit la notification d'approbation (id 10, section 17.5).

- **Historique du dossier 3** : `GET /api/justifications/3/history` → `200 OK` :

```json
[
  { "id": 4, "justificationId": 3, "action": "SUBMITTED", "performedBy": 13, "comment": "Justificatif soumis : Rendez-vous medical", "createdAt": "2026-12-26T18:03:58.208739Z" },
  { "id": 6, "justificationId": 3, "action": "APPROVED", "performedBy": 1, "comment": "Justification approuvée, absence marquée comme justifiée (EXCUSED)", "createdAt": "2026-12-26T18:03:58.794075Z" }
]
```

### 17.5 Notification d'approbation pour Lucas

- **Méthode / endpoint** : `GET /api/notifications/my` (jeton STUDENT de Lucas) → `200 OK`, nouvelle notification id 10 :

```json
{
  "id": 10,
  "recipientRole": "STUDENT",
  "studentId": 8,
  "type": "JUSTIFICATION_APPROVED",
  "title": "Justificatif approuvé",
  "message": "Votre justificatif n°3 a été approuvé. L'absence correspondante a été marquée comme justifiée (EXCUSED).",
  "read": false,
  "createdAt": "2026-12-26T18:03:58.811180Z",
  "eventId": "5e267de5-5446-4465-9f1e-3e1776738a28"
}
```

---

## 18. Étape 18 — Suivi des statuts, notifications lues et statistiques de l'étudiant

### 18.1 Statistiques de Lucas après approbation

- **Swagger** : http://localhost:8085/swagger-ui.html
- **Méthode / endpoint** : `GET /api/attendance/student/8/stats` (jeton STUDENT de Lucas)
- **Résultat attendu** : `200 OK`, l'absence `EXCUSED` n'est plus comptée dans le taux d'absences non justifiées (`absenceRate` 0, `atRisk` false).

**Résultat observé** :

```json
{
  "studentId": 8,
  "totalSessions": 1,
  "present": 0,
  "late": 0,
  "absent": 0,
  "excused": 1,
  "presenceRate": 0,
  "absenceRate": 0,
  "justifiedAbsenceRate": 100,
  "thresholdPercent": 25,
  "atRisk": false
}
```

### 18.2 Historique des présences de Lucas

- **Méthode / endpoint** : `GET /api/attendance/student/8` (jeton STUDENT de Lucas)
- **Résultat observé (extrait)** : une ligne, id 13, `status: "EXCUSED"`, `justificationId: 3`.

### 18.3 Marquage d'une notification comme lue

- **Swagger** : http://localhost:8087/swagger-ui.html
- **Méthode / endpoint** : `PUT /api/notifications/7/read` (jeton STUDENT de Lucas)
- **Résultat attendu** : `200 OK`, `read: true`, `readAt` renseigné ; le compteur `unread-count` de Lucas passe de `2` (absence + approbation) à `1` ; un second appel reste idempotent (`read: true`, compteur inchangé).

**Résultat observé (extrait)** :

```json
{
  "id": 7,
  "recipientRole": "STUDENT",
  "studentId": 8,
  "type": "ABSENCE_RECORDED",
  "title": "Absence enregistrée",
  "message": "Une absence a été enregistrée pour Lucas Fontaine lors de la séance 'Architecture microservices - TP1' du 2026-12-22.",
  "read": true,
  "createdAt": "2026-12-26T18:03:39.238643Z",
  "readAt": "2026-12-26T18:03:58.904104300Z"
}
```

- **Relecture** : `GET /api/notifications/my` (jeton Lucas) → notification id 10 non lue (`read: false`), notification id 7 lue (`read: true`).
- **Non-lus de Lea** : `GET /api/notifications/unread-count` (jeton Lea) → au moins 2 non lues (notification de rejet id 9 + notification d'absence du seed id 6).

---

## 19. Étape 19 — Statistiques et rapports à partir des données réelles

### 19.1 Statistiques globales (attendance-service)

- **Swagger** : http://localhost:8085/swagger-ui.html
- **Capture réelle** : [`swagger-03-attendance-stats.png`](screenshots/swagger-03-attendance-stats.png) (`GET /api/attendance/stats/summary` avec le jeton ADMIN).
- **Méthode / endpoint** : `GET /api/attendance/stats/summary` (jeton ADMIN)
- **Résultat attendu** : `200 OK`, 13 enregistrements au total (11 du seed + présence 12 + absence 13 devenue `EXCUSED`).

**Résultat observé** :

```json
{
  "total": 13,
  "present": 6,
  "late": 1,
  "absent": 4,
  "excused": 2,
  "presenceRate": 53.85,
  "absenceRate": 30.77,
  "justifiedAbsenceRate": 15.38,
  "thresholdPercent": 25
}
```

- **Filtre par jour** : `GET /api/attendance/stats/summary?from=2026-12-22&to=2026-12-22` → `200 OK` : `{"total": 2, "present": 1, "late": 0, "absent": 0, "excused": 1, "presenceRate": 50, "absenceRate": 0, "justifiedAbsenceRate": 50, "thresholdPercent": 25}` (présence 12 de Lucas le 22/12 + absence 13 excusée).
- **Par groupe** : `GET /api/attendance/stats/by-group` → `200 OK` :

```json
[
  { "groupId": 1, "total": 9, "present": 4, "late": 1, "absent": 3, "excused": 1, "presenceRate": 55.56, "absenceRate": 33.33, "justifiedAbsenceRate": 11.11 },
  { "groupId": 2, "total": 2, "present": 1, "late": 0, "absent": 1, "excused": 0, "presenceRate": 50, "absenceRate": 50, "justifiedAbsenceRate": 0 },
  { "groupId": 4, "total": 2, "present": 1, "late": 0, "absent": 0, "excused": 1, "presenceRate": 50, "absenceRate": 0, "justifiedAbsenceRate": 50 }
]
```

- **Étudiants au-dessus du seuil** : `GET /api/attendance/stats/at-risk` → `200 OK`, uniquement les étudiants 2 (Yassine Benali) et 5 (Lea Bernard) ; Lucas (absence justifiée) et Ines (aucune absence) n'y figurent pas.

```json
[
  { "studentId": 2, "totalSessions": 3, "present": 0, "late": 0, "absent": 3, "excused": 0, "presenceRate": 0, "absenceRate": 100, "justifiedAbsenceRate": 0, "thresholdPercent": 25, "atRisk": true },
  { "studentId": 5, "totalSessions": 1, "present": 0, "late": 0, "absent": 1, "excused": 0, "presenceRate": 0, "absenceRate": 100, "justifiedAbsenceRate": 0, "thresholdPercent": 25, "atRisk": true }
]
```

### 19.2 Rapports (report-service)

- **Swagger** : http://localhost:8088/swagger-ui.html
- **Jeton** : ADMIN.

#### Rapport global

- **Méthode / endpoint** : `GET /api/reports/summary`
- **Résultat observé (extrait)** : `report-service` agrège les réponses de `attendance-service` (stats, étudiants à risque, groupes, matières), `student-service` et `academic-service` via Feign :

```json
{
  "generatedAt": "2026-12-26T18:03:59.705922800Z",
  "summary": { "total": 13, "present": 6, "late": 1, "absent": 4, "excused": 2, "presenceRate": 53.85, "absenceRate": 30.77, "justifiedAbsenceRate": 15.38, "thresholdPercent": 25 },
  "atRiskCount": 2,
  "atRiskStudents": [
    { "studentId": 2, "studentNumber": "ETU002", "firstName": "Yassine", "lastName": "Benali", "totalSessions": 3, "absent": 3, "absenceRate": 100, "thresholdPercent": 25 },
    { "studentId": 5, "studentNumber": "ETU005", "firstName": "Lea", "lastName": "Bernard", "totalSessions": 1, "absent": 1, "absenceRate": 100, "thresholdPercent": 25 }
  ],
  "groups": [
    { "groupId": 1, "groupName": "L2-INFO-A", "className": "L2 Informatique", "studentCount": 3, "total": 9, "present": 4, "late": 1, "absent": 3, "excused": 1, "presenceRate": 55.56, "absenceRate": 33.33, "justifiedAbsenceRate": 11.11 },
    { "groupId": 2, "groupName": "L2-INFO-B", "className": "L2 Informatique", "studentCount": 2, "total": 2, "present": 1, "late": 0, "absent": 1, "excused": 0, "presenceRate": 50, "absenceRate": 50, "justifiedAbsenceRate": 0 },
    { "groupId": 4, "groupName": "L3-INFO-C", "className": "L3 Informatique", "studentCount": 2, "total": 2, "present": 1, "late": 0, "absent": 0, "excused": 1, "presenceRate": 50, "absenceRate": 0, "justifiedAbsenceRate": 50 }
  ],
  "subjects": [
    { "subjectId": 1, "subjectCode": "SPRING", "subjectName": "Java EE & Spring Boot", "total": 6, "present": 3, "late": 1, "absent": 2, "excused": 0, "presenceRate": 66.67, "absenceRate": 33.33, "justifiedAbsenceRate": 0 },
    { "subjectId": 2, "subjectCode": "DBA", "subjectName": "Bases de donnees avancees", "total": 2, "present": 1, "late": 0, "absent": 1, "excused": 0, "presenceRate": 50, "absenceRate": 50, "justifiedAbsenceRate": 0 },
    { "subjectId": 3, "subjectCode": "RES", "subjectName": "Reseaux et Securite", "total": 3, "present": 1, "late": 0, "absent": 1, "excused": 1, "presenceRate": 33.33, "absenceRate": 33.33, "justifiedAbsenceRate": 33.33 },
    { "subjectId": 4, "subjectCode": "ARCH", "subjectName": "Architecture logicielle", "total": 2, "present": 1, "late": 0, "absent": 0, "excused": 1, "presenceRate": 50, "absenceRate": 0, "justifiedAbsenceRate": 50 }
  ]
}
```

#### Rapport individuel de Lucas

- **Méthode / endpoint** : `GET /api/reports/students/8`
- **Résultat observé** :

```json
{
  "generatedAt": "2026-12-26T18:03:59.788438600Z",
  "studentId": 8,
  "studentNumber": "ETU008",
  "firstName": "Lucas",
  "lastName": "Fontaine",
  "email": "lucas.fontaine@campusflow.com",
  "groupId": 4,
  "stats": { "studentId": 8, "totalSessions": 1, "present": 0, "late": 0, "absent": 0, "excused": 1, "presenceRate": 0, "absenceRate": 0, "justifiedAbsenceRate": 100, "thresholdPercent": 25, "atRisk": false },
  "attendances": [
    { "id": 13, "studentId": 8, "sessionId": 5, "subjectId": 4, "groupId": 4, "sessionDate": "2026-12-22", "status": "EXCUSED", "note": "Absence non signalee", "recordedBy": 3, "justificationId": 3 }
  ]
}
```

#### Rapport de période et historique

- **Méthode / endpoint** : `GET /api/reports/period?from=2026-12-14&to=2026-12-22`
- **Résultat attendu** : `200 OK`, rapport généré et **persisté** dans `campusflow_report.report_history` (id 1).

**Résultat observé (extrait)** :

```json
{
  "reportId": 1,
  "generatedAt": "2026-12-26T18:04:00.087828600Z",
  "from": "2026-12-14",
  "to": "2026-12-22",
  "content": {
    "summary": { "total": 13, "present": 6, "late": 1, "absent": 4, "excused": 2, "presenceRate": 53.85, "absenceRate": 30.77, "justifiedAbsenceRate": 15.38, "thresholdPercent": 25 },
    "atRiskCount": 2,
    "groups": ["... 3 groupes ..."],
    "subjects": ["... 4 matières ..."]
  }
}
```

- `GET /api/reports/history` → `200 OK` :

```json
[
  { "id": 1, "type": "PERIOD", "title": "Rapport de période du 2026-12-14 au 2026-12-22", "fromDate": "2026-12-14", "toDate": "2026-12-22", "generatedBy": 1, "generatedAt": "2026-12-26T18:04:00.087829Z" }
]
```

- `GET /api/reports/history/1` → `200 OK` (rapport persisté : `id`, `type`, `title`, `fromDate`, `toDate`, `generatedBy`, `generatedAt`).

---

## 20. Étape 20 — Contrôles d'accès par rôle (401 / 403 / 200)

Cette étape vérifie la matrice d'autorisation sur les services eux-mêmes (appels directs 8081–8088). Chaque ligne a été contrôlée par le script (`31` vérifications).

### 20.1 Sans jeton / jeton invalide → 401

| Requête | Résultat attendu | Résultat observé |
|---|---|---|
| `GET /api/attendance/stats/summary` (8085) sans jeton | `401` | `{"status":401,"error":"Unauthorized","message":"Authentication required: missing, invalid or expired JWT token","path":"/api/attendance/stats/summary"}` |
| `GET /api/auth/users` (8081) avec `jeton.invalide.signature` | `401` | `401` |

### 20.2 Rôle ETUDIANT (jeton Lucas)

| Requête | Attendu | Observé |
|---|---|---|
| `PUT /api/attendance/13` `{"status":"ABSENT","note":"Tentative"}` | `403` | `Access denied: insufficient permissions for this resource` |
| `GET /api/attendance` (toutes les présences) | `403` | `403` |
| `GET /api/attendance/1` (présence d'Alice) | `403` | `A student can only consult their own attendance records` |
| `POST /api/attendance` `{"studentId":8,"sessionId":5,"status":"ABSENT"}` | `403` | `403` |
| `GET /api/attendance/stats/summary` | `403` | `403` |
| `GET /api/justifications` (tous les dossiers) | `403` | `403` |
| `GET /api/reports/summary` | `403` | `Access denied: insufficient permissions for this resource` |
| `GET /api/students` | `403` | `403` |
| `GET /api/auth/users` | `403` | `403` |
| `GET /api/attendance/13` (sa propre présence) | `200` | `200` |
| `GET /api/sessions/timetable?groupId=4` | `200` | `200` |

Captures réelles : [`swagger-04-attendance-forbidden.png`](screenshots/swagger-04-attendance-forbidden.png) (`GET /api/attendance/1` → 403) et [`swagger-08-student-put-forbidden.png`](screenshots/swagger-08-student-put-forbidden.png) (`PUT /api/attendance/13` → 403).

### 20.3 Rôle PROFESSEUR (jeton Claire, professorId 3)

| Requête | Attendu | Observé |
|---|---|---|
| `POST /api/attendance` `{"studentId":1,"sessionId":1,"status":"PRESENT"}` (séance du professeur 1) | `403` | `Professor 3 is not authorized to record attendance for session 1` |
| `GET /api/attendance/1` (séance d'un autre professeur) | `403` | `You can only consult attendance records of your own sessions` |
| `PUT /api/justifications/3/approve` | `403` | `403` |
| `GET /api/auth/users` | `403` | `403` |
| `GET /api/reports/summary` | `403` | `403` |
| `GET /api/attendance` (réservé ADMIN) | `403` | `403` |
| `GET /api/attendance/stats/summary` | `200` | `200` |
| `GET /api/attendance/12` (présence de sa propre séance) | `200` | `200` |
| `GET /api/sessions/professor/3` (ses séances) | `200` | `200`, 1 séance |

Capture réelle : [`swagger-09-professor-sessions.png`](screenshots/swagger-09-professor-sessions.png) (`GET /api/sessions/professor/3` → 200).

### 20.4 Rôle ADMIN (jeton admin@campusflow.com)

| Requête | Attendu | Observé |
|---|---|---|
| `POST /api/attendance` `{"studentId":1,"sessionId":1,"status":"PRESENT"}` (saisie réservée au professeur) | `403` | `403` |
| `GET /api/auth/users` | `200` | `200`, 13 comptes (9 du seed + 4 créés) |
| `GET /api/reports/summary` | `200` | `200` |
| `GET /api/justifications` | `200` | `200`, 3 dossiers |

---

## 21. Synthèse et preuves

| Élément | Valeur observée | Preuve |
|---|---|---|
| Vérifications du scénario (20 étapes) | **226 réussies, 0 échec** | [`docs/preuves/demo-run.txt`](preuves/demo-run.txt), [`docs/preuves/demo-captures.json`](preuves/demo-captures.json) |
| Suite de bout en bout complémentaire | **252 réussies, 0 échec** | [`docs/preuves/e2e-run.txt`](preuves/e2e-run.txt) |
| Tests Maven (JUnit 5 / Mockito / MockMvc) | **310 tests, 0 échec** | [`docs/preuves/mvn-test.txt`](preuves/mvn-test.txt) |
| Notifications stockées en base | 10 lignes (6 du seed + 4 créées par RabbitMQ) | [`docs/preuves/mysql-notifications.txt`](preuves/mysql-notifications.txt) |
| Message mort RabbitMQ | `x-death` : raison `rejected`, file `notification.attendance.queue`, routing-key `attendance.created` | [`docs/preuves/dlq-message.json`](preuves/dlq-message.json) |
| Routage passerelle → Eureka | 401 anonyme, 200 authentifié sur 3 routes `lb://` | [`docs/preuves/gateway-routing.txt`](preuves/gateway-routing.txt) |
| Captures d'écran | 9 captures Swagger UI, 3 captures RabbitMQ, 1 Eureka, 5 captures terminal | [`docs/screenshots/`](screenshots/) |

> Toutes les captures de ce document proviennent d'exécutions réelles contre les services démarrés (MySQL 8.4, RabbitMQ 4, 11 services Spring Boot 4.2.0 / Spring Cloud 2026.0.0).
