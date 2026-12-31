window.RAPPORT_PARTS = window.RAPPORT_PARTS || [];
window.RAPPORT_PARTS.push(`
<h1 class="chapter" data-toc="Chapitre 1 — Introduction"><span class="chnum">Chapitre 1</span>Introduction</h1>

<h2>1.1 Contexte et problématique</h2>
<p>Le suivi de l'assiduité est un besoin central des établissements d'enseignement supérieur : les équipes pédagogiques doivent enregistrer la présence des étudiants à chaque séance, distinguer les retards et les absences, traiter les justificatifs déposés par les étudiants, alerter lorsque le taux d'absence d'un étudiant dépasse un seuil et produire des statistiques fiables par étudiant, par groupe, par matière ou sur une période donnée.</p>
<p>Une application monolithique classique répond à ces besoins mais couple fortement des domaines qui évoluent à des rythmes différents (référentiel académique, présences, justificatifs, notifications, rapports). Le projet <strong>CampusFlow</strong> choisit au contraire une <strong>architecture microservices</strong> : chaque domaine possède son propre service, sa propre base de données et son propre cycle de vie, ce qui impose de résoudre explicitement trois problèmes techniques : la <strong>découverte et le routage</strong> des services, la <strong>communication</strong> entre services (synchrone lorsque la réponse est nécessaire pour décider, asynchrone lorsque le traitement peut être différé) et la <strong>sécurité</strong> de bout en bout avec un utilisateur authentifié une seule fois.</p>

<h2>1.2 Objectifs du projet</h2>
<ul>
  <li>Mettre en place une architecture microservices <strong>Spring Boot 4.2.0 / Spring Cloud 2026.0.0</strong> sous Java 17 : configuration centralisée (config-service), découverte Eureka (discovery-service) et passerelle API à routage dynamique <code>lb://</code> (gateway-service).</li>
  <li>Assurer une <strong>communication synchrone réelle</strong> entre services avec OpenFeign (validation croisée des données avant écriture, enrichissement des rapports) et une <strong>communication asynchrone réelle</strong> avec RabbitMQ (création d'absences et décision de justificatif → notifications persistées et consultables par API REST).</li>
  <li>Sécuriser l'ensemble avec un <strong>JWT personnalisé</strong> (enregistrement, connexion, hachage BCrypt, rôles ADMIN / PROFESSOR / STUDENT, autorisations par service, contrôles de propriété, propagation du jeton, intégration Swagger Bearer).</li>
  <li>Couvrir les fonctionnalités métier : étudiants, professeurs, départements, classes, groupes, matières, séances et emplois du temps, présences, absences et retards, justificatifs avec validation ou refus, notifications, taux d'absence automatique, statistiques et rapports.</li>
  <li>Vérifier le fonctionnement par des <strong>tests automatisés</strong> et par un <strong>scénario de démonstration Swagger en 20 étapes</strong>, sans simuler ni coder en dur les communications.</li>
</ul>

<h2>1.3 Périmètre et contraintes</h2>
<p>Le projet est <strong>exclusivement backend</strong> : aucun frontend n'est développé, conformément aux consignes. L'interface de démonstration est <strong>Swagger UI</strong>, exposée par chacun des huit services métier. Les services sont des API REST JSON sans état, persistés dans MySQL (une base par service) et déployables localement (MySQL 8.4 et RabbitMQ 4 via Docker pour le broker).</p>
<p>Les règles métier structurantes suivantes sont implémentées et vérifiées :</p>
<ul>
  <li>un professeur ne saisit de présence que pour les séances dont il est le titulaire ; un étudiant ne peut ni consulter le dossier d'un autre étudiant ni modifier son propre statut de présence ;</li>
  <li>un enregistrement de présence est unique pour un couple (étudiant, séance) ; l'étudiant doit appartenir au groupe de la séance ;</li>
  <li>seul un administrateur approuve ou rejette un justificatif ; l'approbation transforme l'absence concernée en absence justifiée (<code>EXCUSED</code>) et notifie l'étudiant ;</li>
  <li>le taux d'absence est calculé automatiquement et un étudiant est signalé « à risque » au-delà du seuil configuré (25 %) ; les absences justifiées et injustifiées sont distinguées dans les statistiques.</li>
</ul>

<h2>1.4 Exigences fonctionnelles couvertes</h2>
<p>Le tableau 1.1 met en correspondance chaque exigence fonctionnelle avec les services qui la portent et la preuve d'exécution associée dans ce rapport.</p>
<div class="tblwrap atomic">
  <div class="tcap"><span class="cap-num">Tableau 1.1</span> — Exigences fonctionnelles, services porteurs et preuves</div>
  <table class="tbl tight">
    <thead><tr><th style="width:27%">Exigence</th><th style="width:31%">Service(s) porteur(s)</th><th>Preuve dans le rapport</th></tr></thead>
    <tbody>
      <tr><td>Gestion des étudiants et de leur groupe</td><td>student-service (+ academic-service)</td><td>Ch. 2 (modèle), Ch. 5 (20 étapes, tests)</td></tr>
      <tr><td>Gestion des professeurs, départements, classes, groupes, matières</td><td>professor-service, academic-service</td><td>Ch. 2, Ch. 3 (Feign), Ch. 5</td></tr>
      <tr><td>Séances et emploi du temps</td><td>academic-service</td><td>Fig. 5.1, Fig. 5.2</td></tr>
      <tr><td>Saisie des présences, absences, retards (professeur titulaire uniquement)</td><td>attendance-service (+ academic, student via Feign)</td><td>Ch. 2, Ch. 3, Fig. 4.3</td></tr>
      <tr><td>Dépôt, validation et refus des justificatifs (décision ADMIN)</td><td>justification-service (+ attendance via Feign)</td><td>Ch. 3, Fig. 5.3</td></tr>
      <tr><td>Notifications persistées et consultables par REST</td><td>notification-service (consommateur RabbitMQ)</td><td>Fig. 3.4, Fig. 3.5, Fig. 3.6</td></tr>
      <tr><td>Taux d'absence automatique, signalement « à risque », distinction justifiée / injustifiée</td><td>attendance-service, report-service</td><td>Fig. 5.4, scénario 20 étapes</td></tr>
      <tr><td>Statistiques et rapports (étudiant, groupe, matières, période, historique)</td><td>report-service (+ attendance, academic, student via Feign)</td><td>Ch. 3 (Tableau 3.1), Ch. 5</td></tr>
      <tr><td>Sécurité JWT, rôles et propagation du jeton</td><td>auth-service, common-jwt, common-security, tous les services</td><td>Ch. 4, Fig. 4.1 à 4.4</td></tr>
      <tr><td>Configuration centralisée, découverte, routage dynamique</td><td>config-service, discovery-service, gateway-service</td><td>Fig. 2.2, Fig. 2.3</td></tr>
      <tr><td>Documentation interactive et démonstration</td><td>Swagger UI sur les 8 services métier</td><td>Ch. 5, Fig. 5.1 à 5.4</td></tr>
    </tbody>
  </table>
</div>

<h2>1.5 Organisation du rapport</h2>
<p>Le <strong>chapitre 2</strong> décrit l'architecture globale, l'infrastructure de configuration, de découverte et de routage, les choix technologiques, le modèle de données (diagrammes de classes UML) et l'architecture en couches. Le <strong>chapitre 3</strong> détaille les communications synchrones OpenFeign et asynchrones RabbitMQ : producteurs, consommateur, topologie, format des messages, idempotence, gestion des erreurs et DLQ. Le <strong>chapitre 4</strong> présente la sécurité : JWT personnalisé, contrôle d'accès, propagation du jeton et protection des données. Le <strong>chapitre 5</strong> rend compte de la réalisation, de l'API REST documentée, du scénario de démonstration en 20 étapes, des tests automatisés et des difficultés rencontrées. La conclusion générale dresse le bilan, explicite les limites et ouvre des perspectives.</p>
`);
