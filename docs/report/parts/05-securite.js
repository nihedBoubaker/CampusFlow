window.RAPPORT_PARTS = window.RAPPORT_PARTS || [];
window.RAPPORT_PARTS.push(`
<h1 class="chapter" data-toc="Chapitre 4 — Sécurité"><span class="chnum">Chapitre 4</span>Sécurité</h1>

<p class="lead">La sécurité de CampusFlow repose sur un <strong>JWT personnalisé</strong> (pas de serveur d'autorisation externe), émis par auth-service et vérifié localement par chaque service grâce à un secret partagé. Ce chapitre décrit l'émission du jeton, le contrôle d'accès en profondeur (passerelle, règles par service, contrôles de propriété), la propagation du jeton dans les appels Feign et les mesures de protection des données.</p>

<h2>4.1 Authentification et JWT personnalisé</h2>
<h3>4.1.1 Comptes et mots de passe</h3>
<p>auth-service gère les comptes (<code>User</code>) et les rôles <code>ADMIN</code>, <code>PROFESSOR</code> et <code>STUDENT</code>. Les mots de passe sont hachés avec <strong>BCrypt</strong> (<code>PasswordEncoder</code>) à l'enregistrement et à la modification ; ils ne sont jamais renvoyés par l'API. L'enregistrement public (<code>POST /api/auth/register</code>) accepte uniquement les rôles STUDENT et PROFESSOR et exige la cohérence du rattachement : un compte STUDENT doit porter un <code>studentId</code> (et pas de <code>professorId</code>), un compte PROFESSOR un <code>professorId</code> (et pas de <code>studentId</code>), un compte ADMIN aucun des deux. Toute tentative de créer un compte ADMIN publiquement est refusée : <em>« Public registration cannot create ADMIN accounts »</em> (403). La création des comptes ADMIN passe par l'API d'administration <code>POST /api/auth/users</code>, réservée au rôle ADMIN. Un compte désactivé (<code>enabled = false</code>) ne peut plus se connecter : <em>« This account is disabled »</em> (403), et seul un administrateur peut modifier ce statut.</p>

<h3>4.1.2 Émission et structure du jeton</h3>
<p>À la connexion (<code>POST /api/auth/login</code>), auth-service vérifie l'email, le mot de passe BCrypt et l'état du compte, puis <code>JwtService.generateToken</code> construit un jeton signé en <strong>HMAC-SHA</strong> avec une clé de 72 octets (576 bits) — soit l'algorithme <strong>HS512</strong> — définie dans la configuration centralisée <code>campusflow.security.jwt.secret</code> (sa valeur n'est pas reproduite dans ce rapport). La durée de vie est fixée par <code>expiration-ms = 86400000</code>, soit 24 heures. Le tableau 4.1 décrit les claims.</p>
<div class="tblwrap atomic">
  <div class="tcap"><span class="cap-num">Tableau 4.1</span> — Claims du JWT CampusFlow</div>
  <table class="tbl">
    <thead><tr><th style="width:15%">Claim</th><th style="width:46%">Signification</th><th>Présence</th></tr></thead>
    <tbody>
      <tr><td><code>sub</code></td><td>Email de l'utilisateur (identifiant de connexion)</td><td>Toujours</td></tr>
      <tr><td><code>uid</code></td><td>Identifiant du compte (<code>User.id</code>)</td><td>Toujours</td></tr>
      <tr><td><code>role</code></td><td>Rôle : <code>ADMIN</code>, <code>PROFESSOR</code> ou <code>STUDENT</code></td><td>Toujours</td></tr>
      <tr><td><code>sid</code></td><td>Identifiant du dossier étudiant (<code>Student.id</code>) utilisé par les contrôles de propriété</td><td>Comptes STUDENT</td></tr>
      <tr><td><code>pid</code></td><td>Identifiant du dossier professeur (<code>Professor.id</code>)</td><td>Comptes PROFESSOR</td></tr>
      <tr><td><code>iat</code></td><td>Date d'émission</td><td>Toujours</td></tr>
      <tr><td><code>exp</code></td><td>Date d'expiration (émission + 24 h)</td><td>Toujours</td></tr>
    </tbody>
  </table>
</div>
<p>Le jeton est renvoyé dans la réponse de connexion avec <code>tokenType: Bearer</code>, <code>expiresIn: 86400000</code> et les informations de l'utilisateur (identifiant, email, rôle, prénom, nom). La figure 4.1 montre cette réponse réelle dans Swagger UI. Le même jeton est ensuite attendu dans l'en-tête <code>Authorization: Bearer &lt;jeton&gt;</code>. Le <code>JwtService</code> du module <code>common-jwt</code> est partagé par tous les services : chaque service vérifie la signature et l'expiration localement, sans appeler auth-service à chaque requête. L'endpoint <code>POST /api/auth/validate</code> permet en outre de vérifier un jeton à la demande.</p>

<figure class="figure atomic">
  <img class="shot" src="../screenshots/swagger-01-auth-login.png" alt="Connexion via Swagger auth-service">
  <figcaption><span class="cap-num">Figure 4.1</span> — Swagger auth-service : réponse 200 de <code>POST /api/auth/login</code> pour le compte administrateur (jeton tronqué à l'écran, <code>tokenType Bearer</code>, <code>expiresIn 86400000</code>)</figcaption>
</figure>

<h2>4.2 Contrôle d'accès en profondeur</h2>
<h3>4.2.1 Trois niveaux de contrôle</h3>
<p>L'autorisation est vérifiée à trois niveaux complémentaires, de sorte qu'un contournement de la passerelle ne suffit pas à accéder aux données :</p>
<ol>
  <li><strong>À l'entrée (gateway-service).</strong> Le filtre global <code>JwtAuthenticationGatewayFilter</code> exige un jeton Bearer valide et non expiré pour toute requête non publique. Sans en-tête, il répond 401 avec le message <em>« Missing or invalid Authorization header: a Bearer JWT token is required »</em> ; avec un jeton invalide ou expiré, <em>« Invalid or expired JWT token »</em>.</li>
  <li><strong>Dans chaque service (règles déclaratives).</strong> Chaque service est configuré comme une ressource stateless : <code>SessionCreationPolicy.STATELESS</code>, CSRF désactivé (API sans session), filtre <code>JwtAuthenticationFilter</code> qui valide à nouveau le jeton et place une authentification dont l'autorité est <code>ROLE_&lt;rôle&gt;</code>. Les autorisations sont exprimées dans <code>SecurityConfig</code> par des règles <code>authorizeHttpRequests</code> (méthode HTTP + chemin → rôle requis). Les échecs renvoient un objet <code>ApiError</code> JSON via <code>RestAuthenticationEntryPoint</code> (401 : <em>« Authentication required: missing, invalid or expired JWT token »</em>) et <code>RestAccessDeniedHandler</code> (403 : <em>« Access denied: insufficient permissions for this resource »</em>).</li>
  <li><strong>Dans le code métier (contrôles de propriété).</strong> Les règles d'URL ne suffisent pas à exprimer « chacun ne voit que ce qui le concerne » : les services utilisent <code>SecurityUtils.getCurrentUser()</code> pour comparer l'identité du jeton aux données demandées et lèvent une <code>ForbiddenException</code> (403) avec un message explicite en cas de violation.</li>
</ol>
<p>Les chemins techniques (<code>/swagger-ui.html</code>, <code>/swagger-ui/**</code>, <code>/v3/api-docs/**</code>, <code>/actuator/**</code>, <code>/error</code>) restent accessibles sans jeton afin de permettre la consultation de la documentation et des sondes de santé ; ces chemins ne donnent accès à aucune donnée métier.</p>

<h3>4.2.2 Matrice d'accès des API</h3>
<p>Le tableau 4.2 synthétise les règles réellement déclarées dans les huit services, complétées par les contrôles de propriété du code métier.</p>
<div class="tblwrap atomic">
  <div class="tcap"><span class="cap-num">Tableau 4.2</span> — Matrice d'accès aux API (règles <code>SecurityConfig</code> + contrôles de propriété)</div>
  <table class="tbl small tight">
    <thead><tr><th style="width:21%">Ressource / opération</th><th class="c" style="width:7%">ADMIN</th><th class="c" style="width:11%">PROFESSOR</th><th class="c" style="width:10%">STUDENT</th><th style="width:51%">Règle complémentaire dans le service</th></tr></thead>
    <tbody>
      <tr><td><code>/api/auth/login|register|validate</code></td><td class="c">public</td><td class="c">public</td><td class="c">public</td><td>Register : ADMIN refusé (403) ; login : compte désactivé refusé (403)</td></tr>
      <tr><td><code>/api/auth/users/**</code></td><td class="c">oui</td><td class="c">non</td><td class="c">non</td><td><code>GET/PUT /users/{id}</code> : ADMIN ou propriétaire ; <code>enabled</code> modifiable par ADMIN seul</td></tr>
      <tr><td><code>/api/students</code> (création, modification, suppression)</td><td class="c">oui</td><td class="c">non</td><td class="c">non</td><td>—</td></tr>
      <tr><td><code>GET /api/students/{id}</code></td><td class="c">oui</td><td class="c">oui</td><td class="c">soi-même</td><td>Un étudiant ne consulte que sa propre fiche (« A student can only consult their own information »)</td></tr>
      <tr><td><code>/api/professors/**</code>, référentiel académique</td><td class="c">écritures</td><td class="c">lecture</td><td class="c">lecture</td><td>Écritures (POST/PUT/DELETE) réservées à ADMIN</td></tr>
      <tr><td><code>POST /api/attendance</code></td><td class="c">non</td><td class="c">oui</td><td class="c">non</td><td>Professeur titulaire de la séance (via academic-service) ; étudiant membre du groupe de la séance</td></tr>
      <tr><td><code>PUT /api/attendance/{id}</code></td><td class="c">oui</td><td class="c">ses séances</td><td class="c">non</td><td>Un étudiant ne modifie jamais un statut ; un professeur ne modifie que ses séances</td></tr>
      <tr><td><code>PUT /api/attendance/{id}/excuse</code>, <code>DELETE</code></td><td class="c">oui</td><td class="c">non</td><td class="c">non</td><td>Marquage <code>EXCUSED</code> réservé à ADMIN (appelé par justification-service avec le jeton de l'administrateur)</td></tr>
      <tr><td><code>GET /api/attendance</code>, <code>/stats/at-risk</code></td><td class="c">oui</td><td class="c">non</td><td class="c">non</td><td>—</td></tr>
      <tr><td><code>GET /api/attendance/stats/**</code>, <code>/course|group|session/**</code></td><td class="c">oui</td><td class="c">oui</td><td class="c">non</td><td>Un professeur ne consulte que les présences de ses propres séances</td></tr>
      <tr><td><code>GET /api/attendance/{id}</code>, <code>/student/{id}/**</code></td><td class="c">oui</td><td class="c">oui</td><td class="c">soi-même</td><td>« A student can only consult their own attendance records »</td></tr>
      <tr><td><code>POST /api/justifications</code></td><td class="c">non</td><td class="c">non</td><td class="c">oui</td><td>L'étudiant ne justifie que ses propres absences (vérifié via attendance-service)</td></tr>
      <tr><td><code>GET /api/justifications</code>, <code>PUT /{id}/approve|reject</code></td><td class="c">oui</td><td class="c">non</td><td class="c">non</td><td>Seul ADMIN décide ; l'approbation déclenche l'appel <code>PUT /excuse</code> puis l'événement de décision</td></tr>
      <tr><td><code>GET /api/justifications/{id}</code>, <code>/file</code>, <code>/history</code>, <code>/student/{id}</code></td><td class="c">oui</td><td class="c">non</td><td class="c">les siennes</td><td>Un étudiant ne consulte que ses propres justificatifs</td></tr>
      <tr><td><code>GET /api/notifications/**</code></td><td class="c">ADMIN ou étudiant ciblé</td><td class="c">destinataire</td><td class="c">les siennes</td><td>ADMIN : notifications ADMIN ou d'un étudiant donné ; PROFESSOR : celles dont il est destinataire ; STUDENT : les siennes</td></tr>
      <tr><td><code>POST /api/notifications</code></td><td class="c">oui</td><td class="c">oui</td><td class="c">non</td><td>Création manuelle de notifications (type <code>INFO</code> et suivants)</td></tr>
      <tr><td><code>/api/reports/**</code></td><td class="c">oui</td><td class="c">non</td><td class="c">non</td><td>Réservé à ADMIN (<code>hasRole("ADMIN")</code> sur tout le préfixe)</td></tr>
    </tbody>
  </table>
</div>

<h3>4.2.3 Preuves d'exécution</h3>
<p>Les figures 4.2 à 4.4 montrent les contrôles réels dans Swagger UI. La figure 4.2 présente le dialogue d'autorisation OpenAPI (<code>bearerAuth</code>, schéma HTTP Bearer) dans lequel le jeton est saisi après connexion. La figure 4.3 montre un étudiant authentifié qui tente de consulter la présence n° 1 d'un autre étudiant : la réponse est 403 avec le message de propriété renvoyé par attendance-service. La figure 4.4 montre un étudiant qui tente de modifier un statut de présence par <code>PUT /api/attendance/13</code> : la réponse est 403 <em>« Access denied: insufficient permissions for this resource »</em>, produite par la règle déclarative <code>hasAnyRole("PROFESSOR", "ADMIN")</code> avant même d'atteindre le code métier.</p>

<figure class="figure atomic">
  <img class="shot" src="../screenshots/swagger-02-authorize.png" alt="Dialogue d'autorisation Bearer dans Swagger">
  <figcaption><span class="cap-num">Figure 4.2</span> — Swagger : dialogue « Available authorizations » avec le schéma <code>bearerAuth</code> (HTTP Bearer) activé pour l'ensemble des API</figcaption>
</figure>

<figure class="figure atomic">
  <img class="shot" src="../screenshots/swagger-04-attendance-forbidden.png" alt="Refus 403 de consultation d'une présence par un étudiant">
  <figcaption><span class="cap-num">Figure 4.3</span> — Contrôle de propriété : un étudiant authentifié qui consulte la présence d'un autre étudiant reçoit 403 (« A student can only consult their own attendance records »)</figcaption>
</figure>

<figure class="figure atomic">
  <img class="shot" src="../screenshots/swagger-08-student-put-forbidden.png" alt="Refus 403 d'un étudiant tentant de modifier un statut de présence">
  <figcaption><span class="cap-num">Figure 4.4</span> — Règle déclarative : un étudiant qui tente <code>PUT /api/attendance/13</code> reçoit 403 (« Access denied: insufficient permissions for this resource »)</figcaption>
</figure>

<h2>4.3 Propagation du jeton et intégration Swagger</h2>
<p>Le jeton circule de bout en bout selon un principe simple : <em>l'utilisateur authentifié reste l'auteur de toutes les opérations, y compris celles effectuées par un service pour son compte</em>. Côté OpenAPI, chaque service expose un schéma de sécurité <code>bearerAuth</code> (type HTTP, schéma Bearer, format JWT) exploité par le bouton <em>Authorize</em> de Swagger UI (figure 4.2) : le jeton collé est ajouté automatiquement à chaque requête « Try it out ». Côté appels internes, le composant <code>FeignRequestInterceptor</code> (section 3.1.2) recopie l'en-tête <code>Authorization</code> de la requête entrante dans chaque appel OpenFeign. Deux conséquences vérifiées : un étudiant qui dépose un justificatif déclenche un appel à attendance-service portant <em>son</em> jeton, qui n'autorise la lecture que de ses propres absences ; un administrateur qui approuve un justificatif déclenche l'appel <code>PUT /api/attendance/{id}/excuse</code> portant <em>son</em> jeton, seul habilité à marquer une absence <code>EXCUSED</code>. Aucun service n'utilise de jeton technique ou de compte de service : les droits appliqués en aval sont exactement ceux de l'utilisateur à l'origine de la requête.</p>

<h2>4.4 Protection des données et limites</h2>
<ul>
  <li><strong>Mots de passe.</strong> Hachage BCrypt, jamais renvoyés dans les réponses (les DTO <code>UserResponse</code> n'exposent pas le champ <code>password</code>) ; la modification d'un mot de passe le ré-encode.</li>
  <li><strong>Secret JWT.</strong> Externalisé dans la configuration centralisée (<code>config-repo</code>), d'une longueur de 72 octets conformément aux exigences de HS512 ; il est identique dans tous les services puisqu'ils lisent la même source. Pour un déploiement réel, il devrait être fourni par variable d'environnement ou coffre-fort de secrets, et le dépôt de configuration ne devrait pas contenir la valeur en clair : c'est une limite assumée du cadre de démonstration local.</li>
  <li><strong>Injection.</strong> Tous les accès en base passent par Spring Data JPA (requêtes paramétrées) ; les entrées sont validées par Bean Validation avant d'atteindre les services.</li>
  <li><strong>API sans état.</strong> Aucune session HTTP, CSRF désactivé (pertinent sans cookies de session), CORS ouvert à toutes origines pour permettre les essais locaux depuis Swagger et les scripts — configuration volontairement permissive à restreindre dès qu'un frontend officiel sera défini.</li>
  <li><strong>Fichiers justificatifs.</strong> Stockés en base (<code>fileData</code>) et servis uniquement via l'endpoint <code>GET /api/justifications/{id}/file</code>, contrôlé par rôle et propriété ; des limites de taille sont appliquées par la configuration multipart du service.</li>
  <li><strong>Validation renforcée.</strong> Les messages d'erreur 401 et 403 sont homogènes (objet <code>ApiError</code>), et la passerelle comme les services refusent un jeton expiré, malformé ou signé avec une autre clé.</li>
</ul>

<h2>4.5 Conclusion du chapitre</h2>
<p>Le JWT personnalisé fournit une authentification sans état et vérifiable localement par chaque service ; l'autorisation combine des règles déclaratives par rôle, des contrôles de propriété dans le code métier et une propagation fidèle du jeton dans les appels Feign. Les scénarios 401 (jeton absent), 403 (rôle insuffisant) et 403 (donnée d'autrui) sont couverts à la fois par les tests automatisés (310 tests Maven dont 11 pour <code>common-security</code> et 7 pour le filtre de la passerelle) et par le scénario de démonstration.</p>
`);
