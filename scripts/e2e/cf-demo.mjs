// CampusFlow - scenario de demonstration en 20 etapes (API reelle, equivalente Swagger).
// Prerequis : infrastructure + 11 services demarres, base fraichement reinitialisee (seed uniquement).
// Usage : node scripts/e2e/cf-demo.mjs   (DEMO_OUT pour le fichier JSON de captures, CAMPUSFLOW_* pour surcharger les URLs)

import fs from 'node:fs';

const PORTS = { config: 8888, eureka: 8761, gateway: 8080, auth: 8081, student: 8082, professor: 8083, academic: 8084, attendance: 8085, justification: 8086, notification: 8087, report: 8088 };
const HOST = process.env.CAMPUSFLOW_HOST || 'localhost';
const url = (svc, path) => `http://${HOST}:${PORTS[svc]}${path}`;
const RABBIT_API = process.env.RABBITMQ_API || 'http://localhost:15672/api';
const RABBIT_AUTH = 'Basic ' + Buffer.from(`${process.env.RABBITMQ_USER || 'campusflow'}:${process.env.RABBITMQ_PASS || 'campusflow'}`).toString('base64');
const OUT = process.env.DEMO_OUT || 'demo-run.json';

let passed = 0;
let failed = 0;
const failures = [];
const steps = [];
let current = null;

function brief(data) {
  if (data === undefined || data === null) return String(data);
  if (Buffer.isBuffer(data)) return `<buffer ${data.length} bytes>`;
  if (typeof data === 'string') return data.slice(0, 300);
  const s = JSON.stringify(data);
  return s.length > 400 ? s.slice(0, 400) + '...' : s;
}

function redact(v) {
  if (Array.isArray(v)) return v.map(x => redact(x));
  if (v && typeof v === 'object') {
    const o = {};
    for (const [k, val] of Object.entries(v)) {
      if (MASKED_KEYS.has(k) && typeof val === 'string') {
        o[k] = '<masque>';
      } else if ((k === 'token' || k === 'accessToken') && typeof val === 'string' && val.length > 30) {
        o[k] = val.slice(0, 16) + '...<tronque>';
      } else {
        o[k] = redact(val);
      }
    }
    return o;
  }
  if (typeof v === 'string' && v.length > 6000) return v.slice(0, 6000) + '...[tronque]';
  return v;
}

const MASKED_KEYS = new Set(['campusflow.security.jwt.secret', 'spring.datasource.password', 'spring.rabbitmq.password']);

function begin(n, title) {
  current = { step: n, title, checks: [], captures: {} };
  steps.push(current);
  console.log(`\n=== Etape ${n} - ${title} ===`);
}

function ok(name, cond, details = '') {
  if (cond) {
    passed++;
    current.checks.push({ name, ok: true });
    console.log(`  PASS  ${name}`);
  } else {
    failed++;
    const line = `Etape ${current.step}: ${name}${details ? ' :: ' + details : ''}`;
    failures.push(line);
    current.checks.push({ name, ok: false, details });
    console.log(`  FAIL  ${name}${details ? ' :: ' + details : ''}`);
  }
  return cond;
}

function eq(name, actual, expected) {
  return ok(name, actual === expected, `attendu ${JSON.stringify(expected)}, obtenu ${JSON.stringify(actual)}`);
}

function sanitizeUrl(u) {
  return String(u || '').replace(/([?&](?:token|access_token)=)[^&]*/gi, '$1<jeton-tronque>');
}

function keep(name, res) {
  current.captures[name] = { method: res.method, url: sanitizeUrl(res.url), status: res.status, contentType: res.contentType, body: redact(res.data) };
}

async function call(svc, method, path, { token, body, form, headers = {}, query } = {}) {
  const h = { ...headers };
  if (token) h['Authorization'] = `Bearer ${token}`;
  let payload;
  if (form) {
    payload = form;
  } else if (body !== undefined) {
    h['Content-Type'] = 'application/json';
    payload = JSON.stringify(body);
  }
  const fullPath = query ? path + '?' + new URLSearchParams(query).toString() : path;
  const target = url(svc, fullPath);
  const res = await fetch(target, { method, headers: h, body: payload });
  const ct = (res.headers.get('content-type') || '').toLowerCase();
  let data;
  if (ct.includes('json')) {
    try { data = await res.json(); } catch { data = null; }
  } else if (ct.includes('pdf') || ct.includes('png') || ct.includes('jpeg') || ct.includes('octet')) {
    data = Buffer.from(await res.arrayBuffer());
  } else {
    const text = await res.text();
    try { data = JSON.parse(text); } catch { data = text; }
  }
  return { method, url: target, status: res.status, data, headers: res.headers, contentType: res.headers.get('content-type') || '' };
}

async function rabbit(method, path, body) {
  const res = await fetch(RABBIT_API + path, {
    method,
    headers: { Authorization: RABBIT_AUTH, ...(body !== undefined ? { 'Content-Type': 'application/json' } : {}) },
    body: body !== undefined ? JSON.stringify(body) : undefined
  });
  const text = await res.text();
  let data;
  try { data = text ? JSON.parse(text) : null; } catch { data = text; }
  return { status: res.status, data };
}

const sleep = ms => new Promise(r => setTimeout(r, ms));

async function poll(fn, predicate, timeoutMs = 15000, intervalMs = 400) {
  const deadline = Date.now() + timeoutMs;
  let last;
  while (Date.now() < deadline) {
    try { last = await fn(); } catch { last = undefined; }
    if (last !== undefined && predicate(last)) return last;
    await sleep(intervalMs);
  }
  return last;
}

function login(email, password) {
  return call('auth', 'POST', '/api/auth/login', { body: { email, password } });
}

const PDF = Buffer.from('%PDF-1.4\n1 0 obj<</Type/Catalog>>endobj\n% CampusFlow - certificat medical de demonstration\n%%EOF\n');

function justificationForm(attendanceId, reason, content, filename, type) {
  const fd = new FormData();
  fd.append('attendanceId', String(attendanceId));
  if (reason) fd.append('reason', reason);
  fd.append('file', new Blob([content], { type }), filename);
  return fd;
}

const EUREKA_APPS = {
  'AUTH-SERVICE': 8081, 'STUDENT-SERVICE': 8082, 'PROFESSOR-SERVICE': 8083, 'ACADEMIC-SERVICE': 8084,
  'ATTENDANCE-SERVICE': 8085, 'JUSTIFICATION-SERVICE': 8086, 'NOTIFICATION-SERVICE': 8087,
  'REPORT-SERVICE': 8088, 'GATEWAY-SERVICE': 8080
};

async function main() {
  // ---------- Etape 1 ----------
  begin(1, 'Config Server : configuration centralisee');
  const cfgAcademic = await call('config', 'GET', '/academic-service/default');
  eq('GET http://localhost:8888/academic-service/default -> 200', cfgAcademic.status, 200);
  eq('nom du service servi', cfgAcademic.data.name, 'academic-service');
  const src = cfgAcademic.data.propertySources && cfgAcademic.data.propertySources[0] && cfgAcademic.data.propertySources[0].source;
  ok('port 8084 et datasource servis par le Config Server', !!src && src['server.port'] === 8084 && String(src['spring.datasource.url']).includes('campusflow_academic'), brief(src));
  ok('le Config Server lit le depot config-repo (Git/classpath)', cfgAcademic.data.propertySources.some(p => /config-repo\/academic-service\.yml/.test(p.name)), cfgAcademic.data.propertySources.map(p => p.name).join(', '));
  keep('configAcademic', cfgAcademic);
  const cfgApp = await call('config', 'GET', '/application/default');
  eq('GET http://localhost:8888/application/default -> 200', cfgApp.status, 200);
  const appSrc = cfgApp.data.propertySources && cfgApp.data.propertySources[0] && cfgApp.data.propertySources[0].source;
  ok('configuration commune servie (JWT + seuil d\'absence + Jackson 2)', !!appSrc && !!appSrc['campusflow.security.jwt.secret'] && appSrc['campusflow.attendance.absence-threshold-percent'] === 25, brief(Object.keys(appSrc || {}).slice(0, 20)));
  keep('configApplication', cfgApp);

  // ---------- Etape 2 ----------
  begin(2, 'Discovery Server (Eureka) : enregistrement des services');
  const apps = await call('eureka', 'GET', '/eureka/apps', { headers: { Accept: 'application/json' } });
  eq('GET http://localhost:8761/eureka/apps (Accept: application/json) -> 200', apps.status, 200);
  const appList = (apps.data.applications && apps.data.applications.application) || [];
  const appSummary = appList.map(a => {
    const i = a.instance[0];
    return { name: a.name, status: i.status, hostName: i.hostName, ipAddr: i.ipAddr, port: i.port['$'], instanceId: i.instanceId };
  }).sort((x, y) => x.port - y.port);
  keep('eurekaApps', { ...apps, data: { applications: appSummary } });
  eq('9 applications enregistrees', appSummary.length, 9);
  for (const [name, port] of Object.entries(EUREKA_APPS)) {
    const found = appSummary.find(a => a.name === name);
    ok(`${name} UP sur le port ${port}`, !!found && found.status === 'UP' && found.port === port, brief(found));
  }
  console.log('  Tableau de bord : http://localhost:8761');

  // ---------- Etape 3 ----------
  begin(3, 'Gateway : routage dynamique via Eureka (lb://)');
  const gwLogin = await call('gateway', 'POST', '/api/auth/login', { body: { email: 'admin@campusflow.com', password: 'Admin@123' } });
  eq('POST http://localhost:8080/api/auth/login (routage lb://auth-service) -> 200', gwLogin.status, 200);
  const adminTok = gwLogin.data.token;
  ok('jeton ADMIN recu via la passerelle', typeof adminTok === 'string' && adminTok.split('.').length === 3 && gwLogin.data.role === 'ADMIN');
  const gwAnon = await call('gateway', 'GET', '/api/students');
  eq('GET http://localhost:8080/api/students sans jeton -> 401 (filtre JWT de la passerelle)', gwAnon.status, 401);
  ok('message du filtre global', gwAnon.data && gwAnon.data.status === 401 && /Bearer JWT/.test(gwAnon.data.message || ''), brief(gwAnon.data));
  keep('gatewayUnauthorized', gwAnon);
  const gwStudents = await call('gateway', 'GET', '/api/students', { token: adminTok });
  eq('GET http://localhost:8080/api/students avec jeton (lb://student-service) -> 200', gwStudents.status, 200);
  eq('6 etudiants du seed via la passerelle', Array.isArray(gwStudents.data) ? gwStudents.data.length : -1, 6);
  const gwTimetable = await call('gateway', 'GET', '/api/sessions/timetable', { token: adminTok, query: { groupId: 1, from: '2026-12-14', to: '2026-12-18' } });
  eq('GET http://localhost:8080/api/sessions/timetable?... (lb://academic-service) -> 200', gwTimetable.status, 200);
  eq('3 seances du groupe 1 sur la semaine via la passerelle', gwTimetable.data.totalSessions, 3);
  keep('gatewayStudents', { ...gwStudents, data: { count: gwStudents.data.length, first: gwStudents.data[0] } });
  keep('gatewayTimetable', gwTimetable);

  // ---------- Etape 4 ----------
  begin(4, 'Comptes : creation d\'un administrateur et regle d\'inscription');
  const demoAdmin = await call('auth', 'POST', '/api/auth/users', { token: adminTok, body: { email: 'demo.admin@campusflow.com', password: 'Admin@123', firstName: 'Demo', lastName: 'Admin', role: 'ADMIN' } });
  eq('POST http://localhost:8081/api/auth/users (ADMIN) -> 201', demoAdmin.status, 201);
  eq('identifiant du nouveau compte', demoAdmin.data.id, 10);
  eq('role ADMIN', demoAdmin.data.role, 'ADMIN');
  ok('aucun mot de passe ni hash dans la reponse', !('password' in demoAdmin.data) && !('passwordHash' in demoAdmin.data), brief(demoAdmin.data));
  keep('createAdminUser', demoAdmin);
  const regAdmin = await call('auth', 'POST', '/api/auth/register', { body: { email: 'intrus@campusflow.com', password: 'Student@123', firstName: 'Intrus', lastName: 'Test', role: 'ADMIN' } });
  eq('POST http://localhost:8081/api/auth/register avec role ADMIN -> 403', regAdmin.status, 403);
  eq('message de refus', regAdmin.data.message, 'Public registration cannot create ADMIN accounts');
  keep('registerAdminForbidden', regAdmin);

  // ---------- Etape 5 ----------
  begin(5, 'Securite : authentification, JWT et Authorize Swagger');
  const loginAdmin = await call('auth', 'POST', '/api/auth/login', { body: { email: 'admin@campusflow.com', password: 'Admin@123' } });
  eq('POST http://localhost:8081/api/auth/login (admin@campusflow.com) -> 200', loginAdmin.status, 200);
  const tokenAdmin = loginAdmin.data.token;
  eq('tokenType', loginAdmin.data.tokenType, 'Bearer');
  eq('duree de validite (ms)', loginAdmin.data.expiresIn, 86400000);
  eq('role', loginAdmin.data.role, 'ADMIN');
  eq('userId', loginAdmin.data.userId, 1);
  const jwtHeader = JSON.parse(Buffer.from(tokenAdmin.split('.')[0], 'base64url').toString());
  const jwtClaims = JSON.parse(Buffer.from(tokenAdmin.split('.')[1], 'base64url').toString());
  eq('algorithme de signature', jwtHeader.alg, 'HS512');
  ok('claims uid=1, role=ADMIN, sub=admin@campusflow.com, exp present', jwtClaims.uid === 1 && jwtClaims.role === 'ADMIN' && jwtClaims.sub === 'admin@campusflow.com' && typeof jwtClaims.exp === 'number', brief(jwtClaims));
  keep('loginAdmin', { ...loginAdmin, data: { ...loginAdmin.data, token: 'eyJhbGciOiJIUzI1NiJ9.<payload>.<signature>' } });
  current.captures.jwtDecoded = { header: jwtHeader, claims: jwtClaims };
  const validate = await call('auth', 'GET', '/api/auth/validate', { query: { token: tokenAdmin } });
  eq('GET http://localhost:8081/api/auth/validate?token=... -> 200', validate.status, 200);
  ok('jeton valide (valid=true, userId=1, role=ADMIN)', validate.data.valid === true && validate.data.userId === 1 && validate.data.role === 'ADMIN' && validate.data.email === 'admin@campusflow.com', brief(validate.data));
  keep('validateToken', { ...validate, url: sanitizeUrl(validate.url), data: { ...validate.data } });
  const me = await call('auth', 'GET', '/api/auth/me', { token: tokenAdmin });
  eq('GET http://localhost:8081/api/auth/me (Bearer admin) -> 200', me.status, 200);
  eq('/me renvoie l\'administrateur', me.data.email, 'admin@campusflow.com');
  keep('me', me);
  const badLogin = await call('auth', 'POST', '/api/auth/login', { body: { email: 'admin@campusflow.com', password: 'MauvaisMotDePasse!' } });
  eq('POST /api/auth/login mauvais mot de passe -> 401', badLogin.status, 401);
  keep('loginBadPassword', badLogin);

  // ---------- Etape 6 ----------
  begin(6, 'Professeur : creation du profil et du compte');
  const prof = await call('professor', 'POST', '/api/professors', { token: tokenAdmin, body: { employeeNumber: 'MOR001', firstName: 'Claire', lastName: 'Moreau', email: 'claire.moreau@campusflow.com', phone: '+33 6 12 34 56 78', departmentId: 1 } });
  eq('POST http://localhost:8083/api/professors -> 201', prof.status, 201);
  eq('identifiant professeur', prof.data.id, 3);
  ok('profil professeur (departement 1, aucune matiere au depart)', prof.data.departmentId === 1 && Array.isArray(prof.data.subjectIds) && prof.data.subjectIds.length === 0, brief(prof.data));
  keep('createProfessor', prof);
  const profUser = await call('auth', 'POST', '/api/auth/users', { token: tokenAdmin, body: { email: 'claire.moreau@campusflow.com', password: 'Prof@123', firstName: 'Claire', lastName: 'Moreau', role: 'PROFESSOR', professorId: 3 } });
  eq('POST http://localhost:8081/api/auth/users (PROFESSOR, professorId=3) -> 201', profUser.status, 201);
  eq('compte professeur cree (id 11, role PROFESSOR, professorId 3)', `${profUser.data.id}|${profUser.data.role}|${profUser.data.professorId}`, '11|PROFESSOR|3');
  keep('createProfessorAccount', profUser);

  // ---------- Etape 7 ----------
  begin(7, 'Referentiel academique : matiere, affectation, groupe');
  const subject = await call('academic', 'POST', '/api/subjects', { token: tokenAdmin, body: { code: 'ARCH', name: 'Architecture logicielle', description: 'Microservices, Spring Cloud et communication distribuee', credits: 4, departmentId: 1 } });
  eq('POST http://localhost:8084/api/subjects -> 201', subject.status, 201);
  eq('matiere creee (id 4, code ARCH)', `${subject.data.id}|${subject.data.code}`, '4|ARCH');
  ok('matiere enrichie (departement, aucun professeur)', subject.data.departmentId === 1 && subject.data.departmentName === 'Informatique' && subject.data.professorIds.length === 0, brief(subject.data));
  keep('createSubject', subject);
  const assign = await call('academic', 'PUT', '/api/subjects/4/professors/3', { token: tokenAdmin });
  eq('PUT http://localhost:8084/api/subjects/4/professors/3 -> 200', assign.status, 200);
  ok('professeur 3 affecte a la matiere 4', Array.isArray(assign.data.professorIds) && assign.data.professorIds.includes(3), brief(assign.data));
  keep('assignProfessor', assign);
  const group = await call('academic', 'POST', '/api/groups', { token: tokenAdmin, body: { name: 'L3-INFO-C', capacity: 25, classId: 2 } });
  eq('POST http://localhost:8084/api/groups -> 201', group.status, 201);
  eq('groupe cree (id 4, L3-INFO-C)', `${group.data.id}|${group.data.name}`, '4|L3-INFO-C');
  ok('groupe rattache a la classe 2 (L3 Informatique, departement 1)', group.data.classId === 2 && group.data.className === 'L3 Informatique' && group.data.classLevel === 'L3' && group.data.departmentId === 1, brief(group.data));
  keep('createGroup', group);

  // ---------- Etape 8 ----------
  begin(8, 'Etudiants : creation des profils, des comptes et connexion');
  const student = await call('student', 'POST', '/api/students', { token: tokenAdmin, body: { studentNumber: 'ETU007', firstName: 'Ines', lastName: 'Laurent', email: 'ines.laurent@campusflow.com', phone: '+33 6 22 33 44 55', dateOfBirth: '2004-05-12', groupId: 4 } });
  eq('POST http://localhost:8082/api/students (ETU007) -> 201', student.status, 201);
  eq('etudiante creee (id 7, groupe 4)', `${student.data.id}|${student.data.groupId}`, '7|4');
  ok('profil etudiant complet (ETU007, groupe verifie via Feign academic-service)', student.data.studentNumber === 'ETU007' && student.data.firstName === 'Ines' && student.data.lastName === 'Laurent' && student.data.dateOfBirth === '2004-05-12', brief(student.data));
  keep('createStudent', student);
  const studentUser = await call('auth', 'POST', '/api/auth/users', { token: tokenAdmin, body: { email: 'ines.laurent@campusflow.com', password: 'Student@123', firstName: 'Ines', lastName: 'Laurent', role: 'STUDENT', studentId: 7 } });
  eq('POST http://localhost:8081/api/auth/users (STUDENT, studentId=7) -> 201', studentUser.status, 201);
  eq('compte etudiant cree (id 12, role STUDENT, studentId 7)', `${studentUser.data.id}|${studentUser.data.role}|${studentUser.data.studentId}`, '12|STUDENT|7');
  keep('createStudentAccount', studentUser);
  const loginInes = await login('ines.laurent@campusflow.com', 'Student@123');
  eq('POST /api/auth/login (ines.laurent@campusflow.com) -> 200', loginInes.status, 200);
  eq('jeton etudiant (role STUDENT, studentId 7)', `${loginInes.data.role}|${loginInes.data.studentId}`, 'STUDENT|7');
  const tokenInes = loginInes.data.token;
  keep('loginInes', { ...loginInes, data: { ...loginInes.data, token: 'eyJ...<tronque>' } });
  const student2 = await call('student', 'POST', '/api/students', { token: tokenAdmin, body: { studentNumber: 'ETU008', firstName: 'Lucas', lastName: 'Fontaine', email: 'lucas.fontaine@campusflow.com', phone: '+33 6 33 44 55 66', dateOfBirth: '2003-11-08', groupId: 4 } });
  eq('POST http://localhost:8082/api/students (ETU008) -> 201 (2e etudiant du groupe 4)', `${student2.status}|${student2.data.id}|${student2.data.groupId}`, '201|8|4');
  keep('createSecondStudent', student2);
  const studentUser2 = await call('auth', 'POST', '/api/auth/users', { token: tokenAdmin, body: { email: 'lucas.fontaine@campusflow.com', password: 'Student@123', firstName: 'Lucas', lastName: 'Fontaine', role: 'STUDENT', studentId: 8 } });
  eq('POST http://localhost:8081/api/auth/users (STUDENT, studentId=8) -> 201', studentUser2.status, 201);
  eq('compte etudiant cree (id 13, role STUDENT, studentId 8)', `${studentUser2.data.id}|${studentUser2.data.role}|${studentUser2.data.studentId}`, '13|STUDENT|8');
  keep('createSecondStudentAccount', studentUser2);
  const loginLucas = await login('lucas.fontaine@campusflow.com', 'Student@123');
  eq('POST /api/auth/login (lucas.fontaine@campusflow.com) -> 200', loginLucas.status, 200);
  eq('jeton etudiant (role STUDENT, studentId 8)', `${loginLucas.data.role}|${loginLucas.data.studentId}`, 'STUDENT|8');
  const tokenLucas = loginLucas.data.token;
  keep('loginLucas', { ...loginLucas, data: { ...loginLucas.data, token: 'eyJ...<tronque>' } });

  // ---------- Etape 9 ----------
  begin(9, 'Seance : creation d\'une seance pour le professeur 3 et le groupe 4');
  const sessionBody = { title: 'Architecture microservices - TP1', subjectId: 4, groupId: 4, professorId: 3, room: 'D404', date: '2026-12-22', startTime: '08:00:00', endTime: '10:00:00' };
  const session = await call('academic', 'POST', '/api/sessions', { token: tokenAdmin, body: sessionBody });
  eq('POST http://localhost:8084/api/sessions -> 201', session.status, 201);
  eq('seance creee (id 5)', session.data.id, 5);
  ok('seance enrichie (matiere ARCH, groupe L3-INFO-C, professeur 3, salle D404, 22/12/2026 08:00-10:00)',
    session.data.subjectCode === 'ARCH' && session.data.subjectName === 'Architecture logicielle' && session.data.groupId === 4 && session.data.groupName === 'L3-INFO-C' && session.data.professorId === 3 && session.data.room === 'D404' && session.data.date === '2026-12-22' && session.data.startTime === '08:00:00' && session.data.endTime === '10:00:00', brief(session.data));
  keep('createSession', session);
  const conflict = await call('academic', 'POST', '/api/sessions', { token: tokenAdmin, body: { ...sessionBody, title: 'Seance en conflit' } });
  eq('POST /api/sessions en conflit (meme professeur, meme creneau) -> 409', conflict.status, 409);
  ok('message de conflit explicite', /Schedule conflict: professor 3 already teaches session 'Architecture microservices - TP1' \(id 5\)/.test(conflict.data.message || ''), conflict.data.message);
  keep('sessionConflict', conflict);

  // ---------- Etape 10 ----------
  begin(10, 'Emploi du temps : consultation par groupe et par professeur');
  const ttGroup = await call('academic', 'GET', '/api/sessions/timetable', { token: tokenInes, query: { groupId: 4, from: '2026-12-21', to: '2026-12-25' } });
  eq('GET http://localhost:8084/api/sessions/timetable?groupId=4&from=2026-12-21&to=2026-12-25 (etudiante) -> 200', ttGroup.status, 200);
  ok('emploi du temps du groupe 4 : 1 seance le mardi 22/12/2026 (id 5)',
    ttGroup.data.groupId === 4 && ttGroup.data.groupName === 'L3-INFO-C' && ttGroup.data.totalSessions === 1 && ttGroup.data.days.length === 1 && ttGroup.data.days[0].date === '2026-12-22' && ttGroup.data.days[0].dayOfWeek === 'TUESDAY' && ttGroup.data.days[0].sessions[0].id === 5, brief(ttGroup.data));
  keep('timetableGroup', ttGroup);
  const loginClaire = await login('claire.moreau@campusflow.com', 'Prof@123');
  eq('POST /api/auth/login (claire.moreau@campusflow.com) -> 200', loginClaire.status, 200);
  eq('jeton professeur (role PROFESSOR, professorId 3)', `${loginClaire.data.role}|${loginClaire.data.professorId}`, 'PROFESSOR|3');
  const tokenClaire = loginClaire.data.token;
  const ttProf = await call('academic', 'GET', '/api/sessions/timetable', { token: tokenClaire, query: { professorId: 3, from: '2026-12-21', to: '2026-12-31' } });
  eq('GET http://localhost:8084/api/sessions/timetable?professorId=3&from=2026-12-21&to=2026-12-31 (professeur) -> 200', ttProf.status, 200);
  ok('emploi du temps du professeur 3 : 1 seance, groupe non filtre (groupId absent)',
    ttProf.data.professorId === 3 && ttProf.data.totalSessions === 1 && !('groupId' in ttProf.data) && ttProf.data.days[0].date === '2026-12-22' && ttProf.data.days[0].sessions[0].id === 5, brief(ttProf.data));
  keep('timetableProfessor', ttProf);
  const ttSeed = await call('academic', 'GET', '/api/sessions/timetable', { token: tokenInes, query: { groupId: 1, from: '2026-12-14', to: '2026-12-18' } });
  eq('GET /api/sessions/timetable?groupId=1&from=2026-12-14&to=2026-12-18 -> 200', ttSeed.status, 200);
  ok('emploi du temps du groupe 1 (seed) : 3 jours chronologiques LUNDI/MERCREDI/VENDREDI',
    ttSeed.data.totalSessions === 3 && ttSeed.data.days.length === 3 && ttSeed.data.days[0].date === '2026-12-14' && ttSeed.data.days[0].dayOfWeek === 'MONDAY' && ttSeed.data.days[1].date === '2026-12-16' && ttSeed.data.days[1].dayOfWeek === 'WEDNESDAY' && ttSeed.data.days[2].date === '2026-12-18' && ttSeed.data.days[2].dayOfWeek === 'FRIDAY', brief(ttSeed.data.days));
  keep('timetableSeedGroup1', ttSeed);

  // ---------- Etape 11 ----------
  begin(11, 'Presence : le professeur de la seance enregistre PRESENT');
  const att12 = await call('attendance', 'POST', '/api/attendance', { token: tokenClaire, body: { studentId: 7, sessionId: 5, status: 'PRESENT', note: 'Presente et a l\'heure' } });
  eq('POST http://localhost:8085/api/attendance -> 201', att12.status, 201);
  eq('presence creee (id 12)', att12.data.id, 12);
  ok('snapshot complet (student 7, session 5, matiere 4, groupe 4, 22/12/2026, PRESENT, recordedBy 3)',
    att12.data.studentId === 7 && att12.data.sessionId === 5 && att12.data.subjectId === 4 && att12.data.groupId === 4 && att12.data.sessionDate === '2026-12-22' && att12.data.status === 'PRESENT' && att12.data.recordedBy === 3 && !('justificationId' in att12.data), brief(att12.data));
  keep('createAttendancePresent', att12);
  const attRead = await call('attendance', 'GET', '/api/attendance/12', { token: tokenClaire });
  eq('GET http://localhost:8085/api/attendance/12 (professeur de la seance) -> 200', attRead.status, 200);
  const studentCheck = await call('student', 'GET', '/api/students/7', { token: tokenAdmin });
  eq('GET http://localhost:8082/api/students/7 -> 200 (profil utilise par attendance-service via Feign)', studentCheck.status, 200);
  ok('l\'etudiante 7 appartient bien au groupe 4 de la seance (student-service)', studentCheck.data.groupId === 4, brief(studentCheck.data));
  const sessionCheck = await call('academic', 'GET', '/api/sessions/5', { token: tokenClaire });
  eq('GET http://localhost:8084/api/sessions/5 -> 200 (seance utilisee par attendance-service via Feign)', sessionCheck.status, 200);
  ok('la seance 5 appartient au professeur 3 / groupe 4 / matiere 4 (academic-service)', sessionCheck.data.professorId === 3 && sessionCheck.data.groupId === 4 && sessionCheck.data.subjectId === 4, brief(sessionCheck.data));

  // ---------- Etape 12 ----------
  begin(12, 'Regles metier et communication synchrone (OpenFeign)');
  const loginSophie = await login('sophie.martin@campusflow.com', 'Prof@123');
  eq('POST /api/auth/login (sophie.martin@campusflow.com) -> 200', loginSophie.status, 200);
  const tokenSophie = loginSophie.data.token;
  const attOtherProf = await call('attendance', 'POST', '/api/attendance', { token: tokenSophie, body: { studentId: 7, sessionId: 5, status: 'PRESENT' } });
  eq('professeur 1 sur la seance du professeur 3 -> 403', attOtherProf.status, 403);
  ok('message : le professeur n\'est pas affecte a la seance', /Professor 1 is not authorized to record attendance for session 5/.test(attOtherProf.data.message || ''), attOtherProf.data.message);
  keep('attendanceOtherProfessorForbidden', attOtherProf);
  const attBadGroup = await call('attendance', 'POST', '/api/attendance', { token: tokenClaire, body: { studentId: 1, sessionId: 5, status: 'PRESENT' } });
  eq('etudiante 1 (groupe 1) dans la seance du groupe 4 -> 400', attBadGroup.status, 400);
  ok('message construit avec le nom recupere aupres de student-service (Feign) : "Student Alice Dupont (id 1) does not belong to the group of session 5"', attBadGroup.data.message === 'Student Alice Dupont (id 1) does not belong to the group of session 5', attBadGroup.data.message);
  keep('attendanceWrongGroup', attBadGroup);
  const attBadStudent = await call('attendance', 'POST', '/api/attendance', { token: tokenClaire, body: { studentId: 999, sessionId: 5, status: 'PRESENT' } });
  eq('etudiant 999 inexistant -> 404 (erreur 404 de student-service propagee par Feign)', attBadStudent.status, 404);
  eq('message : Student not found with id 999', attBadStudent.data.message, 'Student not found with id 999');
  keep('attendanceUnknownStudent', attBadStudent);
  const attDup = await call('attendance', 'POST', '/api/attendance', { token: tokenClaire, body: { studentId: 7, sessionId: 5, status: 'LATE' } });
  eq('doublon (etudiante 7 + seance 5 deja enregistres) -> 409', attDup.status, 409);
  eq('message : Attendance already recorded for student 7 and session 5', attDup.data.message, 'Attendance already recorded for student 7 and session 5');
  keep('attendanceDuplicate', attDup);

  // ---------- Etape 13 ----------
  begin(13, 'Absence : le professeur enregistre ABSENT pour le second etudiant et l\'evenement est publie');
  const ackBefore = await rabbit('GET', '/queues/%2F/notification.attendance.queue');
  const ackBeforeValue = (ackBefore.data && ackBefore.data.message_stats && ackBefore.data.message_stats.ack) || 0;
  const att13 = await call('attendance', 'POST', '/api/attendance', { token: tokenClaire, body: { studentId: 8, sessionId: 5, status: 'ABSENT', note: 'Absence non signalee' } });
  eq('POST http://localhost:8085/api/attendance (ABSENT, etudiant 8) -> 201', att13.status, 201);
  eq('absence creee (id 13)', att13.data.id, 13);
  eq('statut ABSENT enregistre', att13.data.status, 'ABSENT');
  ok('absence rattachee a l\'etudiant 8 / seance 5 / groupe 4 / 22-12-2026 (recordedBy 3)', att13.data.studentId === 8 && att13.data.sessionId === 5 && att13.data.groupId === 4 && att13.data.sessionDate === '2026-12-22' && att13.data.recordedBy === 3, brief(att13.data));
  keep('createAttendanceAbsent', att13);
  const ackAfter = await poll(() => rabbit('GET', '/queues/%2F/notification.attendance.queue'), r => r.status === 200 && ((r.data.message_stats && r.data.message_stats.ack) || 0) >= ackBeforeValue + 1, 15000, 500);
  const ackAfterValue = (ackAfter && ackAfter.data && ackAfter.data.message_stats && ackAfter.data.message_stats.ack) || 0;
  ok('le message attendance.created est publie sur RabbitMQ et acquitte par le consommateur (ack +1)', ackAfterValue >= ackBeforeValue + 1, `ack avant ${ackBeforeValue}, apres ${ackAfterValue}`);
  current.captures.queueAck = { before: ackBeforeValue, after: ackAfterValue };

  // ---------- Etape 14 ----------
  begin(14, 'RabbitMQ : exchange, files, routing keys, DLQ et message non traite');
  const exEvents = await rabbit('GET', '/exchanges/%2F/campusflow.events');
  eq('GET http://localhost:15672/api/exchanges/%2F/campusflow.events -> 200', exEvents.status, 200);
  ok('exchange topic durable campusflow.events', exEvents.data.type === 'topic' && exEvents.data.durable === true, brief(exEvents.data));
  keep('rabbitExchange', { status: exEvents.status, data: { name: exEvents.data.name, type: exEvents.data.type, durable: exEvents.data.durable, auto_delete: exEvents.data.auto_delete } });
  const exDlx = await rabbit('GET', '/exchanges/%2F/campusflow.dlx');
  eq('GET http://localhost:15672/api/exchanges/%2F/campusflow.dlx -> 200', exDlx.status, 200);
  ok('exchange topic durable campusflow.dlx (dead-letter)', exDlx.data.type === 'topic' && exDlx.data.durable === true, brief(exDlx.data));
  keep('rabbitDlx', { status: exDlx.status, data: { name: exDlx.data.name, type: exDlx.data.type, durable: exDlx.data.durable } });
  const queuesRes = await rabbit('GET', '/queues/%2F');
  const queues = Array.isArray(queuesRes.data) ? queuesRes.data : [];
  const queueSummary = queues.map(q => ({ name: q.name, durable: q.durable, consumers: q.consumers, messages: q.messages, messages_ready: q.messages_ready, arguments: q.arguments })).sort((a, b) => a.name.localeCompare(b.name));
  keep('rabbitQueues', { status: queuesRes.status, data: queueSummary });
  for (const [qName, dlqName] of [['notification.attendance.queue', 'notification.attendance.dlq'], ['notification.attendance-status.queue', 'notification.attendance-status.dlq'], ['notification.justification.queue', 'notification.justification.dlq']]) {
    const q = queues.find(x => x.name === qName);
    ok(`${qName} : durable, 1 consommateur, renvoi vers ${dlqName} (x-dead-letter-exchange=campusflow.dlx)`,
      !!q && q.durable === true && q.consumers === 1 && q.arguments && q.arguments['x-dead-letter-exchange'] === 'campusflow.dlx' && q.arguments['x-dead-letter-routing-key'] === dlqName, brief(q && { durable: q.durable, consumers: q.consumers, args: q.arguments }));
    const dlq = queues.find(x => x.name === dlqName);
    ok(`DLQ ${dlqName} declaree`, !!dlq && dlq.durable === true, brief(dlq && dlq.name));
  }
  const bindingsRes = await rabbit('GET', '/bindings/%2F');
  const bindings = Array.isArray(bindingsRes.data) ? bindingsRes.data : [];
  const bindingSummary = bindings.filter(b => b.source === 'campusflow.events' || b.source === 'campusflow.dlx').map(b => ({ source: b.source, destination: b.destination, destination_type: b.destination_type, routing_key: b.routing_key }));
  keep('rabbitBindings', { status: bindingsRes.status, data: bindingSummary });
  for (const [rk, dest] of [['attendance.created', 'notification.attendance.queue'], ['attendance.status.changed', 'notification.attendance-status.queue'], ['justification.decided', 'notification.justification.queue']]) {
    ok(`binding campusflow.events --[${rk}]--> ${dest}`, bindings.some(b => b.source === 'campusflow.events' && b.routing_key === rk && b.destination === dest && b.destination_type === 'queue'));
  }
  const dlqBeforeInvalid = await rabbit('GET', '/queues/%2F/notification.attendance.dlq');
  ok('DLQ notification.attendance.dlq vide avant le test', dlqBeforeInvalid.status === 200 && (dlqBeforeInvalid.data.messages || 0) === 0, brief(dlqBeforeInvalid.data && { messages: dlqBeforeInvalid.data.messages }));
  const badPublish = await rabbit('POST', '/exchanges/%2F/campusflow.events/publish', {
    properties: { content_type: 'application/json', delivery_mode: 2 },
    routing_key: 'attendance.created',
    payload: 'ceci-n-est-pas-un-evenement-json',
    payload_encoding: 'string'
  });
  ok('publication d\'un message invalide sur attendance.created (routed=true)', badPublish.status === 200 && badPublish.data.routed === true, brief(badPublish.data));
  const dlqAfterInvalid = await poll(() => rabbit('GET', '/queues/%2F/notification.attendance.dlq'), r => r.status === 200 && (r.data.messages || 0) >= 1, 25000, 700);
  ok('apres les tentatives de retry (3), le message non traite est route vers notification.attendance.dlq', dlqAfterInvalid && dlqAfterInvalid.status === 200 && (dlqAfterInvalid.data.messages || 0) >= 1, brief(dlqAfterInvalid && dlqAfterInvalid.data && { messages: dlqAfterInvalid.data.messages }));
  current.captures.rabbitDlqAfterInvalid = dlqAfterInvalid && { status: dlqAfterInvalid.status, data: { name: dlqAfterInvalid.data.name, messages: dlqAfterInvalid.data.messages, messages_ready: dlqAfterInvalid.data.messages_ready, consumers: dlqAfterInvalid.data.consumers } };
  const getDlq = await rabbit('POST', '/queues/%2F/notification.attendance.dlq/get', { count: 5, ackmode: 'ack_requeue_false', encoding: 'auto' });
  const dlqMessage = Array.isArray(getDlq.data) && getDlq.data[0];
  const xDeath = dlqMessage && dlqMessage.properties && dlqMessage.properties.headers && dlqMessage.properties.headers['x-death'];
  ok('le message en DLQ porte l\'en-tete x-death (raison rejected, routing-key attendance.created, file d\'origine)',
    Array.isArray(xDeath) && xDeath.length > 0 && xDeath[0].reason === 'rejected' && Number(xDeath[0].count) >= 1 && xDeath[0]['routing-keys'] && xDeath[0]['routing-keys'][0] === 'attendance.created' && xDeath[0].queue === 'notification.attendance.queue', brief(xDeath));
  ok('le payload DLQ est bien le message invalide publie', dlqMessage && dlqMessage.payload === 'ceci-n-est-pas-un-evenement-json', dlqMessage && dlqMessage.payload);
  current.captures.rabbitDlqMessage = dlqMessage && { payload: dlqMessage.payload, properties: { content_type: dlqMessage.properties.content_type, headers: dlqMessage.properties.headers } };
  const dlqAfterRead = await poll(() => rabbit('GET', '/queues/%2F/notification.attendance.dlq'), r => r.status === 200 && (r.data.messages || 0) === 0, 10000, 500);
  ok('DLQ vide apres consommation du message (ackmode ack_requeue_false)', dlqAfterRead && dlqAfterRead.status === 200 && (dlqAfterRead.data.messages || 0) === 0, brief(dlqAfterRead && dlqAfterRead.data && { messages: dlqAfterRead.data.messages }));

  // ---------- Etape 15 ----------
  begin(15, 'Notification reelle : creation asynchrone et consultation REST');
  const lucasNotifs = await poll(() => call('notification', 'GET', '/api/notifications/my', { token: tokenLucas }), r => r.status === 200 && Array.isArray(r.data) && r.data.some(n => n.type === 'ABSENCE_RECORDED'), 15000, 500);
  eq('GET http://localhost:8087/api/notifications/my (etudiant 8, Lucas Fontaine) -> 200', lucasNotifs.status, 200);
  const absenceNotif = Array.isArray(lucasNotifs.data) ? lucasNotifs.data.find(n => n.type === 'ABSENCE_RECORDED' && n.eventId && n.eventId.endsWith(':STUDENT')) : null;
  ok('notification ABSENCE_RECORDED creee par notification-service (pas un log console) et persistee en base', !!absenceNotif && lucasNotifs.data.length === 1, brief(lucasNotifs.data));
  if (absenceNotif) {
    ok('contenu exact : titre "Absence enregistrée", message avec etudiant, seance et date, non lue',
      absenceNotif.title === 'Absence enregistrée' && absenceNotif.message === "Une absence a été enregistrée pour Lucas Fontaine lors de la séance 'Architecture microservices - TP1' du 2026-12-22." && absenceNotif.read === false && absenceNotif.recipientRole === 'STUDENT' && absenceNotif.studentId === 8, brief(absenceNotif));
    ok('cle d\'idempotence : eventId de l\'evenement avec suffixe :STUDENT', typeof absenceNotif.eventId === 'string' && absenceNotif.eventId.endsWith(':STUDENT') && absenceNotif.eventId.length > 37, absenceNotif.eventId);
  }
  keep('studentNotificationsAfterAbsence', lucasNotifs);
  const inesNoNotif = await call('notification', 'GET', '/api/notifications/my', { token: tokenInes });
  ok('l\'autre etudiante (Ines, presente) ne recoit aucune notification', inesNoNotif.status === 200 && Array.isArray(inesNoNotif.data) && inesNoNotif.data.length === 0, brief(inesNoNotif.data));
  const adminNotifs = await poll(() => call('notification', 'GET', '/api/notifications', { token: tokenAdmin }), r => r.status === 200 && Array.isArray(r.data) && r.data.some(n => n.type === 'ABSENCE_THRESHOLD_EXCEEDED' && /Lucas Fontaine/.test(n.message || '')), 15000, 500);
  eq('GET http://localhost:8087/api/notifications (ADMIN) -> 200', adminNotifs.status, 200);
  const adminAlert = Array.isArray(adminNotifs.data) ? adminNotifs.data.find(n => n.type === 'ABSENCE_THRESHOLD_EXCEEDED' && /Lucas Fontaine/.test(n.message || '') && n.eventId && n.eventId.endsWith(':ADMIN')) : null;
  ok('alerte de seuil ABSENCE_THRESHOLD_EXCEEDED creee pour les administrateurs (1 absence / 1 seance = 100 % > 25 %)', !!adminAlert, brief(adminNotifs.data));
  if (adminAlert) {
    ok('contenu exact de l\'alerte : "L\'étudiant Lucas Fontaine (id 8) a un taux d\'absence injustifiée de 100.0% (seuil autorisé : 25.0%)."',
      adminAlert.title === "Seuil d'absence dépassé" && adminAlert.message === "L'étudiant Lucas Fontaine (id 8) a un taux d'absence injustifiée de 100.0% (seuil autorisé : 25.0%)." && adminAlert.recipientRole === 'ADMIN' && adminAlert.read === false, brief(adminAlert));
    ok('meme evenement de base que la notification etudiante (suffixe :ADMIN)', !!absenceNotif && adminAlert.eventId === absenceNotif.eventId.replace(/:STUDENT$/, ':ADMIN'), `${adminAlert.eventId} / ${absenceNotif && absenceNotif.eventId}`);
  }
  keep('adminNotificationsAfterAbsence', adminNotifs);
  const adminInspect = await call('notification', 'GET', '/api/notifications', { token: tokenAdmin, query: { studentId: 8 } });
  eq('GET http://localhost:8087/api/notifications?studentId=8 (ADMIN inspecte un etudiant) -> 200', adminInspect.status, 200);
  ok('l\'admin retrouve la notification de l\'etudiant 8', Array.isArray(adminInspect.data) && adminInspect.data.length === 1 && adminInspect.data[0].id === absenceNotif.id, brief(adminInspect.data));
  keep('adminInspectStudentNotifications', adminInspect);
  const unreadLucas1 = await call('notification', 'GET', '/api/notifications/unread-count', { token: tokenLucas });
  eq('GET /api/notifications/unread-count (Lucas) -> 1 non lue', `${unreadLucas1.status}|${unreadLucas1.data.unreadCount}`, '200|1');
  const unreadAdmin1 = await call('notification', 'GET', '/api/notifications/unread-count', { token: tokenAdmin });
  eq('GET /api/notifications/unread-count (admin) -> 3 non lues (2 du seed + alerte de seuil)', `${unreadAdmin1.status}|${unreadAdmin1.data.unreadCount}`, '200|3');

  // ---------- Etape 16 ----------
  begin(16, 'Justificatif : depot par l\'etudiant pour sa propre absence');
  const j3 = await call('justification', 'POST', '/api/justifications', { token: tokenLucas, form: justificationForm(13, 'Rendez-vous medical', PDF, 'certificat.pdf', 'application/pdf') });
  eq('POST http://localhost:8086/api/justifications (multipart) -> 201', j3.status, 201);
  eq('justificatif cree (id 3, PENDING, absence 13, etudiant 8)', `${j3.data.id}|${j3.data.status}|${j3.data.attendanceId}|${j3.data.studentId}`, '3|PENDING|13|8');
  ok('metadonnees du fichier (certificat.pdf, application/pdf, taille reelle)', j3.data.fileName === 'certificat.pdf' && j3.data.contentType === 'application/pdf' && j3.data.fileSize === PDF.length && j3.data.reason === 'Rendez-vous medical', brief(j3.data));
  keep('submitJustification', j3);
  const j3dup = await call('justification', 'POST', '/api/justifications', { token: tokenLucas, form: justificationForm(13, 'Doublon', PDF, 'certificat2.pdf', 'application/pdf') });
  eq('second depot PENDING pour la meme absence -> 409', j3dup.status, 409);
  eq('message : A justification is already pending for attendance 13', j3dup.data.message, 'A justification is already pending for attendance 13');
  keep('justificationDuplicate', j3dup);
  const j3file = await call('justification', 'GET', '/api/justifications/3/file', { token: tokenLucas });
  eq('GET http://localhost:8086/api/justifications/3/file (proprietaire) -> 200 application/pdf', `${j3file.status}|${j3file.contentType}`, '200|application/pdf');
  ok('contenu du fichier identique au PDF envoye', Buffer.isBuffer(j3file.data) && j3file.data.length === PDF.length && j3file.data.slice(0, 5).toString() === '%PDF-');
  const j3hist = await call('justification', 'GET', '/api/justifications/3/history', { token: tokenLucas });
  eq('GET /api/justifications/3/history -> 200 (1 evenement SUBMITTED)', `${j3hist.status}|${Array.isArray(j3hist.data) ? j3hist.data.length : -1}|${j3hist.data && j3hist.data[0] && j3hist.data[0].action}`, '200|1|SUBMITTED');
  keep('justificationHistorySubmitted', j3hist);
  const loginAlice = await login('alice.dupont@campusflow.com', 'Student@123');
  eq('POST /api/auth/login (alice.dupont@campusflow.com) -> 200', loginAlice.status, 200);
  const tokenAlice = loginAlice.data.token;
  const j3OtherRead = await call('justification', 'GET', '/api/justifications/3', { token: tokenAlice });
  eq('une autre etudiante (Alice) lit le justificatif 3 -> 403', j3OtherRead.status, 403);
  eq('message : A student can only consult their own justifications', j3OtherRead.data.message, 'A student can only consult their own justifications');
  keep('justificationOtherStudentForbidden', j3OtherRead);
  const jAliceOther = await call('justification', 'POST', '/api/justifications', { token: tokenAlice, form: justificationForm(13, 'Pas a moi', PDF, 'faux.pdf', 'application/pdf') });
  eq('Alice deposant pour l\'absence de Lucas -> 403', jAliceOther.status, 403);
  eq('refus 403 renvoye par attendance-service lors de la verification Feign de l\'absence (lecture d\'une presence d\'un autre etudiant)', jAliceOther.data.message, 'A student can only consult their own attendance records');
  keep('justificationOtherAttendanceForbidden', jAliceOther);
  const jPending = await call('justification', 'GET', '/api/justifications', { token: tokenAdmin, query: { status: 'PENDING' } });
  eq('GET http://localhost:8086/api/justifications?status=PENDING (ADMIN) -> 200 (dossiers 2 et 3)', `${jPending.status}|${jPending.data.map(j => j.id).sort().join(',')}`, '200|2,3');
  keep('justificationsPending', jPending);

  // ---------- Etape 17 ----------
  begin(17, 'Decision ADMIN : rejet motive du dossier 2, approbation du dossier 3');
  const j2rejectNoReason = await call('justification', 'PUT', '/api/justifications/2/reject', { token: tokenAdmin, body: {} });
  eq('PUT http://localhost:8086/api/justifications/2/reject sans motif -> 400', j2rejectNoReason.status, 400);
  ok('erreur de validation sur rejectionReason', j2rejectNoReason.data.message === 'Validation failed for one or more fields' && !!j2rejectNoReason.data.fieldErrors && !!j2rejectNoReason.data.fieldErrors.rejectionReason, brief(j2rejectNoReason.data));
  keep('rejectWithoutReason', j2rejectNoReason);
  const j2reject = await call('justification', 'PUT', '/api/justifications/2/reject', { token: tokenAdmin, body: { rejectionReason: 'Certificat non conforme' } });
  eq('PUT http://localhost:8086/api/justifications/2/reject (motif fourni) -> 200', j2reject.status, 200);
  ok('dossier 2 REJECTED, motif et evaluateur enregistres', j2reject.data.status === 'REJECTED' && j2reject.data.rejectionReason === 'Certificat non conforme' && j2reject.data.reviewedBy === 1 && typeof j2reject.data.reviewedAt === 'string', brief(j2reject.data));
  keep('rejectJustification2', j2reject);
  const att8 = await call('attendance', 'GET', '/api/attendance/8', { token: tokenAdmin });
  eq('GET http://localhost:8085/api/attendance/8 -> 200 : l\'absence reste ABSENT apres rejet', `${att8.status}|${att8.data.status}`, '200|ABSENT');
  const loginLea = await login('lea.bernard@campusflow.com', 'Student@123');
  eq('POST /api/auth/login (lea.bernard@campusflow.com) -> 200', loginLea.status, 200);
  const tokenLea = loginLea.data.token;
  const leaNotifs = await poll(() => call('notification', 'GET', '/api/notifications/my', { token: tokenLea }), r => r.status === 200 && Array.isArray(r.data) && r.data.some(n => n.type === 'JUSTIFICATION_REJECTED' && /n°2/.test(n.message || '')), 15000, 500);
  const rejectNotif = Array.isArray(leaNotifs.data) ? leaNotifs.data.find(n => n.type === 'JUSTIFICATION_REJECTED' && /n°2/.test(n.message || '')) : null;
  ok('notification JUSTIFICATION_REJECTED recue par Lea (via RabbitMQ)', !!rejectNotif, brief(leaNotifs.data));
  if (rejectNotif) {
    ok('contenu exact du rejet : titre "Justificatif rejete", motif inclus',
      rejectNotif.title === 'Justificatif rejeté' && rejectNotif.message === "Votre justificatif n°2 a été rejeté. Motif : Certificat non conforme", brief(rejectNotif));
    ok('eventId de l\'evenement justification.decided (sans suffixe)', typeof rejectNotif.eventId === 'string' && !rejectNotif.eventId.includes(':') && rejectNotif.eventId.length === 36, rejectNotif.eventId);
  }
  keep('leaNotificationsAfterReject', leaNotifs);
  const j2approveAgain = await call('justification', 'PUT', '/api/justifications/2/approve', { token: tokenAdmin });
  eq('PUT /api/justifications/2/approve sur un dossier deja traite -> 409', j2approveAgain.status, 409);
  eq('message : Justification 2 has already been processed (status: REJECTED)', j2approveAgain.data.message, 'Justification 2 has already been processed (status: REJECTED)');
  keep('approveAlreadyProcessed', j2approveAgain);
  const j3approve = await call('justification', 'PUT', '/api/justifications/3/approve', { token: tokenAdmin });
  eq('PUT http://localhost:8086/api/justifications/3/approve (ADMIN) -> 200', j3approve.status, 200);
  ok('dossier 3 APPROVED par l\'admin 1', j3approve.data.status === 'APPROVED' && j3approve.data.reviewedBy === 1 && typeof j3approve.data.reviewedAt === 'string' && !('rejectionReason' in j3approve.data), brief(j3approve.data));
  keep('approveJustification3', j3approve);
  const att13After = await call('attendance', 'GET', '/api/attendance/13', { token: tokenAdmin });
  eq('GET http://localhost:8085/api/attendance/13 -> 200 : EXCUSED et justificationId 3 (mis a jour via Feign)', `${att13After.status}|${att13After.data.status}|${att13After.data.justificationId}`, '200|EXCUSED|3');
  keep('attendance13Excused', att13After);
  const j3hist2 = await call('justification', 'GET', '/api/justifications/3/history', { token: tokenAdmin });
  eq('historique du dossier 3 : SUBMITTED puis APPROVED', `${j3hist2.status}|${j3hist2.data.map(h => h.action).join(',')}`, '200|SUBMITTED,APPROVED');
  keep('justificationHistoryApproved', j3hist2);
  const lucasNotifs2 = await poll(() => call('notification', 'GET', '/api/notifications/my', { token: tokenLucas }), r => r.status === 200 && Array.isArray(r.data) && r.data.some(n => n.type === 'JUSTIFICATION_APPROVED' && /n°3/.test(n.message || '')), 15000, 500);
  const approveNotif = Array.isArray(lucasNotifs2.data) ? lucasNotifs2.data.find(n => n.type === 'JUSTIFICATION_APPROVED' && /n°3/.test(n.message || '')) : null;
  ok('notification JUSTIFICATION_APPROVED recue par Lucas (via RabbitMQ)', !!approveNotif, brief(lucasNotifs2.data));
  if (approveNotif) {
    ok('contenu exact de l\'approbation : titre "Justificatif approuvé", absence marquée EXCUSED',
      approveNotif.title === 'Justificatif approuvé' && approveNotif.message === "Votre justificatif n°3 a été approuvé. L'absence correspondante a été marquée comme justifiée (EXCUSED).", brief(approveNotif));
  }
  keep('lucasNotificationsAfterApproval', lucasNotifs2);

  // ---------- Etape 18 ----------
  begin(18, 'Suivi des statuts, notifications lues et statistiques de l\'etudiant');
  const lucasStats = await call('attendance', 'GET', '/api/attendance/student/8/stats', { token: tokenLucas });
  eq('GET http://localhost:8085/api/attendance/student/8/stats (etudiant) -> 200', lucasStats.status, 200);
  ok('statistiques Lucas : 1 seance, 1 EXCUSED, 0 absence injustifiee, atRisk=false (EXCUSED exclu du taux)',
    lucasStats.data.totalSessions === 1 && lucasStats.data.present === 0 && lucasStats.data.late === 0 && lucasStats.data.absent === 0 && lucasStats.data.excused === 1 && lucasStats.data.presenceRate === 0.0 && lucasStats.data.absenceRate === 0.0 && lucasStats.data.justifiedAbsenceRate === 100.0 && lucasStats.data.thresholdPercent === 25.0 && lucasStats.data.atRisk === false, brief(lucasStats.data));
  keep('lucasStatsAfterApproval', lucasStats);
  const lucasHistory = await call('attendance', 'GET', '/api/attendance/student/8', { token: tokenLucas });
  eq('GET http://localhost:8085/api/attendance/student/8 -> 200 (1 enregistrement : id 13 EXCUSED, justificationId 3)', `${lucasHistory.status}|${lucasHistory.data.length}|${lucasHistory.data[0].id}|${lucasHistory.data[0].status}|${lucasHistory.data[0].justificationId}`, '200|1|13|EXCUSED|3');
  keep('lucasAttendanceHistory', lucasHistory);
  const unreadLucas2 = await call('notification', 'GET', '/api/notifications/unread-count', { token: tokenLucas });
  eq('GET /api/notifications/unread-count (Lucas) -> 2 non lues (absence + approbation)', `${unreadLucas2.status}|${unreadLucas2.data.unreadCount}`, '200|2');
  const notifId = absenceNotif ? absenceNotif.id : 0;
  const markRead = await call('notification', 'PUT', `/api/notifications/${notifId}/read`, { token: tokenLucas });
  eq('PUT http://localhost:8087/api/notifications/' + notifId + '/read -> 200 (notification marquee lue)', `${markRead.status}|${markRead.data.read}`, '200|true');
  ok('readAt renseigne', typeof markRead.data.readAt === 'string' && markRead.data.readAt.length > 0, brief(markRead.data));
  keep('markNotificationRead', markRead);
  const unreadLucas3 = await call('notification', 'GET', '/api/notifications/unread-count', { token: tokenLucas });
  eq('GET /api/notifications/unread-count (Lucas) -> 1 non lue', `${unreadLucas3.status}|${unreadLucas3.data.unreadCount}`, '200|1');
  const markReadAgain = await call('notification', 'PUT', `/api/notifications/${notifId}/read`, { token: tokenLucas });
  eq('marquage lu idempotent (2e appel) -> 200, toujours lue', `${markReadAgain.status}|${markReadAgain.data.read}`, '200|true');
  keep('notificationsAfterRead', await call('notification', 'GET', '/api/notifications/my', { token: tokenLucas }));
  const leaUnread = await call('notification', 'GET', '/api/notifications/unread-count', { token: tokenLea });
  ok('Lea conserve ses notifications non lues (dont JUSTIFICATION_REJECTED)', leaUnread.status === 200 && leaUnread.data.unreadCount >= 2, brief(leaUnread.data));

  // ---------- Etape 19 ----------
  begin(19, 'Statistiques et rapports a partir des donnees reelles');
  const summary = await call('attendance', 'GET', '/api/attendance/stats/summary', { token: tokenAdmin });
  eq('GET http://localhost:8085/api/attendance/stats/summary (ADMIN) -> 200', summary.status, 200);
  ok('resume global : 13 enregistrements, 6 PRESENT, 1 LATE, 4 ABSENT, 2 EXCUSED, taux 53.85 / 30.77 / 15.38, seuil 25',
    summary.data.total === 13 && summary.data.present === 6 && summary.data.late === 1 && summary.data.absent === 4 && summary.data.excused === 2 && summary.data.presenceRate === 53.85 && summary.data.absenceRate === 30.77 && summary.data.justifiedAbsenceRate === 15.38 && summary.data.thresholdPercent === 25.0, brief(summary.data));
  keep('statsSummary', summary);
  const summaryDay = await call('attendance', 'GET', '/api/attendance/stats/summary', { token: tokenAdmin, query: { from: '2026-12-22', to: '2026-12-22' } });
  eq('GET /api/attendance/stats/summary?from=2026-12-22&to=2026-12-22 -> 200', summaryDay.status, 200);
  ok('resume du 22/12/2026 : 2 enregistrements, 1 PRESENT, 1 EXCUSED, 0 ABSENT, 50 % de presence, 0 % d\'absence injustifiee',
    summaryDay.data.total === 2 && summaryDay.data.present === 1 && summaryDay.data.late === 0 && summaryDay.data.absent === 0 && summaryDay.data.excused === 1 && summaryDay.data.presenceRate === 50.0 && summaryDay.data.absenceRate === 0.0 && summaryDay.data.justifiedAbsenceRate === 50.0, brief(summaryDay.data));
  keep('statsSummaryDay', summaryDay);
  const byGroup = await call('attendance', 'GET', '/api/attendance/stats/by-group', { token: tokenAdmin });
  eq('GET http://localhost:8085/api/attendance/stats/by-group -> 200 (3 groupes)', `${byGroup.status}|${byGroup.data.length}`, '200|3');
  const g1 = byGroup.data.find(g => g.groupId === 1);
  const g2 = byGroup.data.find(g => g.groupId === 2);
  const g4 = byGroup.data.find(g => g.groupId === 4);
  ok('groupe 1 : 9 enregistrements ; groupe 2 : 2 ; nouveau groupe 4 : 2 (1 PRESENT, 1 EXCUSED, 0 ABSENT, 50 % de presence)',
    !!g1 && g1.total === 9 && !!g2 && g2.total === 2 && !!g4 && g4.total === 2 && g4.present === 1 && g4.excused === 1 && g4.absent === 0 && g4.presenceRate === 50.0 && g4.absenceRate === 0.0 && g4.justifiedAbsenceRate === 50.0, brief(byGroup.data));
  keep('statsByGroup', byGroup);
  const atRisk = await call('attendance', 'GET', '/api/attendance/stats/at-risk', { token: tokenAdmin });
  eq('GET http://localhost:8085/api/attendance/stats/at-risk -> 200', atRisk.status, 200);
  ok('etudiants au-dessus du seuil : Yassine Benali (2) et Lea Bernard (5) uniquement — Lucas (absence justifiee) et Ines (aucune absence) n\'y figurent pas',
    atRisk.data.length === 2 && atRisk.data.some(s => s.studentId === 2 && s.atRisk === true) && atRisk.data.some(s => s.studentId === 5 && s.atRisk === true) && !atRisk.data.some(s => s.studentId === 7) && !atRisk.data.some(s => s.studentId === 8), brief(atRisk.data));
  keep('statsAtRisk', atRisk);
  const reportSummary = await call('report', 'GET', '/api/reports/summary', { token: tokenAdmin });
  eq('GET http://localhost:8088/api/reports/summary (ADMIN) -> 200', reportSummary.status, 200);
  ok('rapport global : totaux 13, 2 etudiants a risque, 3 groupes, 4 matieres',
    reportSummary.data.summary.total === 13 && reportSummary.data.atRiskCount === 2 && reportSummary.data.atRiskStudents.length === 2 && reportSummary.data.groups.length === 3 && reportSummary.data.subjects.length === 4, brief({ summary: reportSummary.data.summary, atRiskCount: reportSummary.data.atRiskCount }));
  const rg4 = reportSummary.data.groups.find(g => g.groupId === 4);
  ok('groupe 4 enrichi via Feign (academic-service + student-service) : L3-INFO-C, L3 Informatique, 2 etudiants, 2 enregistrements',
    !!rg4 && rg4.groupName === 'L3-INFO-C' && rg4.className === 'L3 Informatique' && rg4.studentCount === 2 && rg4.total === 2 && rg4.present === 1 && rg4.excused === 1 && rg4.absenceRate === 0.0, brief(rg4));
  const rs4 = reportSummary.data.subjects.find(s => s.subjectId === 4);
  ok('matiere 4 enrichie (ARCH, Architecture logicielle, 2 enregistrements)', !!rs4 && rs4.subjectCode === 'ARCH' && rs4.subjectName === 'Architecture logicielle' && rs4.total === 2 && rs4.absent === 0 && rs4.excused === 1, brief(rs4));
  keep('reportSummary', reportSummary);
  const reportStudent = await call('report', 'GET', '/api/reports/students/8', { token: tokenAdmin });
  eq('GET http://localhost:8088/api/reports/students/8 -> 200', reportStudent.status, 200);
  ok('rapport individuel Lucas Fontaine (ETU008, groupe 4) : identite via student-service, stats et presence via attendance-service',
    reportStudent.data.studentNumber === 'ETU008' && reportStudent.data.firstName === 'Lucas' && reportStudent.data.lastName === 'Fontaine' && reportStudent.data.email === 'lucas.fontaine@campusflow.com' && reportStudent.data.groupId === 4 && reportStudent.data.stats.totalSessions === 1 && reportStudent.data.stats.excused === 1 && Array.isArray(reportStudent.data.attendances) && reportStudent.data.attendances.length === 1, brief(reportStudent.data));
  keep('reportStudent8', reportStudent);
  const period = await call('report', 'GET', '/api/reports/period', { token: tokenAdmin, query: { from: '2026-12-14', to: '2026-12-22' } });
  eq('GET http://localhost:8088/api/reports/period?from=2026-12-14&to=2026-12-22 -> 200', period.status, 200);
  eq('rapport de periode persiste (reportId 1)', period.data.reportId, 1);
  ok('contenu du rapport de periode (totaux 13, 2 a risque)', period.data.content.summary.total === 13 && period.data.content.atRiskCount === 2, brief(period.data.content && period.data.content.summary));
  keep('reportPeriod', period);
  const history = await call('report', 'GET', '/api/reports/history', { token: tokenAdmin });
  eq('GET http://localhost:8088/api/reports/history -> 200 (1 rapport enregistre)', `${history.status}|${history.data.length}|${history.data[0].id}`, '200|1|1');
  keep('reportHistory', history);
  const historyDetail = await call('report', 'GET', '/api/reports/history/1', { token: tokenAdmin });
  eq('GET http://localhost:8088/api/reports/history/1 -> 200', historyDetail.status, 200);
  ok('le rapport relu contient le contenu JSON complet (summary.total=13)', historyDetail.data.content && historyDetail.data.content.summary && historyDetail.data.content.summary.total === 13 && historyDetail.data.type !== undefined, brief({ id: historyDetail.data.id, type: historyDetail.data.type, title: historyDetail.data.title }));
  keep('reportHistoryDetail', { ...historyDetail, data: { ...historyDetail.data, content: undefined } });

  // ---------- Etape 20 ----------
  begin(20, 'Controles d\'acces par role (401 / 403 / 200)');
  const anonService = await call('attendance', 'GET', '/api/attendance/stats/summary');
  eq('sans jeton : GET http://localhost:8085/api/attendance/stats/summary -> 401', anonService.status, 401);
  eq('message d\'erreur 401 du service', anonService.data.message, 'Authentication required: missing, invalid or expired JWT token');
  keep('unauthorizedService', anonService);
  const badToken = await call('auth', 'GET', '/api/auth/users', { token: 'jeton.invalide.signature' });
  eq('jeton invalide : GET http://localhost:8081/api/auth/users -> 401', badToken.status, 401);

  // Etudiant
  const sPut = await call('attendance', 'PUT', '/api/attendance/13', { token: tokenLucas, body: { status: 'ABSENT', note: 'Tentative' } });
  eq('ETUDIANT modifie le statut de sa propre presence -> 403', sPut.status, 403);
  eq('message : Access denied: insufficient permissions for this resource (regle @PreAuthorize, role ETUDIANT refuse sur PUT)', sPut.data.message, 'Access denied: insufficient permissions for this resource');
  keep('studentModifyAttendanceForbidden', sPut);
  const sList = await call('attendance', 'GET', '/api/attendance', { token: tokenLucas });
  eq('ETUDIANT liste toutes les presences -> 403', sList.status, 403);
  const sOther = await call('attendance', 'GET', '/api/attendance/1', { token: tokenLucas });
  eq('ETUDIANT lit la presence d\'un autre etudiant -> 403', sOther.status, 403);
  eq('message : A student can only consult their own attendance records', sOther.data.message, 'A student can only consult their own attendance records');
  keep('studentReadOtherAttendanceForbidden', sOther);
  const sPost = await call('attendance', 'POST', '/api/attendance', { token: tokenLucas, body: { studentId: 8, sessionId: 5, status: 'ABSENT' } });
  eq('ETUDIANT tente d\'enregistrer une presence -> 403', sPost.status, 403);
  const sStats = await call('attendance', 'GET', '/api/attendance/stats/summary', { token: tokenLucas });
  eq('ETUDIANT consulte les statistiques globales -> 403', sStats.status, 403);
  const sJustifs = await call('justification', 'GET', '/api/justifications', { token: tokenLucas });
  eq('ETUDIANT liste tous les justificatifs -> 403', sJustifs.status, 403);
  const sReports = await call('report', 'GET', '/api/reports/summary', { token: tokenLucas });
  eq('ETUDIANT consulte les rapports -> 403', sReports.status, 403);
  keep('studentReportsForbidden', sReports);
  const sStudents = await call('student', 'GET', '/api/students', { token: tokenLucas });
  eq('ETUDIANT liste les etudiants -> 403', sStudents.status, 403);
  const sUsers = await call('auth', 'GET', '/api/auth/users', { token: tokenLucas });
  eq('ETUDIANT liste les comptes -> 403', sUsers.status, 403);
  const sOwn = await call('attendance', 'GET', '/api/attendance/13', { token: tokenLucas });
  eq('ETUDIANT autorise : lit sa propre presence -> 200', sOwn.status, 200);
  const sTt = await call('academic', 'GET', '/api/sessions/timetable', { token: tokenLucas, query: { groupId: 4 } });
  eq('ETUDIANT autorise : consulte l\'emploi du temps -> 200', sTt.status, 200);

  // Professeur
  const pOtherSession = await call('attendance', 'POST', '/api/attendance', { token: tokenClaire, body: { studentId: 1, sessionId: 1, status: 'PRESENT' } });
  eq('PROFESSEUR enregistre une presence sur la seance d\'un autre professeur (seance 1) -> 403', pOtherSession.status, 403);
  eq('message : Professor 3 is not authorized to record attendance for session 1', pOtherSession.data.message, 'Professor 3 is not authorized to record attendance for session 1');
  keep('professorOtherSessionForbidden', pOtherSession);
  const pReadOther = await call('attendance', 'GET', '/api/attendance/1', { token: tokenClaire });
  eq('PROFESSEUR lit une presence d\'une seance qui n\'est pas la sienne -> 403', pReadOther.status, 403);
  eq('message : You can only consult attendance records of your own sessions', pReadOther.data.message, 'You can only consult attendance records of your own sessions');
  const pApprove = await call('justification', 'PUT', '/api/justifications/3/approve', { token: tokenClaire });
  eq('PROFESSEUR approuve un justificatif -> 403', pApprove.status, 403);
  const pUsers = await call('auth', 'GET', '/api/auth/users', { token: tokenClaire });
  eq('PROFESSEUR liste les comptes -> 403', pUsers.status, 403);
  const pReports = await call('report', 'GET', '/api/reports/summary', { token: tokenClaire });
  eq('PROFESSEUR consulte les rapports -> 403', pReports.status, 403);
  const pAllAtt = await call('attendance', 'GET', '/api/attendance', { token: tokenClaire });
  eq('PROFESSEUR liste toutes les presences (reserve ADMIN) -> 403', pAllAtt.status, 403);
  const pStats = await call('attendance', 'GET', '/api/attendance/stats/summary', { token: tokenClaire });
  eq('PROFESSEUR autorise : statistiques globales -> 200', pStats.status, 200);
  const pOwnAtt = await call('attendance', 'GET', '/api/attendance/12', { token: tokenClaire });
  eq('PROFESSEUR autorise : presence de sa propre seance -> 200', pOwnAtt.status, 200);
  const pSessions = await call('academic', 'GET', '/api/sessions/professor/3', { token: tokenClaire });
  eq('PROFESSEUR autorise : ses seances (1 seance) -> 200', `${pSessions.status}|${pSessions.data.length}`, '200|1');

  // Admin
  const aPost = await call('attendance', 'POST', '/api/attendance', { token: tokenAdmin, body: { studentId: 1, sessionId: 1, status: 'PRESENT' } });
  eq('ADMIN tente d\'enregistrer une presence (reserve PROFESSEUR) -> 403', aPost.status, 403);
  const aUsers = await call('auth', 'GET', '/api/auth/users', { token: tokenAdmin });
  eq('ADMIN autorise : liste des comptes (13 comptes : 9 du seed + 4 crees) -> 200', `${aUsers.status}|${aUsers.data.length}`, '200|13');
  const aReports = await call('report', 'GET', '/api/reports/summary', { token: tokenAdmin });
  eq('ADMIN autorise : rapports -> 200', aReports.status, 200);
  const aJustifs = await call('justification', 'GET', '/api/justifications', { token: tokenAdmin });
  eq('ADMIN autorise : tous les justificatifs (3 dossiers) -> 200', `${aJustifs.status}|${aJustifs.data.length}`, '200|3');

  // ---------- Synthese ----------
  console.log(`\n=== SYNTHESE : ${passed} verifications reussies, ${failed} echec(s) ===`);
  if (failures.length) {
    console.log('Echecs :');
    for (const f of failures) console.log(' - ' + f);
  }
  const out = { generatedAt: new Date().toISOString(), passed, failed, steps };
  fs.writeFileSync(OUT, JSON.stringify(out, null, 2));
  console.log(`Captures ecrites dans ${OUT}`);
  process.exit(failed === 0 ? 0 : 1);
}

main().catch(err => {
  console.error('ERREUR FATALE', err);
  process.exit(2);
});
