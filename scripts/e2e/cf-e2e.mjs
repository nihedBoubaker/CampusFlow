// CampusFlow - verification de bout en bout (252 controles).
// Prerequis : infrastructure + 11 services demarres, base fraichement reinitialisee (seed uniquement).
// Usage : node scripts/e2e/cf-e2e.mjs   (variables optionnelles : CAMPUSFLOW_BASE, RABBITMQ_API, RABBITMQ_USER, RABBITMQ_PASS)
const BASE = process.env.CAMPUSFLOW_BASE || 'http://localhost:8080';

let passed = 0;
let failed = 0;
const failures = [];

function check(name, cond, details = '') {
  if (cond) {
    passed++;
    console.log(`PASS  ${name}`);
  } else {
    failed++;
    const line = `FAIL  ${name}${details ? ' :: ' + details : ''}`;
    failures.push(line);
    console.log(line);
  }
}

function eq(name, actual, expected) {
  check(name, actual === expected, `expected ${JSON.stringify(expected)}, got ${JSON.stringify(actual)}`);
}

function section(title) {
  console.log(`\n=== ${title} ===`);
}

function brief(data) {
  if (data === undefined || data === null) return String(data);
  if (Buffer.isBuffer(data)) return `<buffer ${data.length} bytes>`;
  if (typeof data === 'string') return data.slice(0, 300);
  const s = JSON.stringify(data);
  return s.length > 500 ? s.slice(0, 500) + '...' : s;
}

async function req(method, path, { token, body, form } = {}) {
  const headers = {};
  if (token) headers['Authorization'] = `Bearer ${token}`;
  let payload;
  if (form) {
    payload = form;
  } else if (body !== undefined) {
    headers['Content-Type'] = 'application/json';
    payload = JSON.stringify(body);
  }
  const res = await fetch(BASE + path, { method, headers, body: payload });
  const ct = (res.headers.get('content-type') || '').toLowerCase();
  let data;
  if (ct.includes('json')) {
    try { data = await res.json(); } catch { data = null; }
  } else if (ct.includes('pdf') || ct.includes('png') || ct.includes('jpeg') || ct.includes('octet-stream')) {
    data = Buffer.from(await res.arrayBuffer());
  } else {
    const text = await res.text();
    try { data = JSON.parse(text); } catch { data = text; }
  }
  return { status: res.status, data, headers: res.headers };
}

async function login(email, password) {
  const r = await req('POST', '/api/auth/login', { body: { email, password } });
  if (r.status !== 200 || !r.data || !r.data.token) {
    throw new Error(`Login failed for ${email}: ${r.status} ${brief(r.data)}`);
  }
  return r.data;
}

function justificationForm(attendanceId, reason, content, filename, type) {
  const fd = new FormData();
  fd.append('attendanceId', String(attendanceId));
  if (reason) fd.append('reason', reason);
  fd.append('file', new Blob([content], { type }), filename);
  return fd;
}

const RABBIT_API = process.env.RABBITMQ_API || 'http://localhost:15672/api';
const RABBIT_AUTH = 'Basic ' + Buffer.from(`${process.env.RABBITMQ_USER || 'campusflow'}:${process.env.RABBITMQ_PASS || 'campusflow'}`).toString('base64');

async function rabbit(method, path, body) {
  const res = await fetch(RABBIT_API + path, {
    method,
    headers: {
      Authorization: RABBIT_AUTH,
      ...(body !== undefined ? { 'Content-Type': 'application/json' } : {})
    },
    body: body !== undefined ? JSON.stringify(body) : undefined
  });
  const text = await res.text();
  let data;
  try { data = text ? JSON.parse(text) : null; } catch { data = text; }
  return { status: res.status, data };
}

async function pollUntil(probe, predicate, { timeoutMs = 20000, intervalMs = 250, label = 'condition' } = {}) {
  const deadline = Date.now() + timeoutMs;
  let last;
  while (Date.now() < deadline) {
    last = await probe();
    if (predicate(last)) return last;
    await new Promise(resolve => setTimeout(resolve, intervalMs));
  }
  console.log(`TIMEOUT  waiting for ${label} (${timeoutMs} ms)`);
  return last;
}

async function waitForNotification(token, path, predicate, label) {
  return pollUntil(
    () => req('GET', path, { token }),
    r => r.status === 200 && Array.isArray(r.data) && r.data.some(predicate),
    { label }
  );
}

async function waitForUnread(token, expectedMin, label) {
  return pollUntil(
    () => req('GET', '/api/notifications/unread-count', { token }),
    r => r.status === 200 && r.data && r.data.unreadCount >= expectedMin,
    { label }
  );
}

function notificationsOfEvent(list, baseEventId) {
  return Array.isArray(list) ? list.filter(n => n.eventId && n.eventId.startsWith(baseEventId)) : [];
}

const PDF = Buffer.from('%PDF-1.4\n1 0 obj<</Type/Catalog>>endobj\n% CampusFlow justification test\n%%EOF\n');

async function main() {
  section('RabbitMQ messaging topology');
  const eventsExchange = await rabbit('GET', '/exchanges/%2F/campusflow.events');
  check('RabbitMQ topic exchange campusflow.events exists', eventsExchange.status === 200 && eventsExchange.data.type === 'topic' && eventsExchange.data.durable === true, brief(eventsExchange.data));
  const dlxExchange = await rabbit('GET', '/exchanges/%2F/campusflow.dlx');
  check('RabbitMQ dead-letter exchange campusflow.dlx exists', dlxExchange.status === 200 && dlxExchange.data.type === 'topic' && dlxExchange.data.durable === true, brief(dlxExchange.data));
  const queuesRes = await rabbit('GET', '/queues/%2F');
  const queues = Array.isArray(queuesRes.data) ? queuesRes.data : [];
  const queueNames = queues.map(q => q.name);
  check('RabbitMQ declares 3 notification queues and 3 DLQs',
    ['notification.attendance.queue', 'notification.attendance-status.queue', 'notification.justification.queue', 'notification.attendance.dlq', 'notification.attendance-status.dlq', 'notification.justification.dlq'].every(n => queueNames.includes(n)),
    JSON.stringify(queueNames));
  for (const [queueName, dlqName] of [['notification.attendance.queue', 'notification.attendance.dlq'], ['notification.attendance-status.queue', 'notification.attendance-status.dlq'], ['notification.justification.queue', 'notification.justification.dlq']]) {
    const q = queues.find(x => x.name === queueName);
    check(`${queueName} is durable, has 1 consumer and dead-letters to ${dlqName}`,
      !!q && q.durable === true && q.consumers === 1 && q.arguments && q.arguments['x-dead-letter-exchange'] === 'campusflow.dlx' && q.arguments['x-dead-letter-routing-key'] === dlqName,
      brief(q));
  }
  const bindingsRes = await rabbit('GET', '/bindings/%2F');
  const bindings = Array.isArray(bindingsRes.data) ? bindingsRes.data : [];
  for (const [routingKey, destination] of [['attendance.created', 'notification.attendance.queue'], ['attendance.status.changed', 'notification.attendance-status.queue'], ['justification.decided', 'notification.justification.queue']]) {
    check(`binding campusflow.events --[${routingKey}]--> ${destination} exists`,
      bindings.some(b => b.source === 'campusflow.events' && b.routing_key === routingKey && b.destination === destination));
  }

  section('Gateway & authentication');
  const anon = await req('GET', '/api/students');
  eq('gateway refuses request without token (401)', anon.status, 401);
  check('gateway 401 returns ApiError JSON', anon.data && anon.data.status === 401 && typeof anon.data.message === 'string', brief(anon.data));
  const badTok = await req('GET', '/api/students', { token: 'invalid.token.value' });
  eq('gateway refuses invalid token (401)', badTok.status, 401);

  const admin = await login('admin@campusflow.com', 'Admin@123');
  const sophie = await login('sophie.martin@campusflow.com', 'Prof@123');
  const karim = await login('karim.benali@campusflow.com', 'Prof@123');
  const alice = await login('alice.dupont@campusflow.com', 'Student@123');
  const yassine = await login('yassine.benali@campusflow.com', 'Student@123');
  const lea = await login('lea.bernard@campusflow.com', 'Student@123');
  eq('admin login role', admin.role, 'ADMIN');
  eq('professor login professorId (sophie)', sophie.professorId, 1);
  eq('professor login professorId (karim)', karim.professorId, 2);
  eq('student login studentId (alice)', alice.studentId, 1);
  eq('student login studentId (yassine)', yassine.studentId, 2);
  eq('student login studentId (lea)', lea.studentId, 5);

  const wrongPwd = await req('POST', '/api/auth/login', { body: { email: 'admin@campusflow.com', password: 'WrongPassword!' } });
  eq('login with wrong password -> 401', wrongPwd.status, 401);
  const invalidLogin = await req('POST', '/api/auth/login', { body: { email: 'not-an-email', password: '' } });
  eq('login validation errors -> 400', invalidLogin.status, 400);

  const me = await req('GET', '/api/auth/me', { token: alice.token });
  eq('GET /api/auth/me alice', me.status, 200);
  eq('GET /api/auth/me studentId', me.data.studentId, 1);
  const meAnon = await req('GET', '/api/auth/me');
  eq('GET /api/auth/me without token -> 401', meAnon.status, 401);
  const meBad = await req('GET', '/api/auth/me', { token: 'abc.def.ghi' });
  eq('GET /api/auth/me invalid token -> 401', meBad.status, 401);

  const val = await req('GET', `/api/auth/validate?token=${encodeURIComponent(alice.token)}`);
  eq('GET /api/auth/validate valid token -> 200', val.status, 200);
  eq('validate returns valid=true', val.data.valid, true);
  const valBad = await req('GET', '/api/auth/validate?token=garbage');
  eq('validate garbage -> valid=false', valBad.data.valid, false);

  section('Public registration & admin user management');
  const stNina = await req('POST', '/api/students', { token: admin.token, body: { studentNumber: 'ETU200', firstName: 'Nina', lastName: 'Rousseau', email: 'nina.rousseau@campusflow.com', groupId: 3 } });
  eq('admin creates student profile for registration -> 201 (id 7)', `${stNina.status}|${stNina.data.id}`, '201|7');
  const regNoLink = await req('POST', '/api/auth/register', { body: { email: 'nolink.student@campusflow.com', password: 'Student@123', firstName: 'No', lastName: 'Link' } });
  eq('STUDENT registration without studentId -> 400', regNoLink.status, 400);
  const reg = await req('POST', '/api/auth/register', { body: { email: 'nina.rousseau@campusflow.com', password: 'Student@123', firstName: 'Nina', lastName: 'Rousseau', studentId: stNina.data.id } });
  eq('public register -> 201', reg.status, 201);
  eq('public register default role STUDENT linked to studentId', `${reg.data.role}|${reg.data.studentId}`, 'STUDENT|7');
  const regDup = await req('POST', '/api/auth/register', { body: { email: 'nina.rousseau@campusflow.com', password: 'Student@123', firstName: 'Nina', lastName: 'Rousseau', studentId: stNina.data.id } });
  eq('register duplicate email -> 409', regDup.status, 409);
  const regAdmin = await req('POST', '/api/auth/register', { body: { email: 'hacker@campusflow.com', password: 'Student@123', firstName: 'H', lastName: 'K', role: 'ADMIN' } });
  check('public register cannot create ADMIN (403)', regAdmin.status === 403, `status ${regAdmin.status} ${brief(regAdmin.data)}`);
  const nina = await login('nina.rousseau@campusflow.com', 'Student@123');
  eq('new registered user can login', nina.role, 'STUDENT');
  const ninaProfile = await req('GET', `/api/students/${stNina.data.id}`, { token: nina.token });
  eq('registered student reads own student profile -> 200', ninaProfile.status, 200);
  const ninaStudents = await req('GET', '/api/students', { token: nina.token });
  eq('new STUDENT cannot list students -> 403', ninaStudents.status, 403);
  const ninaAtt = await req('GET', '/api/attendance/student/1', { token: nina.token });
  eq('STUDENT cannot read attendance of another student -> 403', ninaAtt.status, 403);

  const users = await req('GET', '/api/auth/users', { token: admin.token });
  eq('admin lists users -> 200', users.status, 200);
  check('admin lists at least 10 users', Array.isArray(users.data) && users.data.length >= 10, `count ${users.data && users.data.length}`);
  const usersProf = await req('GET', '/api/auth/users', { token: sophie.token });
  eq('professor cannot list users -> 403', usersProf.status, 403);
  const badCreate = await req('POST', '/api/auth/users', { token: admin.token, body: { email: 'nolink@campusflow.com', password: 'Student@123', firstName: 'No', lastName: 'Link', role: 'STUDENT' } });
  eq('admin create STUDENT without studentId -> 400', badCreate.status, 400);
  const newProfUser = await req('POST', '/api/auth/users', { token: admin.token, body: { email: 'paul.leroy@campusflow.com', password: 'Prof@123', firstName: 'Paul', lastName: 'Leroy', role: 'PROFESSOR', professorId: 2 } });
  eq('admin create PROFESSOR user -> 201', newProfUser.status, 201);
  const updUser = await req('PUT', `/api/auth/users/${newProfUser.data.id}`, { token: admin.token, body: { firstName: 'Paul-Henri', lastName: 'Leroy' } });
  eq('admin updates user -> 200', updUser.status, 200);
  eq('updated firstName persisted', updUser.data.firstName, 'Paul-Henri');
  const selfDel = await req('DELETE', `/api/auth/users/${admin.userId}`, { token: admin.token });
  eq('admin cannot delete own account -> 400', selfDel.status, 400);
  const delUser = await req('DELETE', `/api/auth/users/${newProfUser.data.id}`, { token: admin.token });
  eq('admin deletes user -> 204', delUser.status, 204);

  section('Student service (CRUD + Feign verification of group)');
  const stList = await req('GET', '/api/students', { token: admin.token });
  eq('admin lists 7 students (6 seeded + Nina)', stList.data.length, 7);
  const stProf = await req('GET', '/api/students', { token: sophie.token });
  eq('professor lists students -> 200', stProf.status, 200);
  const stAliceOther = await req('GET', '/api/students/2', { token: alice.token });
  eq('student cannot read another student -> 403', stAliceOther.status, 403);
  const stAliceOwn = await req('GET', '/api/students/1', { token: alice.token });
  eq('student reads own profile -> 200', stAliceOwn.status, 200);
  const stSearch = await req('GET', '/api/students/search?name=Dupont', { token: admin.token });
  eq('search students by name', stSearch.status, 200);
  check('search by name returns Alice', Array.isArray(stSearch.data) && stSearch.data.some(s => s.id === 1), brief(stSearch.data));
  const stByClass = await req('GET', '/api/students/search?className=L2%20Informatique', { token: admin.token });
  check('search students by className (Feign academic-service) returns 5 students', stByClass.status === 200 && stByClass.data.length === 5, `status ${stByClass.status} count ${stByClass.data && stByClass.data.length}`);
  const stGroup = await req('GET', '/api/students/group/1', { token: admin.token });
  eq('students of group 1', stGroup.data.length, 3);
  const stBadGroup = await req('POST', '/api/students', { token: admin.token, body: { studentNumber: 'ETU100', firstName: 'Test', lastName: 'Eleve', email: 'test.eleve@campusflow.com', groupId: 999 } });
  eq('create student with unknown group (Feign 404) -> 404', stBadGroup.status, 404);
  const stNew = await req('POST', '/api/students', { token: admin.token, body: { studentNumber: 'ETU100', firstName: 'Test', lastName: 'Eleve', email: 'test.eleve@campusflow.com', phone: '+33 6 12 34 56 78', dateOfBirth: '2004-05-10', groupId: 1 } });
  eq('create student -> 201', stNew.status, 201);
  const stDup = await req('POST', '/api/students', { token: admin.token, body: { studentNumber: 'ETU100', firstName: 'Test', lastName: 'Eleve', email: 'other.mail@campusflow.com', groupId: 1 } });
  eq('duplicate studentNumber -> 409', stDup.status, 409);
  const stBadMail = await req('POST', '/api/students', { token: admin.token, body: { studentNumber: 'ETU101', firstName: 'Test', lastName: 'Eleve', email: 'not-an-email', groupId: 1 } });
  eq('student validation error -> 400', stBadMail.status, 400);
  const stMoveBad = await req('PUT', `/api/students/${stNew.data.id}/group`, { token: admin.token, body: { groupId: 999 } });
  eq('assign unknown group (Feign 404) -> 404', stMoveBad.status, 404);
  const stMove = await req('PUT', `/api/students/${stNew.data.id}/group`, { token: admin.token, body: { groupId: 2 } });
  eq('assign group 2 -> 200', stMove.status, 200);
  eq('student group updated', stMove.data.groupId, 2);
  const stDel = await req('DELETE', `/api/students/${stNew.data.id}`, { token: admin.token });
  eq('delete student -> 204', stDel.status, 204);
  const stDelNina = await req('DELETE', `/api/students/${stNina.data.id}`, { token: admin.token });
  eq('delete Nina student profile -> 204', stDelNina.status, 204);
  const stProfCreate = await req('POST', '/api/students', { token: sophie.token, body: { studentNumber: 'ETU102', firstName: 'X', lastName: 'Y', email: 'x.y@campusflow.com', groupId: 1 } });
  eq('professor cannot create student -> 403', stProfCreate.status, 403);

  section('Professor service');
  const prList = await req('GET', '/api/professors', { token: admin.token });
  eq('admin lists 2 professors', prList.data.length, 2);
  const prDept = await req('GET', '/api/professors/department/1', { token: admin.token });
  eq('professors of department 1', prDept.data.length, 2);
  const prSubj = await req('GET', '/api/professors/subject/1', { token: admin.token });
  eq('professors of subject 1', prSubj.data.length, 1);
  const prNew = await req('POST', '/api/professors', { token: admin.token, body: { employeeNumber: 'TES001', firstName: 'Test', lastName: 'Prof', email: 'test.prof@campusflow.com', departmentId: 1 } });
  eq('create professor -> 201', prNew.status, 201);
  const prSubjBad = await req('PUT', `/api/professors/${prNew.data.id}/subjects`, { token: admin.token, body: { subjectIds: [1, 999] } });
  eq('assign unknown subject (Feign 404) -> 404', prSubjBad.status, 404);
  const prSubjOk = await req('PUT', `/api/professors/${prNew.data.id}/subjects`, { token: admin.token, body: { subjectIds: [2, 2, 3] } });
  check('assign subjects [2,2,3] -> 200 deduplicated', prSubjOk.status === 200 && prSubjOk.data.subjectIds.length === 2, `status ${prSubjOk.status} ids ${JSON.stringify(prSubjOk.data && prSubjOk.data.subjectIds)}`);
  const prSearch = await req('GET', '/api/professors/search?name=Martin', { token: admin.token });
  check('search professor by name', prSearch.status === 200 && prSearch.data.some(p => p.id === 1), brief(prSearch.data));
  const prDel = await req('DELETE', `/api/professors/${prNew.data.id}`, { token: admin.token });
  eq('delete professor -> 204', prDel.status, 204);

  section('Academic service (catalog, conflicts, Feign checks)');
  const depts = await req('GET', '/api/departments', { token: admin.token });
  eq('1 seeded department', depts.data.length, 1);
  const classes = await req('GET', '/api/classes', { token: admin.token });
  eq('2 seeded classes', classes.data.length, 2);
  const groups = await req('GET', '/api/groups', { token: admin.token });
  eq('3 seeded groups', groups.data.length, 3);
  const subjects = await req('GET', '/api/subjects', { token: admin.token });
  eq('3 seeded subjects', subjects.data.length, 3);
  const sessions0 = await req('GET', '/api/sessions', { token: admin.token });
  eq('4 seeded sessions', sessions0.data.length, 4);
  const grpStudents = await req('GET', '/api/groups/1/students', { token: admin.token });
  check('group 1 students via Feign student-service', grpStudents.status === 200 && grpStudents.data.studentCount === 3, `status ${grpStudents.status} ${brief(grpStudents.data)}`);
  const subjProfs = await req('GET', '/api/subjects/1/professors', { token: admin.token });
  check('subject 1 professors enriched via Feign professor-service', subjProfs.status === 200 && subjProfs.data.length === 1 && subjProfs.data[0].lastName === 'Martin', brief(subjProfs.data));

  const depNew = await req('POST', '/api/departments', { token: admin.token, body: { code: 'MATH', name: 'Mathematiques' } });
  eq('create department -> 201', depNew.status, 201);
  const depDup = await req('POST', '/api/departments', { token: admin.token, body: { code: 'math', name: 'Duplicate' } });
  eq('duplicate department code -> 409', depDup.status, 409);
  const clsBadDept = await req('POST', '/api/classes', { token: admin.token, body: { name: 'L1 Info', level: 'L1', departmentId: 999 } });
  eq('create class with unknown department -> 404', clsBadDept.status, 404);
  const clsNew = await req('POST', '/api/classes', { token: admin.token, body: { name: 'L1 Info', level: 'L1', departmentId: depNew.data.id } });
  eq('create class -> 201', clsNew.status, 201);
  const grpNew = await req('POST', '/api/groups', { token: admin.token, body: { name: 'L1-INFO-A', capacity: 30, classId: clsNew.data.id } });
  eq('create group -> 201', grpNew.status, 201);
  const grpDup = await req('POST', '/api/groups', { token: admin.token, body: { name: 'L1-INFO-A', capacity: 30, classId: clsNew.data.id } });
  eq('duplicate group name in class -> 409', grpDup.status, 409);
  const grpDel = await req('DELETE', `/api/groups/${grpNew.data.id}`, { token: admin.token });
  eq('delete empty group -> 204', grpDel.status, 204);
  const clsDel = await req('DELETE', `/api/classes/${clsNew.data.id}`, { token: admin.token });
  eq('delete empty class -> 204', clsDel.status, 204);
  const depDel = await req('DELETE', `/api/departments/${depNew.data.id}`, { token: admin.token });
  eq('delete empty department -> 204', depDel.status, 204);

  const baseSession = { subjectId: 1, groupId: 1, professorId: 1, room: 'A102', date: '2026-12-21', startTime: '08:00:00', endTime: '10:00:00' };
  const sessNotAssigned = await req('POST', '/api/sessions', { token: admin.token, body: { title: 'Prof non assigne', subjectId: 1, groupId: 1, professorId: 2, room: 'D404', date: '2026-12-22', startTime: '08:00:00', endTime: '10:00:00' } });
  eq('professor not assigned to subject -> 400', sessNotAssigned.status, 400);
  const sessBadTimes = await req('POST', '/api/sessions', { token: admin.token, body: { title: 'Heures invalides', subjectId: 1, groupId: 1, professorId: 1, room: 'D404', date: '2026-12-22', startTime: '10:00:00', endTime: '08:00:00' } });
  eq('session endTime before startTime -> 400', sessBadTimes.status, 400);
  const sessProf = await req('POST', '/api/sessions', { token: sophie.token, body: { ...baseSession, title: 'Interdit' } });
  eq('professor cannot create session -> 403', sessProf.status, 403);
  const sess5 = await req('POST', '/api/sessions', { token: admin.token, body: { ...baseSession, title: 'Seance 5 - Spring Security' } });
  eq('create valid session -> 201', sess5.status, 201);
  eq('new session id is 5', sess5.data.id, 5);
  check('session response enriched with subject and group names', sess5.data.subjectCode === 'SPRING' && sess5.data.groupName === 'L2-INFO-A' && sess5.data.professorId === 1, brief(sess5.data));
  const sessProfConflict = await req('POST', '/api/sessions', { token: admin.token, body: { ...baseSession, title: 'Conflit prof/group', room: 'B301', startTime: '09:00:00', endTime: '11:00:00' } });
  eq('session professor/group conflict -> 409', sessProfConflict.status, 409);
  const sessRoomConflict = await req('POST', '/api/sessions', { token: admin.token, body: { title: 'Conflit salle', subjectId: 2, groupId: 2, professorId: 2, room: 'A101', date: '2026-12-14', startTime: '09:00:00', endTime: '11:00:00' } });
  eq('session room conflict on existing seeded session -> 409', sessRoomConflict.status, 409);
  const sessRoomConflict2 = await req('POST', '/api/sessions', { token: admin.token, body: { title: 'Conflit salle 2', subjectId: 2, groupId: 2, professorId: 2, room: 'A102', date: '2026-12-21', startTime: '09:00:00', endTime: '11:00:00' } });
  eq('room conflict with newly created session -> 409', sessRoomConflict2.status, 409);
  const sessUpdBad = await req('PUT', '/api/sessions/5', { token: admin.token, body: { ...baseSession, title: 'Seance 5 - Spring Security', endTime: '07:00:00' } });
  eq('update session with invalid times -> 400', sessUpdBad.status, 400);
  const sessByProf = await req('GET', '/api/sessions/professor/1', { token: sophie.token });
  check('sessions of professor 1 (includes new session)', sessByProf.status === 200 && sessByProf.data.length === 4, `status ${sessByProf.status} count ${sessByProf.data && sessByProf.data.length}`);
  const sessFilter = await req('GET', '/api/sessions?groupId=1', { token: admin.token });
  check('filter sessions by groupId=1', sessFilter.status === 200 && sessFilter.data.length === 4, `status ${sessFilter.status} count ${sessFilter.data && sessFilter.data.length}`);
  const ttableGroup = await req('GET', '/api/sessions/timetable?groupId=1&from=2026-12-14&to=2026-12-18', { token: alice.token });
  check('student reads group timetable (emploi du temps) grouped by day', ttableGroup.status === 200 && ttableGroup.data.totalSessions === 3 && ttableGroup.data.days.length === 3, `status ${ttableGroup.status} ${brief(ttableGroup.data)}`);
  check('timetable days are chronological with day names', ttableGroup.data.days[0].date === '2026-12-14' && ttableGroup.data.days[0].dayOfWeek === 'MONDAY'
    && ttableGroup.data.days[1].date === '2026-12-16' && ttableGroup.data.days[1].dayOfWeek === 'WEDNESDAY'
    && ttableGroup.data.days[2].date === '2026-12-18' && ttableGroup.data.days[2].dayOfWeek === 'FRIDAY'
    && ttableGroup.data.groupName === 'L2-INFO-A', brief(ttableGroup.data.days && ttableGroup.data.days.map(d => `${d.date} ${d.dayOfWeek}`)));
  const ttableFull = await req('GET', '/api/sessions/timetable?groupId=1&from=2026-12-14&to=2026-12-21', { token: alice.token });
  check('timetable includes the newly created session 5', ttableFull.status === 200 && ttableFull.data.totalSessions === 4
    && ttableFull.data.days.length === 4 && ttableFull.data.days[3].date === '2026-12-21' && ttableFull.data.days[3].sessions[0].id === 5, brief(ttableFull.data));
  const ttableProf = await req('GET', '/api/sessions/timetable?professorId=2', { token: karim.token });
  check('professor timetable filtered by professorId=2', ttableProf.status === 200 && ttableProf.data.totalSessions === 1
    && ttableProf.data.days[0].date === '2026-12-15' && ttableProf.data.days[0].sessions[0].id === 3 && ttableProf.data.groupId === undefined, brief(ttableProf.data));
  const ttableNoFilter = await req('GET', '/api/sessions/timetable', { token: admin.token });
  eq('timetable without groupId or professorId -> 400', ttableNoFilter.status, 400);
  const ttableBadRange = await req('GET', '/api/sessions/timetable?groupId=1&from=2026-12-18&to=2026-12-14', { token: admin.token });
  eq('timetable with from after to -> 400', ttableBadRange.status, 400);
  const ttableUnknownGroup = await req('GET', '/api/sessions/timetable?groupId=999', { token: admin.token });
  eq('timetable for unknown group -> 404', ttableUnknownGroup.status, 404);

  section('Attendance service (business rules)');
  const attStudentPost = await req('POST', '/api/attendance', { token: alice.token, body: { studentId: 1, sessionId: 5, status: 'PRESENT' } });
  eq('student cannot record attendance -> 403', attStudentPost.status, 403);
  const attAdminPost = await req('POST', '/api/attendance', { token: admin.token, body: { studentId: 1, sessionId: 5, status: 'PRESENT' } });
  eq('admin cannot record attendance -> 403', attAdminPost.status, 403);
  const attKarimPost = await req('POST', '/api/attendance', { token: karim.token, body: { studentId: 1, sessionId: 5, status: 'PRESENT' } });
  eq('professor cannot record attendance for session of another professor -> 403', attKarimPost.status, 403);
  const attBadGroup = await req('POST', '/api/attendance', { token: sophie.token, body: { studentId: 4, sessionId: 5, status: 'PRESENT' } });
  eq('student not in session group (Feign student-service) -> 400', attBadGroup.status, 400);
  const attBadSession = await req('POST', '/api/attendance', { token: sophie.token, body: { studentId: 1, sessionId: 999, status: 'PRESENT' } });
  eq('unknown session (Feign academic-service) -> 404', attBadSession.status, 404);
  const attBadStudent = await req('POST', '/api/attendance', { token: sophie.token, body: { studentId: 999, sessionId: 5, status: 'PRESENT' } });
  eq('unknown student (Feign student-service) -> 404', attBadStudent.status, 404);
  const attInvalidStatus = await req('POST', '/api/attendance', { token: sophie.token, body: { studentId: 1, sessionId: 5, status: 'UNKNOWN' } });
  eq('invalid attendance status -> 400', attInvalidStatus.status, 400);

  const att12 = await req('POST', '/api/attendance', { token: sophie.token, body: { studentId: 1, sessionId: 5, status: 'PRESENT' } });
  eq('professor records PRESENT -> 201', att12.status, 201);
  eq('attendance 1 snapshot ids', `${att12.data.id}|${att12.data.subjectId}|${att12.data.groupId}|${att12.data.sessionDate}`, '12|1|1|2026-12-21');
  eq('recordedBy is professorId', att12.data.recordedBy, 1);
  const att12dup = await req('POST', '/api/attendance', { token: sophie.token, body: { studentId: 1, sessionId: 5, status: 'LATE' } });
  eq('duplicate attendance (student+session) -> 409', att12dup.status, 409);

  const attQueueBefore = await rabbit('GET', '/queues/%2F/notification.attendance.queue');
  const attAckBefore = (attQueueBefore.data && attQueueBefore.data.message_stats && attQueueBefore.data.message_stats.ack) || 0;
  const unreadYBefore = await req('GET', '/api/notifications/unread-count', { token: yassine.token });
  const unreadABefore = await req('GET', '/api/notifications/unread-count', { token: admin.token });
  const att13 = await req('POST', '/api/attendance', { token: sophie.token, body: { studentId: 2, sessionId: 5, status: 'ABSENT', note: 'Absence non justifiee' } });
  eq('professor records ABSENT -> 201', att13.status, 201);
  eq('new ABSENT record id is 13', att13.data.id, 13);
  const att14 = await req('POST', '/api/attendance', { token: sophie.token, body: { studentId: 3, sessionId: 5, status: 'LATE', note: 'Retard de 10 minutes' } });
  eq('professor records LATE -> 201', att14.status, 201);
  eq('new LATE record id is 14', att14.data.id, 14);

  const yNotifs = await waitForNotification(yassine.token, '/api/notifications/my',
    n => n.type === 'ABSENCE_RECORDED' && n.message && n.message.includes('Seance 5') && typeof n.eventId === 'string' && n.eventId.endsWith(':STUDENT'),
    'student ABSENCE_RECORDED notification for Seance 5');
  const yAbsenceNotif = Array.isArray(yNotifs.data) ? yNotifs.data.find(n => n.type === 'ABSENCE_RECORDED' && n.title && n.message && n.message.includes('Seance 5') && typeof n.eventId === 'string' && n.eventId.endsWith(':STUDENT')) : null;
  check('ABSENT triggers ABSENCE_RECORDED notification for student (asynchronous, via RabbitMQ)', !!yAbsenceNotif, brief(yNotifs.data));
  check('absence notification persisted with its RabbitMQ eventId (idempotency key)', !!(yAbsenceNotif && yAbsenceNotif.eventId && yAbsenceNotif.message === "Une absence a été enregistrée pour Yassine Benali lors de la séance 'Seance 5 - Spring Security' du 2026-12-21."), brief(yAbsenceNotif));
  const unreadYAfter = await waitForUnread(yassine.token, unreadYBefore.data.unreadCount + 1, 'student unread count after absence');
  eq('student unread count increases after absence', unreadYAfter.data.unreadCount, unreadYBefore.data.unreadCount + 1);
  const aNotifs = await waitForNotification(admin.token, '/api/notifications',
    n => n.type === 'ABSENCE_THRESHOLD_EXCEEDED' && n.message.includes('Yassine') && typeof n.eventId === 'string' && n.eventId.endsWith(':ADMIN'),
    'admin ABSENCE_THRESHOLD_EXCEEDED notification');
  const adminAlert = Array.isArray(aNotifs.data) ? aNotifs.data.find(n => n.type === 'ABSENCE_THRESHOLD_EXCEEDED' && n.message.includes('Yassine') && typeof n.eventId === 'string' && n.eventId.endsWith(':ADMIN')) : null;
  check('ABSENT above threshold triggers ABSENCE_THRESHOLD_EXCEEDED admin notification (via RabbitMQ)', !!adminAlert, brief(aNotifs.data));
  check('admin alert uses the same eventId base with :ADMIN suffix', !!(adminAlert && yAbsenceNotif && adminAlert.eventId === yAbsenceNotif.eventId.replace(/:STUDENT$/, ':ADMIN')), `${adminAlert && adminAlert.eventId} vs ${yAbsenceNotif && yAbsenceNotif.eventId}`);
  const unreadAAfter = await waitForUnread(admin.token, unreadABefore.data.unreadCount + 1, 'admin unread count after threshold alert');
  eq('admin unread count increases after threshold alert', unreadAAfter.data.unreadCount, unreadABefore.data.unreadCount + 1);

  const attQueueAfter = await pollUntil(() => rabbit('GET', '/queues/%2F/notification.attendance.queue'),
    r => r.status === 200 && ((r.data.message_stats && r.data.message_stats.ack) || 0) >= attAckBefore + 1,
    { label: 'attendance queue ack stats' });
  const attAckAfter = (attQueueAfter.data && attQueueAfter.data.message_stats && attQueueAfter.data.message_stats.ack) || 0;
  check('attendance.created message was published to RabbitMQ and acknowledged by the notification consumer', attAckAfter >= attAckBefore + 1, `ack before ${attAckBefore}, after ${attAckAfter}`);

  // Idempotency check on the real broker: republish the exact same event twice and verify no duplicate notification is stored.
  const baseAbsenceEventId = yAbsenceNotif.eventId.replace(/:STUDENT$/, '');
  const yCountBeforeDuplicate = yNotifs.data.length;
  const aCountBeforeDuplicate = aNotifs.data.length;
  const duplicatePayload = {
    eventId: baseAbsenceEventId, attendanceId: 13, studentId: 2, studentName: 'Yassine Benali', sessionId: 5,
    sessionTitle: 'Seance 5 - Spring Security', subjectId: 1, groupId: 1, sessionDate: '2026-12-21',
    status: 'ABSENT', atRisk: true, absenceRate: 100.0, thresholdPercent: 25.0,
    occurredAt: new Date().toISOString()
  };
  const publishBody = {
    properties: { content_type: 'application/json', message_id: baseAbsenceEventId, delivery_mode: 2 },
    routing_key: 'attendance.created',
    payload: JSON.stringify(duplicatePayload),
    payload_encoding: 'string'
  };
  const dupPublish1 = await rabbit('POST', '/exchanges/%2F/campusflow.events/publish', publishBody);
  const dupPublish2 = await rabbit('POST', '/exchanges/%2F/campusflow.events/publish', publishBody);
  check('duplicate attendance.created events are routed by RabbitMQ', dupPublish1.status === 200 && dupPublish1.data.routed === true && dupPublish2.status === 200 && dupPublish2.data.routed === true, `${brief(dupPublish1.data)} / ${brief(dupPublish2.data)}`);
  await new Promise(resolve => setTimeout(resolve, 2000));
  const yNotifsAfterDuplicate = await req('GET', '/api/notifications/my', { token: yassine.token });
  const aNotifsAfterDuplicate = await req('GET', '/api/notifications', { token: admin.token });
  check('redelivered event is idempotent: exactly one student notification for the eventId', notificationsOfEvent(yNotifsAfterDuplicate.data, baseAbsenceEventId).filter(n => n.recipientRole === 'STUDENT').length === 1, `${notificationsOfEvent(yNotifsAfterDuplicate.data, baseAbsenceEventId).length} matching, total ${yNotifsAfterDuplicate.data.length}`);
  check('redelivered event is idempotent: exactly one admin notification for the eventId', notificationsOfEvent(aNotifsAfterDuplicate.data, baseAbsenceEventId).filter(n => n.recipientRole === 'ADMIN').length === 1, `${notificationsOfEvent(aNotifsAfterDuplicate.data, baseAbsenceEventId).length} matching, total ${aNotifsAfterDuplicate.data.length}`);
  check('redelivered event creates no extra notifications at all', yNotifsAfterDuplicate.data.length === yCountBeforeDuplicate && aNotifsAfterDuplicate.data.length === aCountBeforeDuplicate, `student ${yCountBeforeDuplicate}->${yNotifsAfterDuplicate.data.length}, admin ${aCountBeforeDuplicate}->${aNotifsAfterDuplicate.data.length}`);

  const stats2 = await req('GET', '/api/attendance/student/2/stats', { token: admin.token });
  eq('student 2 stats: absenceRate', stats2.data.absenceRate, 100);
  eq('student 2 stats: atRisk', stats2.data.atRisk, true);
  eq('student 2 stats: totalSessions', stats2.data.totalSessions, 4);
  const atRisk1 = await req('GET', '/api/attendance/stats/at-risk', { token: admin.token });
  check('at-risk list initially contains students 2 and 5', atRisk1.status === 200 && atRisk1.data.length === 2 && atRisk1.data.some(s => s.studentId === 2) && atRisk1.data.some(s => s.studentId === 5), brief(atRisk1.data));
  const atRiskProf = await req('GET', '/api/attendance/stats/at-risk', { token: sophie.token });
  eq('professor cannot access at-risk endpoint -> 403', atRiskProf.status, 403);

  const attStudentHist = await req('GET', '/api/attendance/student/1', { token: alice.token });
  eq('student reads own attendance history -> 200', attStudentHist.status, 200);
  eq('alice has 4 attendance records', attStudentHist.data.length, 4);
  const attStudentOther = await req('GET', '/api/attendance/student/2', { token: alice.token });
  eq('student reads another student attendance -> 403', attStudentOther.status, 403);
  const attAliceOtherRec = await req('GET', '/api/attendance/13', { token: alice.token });
  eq('student reads attendance of another student -> 403', attAliceOtherRec.status, 403);
  const attAliceOwnRec = await req('GET', '/api/attendance/12', { token: alice.token });
  eq('student reads own attendance record -> 200', attAliceOwnRec.status, 200);
  const attKarimRead = await req('GET', '/api/attendance/12', { token: karim.token });
  eq('professor cannot read record of session of another professor -> 403', attKarimRead.status, 403);
  const attSophieRead = await req('GET', '/api/attendance/12', { token: sophie.token });
  eq('professor reads record of own session -> 200', attSophieRead.status, 200);

  const attStudentPut = await req('PUT', '/api/attendance/12', { token: alice.token, body: { status: 'ABSENT', note: 'Je modifie' } });
  eq('student cannot modify own attendance status -> 403', attStudentPut.status, 403);
  const attKarimPut = await req('PUT', '/api/attendance/12', { token: karim.token, body: { status: 'LATE', note: 'Modif' } });
  eq('professor cannot modify attendance of another professor -> 403', attKarimPut.status, 403);
  const attSophiePut = await req('PUT', '/api/attendance/14', { token: sophie.token, body: { status: 'PRESENT', note: 'Retard annule' } });
  eq('professor updates own attendance record -> 200', attSophiePut.status, 200);
  eq('attendance 14 status updated to PRESENT', attSophiePut.data.status, 'PRESENT');

  const attAllStudent = await req('GET', '/api/attendance', { token: alice.token });
  eq('student cannot list all attendance -> 403', attAllStudent.status, 403);
  const attAll = await req('GET', '/api/attendance', { token: admin.token });
  eq('admin lists 14 attendance records', attAll.data.length, 14);
  const attSession5 = await req('GET', '/api/attendance/session/5', { token: sophie.token });
  check('session 5 has 3 attendance records', attSession5.status === 200 && attSession5.data.length === 3, `status ${attSession5.status} count ${attSession5.data && attSession5.data.length}`);
  const attByCourse = await req('GET', '/api/attendance/course/1', { token: admin.token });
  eq('attendance by course (subject 1) has 9 records', attByCourse.data.length, 9);
  const attByGroup2 = await req('GET', '/api/attendance/group/2', { token: admin.token });
  eq('attendance by group 2 has 2 records', attByGroup2.data.length, 2);

  section('Justification service (upload, decisions, Feign -> attendance)');
  const jAliceForYassine = await req('POST', '/api/justifications', { token: alice.token, form: justificationForm(13, 'Pas a moi', PDF, 'faux.pdf', 'application/pdf') });
  eq('student cannot justify absence of another student -> 403', jAliceForYassine.status, 403);
  const jBadType = await req('POST', '/api/justifications', { token: yassine.token, form: justificationForm(13, 'Texte', Buffer.from('hello'), 'note.txt', 'text/plain') });
  eq('unsupported file type -> 400', jBadType.status, 400);
  const jPresent = await req('POST', '/api/justifications', { token: alice.token, form: justificationForm(12, 'Deja present', PDF, 'present.pdf', 'application/pdf') });
  eq('cannot justify a PRESENT attendance -> 400', jPresent.status, 400);
  const j3 = await req('POST', '/api/justifications', { token: yassine.token, form: justificationForm(13, 'Rendez-vous medical', PDF, 'certificat.pdf', 'application/pdf') });
  eq('student submits PDF justification -> 201', j3.status, 201);
  eq('justification 3 is PENDING', j3.data.status, 'PENDING');
  eq('justification 3 linked to attendance 13 and student 2', `${j3.data.attendanceId}|${j3.data.studentId}`, '13|2');
  check('justification response exposes file metadata', j3.data.fileName === 'certificat.pdf' && j3.data.contentType === 'application/pdf' && j3.data.fileSize === PDF.length, brief(j3.data));
  const j3dup = await req('POST', '/api/justifications', { token: yassine.token, form: justificationForm(13, 'Doublon', PDF, 'certificat2.pdf', 'application/pdf') });
  eq('duplicate PENDING justification for same attendance -> 409', j3dup.status, 409);
  const jUnknownAtt = await req('POST', '/api/justifications', { token: yassine.token, form: justificationForm(999, 'Inconnue', PDF, 'x.pdf', 'application/pdf') });
  eq('justification for unknown attendance -> 404', jUnknownAtt.status, 404);
  const jProf = await req('POST', '/api/justifications', { token: sophie.token, form: justificationForm(13, 'Prof', PDF, 'x.pdf', 'application/pdf') });
  eq('professor cannot submit justification -> 403', jProf.status, 403);

  const jAliceList = await req('GET', '/api/justifications', { token: alice.token });
  eq('student cannot list all justifications -> 403', jAliceList.status, 403);
  const jAliceReadYassine = await req('GET', '/api/justifications/3', { token: alice.token });
  eq('student cannot read justification of another student -> 403', jAliceReadYassine.status, 403);
  const jAliceFileYassine = await req('GET', '/api/justifications/3/file', { token: alice.token });
  eq('student cannot download file of another student -> 403', jAliceFileYassine.status, 403);
  const jProfRead = await req('GET', '/api/justifications/3', { token: sophie.token });
  eq('professor cannot read justifications -> 403', jProfRead.status, 403);
  const jLeaMy = await req('GET', '/api/justifications/student/5', { token: lea.token });
  check('lea lists her own justifications (seeded id 2)', jLeaMy.status === 200 && jLeaMy.data.length === 1 && jLeaMy.data[0].id === 2, `status ${jLeaMy.status} ${brief(jLeaMy.data)}`);
  const jLeaOther = await req('GET', '/api/justifications/student/2', { token: lea.token });
  eq('lea cannot list justifications of another student -> 403', jLeaOther.status, 403);
  const jLeaFile = await req('GET', '/api/justifications/2/file', { token: lea.token });
  check('student downloads own justification file -> 200 (image/png)', jLeaFile.status === 200 && (jLeaFile.headers.get('content-type') || '').includes('image/png') && jLeaFile.data.length > 0, `status ${jLeaFile.status} ct ${jLeaFile.headers.get('content-type')}`);
  const jLeaHist = await req('GET', '/api/justifications/2/history', { token: lea.token });
  check('lea reads history of her justification (SUBMITTED)', jLeaHist.status === 200 && jLeaHist.data.length === 1 && jLeaHist.data[0].action === 'SUBMITTED', brief(jLeaHist.data));

  const jPending = await req('GET', '/api/justifications?status=PENDING', { token: admin.token });
  check('admin filters PENDING justifications (ids 2 and 3)', jPending.status === 200 && jPending.data.length === 2 && jPending.data.some(j => j.id === 2) && jPending.data.some(j => j.id === 3), brief(jPending.data));
  const jAdminList = await req('GET', '/api/justifications', { token: admin.token });
  eq('admin lists all justifications', jAdminList.data.length, 3);

  const jRejectNoReason = await req('PUT', '/api/justifications/3/reject', { token: admin.token, body: {} });
  eq('reject without reason -> 400 validation', jRejectNoReason.status, 400);
  const yUnreadBeforeReject = (await req('GET', '/api/notifications/unread-count', { token: yassine.token })).data.unreadCount;
  const jReject = await req('PUT', '/api/justifications/3/reject', { token: admin.token, body: { rejectionReason: 'Document illisible' } });
  eq('admin rejects justification -> 200', jReject.status, 200);
  eq('justification 3 status REJECTED', jReject.data.status, 'REJECTED');
  eq('rejection reason stored', jReject.data.rejectionReason, 'Document illisible');
  eq('reviewedBy is admin userId', jReject.data.reviewedBy, 1);
  check('reviewedAt is set', typeof jReject.data.reviewedAt === 'string' && jReject.data.reviewedAt.length > 0, brief(jReject.data));
  const att13AfterReject = await req('GET', '/api/attendance/13', { token: admin.token });
  eq('rejected justification leaves attendance ABSENT', att13AfterReject.data.status, 'ABSENT');
  const yNotifsAfterReject = await waitForNotification(yassine.token, '/api/notifications/my',
    n => n.type === 'JUSTIFICATION_REJECTED' && n.message.includes('Document illisible'),
    'JUSTIFICATION_REJECTED notification');
  const rejNotif = yNotifsAfterReject.data.find(n => n.type === 'JUSTIFICATION_REJECTED' && n.message.includes('Document illisible'));
  check('rejection sends JUSTIFICATION_REJECTED notification with reason (via RabbitMQ)', !!rejNotif, brief(yNotifsAfterReject.data));
  check('rejection notification stored the justification.decided eventId', !!(rejNotif && typeof rejNotif.eventId === 'string' && rejNotif.eventId.length > 0), brief(rejNotif));
  const yUnreadAfterReject = await waitForUnread(yassine.token, yUnreadBeforeReject + 1, 'student unread count after rejection');
  eq('student unread count increases after rejection', yUnreadAfterReject.data.unreadCount, yUnreadBeforeReject + 1);
  const jHist3 = await req('GET', '/api/justifications/3/history', { token: admin.token });
  check('history of justification 3 has SUBMITTED then REJECTED', jHist3.status === 200 && jHist3.data.length === 2 && jHist3.data[0].action === 'SUBMITTED' && jHist3.data[1].action === 'REJECTED' && jHist3.data[1].comment.includes('Document illisible'), brief(jHist3.data));
  const jApproveRejected = await req('PUT', '/api/justifications/3/approve', { token: admin.token });
  eq('approve already processed justification -> 409', jApproveRejected.status, 409);

  const j4 = await req('POST', '/api/justifications', { token: yassine.token, form: justificationForm(13, 'Nouveau certificat lisible', PDF, 'certificat-lisible.pdf', 'application/pdf') });
  eq('student can resubmit after rejection -> 201', j4.status, 201);
  eq('resubmitted justification id is 4 (PENDING)', `${j4.data.id}|${j4.data.status}`, '4|PENDING');

  const jProfApprove = await req('PUT', '/api/justifications/2/approve', { token: sophie.token });
  eq('professor cannot approve justification -> 403', jProfApprove.status, 403);
  const lUnreadBeforeApprove = (await req('GET', '/api/notifications/unread-count', { token: lea.token })).data.unreadCount;
  const jApprove2 = await req('PUT', '/api/justifications/2/approve', { token: admin.token });
  eq('admin approves seeded justification 2 -> 200', jApprove2.status, 200);
  eq('justification 2 status APPROVED', jApprove2.data.status, 'APPROVED');
  const att8 = await req('GET', '/api/attendance/8', { token: admin.token });
  eq('attendance 8 marked EXCUSED via Feign', att8.data.status, 'EXCUSED');
  eq('attendance 8 linked to justification 2', att8.data.justificationId, 2);
  const lNotifs = await waitForNotification(lea.token, '/api/notifications/my',
    n => n.type === 'JUSTIFICATION_APPROVED' && n.message.includes('n°2'),
    'JUSTIFICATION_APPROVED notification for Lea');
  check('approval sends JUSTIFICATION_APPROVED notification to student (via RabbitMQ)', Array.isArray(lNotifs.data) && lNotifs.data.some(n => n.type === 'JUSTIFICATION_APPROVED' && n.message.includes('n°2')), brief(lNotifs.data));
  const lUnreadAfterApprove = await waitForUnread(lea.token, lUnreadBeforeApprove + 1, 'Lea unread count after approval');
  eq('student unread count increases after approval', lUnreadAfterApprove.data.unreadCount, lUnreadBeforeApprove + 1);
  const jApprove2Again = await req('PUT', '/api/justifications/2/approve', { token: admin.token });
  eq('approving again -> 409', jApprove2Again.status, 409);
  const jLeaApproveResubmit = await req('POST', '/api/justifications', { token: lea.token, form: justificationForm(8, 'Deja excuse', PDF, 'x.pdf', 'application/pdf') });
  eq('cannot justify an EXCUSED attendance -> 400', jLeaApproveResubmit.status, 400);

  const jApprove4 = await req('PUT', '/api/justifications/4/approve', { token: admin.token });
  eq('admin approves justification 4 -> 200', jApprove4.status, 200);
  const att13Final = await req('GET', '/api/attendance/13', { token: admin.token });
  eq('attendance 13 marked EXCUSED after approval', `${att13Final.data.status}|${att13Final.data.justificationId}`, 'EXCUSED|4');
  const yNotifsAfterApprove4 = await waitForNotification(yassine.token, '/api/notifications/my',
    n => n.type === 'JUSTIFICATION_APPROVED' && n.message.includes('n°4'),
    'JUSTIFICATION_APPROVED notification n°4 for Yassine');
  check('approval of justification 4 sends JUSTIFICATION_APPROVED notification to student', Array.isArray(yNotifsAfterApprove4.data) && yNotifsAfterApprove4.data.some(n => n.type === 'JUSTIFICATION_APPROVED' && n.message.includes('n°4')), brief(yNotifsAfterApprove4.data));
  const jHist4 = await req('GET', '/api/justifications/4/history', { token: admin.token });
  check('history of justification 4 has SUBMITTED then APPROVED', jHist4.status === 200 && jHist4.data.length === 2 && jHist4.data[1].action === 'APPROVED', brief(jHist4.data));
  const jAdminPdf = await req('GET', '/api/justifications/1/file', { token: admin.token });
  check('admin downloads seeded PDF justification', jAdminPdf.status === 200 && (jAdminPdf.headers.get('content-type') || '').includes('application/pdf') && jAdminPdf.data.slice(0, 5).toString() === '%PDF-', `status ${jAdminPdf.status} ct ${jAdminPdf.headers.get('content-type')}`);
  const jHist1 = await req('GET', '/api/justifications/1/history', { token: admin.token });
  check('history of seeded justification 1 (SUBMITTED, APPROVED)', jHist1.status === 200 && jHist1.data.length === 2 && jHist1.data[0].action === 'SUBMITTED' && jHist1.data[1].action === 'APPROVED', brief(jHist1.data));
  const jUnknown = await req('GET', '/api/justifications/999', { token: admin.token });
  eq('unknown justification -> 404', jUnknown.status, 404);

  section('Notifications (read, access control)');
  const adminRead = await req('PUT', `/api/notifications/${adminAlert.id}/read`, { token: admin.token });
  eq('admin marks notification as read -> 200', adminRead.status, 200);
  eq('notification read flag', adminRead.data.read, true);
  check('notification readAt set', typeof adminRead.data.readAt === 'string', brief(adminRead.data));
  const adminReadAgain = await req('PUT', `/api/notifications/${adminAlert.id}/read`, { token: admin.token });
  eq('marking read is idempotent', adminReadAgain.status, 200);
  const yReadAdminNotif = await req('GET', `/api/notifications/${adminAlert.id}`, { token: yassine.token });
  eq('student cannot read admin notification -> 403', yReadAdminNotif.status, 403);
  const yReadOwn = await req('PUT', `/api/notifications/${yAbsenceNotif.id}/read`, { token: yassine.token });
  eq('student marks own notification read -> 200', yReadOwn.status, 200);
  const yMyAfter = await req('GET', '/api/notifications/my', { token: yassine.token });
  check('read flag persisted on student notification', yMyAfter.data.find(n => n.id === yAbsenceNotif.id).read === true, brief(yMyAfter.data));
  const studentPostNotif = await req('POST', '/api/notifications', { token: alice.token, body: { recipientRole: 'STUDENT', studentId: 1, type: 'INFO', title: 'Test', message: 'Test' } });
  eq('student cannot create notification -> 403', studentPostNotif.status, 403);
  const invalidNotif = await req('POST', '/api/notifications', { token: admin.token, body: { recipientRole: 'STUDENT', type: 'INFO', title: 'Sans etudiant', message: 'x' } });
  eq('STUDENT notification without studentId -> 400', invalidNotif.status, 400);
  const invalidNotifType = await req('POST', '/api/notifications', { token: admin.token, body: { recipientRole: 'ADMIN', type: 'NOPE', title: 'x', message: 'x' } });
  eq('invalid notification type -> 400', invalidNotifType.status, 400);
  const leaUnread = await req('GET', '/api/notifications/unread-count', { token: lea.token });
  check('lea has at least 2 unread notifications', leaUnread.data.unreadCount >= 2, brief(leaUnread.data));
  const leaReadAll = await req('PUT', '/api/notifications/read-all', { token: lea.token });
  eq('mark all read -> unreadCount 0', `${leaReadAll.status}|${leaReadAll.data.unreadCount}`, '200|0');
  const leaUnreadAfter = await req('GET', '/api/notifications/unread-count', { token: lea.token });
  eq('lea unread count is 0 after read-all', leaUnreadAfter.data.unreadCount, 0);

  section('Attendance statistics');
  const summary = await req('GET', '/api/attendance/stats/summary', { token: admin.token });
  check('global summary counts (total 14, P7 L1 A3 E3)', summary.status === 200 && summary.data.total === 14 && summary.data.present === 7 && summary.data.late === 1 && summary.data.absent === 3 && summary.data.excused === 3, brief(summary.data));
  check('global summary rates (57.14 / 21.43 / 21.43, threshold 25)', summary.data.presenceRate === 57.14 && summary.data.absenceRate === 21.43 && summary.data.justifiedAbsenceRate === 21.43 && summary.data.thresholdPercent === 25, brief(summary.data));
  const summaryProf = await req('GET', '/api/attendance/stats/summary', { token: sophie.token });
  eq('professor can read stats summary -> 200', summaryProf.status, 200);
  const summaryStudent = await req('GET', '/api/attendance/stats/summary', { token: alice.token });
  eq('student cannot read stats summary -> 403', summaryStudent.status, 403);

  const st1 = await req('GET', '/api/attendance/student/1/stats', { token: alice.token });
  check('alice stats: total 4, P3 E1, presence 75, unjustified absence 0, justified 25, not at risk (EXCUSED excluded)',
    st1.status === 200 && st1.data.totalSessions === 4 && st1.data.present === 3 && st1.data.absent === 0 && st1.data.excused === 1 && st1.data.presenceRate === 75 && st1.data.absenceRate === 0 && st1.data.justifiedAbsenceRate === 25 && st1.data.atRisk === false,
    brief(st1.data));
  const st1Range = await req('GET', '/api/attendance/student/1/stats?from=2026-12-15&to=2026-12-21', { token: admin.token });
  check('alice stats on period 12-15..12-21: total 3, P2 E1', st1Range.status === 200 && st1Range.data.totalSessions === 3 && st1Range.data.present === 2 && st1Range.data.excused === 1, brief(st1Range.data));
  const stBadRange = await req('GET', '/api/attendance/student/1/stats?from=2026-12-21&to=2026-12-15', { token: admin.token });
  eq('stats with from > to -> 400', stBadRange.status, 400);
  const st2 = await req('GET', '/api/attendance/student/2/stats', { token: admin.token });
  check('student 2 stats after approvals: A3 E1, absenceRate 75, atRisk true', st2.status === 200 && st2.data.absent === 3 && st2.data.excused === 1 && st2.data.absenceRate === 75 && st2.data.atRisk === true, brief(st2.data));
  const atRiskFinal = await req('GET', '/api/attendance/stats/at-risk', { token: admin.token });
  check('at-risk list now only student 2 (student 5 justified)', atRiskFinal.status === 200 && atRiskFinal.data.length === 1 && atRiskFinal.data[0].studentId === 2, brief(atRiskFinal.data));
  const byGroup = await req('GET', '/api/attendance/stats/by-group', { token: admin.token });
  check('by-group: group 1 has 12 records (absenceRate 25.0) and group 2 has 2 records (absenceRate 0.0)',
    byGroup.status === 200 && byGroup.data.length === 2 &&
    byGroup.data[0].groupId === 1 && byGroup.data[0].total === 12 && byGroup.data[0].absent === 3 && byGroup.data[0].presenceRate === 58.33 && byGroup.data[0].absenceRate === 25 &&
    byGroup.data[1].groupId === 2 && byGroup.data[1].total === 2 && byGroup.data[1].absent === 0 && byGroup.data[1].absenceRate === 0,
    brief(byGroup.data));
  const bySubject = await req('GET', '/api/attendance/stats/by-subject', { token: admin.token });
  check('by-subject: 3 subjects with expected counts', bySubject.status === 200 && bySubject.data.length === 3 &&
    bySubject.data[0].subjectId === 1 && bySubject.data[0].total === 9 && bySubject.data[0].absent === 2 && bySubject.data[0].excused === 1 && bySubject.data[0].absenceRate === 22.22 &&
    bySubject.data[1].subjectId === 2 && bySubject.data[1].total === 2 && bySubject.data[1].absent === 0 &&
    bySubject.data[2].subjectId === 3 && bySubject.data[2].total === 3 && bySubject.data[2].absent === 1, brief(bySubject.data));
  const byStudent = await req('GET', '/api/attendance/stats/by-student', { token: admin.token });
  check('by-student: 5 students, at-risk first (student 2)', byStudent.status === 200 && byStudent.data.length === 5 && byStudent.data[0].studentId === 2 && byStudent.data[0].atRisk === true && byStudent.data.filter(s => s.atRisk).length === 1, brief(byStudent.data));
  const byGroupPeriod = await req('GET', '/api/attendance/stats/by-group?from=2026-12-15&to=2026-12-15', { token: admin.token });
  check('by-group on 2026-12-15 only: group 2 with 2 records', byGroupPeriod.status === 200 && byGroupPeriod.data.length === 1 && byGroupPeriod.data[0].groupId === 2 && byGroupPeriod.data[0].total === 2, brief(byGroupPeriod.data));

  section('Report service (aggregation through Feign)');
  const repSummary = await req('GET', '/api/reports/summary', { token: admin.token });
  check('report summary: total 14, atRiskCount 1 (student 2 Yassine), 2 groups, 3 subjects',
    repSummary.status === 200 && repSummary.data.summary.total === 14 && repSummary.data.atRiskCount === 1 &&
    repSummary.data.atRiskStudents.length === 1 && repSummary.data.atRiskStudents[0].studentId === 2 && repSummary.data.atRiskStudents[0].firstName === 'Yassine' && repSummary.data.atRiskStudents[0].lastName === 'Benali' &&
    repSummary.data.groups.length === 2 && repSummary.data.subjects.length === 3,
    brief(repSummary.data));
  const g1 = repSummary.data.groups.find(g => g.groupId === 1);
  check('report summary group 1 enriched (name L2-INFO-A, className L2 Informatique, studentCount 3, total 12)', g1 && g1.groupName === 'L2-INFO-A' && g1.className === 'L2 Informatique' && g1.studentCount === 3 && g1.total === 12, brief(g1));
  const s1 = repSummary.data.subjects.find(s => s.subjectId === 1);
  check('report summary subject 1 enriched (code SPRING, name, total 9)', s1 && s1.subjectCode === 'SPRING' && typeof s1.subjectName === 'string' && s1.total === 9, brief(s1));
  const repPeriodFilter = await req('GET', '/api/reports/summary?from=2026-12-20&to=2026-12-31', { token: admin.token });
  check('report summary filtered 12-20..12-31: total 3, P2 E1, atRiskCount 0', repPeriodFilter.status === 200 && repPeriodFilter.data.summary.total === 3 && repPeriodFilter.data.summary.present === 2 && repPeriodFilter.data.summary.excused === 1 && repPeriodFilter.data.atRiskCount === 0 && repPeriodFilter.data.groups.length === 1, brief(repPeriodFilter.data));
  const repBadRange = await req('GET', '/api/reports/summary?from=2026-12-31&to=2026-12-01', { token: admin.token });
  eq('report summary from > to -> 400', repBadRange.status, 400);

  const repStd = await req('GET', '/api/reports/students/1', { token: admin.token });
  check('student report alice: identity + stats + 4 attendances', repStd.status === 200 && repStd.data.studentNumber === 'ETU001' && repStd.data.firstName === 'Alice' && repStd.data.stats.totalSessions === 4 && repStd.data.attendances.length === 4, brief(repStd.data));
  const repStd404 = await req('GET', '/api/reports/students/999', { token: admin.token });
  eq('report for unknown student -> 404', repStd404.status, 404);

  const repGroup = await req('GET', '/api/reports/groups/1', { token: admin.token });
  check('group report: L2-INFO-A, L2 Informatique, 3 students, stats total 12', repGroup.status === 200 && repGroup.data.groupName === 'L2-INFO-A' && repGroup.data.className === 'L2 Informatique' && repGroup.data.studentCount === 3 && repGroup.data.students.length === 3 && repGroup.data.stats.total === 12, brief(repGroup.data));
  const g1Student2 = repGroup.data.students.find(s => s.studentId === 2);
  check('group report student 2 line: atRisk true, absenceRate 75', g1Student2 && g1Student2.lastName === 'Benali' && g1Student2.stats.atRisk === true && g1Student2.stats.absenceRate === 75, brief(g1Student2));
  const g1Student1 = repGroup.data.students.find(s => s.studentId === 1);
  check('group report student 1 line: absenceRate 0, excused 1', g1Student1 && g1Student1.stats.absenceRate === 0 && g1Student1.stats.excused === 1, brief(g1Student1));
  const repGroup404 = await req('GET', '/api/reports/groups/999', { token: admin.token });
  eq('report for unknown group -> 404', repGroup404.status, 404);

  const repSubjects = await req('GET', '/api/reports/subjects', { token: admin.token });
  check('subjects report: 3 enriched subjects', repSubjects.status === 200 && repSubjects.data.length === 3 && repSubjects.data.map(s => s.subjectCode).join(',') === 'SPRING,DBA,RES', brief(repSubjects.data));

  const repTop = await req('GET', '/api/reports/subjects/top-absences?limit=2', { token: admin.token });
  check('top absences limit 2: subject 1 (2 absences) then subject 3 (1 absence)', repTop.status === 200 && repTop.data.subjects.length === 2 && repTop.data.subjects[0].subjectId === 1 && repTop.data.subjects[0].absent === 2 && repTop.data.subjects[1].subjectId === 3 && repTop.data.subjects[1].absent === 1, brief(repTop.data));
  const repTopBad = await req('GET', '/api/reports/subjects/top-absences?limit=0', { token: admin.token });
  eq('top absences limit 0 -> 400', repTopBad.status, 400);
  const repTopDefault = await req('GET', '/api/reports/subjects/top-absences', { token: admin.token });
  check('top absences default limit 3 returns 3 subjects', repTopDefault.status === 200 && repTopDefault.data.limit === 3 && repTopDefault.data.subjects.length === 3, brief(repTopDefault.data));

  const repPeriodMissing = await req('GET', '/api/reports/period', { token: admin.token });
  eq('period report without params -> 400', repPeriodMissing.status, 400);
  const repPeriod = await req('GET', '/api/reports/period?from=2026-12-01&to=2026-12-31', { token: admin.token });
  check('period report generated and persisted (reportId 1, total 14)', repPeriod.status === 200 && repPeriod.data.reportId === 1 && repPeriod.data.from === '2026-12-01' && repPeriod.data.to === '2026-12-31' && repPeriod.data.content.summary.total === 14, brief(repPeriod.data));
  const repHistory = await req('GET', '/api/reports/history', { token: admin.token });
  check('report history lists persisted report', repHistory.status === 200 && repHistory.data.length === 1 && repHistory.data[0].id === 1 && repHistory.data[0].type === 'PERIOD' && repHistory.data[0].generatedBy === 1, brief(repHistory.data));
  const repHistoryDetail = await req('GET', '/api/reports/history/1', { token: admin.token });
  check('persisted report content retrievable with summary total 14', repHistoryDetail.status === 200 && repHistoryDetail.data.content && repHistoryDetail.data.content.summary && repHistoryDetail.data.content.summary.total === 14, brief(repHistoryDetail.data));
  const repHistory404 = await req('GET', '/api/reports/history/99', { token: admin.token });
  eq('unknown report history -> 404', repHistory404.status, 404);
  const repProf = await req('GET', '/api/reports/summary', { token: sophie.token });
  eq('professor cannot access reports -> 403', repProf.status, 403);
  const repStudent = await req('GET', '/api/reports/summary', { token: alice.token });
  eq('student cannot access reports -> 403', repStudent.status, 403);

  console.log(`\n===== RESULT: ${passed} passed, ${failed} failed =====`);
  if (failed > 0) {
    console.log('Failures:');
    failures.forEach(f => console.log(' - ' + f));
    process.exit(1);
  }
}

main().catch(err => {
  console.error('E2E script crashed:', err);
  process.exit(2);
});
