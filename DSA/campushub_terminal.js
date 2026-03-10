#!/usr/bin/env node
// ╔══════════════════════════════════════════════════════════════╗
//  CampusHub — Full Interactive Terminal App
//  Run with: node campushub_terminal.js
//  No login required. All features accessible from the menu.
// ╚══════════════════════════════════════════════════════════════╝

'use strict';
const readline = require('readline');

// ──────────────────────────────────────────────────────────────
//  TERMINAL COLOURS & STYLE HELPERS
// ──────────────────────────────────────────────────────────────
const C = {
  reset:   '\x1b[0m',
  bold:    '\x1b[1m',
  dim:     '\x1b[2m',
  // fg colours
  blue:    '\x1b[94m',
  cyan:    '\x1b[96m',
  green:   '\x1b[92m',
  yellow:  '\x1b[93m',
  red:     '\x1b[91m',
  magenta: '\x1b[95m',
  white:   '\x1b[97m',
  grey:    '\x1b[90m',
  // bg colours
  bgBlue:  '\x1b[44m',
  bgGreen: '\x1b[42m',
  bgRed:   '\x1b[41m',
};

const b  = s => `${C.bold}${s}${C.reset}`;
const bl = s => `${C.blue}${s}${C.reset}`;
const cy = s => `${C.cyan}${s}${C.reset}`;
const gr = s => `${C.green}${s}${C.reset}`;
const ye = s => `${C.yellow}${s}${C.reset}`;
const re = s => `${C.red}${s}${C.reset}`;
const mg = s => `${C.magenta}${s}${C.reset}`;
const dm = s => `${C.dim}${s}${C.reset}`;

const WIDE  = 62;
const line  = (ch = '─') => ch.repeat(WIDE);
const box   = (title, color = C.blue) =>
  `${color}${C.bold}╔${'═'.repeat(WIDE)}╗\n║  ${title.padEnd(WIDE - 2)}║\n╚${'═'.repeat(WIDE)}╝${C.reset}`;
const hr    = (color = C.grey)  => `${color}${line()}${C.reset}`;
const tag   = (label, color)    => `${color}[${label}]${C.reset}`;

// ──────────────────────────────────────────────────────────────
//  UTILITY FUNCTIONS  (declared first — avoid hoisting issues)
// ──────────────────────────────────────────────────────────────

/** Returns attendance % for a subject */
function attPct(s) { return s.total ? Math.round((s.attended / s.total) * 100) : 0; }

/** Colour-coded attendance status label */
function attLabel(p) {
  if (p >= 85) return gr('● Safe');
  if (p >= 80) return ye('● Borderline');
  return re('● At Risk');
}

/** Returns how many more classes needed to reach 85% */
function classesNeeded(s) {
  if (attPct(s) >= 85) return 0;
  return Math.ceil((0.85 * s.total - s.attended) / 0.15);
}

/** Relative timestamp */
function timeAgo(ts) {
  const d = (Date.now() - ts) / 1000;
  if (d < 60)    return 'just now';
  if (d < 3600)  return `${Math.floor(d / 60)}m ago`;
  if (d < 86400) return `${Math.floor(d / 3600)}h ago`;
  return `${Math.floor(d / 86400)}d ago`;
}

/** Returns O(1) hash map of subject→periodCount for a given day */
function getAffectedSlots(dayShort) {
  const map = {};
  PERIODS.forEach((_, pi) => {
    const val = timetable[`${dayShort}_${pi}`];
    if (val) {
      const name = val.split('||')[0];
      map[name] = (map[name] || 0) + 1;
    }
  });
  return map;
}

/** Pads or trims a string to exact width */
function pad(str, w) { return String(str).slice(0, w).padEnd(w); }

// ──────────────────────────────────────────────────────────────
//  DATA STORE  (mirrors Firebase collections — no auth needed)
// ──────────────────────────────────────────────────────────────
const CURRENT_USER = { name: 'Demo Student', role: 'Student', uid: 'u_demo' };

let subjects = [
  { id:'s1', name:'Data Structures', total:52, attended:48,
    ltps:{ L:{total:30,attended:28}, T:{total:10,attended:9}, P:{total:8,attended:7}, S:{total:4,attended:4} } },
  { id:'s2', name:'Algorithms',      total:38, attended:29,
    ltps:{ L:{total:28,attended:20}, T:{total:8,attended:7}, P:{total:0,attended:0}, S:{total:2,attended:2} } },
  { id:'s3', name:'OS',              total:40, attended:35,
    ltps:{ L:{total:28,attended:25}, T:{total:8,attended:7}, P:{total:4,attended:3} } },
  { id:'s4', name:'Maths',           total:40, attended:36,
    ltps:{ L:{total:30,attended:28}, T:{total:10,attended:8} } },
  { id:'s5', name:'Physics',         total:30, attended:22,
    ltps:{ L:{total:20,attended:14}, P:{total:10,attended:8} } },
];

let doubts = [
  { id:'d1', text:'What is recursion?',         subject:'Data Structures', votes:5, voters:['u1','u2'], status:'Pending',  answers:[], postedBy:'anon', ts:Date.now()-3600000 },
  { id:'d2', text:'Explain virtual memory.',    subject:'OS',              votes:3, voters:['u1'],      status:'Answered', answers:[{id:'a1',text:'Virtual memory is an abstraction that gives processes the illusion of a large contiguous address space.',by:'Alice',role:'Faculty',ts:Date.now()-1800000}], postedBy:'anon', ts:Date.now()-7200000 },
  { id:'d3', text:"Newton's laws explained?",   subject:'Physics',         votes:1, voters:[],           status:'Pending',  answers:[], postedBy:'anon', ts:Date.now()-600000 },
  { id:'d4', text:'Fourier series basics?',     subject:'Maths',           votes:7, voters:['u3'],       status:'Pending',  answers:[], postedBy:'anon', ts:Date.now()-86400000 },
  { id:'d5', text:'Time complexity of BFS?',    subject:'Algorithms',      votes:4, voters:['u2','u3'],  status:'Pending',  answers:[], postedBy:'anon', ts:Date.now()-43200000 },
];

let skills = [
  { id:'sk1', name:'Python Tutoring', type:'offer',   user:'Alice', role:'Student', tags:['python','coding'],     desc:'Can help with Python basics to OOP.', avail:'Weekdays 4-6pm' },
  { id:'sk2', name:'ML Help Needed',  type:'request', user:'Bob',   role:'Student', tags:['ml','ai'],             desc:'Looking for help on scikit-learn.',    avail:'Weekends' },
  { id:'sk3', name:'DSA Coaching',    type:'offer',   user:'Carol', role:'Faculty', tags:['dsa','algorithms'],   desc:'Expert in DSA and competitive programming.', avail:'Mon/Wed 5pm' },
  { id:'sk4', name:'React Tutoring',  type:'offer',   user:'Dave',  role:'Student', tags:['react','frontend'],   desc:'Can teach React hooks and state management.', avail:'Tue/Thu 6pm' },
];

let market = [
  { id:'m1', title:'DSA Handwritten Notes', cat:'notes', subject:'Data Structures', sem:'3rd Sem', price:80,  seller:'Alice', condition:null,  desc:'Complete notes covering all topics with diagrams.' },
  { id:'m2', title:'Physics Textbook',      cat:'book',  subject:'Physics',         sem:'2nd Sem', price:200, seller:'Bob',   condition:'Good', desc:'HC Verma Vol 1, minor pencil marks on pg 45-60.' },
  { id:'m3', title:'Maths Notes',           cat:'notes', subject:'Maths',           sem:'3rd Sem', price:60,  seller:'Carol', condition:null,  desc:'Fourier series, Laplace transforms, full syllabus.' },
  { id:'m4', title:'OS Reference Book',     cat:'book',  subject:'OS',              sem:'4th Sem', price:150, seller:'Dave',  condition:'New',  desc:'Galvin OS concepts, barely used.' },
];

let inbox = [
  { id:'n1', type:'connect_received', title:'Alice wants to connect', body:'Hi! I can help with DSA. When are you free?', read:false, from:'Alice', ts:Date.now()-60000 },
  { id:'n2', type:'buy_received',     title:'Bob wants to buy your notes', body:'Interested in your Maths notes! Is ₹50 okay?', read:true,  from:'Bob',   ts:Date.now()-3600000 },
  { id:'n3', type:'system',           title:'Welcome to CampusHub', body:'Your campus companion is ready. Explore all features!', read:false, ts:Date.now()-86400000 },
];

// Timetable: hash map  key = "Day_PeriodIndex"
let timetable = {
  'Mon_0':'Data Structures||L', 'Mon_1':'Maths||T',    'Mon_3':'OS||L',
  'Tue_0':'Physics||P',          'Tue_2':'Algorithms||L','Tue_4':'Data Structures||T',
  'Wed_1':'Data Structures||P',  'Wed_2':'Maths||L',
  'Thu_0':'Maths||L',            'Thu_3':'Algorithms||T','Thu_5':'OS||T',
  'Fri_0':'Physics||L',          'Fri_2':'OS||P',        'Fri_4':'Data Structures||S',
};

const DAYS    = ['Mon','Tue','Wed','Thu','Fri','Sat'];
const PERIODS = ['P1','P2','P3','P4','P5','P6','P7','P8'];
const LTPS_META = {
  L:{ label:'Lecture',   icon:'📖' },
  T:{ label:'Tutorial',  icon:'✏️' },
  P:{ label:'Practical', icon:'🔬' },
  S:{ label:'Skill',     icon:'⚡' },
};

let nextId = { subject:10, doubt:10, skill:10, market:10, inbox:10 };
const newId = type => `${type[0]}${nextId[type]++}`;

// ──────────────────────────────────────────────────────────────
//  READLINE INTERFACE
// ──────────────────────────────────────────────────────────────
const rl = readline.createInterface({ input: process.stdin, output: process.stdout });
const ask = q => new Promise(res => rl.question(q, res));

async function prompt(label) {
  return (await ask(`  ${C.cyan}${label}${C.reset} `)).trim();
}
async function confirm(msg) {
  const a = await prompt(`${msg} (y/n):`);
  return a.toLowerCase() === 'y';
}
async function pressEnter() {
  await ask(`\n  ${dm('Press Enter to continue…')}`);
}
function clear() { process.stdout.write('\x1Bc'); }

// ──────────────────────────────────────────────────────────────
//  HEADER / DASHBOARD BANNER
// ──────────────────────────────────────────────────────────────
function printHeader() {
  const unread = inbox.filter(n => !n.read).length;
  const pending = doubts.filter(d => d.status === 'Pending').length;
  console.log(`\n${C.blue}${C.bold}`);
  console.log('  ╔══════════════════════════════════════════════════════════╗');
  console.log('  ║   🎓  C A M P U S H U B  —  Terminal Edition            ║');
  console.log('  ╚══════════════════════════════════════════════════════════╝');
  console.log(`${C.reset}`);
  console.log(`  ${dm('User:')} ${b(CURRENT_USER.name)} ${dm('·')} ${cy(CURRENT_USER.role)}   ` +
    `${unread > 0 ? re(`🔔 ${unread} unread`) : dm('🔔 0 unread')}   ` +
    `${pending > 0 ? ye(`❓ ${pending} pending doubts`) : gr('❓ 0 pending')}`);
  console.log();
}

// ──────────────────────────────────────────────────────────────
//  MAIN MENU
// ──────────────────────────────────────────────────────────────
async function mainMenu() {
  while (true) {
    clear();
    printHeader();
    console.log(`  ${hr()}`);
    console.log(`  ${b('MAIN MENU')}`);
    console.log(`  ${hr()}`);
    const items = [
      ['1', '🏠', 'Dashboard',       'Stats overview'],
      ['2', '❓', 'Doubt Forum',      'Browse, post & answer doubts'],
      ['3', '📊', 'Attendance',       'Track subject-wise attendance'],
      ['4', '🗓️', 'Timetable',        'View weekly schedule'],
      ['5', '🔮', 'Holiday Simulator','Check skip impact on attendance'],
      ['6', '🤝', 'Skill Exchange',   'Offer or request peer help'],
      ['7', '🛒', 'Marketplace',      'Buy & sell notes and books'],
      ['8', '🔔', 'Inbox',            'Notifications & messages'],
      ['0', '🚪', 'Exit',             ''],
    ];
    items.forEach(([n, icon, label, sub]) => {
      const num  = n === '0' ? re(n) : cy(n);
      const desc = sub ? dm(` — ${sub}`) : '';
      console.log(`  ${num}  ${icon}  ${b(label)}${desc}`);
    });
    console.log();

    const choice = await prompt('→ Choose option:');
    switch (choice) {
      case '1': await viewDashboard();    break;
      case '2': await viewDoubts();       break;
      case '3': await viewAttendance();   break;
      case '4': await viewTimetable();    break;
      case '5': await viewSimulation();   break;
      case '6': await viewSkills();       break;
      case '7': await viewMarketplace();  break;
      case '8': await viewInbox();        break;
      case '0':
        console.log(`\n  ${gr('👋 Goodbye! Keep attending classes! 😄')}\n`);
        rl.close();
        process.exit(0);
      default:
        console.log(`  ${re('Invalid choice. Try again.')}`);
        await pressEnter();
    }
  }
}

// ──────────────────────────────────────────────────────────────
//  1. DASHBOARD
//  DSA concepts: reduce (aggregation), filter, map
// ──────────────────────────────────────────────────────────────
async function viewDashboard() {
  clear();
  console.log(`\n  ${box('🏠  DASHBOARD — Overview', C.blue)}\n`);

  // ── Aggregation (reduce) ──────────────────────────────────
  const totalClasses   = subjects.reduce((a, s) => a + s.total, 0);
  const totalAttended  = subjects.reduce((a, s) => a + s.attended, 0);
  const overallPct     = totalClasses ? Math.round((totalAttended / totalClasses) * 100) : 0;

  const statColor = overallPct >= 85 ? C.green : overallPct >= 80 ? C.yellow : C.red;
  const pendingD  = doubts.filter(d => d.status === 'Pending').length;
  const unreadN   = inbox.filter(n => !n.read).length;

  console.log(`  ${hr()}`);
  console.log(`  ${b('QUICK STATS')}`);
  console.log(`  ${hr()}`);
  console.log(`  Overall Attendance : ${statColor}${C.bold}${overallPct}%${C.reset}  (${totalAttended}/${totalClasses} classes)`);
  console.log(`  Pending Doubts     : ${ye(b(pendingD))}`);
  console.log(`  Skills Listed      : ${cy(b(skills.length))}`);
  console.log(`  Marketplace Items  : ${mg(b(market.length))}`);
  console.log(`  Unread Inbox       : ${unreadN > 0 ? re(b(unreadN)) : gr(b(0))}`);

  // ── At-risk subjects (filter) ─────────────────────────────
  const atRisk = subjects.filter(s => attPct(s) < 85);
  console.log(`\n  ${hr()}`);
  if (atRisk.length === 0) {
    console.log(`  ${gr('✅ All subjects are above 85% — you\'re safe!')}`);
  } else {
    console.log(`  ${b('⚠️  ATTENDANCE ALERTS')}`);
    console.log(`  ${hr()}`);
    atRisk.forEach(s => {
      const p = attPct(s);
      const need = classesNeeded(s);
      console.log(`  ${re('●')} ${b(s.name.padEnd(20))} ${re(p + '%')}  — Need ${ye(need + ' more classes')} to reach 85%`);
    });
  }

  // ── Latest doubts (slice) ─────────────────────────────────
  console.log(`\n  ${hr()}`);
  console.log(`  ${b('📢 LATEST DOUBTS (top 3)')}`);
  console.log(`  ${hr()}`);
  doubts.slice(0, 3).forEach(d => {
    const statusColor = d.status === 'Answered' ? C.green : C.yellow;
    console.log(`  ${dm('•')} ${d.text}  ${statusColor}[${d.status}]${C.reset}  ${dm('▲ ' + d.votes)}`);
  });

  console.log();
  await pressEnter();
}

// ──────────────────────────────────────────────────────────────
//  2. DOUBT FORUM
//  DSA: sorting (unanswered-first + votes), filter, linear search, Set (votes)
// ──────────────────────────────────────────────────────────────
async function viewDoubts() {
  while (true) {
    clear();
    console.log(`\n  ${box('❓  DOUBT FORUM', C.cyan)}\n`);

    // ── Sort: unanswered first → votes desc ──────────────────
    const sorted = [...doubts].sort((a, b) => {
      if (!a.answers.length && b.answers.length) return -1;
      if (a.answers.length && !b.answers.length) return 1;
      return (b.votes || 0) - (a.votes || 0);
    });

    console.log(`  ${'#'.padEnd(4)} ${'Doubt'.padEnd(32)} ${'Subject'.padEnd(18)} ${'Status'.padEnd(12)} Votes`);
    console.log(`  ${hr('-')}`);
    sorted.forEach((d, i) => {
      const statusColor = d.status === 'Answered' ? C.green : d.status === 'Explained in Class' ? C.cyan : C.yellow;
      const hasAns = d.answers.length ? gr(' ✓') : '';
      console.log(
        `  ${cy((i+1)+'').padEnd(4)} ${pad(d.text, 32)}  ${dm(pad(d.subject||'—', 18))} ` +
        `${statusColor}${pad(d.status, 12)}${C.reset}  ${ye('▲'+d.votes)}${hasAns}`
      );
    });

    console.log();
    console.log(`  ${cy('P')} Post new doubt    ${cy('V')} Vote on doubt    ${cy('A')} Answer a doubt`);
    console.log(`  ${cy('R')} Read full doubt   ${cy('S')} Change status    ${cy('D')} Delete doubt`);
    console.log(`  ${cy('F')} Filter by subject ${cy('0')} Back`);
    console.log();

    const choice = (await prompt('→ Action:')).toUpperCase();

    if (choice === '0') return;

    if (choice === 'P') {
      // ── Post new doubt ────────────────────────────────────
      console.log(`\n  ${b('Post New Doubt (Anonymous)')}`);
      const text = await prompt('Question:');
      if (!text) { console.log(re('  Empty doubt.')); await pressEnter(); continue; }
      console.log(`  Subjects: ${subjects.map((s,i) => `${cy(i+1)} ${s.name}`).join('  ')}`);
      const subChoice = await prompt('Subject # (or Enter to skip):');
      const sub = subjects[parseInt(subChoice)-1];
      doubts.unshift({
        id: newId('doubt'), text, subject: sub?.name || '',
        votes:0, voters:[], status:'Pending', answers:[],
        postedBy:'anon', ts: Date.now(),
      });
      console.log(gr('  ✅ Doubt posted anonymously!'));
      await pressEnter();

    } else if (choice === 'V') {
      // ── Toggle vote — uses Set for deduplication ──────────
      const n = parseInt(await prompt('Doubt # to vote:'));
      const d = sorted[n - 1];
      if (!d) { console.log(re('  Invalid.')); await pressEnter(); continue; }
      const voterSet = new Set(d.voters);
      const uid = CURRENT_USER.uid;
      if (voterSet.has(uid)) {
        voterSet.delete(uid); d.votes--;
        console.log(ye(`  ▼ Removed vote from "${d.text.slice(0,40)}"`));
      } else {
        voterSet.add(uid); d.votes++;
        console.log(gr(`  ▲ Voted on "${d.text.slice(0,40)}"`));
      }
      d.voters = [...voterSet];
      await pressEnter();

    } else if (choice === 'R') {
      // ── Read full doubt with answers ──────────────────────
      const n = parseInt(await prompt('Doubt # to read:'));
      const d = sorted[n - 1];
      if (!d) { console.log(re('  Invalid.')); await pressEnter(); continue; }
      clear();
      console.log(`\n  ${box('📄  DOUBT DETAILS', C.cyan)}\n`);
      console.log(`  ${b('Question:')} ${d.text}`);
      console.log(`  Subject:  ${cy(d.subject||'—')}   Status: ${d.status==='Answered'?gr(d.status):ye(d.status)}   Votes: ${ye('▲'+d.votes)}`);
      console.log(`  Posted:   ${dm(timeAgo(d.ts))}`);
      if (d.answers.length) {
        console.log(`\n  ${hr()}\n  ${b('ANSWERS')}\n  ${hr()}`);
        d.answers.forEach((a, i) => {
          const badge = a.role === 'Faculty' ? ye('[Faculty]') : bl('[Student]');
          console.log(`\n  ${badge} ${b(a.by)}  ${dm(timeAgo(a.ts||Date.now()))}`);
          console.log(`  ${a.text}`);
        });
      } else {
        console.log(`\n  ${dm('No answers yet.')}`);
      }
      console.log();
      await pressEnter();

    } else if (choice === 'A') {
      // ── Answer a doubt ────────────────────────────────────
      const n = parseInt(await prompt('Doubt # to answer:'));
      const d = sorted[n - 1];
      if (!d) { console.log(re('  Invalid.')); await pressEnter(); continue; }
      console.log(`\n  Answering: ${b(d.text)}`);
      const text = await prompt('Your answer:');
      if (!text) { console.log(re('  Empty.')); await pressEnter(); continue; }
      d.answers.push({ id: newId('doubt')+'a', text, by: CURRENT_USER.name, role: CURRENT_USER.role, ts: Date.now() });
      d.status = 'Answered';
      console.log(gr('  ✅ Answer posted! Status → Answered'));
      await pressEnter();

    } else if (choice === 'S') {
      // ── Change status ─────────────────────────────────────
      const n = parseInt(await prompt('Doubt # to update:'));
      const d = sorted[n - 1];
      if (!d) { console.log(re('  Invalid.')); await pressEnter(); continue; }
      console.log(`  Statuses: ${cy('1')} Pending   ${cy('2')} Answered   ${cy('3')} Explained in Class`);
      const s = await prompt('New status #:');
      const map = { '1':'Pending', '2':'Answered', '3':'Explained in Class' };
      if (map[s]) { d.status = map[s]; console.log(gr(`  ✅ Status → ${d.status}`)); }
      else console.log(re('  Invalid.'));
      await pressEnter();

    } else if (choice === 'D') {
      const n = parseInt(await prompt('Doubt # to delete:'));
      const d = sorted[n - 1];
      if (!d) { console.log(re('  Invalid.')); await pressEnter(); continue; }
      if (await confirm(`Delete "${d.text.slice(0,40)}"?`)) {
        doubts.splice(doubts.indexOf(d), 1);
        console.log(gr('  ✅ Deleted.'));
      }
      await pressEnter();

    } else if (choice === 'F') {
      // ── Filter by subject — uses Array.filter ─────────────
      const sub = await prompt('Subject name (partial ok):');
      const found = doubts.filter(d => d.subject?.toLowerCase().includes(sub.toLowerCase()));
      clear();
      console.log(`\n  ${b(`Doubts matching "${sub}":`)} (${found.length} found)\n`);
      if (!found.length) { console.log(re('  None found.')); }
      else found.forEach((d,i) => console.log(`  ${i+1}. [${d.status}] ${d.text}`));
      await pressEnter();
    }
  }
}

// ──────────────────────────────────────────────────────────────
//  3. ATTENDANCE TRACKER
//  DSA: reduce, map, math/greedy (recovery planner), LTPS breakdown
// ──────────────────────────────────────────────────────────────
async function viewAttendance() {
  while (true) {
    clear();
    console.log(`\n  ${box('📊  ATTENDANCE TRACKER', C.green)}\n`);

    // ── Aggregation (reduce) ──────────────────────────────────
    const totalC = subjects.reduce((a, s) => a + s.total, 0);
    const totalA = subjects.reduce((a, s) => a + s.attended, 0);
    const overall = totalC ? Math.round((totalA / totalC) * 100) : 0;
    const overallColor = overall >= 85 ? C.green : overall >= 80 ? C.yellow : C.red;

    // ── Table header ──────────────────────────────────────────
    console.log(`  ${'#'.padEnd(3)} ${'Subject'.padEnd(22)} ${'Attended'.padEnd(12)} ${'Pct'.padEnd(7)} Status`);
    console.log(`  ${hr('-')}`);

    subjects.forEach((s, i) => {
      const p    = attPct(s);
      const need = classesNeeded(s);
      const pColor = p >= 85 ? C.green : p >= 80 ? C.yellow : C.red;
      const bar  = buildBar(p, 12);
      const warn = need > 0 ? ye(` ⚠ Need ${need} more`) : '';
      console.log(
        `  ${cy(i+1+'').padEnd(3)} ${pad(s.name, 22)} ${dm(s.attended+'/'+s.total).padEnd(12)} ` +
        `${pColor}${(p+'%').padEnd(7)}${C.reset} ${attLabel(p)}${warn}`
      );

      // LTPS breakdown
      Object.entries(LTPS_META).forEach(([key, meta]) => {
        const v = s.ltps?.[key];
        if (!v || v.total === 0) return;
        const pct = v.total ? Math.round((v.attended / v.total) * 100) : 0;
        const pc  = pct >= 85 ? C.green : pct >= 80 ? C.yellow : C.red;
        console.log(`        ${dm(meta.icon + ' ' + key + ':')} ${dm(v.attended+'/'+v.total)} ${pc}${pct}%${C.reset}`);
      });
    });

    console.log(`  ${hr('-')}`);
    console.log(`  Overall: ${overallColor}${C.bold}${overall}%${C.reset}  (${totalA}/${totalC})`);

    console.log(`\n  ${cy('A')} Add subject   ${cy('E')} Edit attendance   ${cy('D')} Delete subject   ${cy('0')} Back`);
    console.log();

    const choice = (await prompt('→ Action:')).toUpperCase();

    if (choice === '0') return;

    if (choice === 'A') {
      console.log(`\n  ${b('Add New Subject')}`);
      const name = await prompt('Subject name:');
      if (!name) { console.log(re('  Empty.')); await pressEnter(); continue; }
      const ltps = {};
      let total = 0, attended = 0;
      for (const [key, meta] of Object.entries(LTPS_META)) {
        const cond = parseInt(await prompt(`  ${meta.icon} ${meta.label} — Conducted (0 to skip):`)) || 0;
        if (cond === 0) continue;
        const att  = Math.min(parseInt(await prompt(`  ${meta.icon} ${meta.label} — Attended:`)) || 0, cond);
        ltps[key] = { total: cond, attended: att };
        total    += cond;
        attended += att;
      }
      subjects.push({ id: newId('subject'), name, total, attended, ltps });
      console.log(gr(`  ✅ "${name}" added!`));
      await pressEnter();

    } else if (choice === 'E') {
      const n = parseInt(await prompt('Subject # to edit:'));
      const s = subjects[n - 1];
      if (!s) { console.log(re('  Invalid.')); await pressEnter(); continue; }
      console.log(`\n  ${b('Editing: ')}${s.name}`);
      let total = 0, attended = 0;
      for (const [key, meta] of Object.entries(LTPS_META)) {
        const cur = s.ltps?.[key] || { total:0, attended:0 };
        const cond = parseInt(await prompt(`  ${meta.icon} ${meta.label} — Conducted [${cur.total}]:`)) || cur.total;
        const att  = Math.min(parseInt(await prompt(`  ${meta.icon} ${meta.label} — Attended  [${cur.attended}]:`)) || cur.attended, cond);
        s.ltps = s.ltps || {};
        s.ltps[key] = { total: cond, attended: att };
        total    += cond;
        attended += att;
      }
      s.total    = total;
      s.attended = attended;
      console.log(gr(`  ✅ "${s.name}" updated!`));
      await pressEnter();

    } else if (choice === 'D') {
      const n = parseInt(await prompt('Subject # to delete:'));
      if (!subjects[n-1]) { console.log(re('  Invalid.')); await pressEnter(); continue; }
      if (await confirm(`Delete "${subjects[n-1].name}"?`)) {
        subjects.splice(n-1, 1);
        console.log(gr('  ✅ Deleted.'));
      }
      await pressEnter();
    }
  }
}

// ──────────────────────────────────────────────────────────────
//  4. TIMETABLE
//  DSA: 2D grid via hash map — O(1) lookup by key
// ──────────────────────────────────────────────────────────────
async function viewTimetable() {
  while (true) {
    clear();
    console.log(`\n  ${box('🗓️   TIMETABLE — Weekly Schedule', C.magenta)}\n`);
    console.log(`  ${dm('Color: ')}${gr('Safe ≥85%')}  ${ye('Borderline 80-84%')}  ${re('At Risk <80%')}  ${dm('Empty')}\n`);

    // Header row
    const cellW = 11;
    process.stdout.write('  ' + pad('Day', 5) + ' │ ');
    PERIODS.forEach(p => process.stdout.write(cy(pad(p, cellW)) + ' '));
    console.log('\n  ' + '─'.repeat(5) + '─┼─' + '─'.repeat((cellW + 1) * PERIODS.length));

    DAYS.forEach(day => {
      process.stdout.write('  ' + b(pad(day, 5)) + ' │ ');
      PERIODS.forEach((_, pi) => {
        const val = timetable[`${day}_${pi}`];
        if (!val) {
          process.stdout.write(dm(pad('—', cellW)) + ' ');
          return;
        }
        const [subName, ltpsKey] = val.split('||');
        const sub = subjects.find(s => s.name === subName);
        const p   = sub ? attPct(sub) : 0;
        const col = p >= 85 ? C.green : p >= 80 ? C.yellow : p > 0 ? C.red : C.grey;
        const cell = pad(`${subName.slice(0,6)} ${ltpsKey||''}`, cellW);
        process.stdout.write(`${col}${cell}${C.reset} `);
      });
      console.log();
    });

    console.log(`\n  ${cy('A')} Assign slot   ${cy('C')} Clear slot   ${cy('0')} Back\n`);
    const choice = (await prompt('→ Action:')).toUpperCase();
    if (choice === '0') return;

    if (choice === 'A' || choice === 'C') {
      const dayInput = (await prompt('Day (Mon/Tue/Wed/Thu/Fri/Sat):')).slice(0,3);
      const dayIdx   = DAYS.findIndex(d => d.toLowerCase() === dayInput.toLowerCase());
      if (dayIdx < 0) { console.log(re('  Invalid day.')); await pressEnter(); continue; }
      const piStr = await prompt('Period # (1-8):');
      const pi    = parseInt(piStr) - 1;
      if (pi < 0 || pi > 7) { console.log(re('  Invalid period.')); await pressEnter(); continue; }
      const key = `${DAYS[dayIdx]}_${pi}`;

      if (choice === 'C') {
        delete timetable[key];
        console.log(gr('  ✅ Slot cleared.'));
      } else {
        console.log(`  Subjects: ${subjects.map((s,i) => `${cy(i+1)} ${s.name}`).join('  ')}`);
        const sn    = parseInt(await prompt('Subject #:'));
        const sub   = subjects[sn - 1];
        if (!sub) { console.log(re('  Invalid.')); await pressEnter(); continue; }
        const ltpsOptions = Object.keys(LTPS_META).join('/');
        const ltpsKey = (await prompt(`LTPS type (${ltpsOptions}):`)).toUpperCase();
        if (!LTPS_META[ltpsKey]) { console.log(re('  Invalid type.')); await pressEnter(); continue; }
        timetable[key] = `${sub.name}||${ltpsKey}`;
        console.log(gr(`  ✅ Assigned ${sub.name} (${ltpsKey}) to ${DAYS[dayIdx]} P${pi+1}`));
      }
      await pressEnter();
    }
  }
}

// ──────────────────────────────────────────────────────────────
//  5. HOLIDAY SIMULATOR
//  DSA: simulation, greedy math, hash map lookup
// ──────────────────────────────────────────────────────────────
async function viewSimulation() {
  clear();
  console.log(`\n  ${box('🔮  HOLIDAY SIMULATOR', C.yellow)}\n`);
  console.log(`  ${dm('See what happens to your attendance if you skip a day.')}\n`);

  console.log(`  Days: ${DAYS.map((d,i) => `${cy(i+1)} ${d}`).join('   ')}`);
  const dayN = parseInt(await prompt('Select day #:'));
  const day  = DAYS[dayN - 1];
  if (!day) { console.log(re('  Invalid.')); await pressEnter(); return; }

  const slots = getAffectedSlots(day);  // hash map lookup

  console.log(`\n  ${b('Impact of skipping ' + day + ':')}\n`);

  if (!Object.keys(slots).length) {
    console.log(`  ${gr('✅ No classes on ' + day + '. Safe to skip!')}`);
  } else {
    console.log(`  ${'Subject'.padEnd(22)} ${'Before'.padEnd(10)} ${'After'.padEnd(10)} ${'Δ'.padEnd(6)} Status`);
    console.log(`  ${hr('-')}`);
    subjects.forEach(s => {
      const n = slots[s.name] || 0;
      if (!n) return;
      const before  = attPct(s);
      const after   = Math.round((s.attended / (s.total + n)) * 100);
      const delta   = after - before;
      const aColor  = after >= 85 ? C.green : after >= 80 ? C.yellow : C.red;
      const deltaS  = `${delta}%`;
      console.log(
        `  ${pad(s.name, 22)} ${C.green}${before}%${C.reset}`.padEnd(36) +
        `${aColor}${after}%${C.reset}`.padEnd(20) +
        `${re(deltaS.padEnd(6))} ${attLabel(after)}`
      );
    });
  }

  // Recovery planner
  console.log(`\n  ${hr()}`);
  console.log(`  ${b('📈 RECOVERY PLANNER — Classes needed to reach 85%')}`);
  console.log(`  ${hr()}`);
  subjects.forEach(s => {
    const need = classesNeeded(s);
    if (need > 0)
      console.log(`  ${pad(s.name, 22)} ${ye('Need ' + need + ' consecutive classes attended')}`);
    else
      console.log(`  ${pad(s.name, 22)} ${gr('✅ Already safe at ' + attPct(s) + '%')}`);
  });

  console.log();
  await pressEnter();
}

// ──────────────────────────────────────────────────────────────
//  6. SKILL EXCHANGE
//  DSA: filter, map, linear search
// ──────────────────────────────────────────────────────────────
async function viewSkills() {
  while (true) {
    clear();
    console.log(`\n  ${box('🤝  SKILL EXCHANGE', C.cyan)}\n`);

    // Deduplicate tags using Set
    const allTags = [...new Set(skills.flatMap(s => s.tags))];

    skills.forEach((s, i) => {
      const typeColor = s.type === 'offer' ? C.green : C.yellow;
      const typeLabel = s.type === 'offer' ? gr('[Offering]') : ye('[Requesting]');
      console.log(`  ${cy(i+1+'.')} ${b(s.name)}  ${typeLabel}  ${dm('by ' + s.user + ' · ' + s.role)}`);
      if (s.desc)  console.log(`     ${dm(s.desc)}`);
      if (s.avail) console.log(`     ${dm('🕐 ' + s.avail)}`);
      const tagStr = s.tags.map(t => bl('['+t+']')).join(' ');
      console.log(`     ${tagStr}`);
      console.log();
    });

    console.log(`  ${hr()}`);
    console.log(`  ${cy('O')} Offer skill   ${cy('R')} Request help   ${cy('C')} Connect with peer`);
    console.log(`  ${cy('F')} Filter by tag  ${cy('D')} Delete listing  ${cy('0')} Back`);
    console.log();

    const choice = (await prompt('→ Action:')).toUpperCase();
    if (choice === '0') return;

    if (choice === 'O' || choice === 'R') {
      const type = choice === 'O' ? 'offer' : 'request';
      console.log(`\n  ${b(type === 'offer' ? 'Offer a Skill' : 'Request Help')}`);
      const name  = await prompt('Skill/Subject name:');
      if (!name) { console.log(re('  Empty.')); await pressEnter(); continue; }
      const desc  = await prompt('Description:');
      const avail = await prompt('Availability (e.g. Weekdays 4-6pm):');
      const tagIn = await prompt('Tags (comma separated):');
      const tags  = tagIn.split(',').map(t => t.trim()).filter(Boolean);
      skills.push({ id: newId('skill'), name, type, user: CURRENT_USER.name, role: CURRENT_USER.role, tags, desc, avail });
      console.log(gr('  ✅ Listing added!'));
      await pressEnter();

    } else if (choice === 'C') {
      const n = parseInt(await prompt('Skill # to connect:'));
      const s = skills[n - 1];
      if (!s) { console.log(re('  Invalid.')); await pressEnter(); continue; }
      console.log(`\n  Connecting with ${b(s.user)} about ${b(s.name)}`);
      const msg = await prompt('Your message:');
      const contact = await prompt('Your contact (WhatsApp/Email):');
      // In terminal: add to inbox as a sent notification
      inbox.unshift({
        id: newId('inbox'), type:'connect_sent',
        title: `Connect request sent to ${s.user}`,
        body: `For: "${s.name}"\n${msg}\nContact: ${contact||'Not provided'}`,
        read: true, ts: Date.now(),
      });
      console.log(gr(`  ✅ Message sent to ${s.user}! (See Inbox for record)`));
      await pressEnter();

    } else if (choice === 'F') {
      console.log(`  Available tags: ${allTags.map(t => bl('['+t+']')).join(' ')}`);
      const tag = await prompt('Tag to filter:');
      const found = skills.filter(s => s.tags.includes(tag.toLowerCase()));
      console.log(`\n  ${b(`Skills tagged [${tag}]:`)}`);
      if (!found.length) console.log(re('  None found.'));
      else found.forEach((s,i) => console.log(`  ${i+1}. ${s.name}  ${dm('by ' + s.user)}`));
      await pressEnter();

    } else if (choice === 'D') {
      const n = parseInt(await prompt('Skill # to delete:'));
      if (!skills[n-1]) { console.log(re('  Invalid.')); await pressEnter(); continue; }
      if (await confirm(`Delete "${skills[n-1].name}"?`)) {
        skills.splice(n-1, 1);
        console.log(gr('  ✅ Deleted.'));
      }
      await pressEnter();
    }
  }
}

// ──────────────────────────────────────────────────────────────
//  7. MARKETPLACE
//  DSA: filter (multi-condition), sort (price), map
// ──────────────────────────────────────────────────────────────
async function viewMarketplace() {
  while (true) {
    clear();
    console.log(`\n  ${box('🛒  MARKETPLACE — Notes & Books', C.magenta)}\n`);

    let filtered = [...market];

    // ── Multi-condition filter ────────────────────────────────
    console.log(`  Filter — ${cy('1')} All   ${cy('2')} Notes only   ${cy('3')} Books only   ${cy('4')} By subject`);
    const fChoice = await prompt('Filter:');
    if (fChoice === '2') filtered = filtered.filter(m => m.cat === 'notes');
    if (fChoice === '3') filtered = filtered.filter(m => m.cat === 'book');
    if (fChoice === '4') {
      const sub = await prompt('Subject name:');
      filtered = filtered.filter(m => m.subject?.toLowerCase().includes(sub.toLowerCase()));
    }

    // Sort by price ascending
    filtered.sort((a, b) => a.price - b.price);

    console.log();
    console.log(`  ${'#'.padEnd(4)} ${'Title'.padEnd(28)} ${'Cat'.padEnd(8)} ${'Subject'.padEnd(20)} ${'Price'.padEnd(8)} Seller`);
    console.log(`  ${hr('-')}`);
    filtered.forEach((m, i) => {
      const catLabel = m.cat === 'notes' ? bl('📄 Notes') : mg('📚 Book ');
      console.log(
        `  ${cy(i+1+'').padEnd(4)} ${pad(m.title, 28)} ${catLabel}  ${dm(pad(m.subject||'—', 20))} ` +
        `${gr('₹'+m.price).padEnd(12)} ${dm(m.seller)}`
      );
      if (m.desc) console.log(`       ${dm(m.desc.slice(0, 70))}${m.desc.length>70?'…':''}`);
    });

    if (!filtered.length) console.log(`  ${dm('No items found.')}`);

    console.log(`\n  ${cy('L')} List new item   ${cy('B')} Buy/Contact seller   ${cy('D')} Delete listing   ${cy('0')} Back\n`);
    const choice = (await prompt('→ Action:')).toUpperCase();
    if (choice === '0') return;

    if (choice === 'L') {
      console.log(`\n  ${b('List New Item')}`);
      const title = await prompt('Title:');
      if (!title) { console.log(re('  Empty.')); await pressEnter(); continue; }
      console.log(`  Category: ${cy('1')} Notes   ${cy('2')} Book`);
      const catN  = await prompt('Category #:');
      const cat   = catN === '2' ? 'book' : 'notes';
      const sub   = await prompt('Subject:');
      const sem   = await prompt('Semester:');
      const price = parseInt(await prompt('Price (₹):')) || 0;
      const cond  = cat === 'book' ? await prompt('Condition (New/Good/Used):') : null;
      const desc  = await prompt('Description:');
      market.push({ id: newId('market'), title, cat, subject: sub, sem, price, condition: cond, desc, seller: CURRENT_USER.name });
      console.log(gr('  ✅ Item listed!'));
      await pressEnter();

    } else if (choice === 'B') {
      const n = parseInt(await prompt('Item # to contact:'));
      const m = filtered[n - 1];
      if (!m) { console.log(re('  Invalid.')); await pressEnter(); continue; }
      if (m.seller === CURRENT_USER.name) { console.log(ye("  That's your own listing!")); await pressEnter(); continue; }
      console.log(`\n  ${b('Contact Seller:')} ${m.seller}  ${b('for')} ${m.title}  ${gr('₹'+m.price)}`);
      const msg     = await prompt('Your message:');
      const contact = await prompt('Your contact (WhatsApp/Email):');
      const offer   = await prompt('Offer price (₹, Enter to skip):');
      inbox.unshift({
        id: newId('inbox'), type:'buy_sent',
        title: `Inquiry sent to ${m.seller} for "${m.title}"`,
        body: `${offer ? 'Offer: ₹'+offer+' (listed: ₹'+m.price+')' : 'At listed price: ₹'+m.price}\nMsg: ${msg}\nContact: ${contact||'Not provided'}`,
        read: true, ts: Date.now(),
      });
      console.log(gr(`  ✅ Message sent to ${m.seller}! (See Inbox for record)`));
      await pressEnter();

    } else if (choice === 'D') {
      const n = parseInt(await prompt('Item # to delete:'));
      const m = filtered[n - 1];
      if (!m) { console.log(re('  Invalid.')); await pressEnter(); continue; }
      if (m.seller !== CURRENT_USER.name) { console.log(re("  You can only delete your own listings.")); await pressEnter(); continue; }
      if (await confirm(`Delete "${m.title}"?`)) {
        market.splice(market.indexOf(m), 1);
        console.log(gr('  ✅ Deleted.'));
      }
      await pressEnter();
    }
  }
}

// ──────────────────────────────────────────────────────────────
//  8. INBOX
//  DSA: sort by timestamp (queue), filter unread, mark-all-read
// ──────────────────────────────────────────────────────────────
async function viewInbox() {
  while (true) {
    clear();
    const unread = inbox.filter(n => !n.read).length;
    console.log(`\n  ${box('🔔  INBOX — Notifications & Messages', C.yellow)}\n`);

    // Sort by timestamp (newest first) — queue ordered by time
    const sorted = [...inbox].sort((a, b) => b.ts - a.ts);

    if (!sorted.length) {
      console.log(`  ${dm('Your inbox is empty.')}`);
    } else {
      sorted.forEach((n, i) => {
        const typeColors = {
          connect_received: C.blue,
          connect_sent:     C.grey,
          buy_received:     C.green,
          buy_sent:         C.grey,
          system:           C.cyan,
        };
        const col  = typeColors[n.type] || C.cyan;
        const dot  = n.read ? dm('○') : `${C.red}${C.bold}●${C.reset}`;
        const when = dm(timeAgo(n.ts));
        console.log(`  ${dot} ${cy(i+1+'.')} ${col}${C.bold}${n.title}${C.reset}  ${when}`);
        console.log(`       ${dm(n.body?.split('\n')[0]?.slice(0, 60) || '')}${n.body?.length > 60 ? '…' : ''}`);
        console.log();
      });
    }

    if (unread > 0) console.log(`  ${re(b(unread + ' unread messages'))}`);

    console.log(`  ${cy('R')} Read full message   ${cy('M')} Mark all as read   ${cy('D')} Delete message   ${cy('0')} Back\n`);
    const choice = (await prompt('→ Action:')).toUpperCase();
    if (choice === '0') return;

    if (choice === 'R') {
      const n = parseInt(await prompt('Message # to read:'));
      const msg = sorted[n - 1];
      if (!msg) { console.log(re('  Invalid.')); await pressEnter(); continue; }
      clear();
      console.log(`\n  ${box('📬  MESSAGE DETAIL', C.yellow)}\n`);
      console.log(`  ${b('From/Title:')} ${msg.title}`);
      console.log(`  ${b('Time:')} ${timeAgo(msg.ts)}`);
      console.log(`  ${b('Type:')} ${msg.type}`);
      console.log(`\n  ${b('Body:')}`);
      (msg.body || '').split('\n').forEach(line => console.log(`  ${line}`));
      // Mark as read
      const orig = inbox.find(x => x.id === msg.id);
      if (orig) orig.read = true;
      console.log();
      await pressEnter();

    } else if (choice === 'M') {
      inbox.forEach(n => n.read = true);
      console.log(gr('  ✅ All marked as read.'));
      await pressEnter();

    } else if (choice === 'D') {
      const n = parseInt(await prompt('Message # to delete:'));
      const msg = sorted[n - 1];
      if (!msg) { console.log(re('  Invalid.')); await pressEnter(); continue; }
      if (await confirm(`Delete "${msg.title.slice(0,40)}"?`)) {
        const idx = inbox.findIndex(x => x.id === msg.id);
        if (idx > -1) inbox.splice(idx, 1);
        console.log(gr('  ✅ Deleted.'));
      }
      await pressEnter();
    }
  }
}

// ──────────────────────────────────────────────────────────────
//  HELPER — ASCII progress bar
// ──────────────────────────────────────────────────────────────
function buildBar(pct, width) {
  const filled = Math.round((pct / 100) * width);
  const color  = pct >= 85 ? C.green : pct >= 80 ? C.yellow : C.red;
  return `${color}${'█'.repeat(filled)}${C.grey}${'░'.repeat(width - filled)}${C.reset}`;
}

// ──────────────────────────────────────────────────────────────
//  BOOT
// ──────────────────────────────────────────────────────────────
(async () => {
  clear();
  // Splash screen
  console.log(`\n${C.blue}${C.bold}`);
  console.log('  ██████╗ █████╗ ███╗   ███╗██████╗ ██╗   ██╗███████╗');
  console.log('  ██╔════╝██╔══██╗████╗ ████║██╔══██╗██║   ██║██╔════╝');
  console.log('  ██║     ███████║██╔████╔██║██████╔╝██║   ██║███████╗');
  console.log('  ██║     ██╔══██║██║╚██╔╝██║██╔═══╝ ██║   ██║╚════██║');
  console.log('  ╚██████╗██║  ██║██║ ╚═╝ ██║██║     ╚██████╔╝███████║');
  console.log('  ╚═════╝╚═╝  ╚═╝╚═╝     ╚═╝╚═╝      ╚═════╝ ╚══════╝');
  console.log(`${C.reset}`);
  console.log(`        ${mg(b('H U B'))}  ${dm('— Your Academic Companion')}`);
  console.log(`        ${dm('Terminal Edition · No login required')}\n`);
  console.log(`  ${gr('Features:')} Doubts · Attendance · Timetable · Skills · Marketplace · Inbox`);
  console.log(`  ${gr('DSA inside:')} Arrays · HashMap · Sets · Sorting · Filtering · Queues · Simulation`);
  console.log();
  await pressEnter();
  await mainMenu();
})();
