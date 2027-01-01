// Журнал для сверки: гоняет движок на JavaScript и пишет каждый вызов, его ответ и ключевые числа состояния.
// Java повторяет те же вызовы (TraceCheck) и сравнивает.
//
//   node trace.js <папка> [набор: bots,long,styles,monkey,old] [дней, у monkey: сколько обезьян]
//   node trace.js --golden        эталоны для EngineTests
//
// Строка журнала: {op, a: аргументы, r: ответ, k: ключевые числа, ev: события}. Еще бывают:
//   create и load  начало игры,  set  игрок поправил поле напрямую,  probe  ответы всех вопросов к движку,  dump  состояние целиком.
const fs = require('fs'), path = require('path');
const SRC = process.env.GILAVAR_JS || '/home/user/game2', OLD = process.env.GILAVAR_JS_V1 || '/home/user/game';
const { C } = require(SRC + '/content.js'), { E } = require(SRC + '/engine.js'), { run, PLAYERS } = require(SRC + '/sim.js');
const { MIN, H, D } = E, NAMES = Object.keys(PLAYERS), SKEYS = Object.keys(C.STYLES);
const copy = x => x === undefined ? undefined : JSON.parse(JSON.stringify(x));

// ---- запись
let out = null, buf = [], size = 0, calls = 0, S0 = null, shadow = null, sinceProbe = 0, lastDay = -1, probeEvery = 0;
const flush = () => { if (buf.length) fs.writeSync(out, buf.join('')); buf = []; size = 0; };
const line = o => { const s = JSON.stringify(o) + '\n'; buf.push(s); size += s.length; if (size > 1 << 20) flush(); };
const open = (dir, name, zone) => { out = fs.openSync(path.join(dir, name + '.jsonl'), 'w'); S0 = null; lastDay = -1; sinceProbe = 0; calls = 0; line({ op: 'head', name, zone: zone || 'UTC' }); };
const close = () => { if (S0) dump(S0); flush(); fs.closeSync(out); };

const KEYS = ['t', 'rng', 'coins', 'purse', 'lv', 'xp', 'scraps', 'ribbons', 'rep', 'gos', 'mood', 'crowd', 'reg', 'вещей', 'заказов', 'просьб', 'день', 'продано', 'вошло', 'упущено', 'выручка', 'вкус'];
const keys = S => [S.t, S.rng, S.coins, S.purse, S.lv, S.xp, S.scraps, S.ribbons, S.rep, S.gos, S.mood, S.crowd, S.reg,
  [...S.racks, ...S.store].reduce((a, x) => a + (x ? x.n : 0), 0), S.orders.length, S.reqs.length, Math.floor((S.t - S.start) / D), S.n.sold, S.n.vis, S.n.lost, S.n.earn, S.taste];

// поля, которые экран и боты правят сами
const WATCH = ['pay', 'stmt', 'hand', 'showWk', 'scraps', 'ribbons', 'coins', 'purse', 'rep', 'mood'];
const look = S => { const o = {}; for (const k of WATCH) o[k] = S[k] ?? 0; o.wear = S.me.wear.join(); o.pose = S.me.pose; return o; };
const edits = S => { const now = look(S), d = {}; let any = false; for (const k in now) if (now[k] !== shadow[k]) { d[k] = k === 'wear' ? S.me.wear : now[k]; any = true; } if (any) line({ op: 'set', d }); };

const dump = S => line({ op: 'dump', s: S });
const begin = (S, first) => { S0 = S; shadow = look(S); line(first); dump(S); probe(S); };

// ---- что отвечает каждый вызов: только то, что есть в обоих движках
const pickKeys = (o, ks) => { if (!o) return o; const r = {}; for (const k of ks) if (o[k] !== undefined) r[k] = o[k]; return r; };
const ids = a => a && a.map(x => x[2]);
const ANSWER = {
  serve: r => r && { ...pickKeys(r, ['pay', 'scr', 'hearts', 'chapter', 'rep', 'retry', 'why', 'gos', 'ret', 'page', 'made', 'sc', 'st', 'style', 'col', 'ex']) },
  hallGuest: r => r.none ? null : pickKeys(r, ['cat', 'style', 'extra', 'opts', 'val', 'say']),
  hallServe: r => r && { ...pickKeys(r, ['r', 'pay', 'rep', 'gos', 'from', 'chain']), news: ids(r.news) },
  photo: r => ({ fresh: r.fresh, news: ids(r.news) }), keep: ids, design: r => r && r.id,
  lifeChoose: r => r && { c: r.c, text: r.text }, letter: r => r && { from: r.from, v: r.v }, find: r => r && { t: r.t, v: r.v },
  sagaStep: r => r && { text: r.text, last: r.last, rib: r.rib, coins: r.coins, g: r.g.id }, unpack: r => r || null, dismiss: () => null, setTz: () => null, dealSkip: () => null, gain: () => null, sew: r => r
};
const ACTIONS = ['advance', 'order', 'unpack', 'hang', 'refill', 'serve', 'dismiss', 'recycle', 'upgrade', 'buyDecor', 'setWindow', 'buyPerk', 'letter', 'enterShow', 'design', 'sew', 'sewDone', 'dealTake', 'dealSkip', 'dealGive', 'keep', 'wear',
  'hallGuest', 'hallServe', 'find', 'photo', 'project', 'tour', 'loan', 'restore', 'sagaStep', 'setRent', 'buyProp', 'sellProp', 'liveIn', 'setLife', 'move', 'lifeChoose', 'addRep', 'gain', 'setTz'];
const realCreate = E.create;
E.create = (now, seed, tz) => { const S = realCreate(now, seed, tz); if (out) begin(S, { op: 'create', a: [now, seed, tz ?? null] }); return S; };
for (const name of ACTIONS) { const real = E[name]; E[name] = (S, ...a) => {
  if (!out || S !== S0) return real(S, ...a);
  edits(S);
  if (name === 'advance') a[0] = Math.floor(a[0]); // часы телефона целые
  const args = copy(name === 'hallServe' ? [a[1]] : name === 'advance' ? [a[0], a[1] ? 1 : 0, a[3] ?? null, a[4] ?? null] : a.slice(0, 2).filter(x => x !== undefined)); let ev;
  if (name === 'advance') { ev = []; const given = a[2]; a[2] = ev; real(S, ...a); if (given) given.push(...ev); ev = ev.map(e => e.k === 'req' ? { k: 'req', id: e.r.id } : e); }
  const r = name === 'advance' ? undefined : real(S, ...a), o = { op: name, a: args, k: keys(S) };
  if (name !== 'advance') o.r = ANSWER[name] ? ANSWER[name](r) : r; else if (ev.length) o.ev = ev;
  line(o); calls++; shadow = look(S); sinceProbe++;
  const day = Math.floor((S.t - S.start) / D);
  if (day !== lastDay || probeEvery && sinceProbe >= probeEvery) { lastDay = day; sinceProbe = 0; dump(S); probe(S); }
  return r; }; }

// ---- ответы на все вопросы
const num = x => x === Infinity ? 'inf' : x;
const windId = w => w && [w.s, w.at];
function probe(S) { const t = S.t, q = {}, un = E.unlocked(S);
  Object.assign(q, { footDay: E.footDay(S, t), people: E.people(S), waitMax: E.waitMax(S), crowdMax: E.crowdMax(S), regCap: E.regCap(S), reqCap: E.reqCap(S), reqGap: E.reqGap(S), storeCap: E.storeCap(S), stored: E.stored(S), cap: E.cap(S), slots: E.slots(S), stock: E.stock(S),
    budget: E.budget(S), charm: E.charm(S), life: [0, 1, 2, 3, 4].map(k => [E.lifeCost(S, k), E.moodGoal(S, k)]), bill: E.shopBill(S), home: E.place(S).id, car: (E.car(S) || {}).id, rentCost: E.rentCost(S), upkeep: E.upkeep(S), taxWeek: E.taxWeek(S), taxIn: E.taxIn(S),
    need: E.need(S.lv), gosF: E.gosF(S), mastery: E.mastery(S), tier: E.topTier(S.lv), frozen: E.frozen(S), lost: E.lostInfo(S).top, freshMs: E.freshMs(S), open: E.isOpen(S, t), hour: E.hourOf(S, t), footH: [E.footH(S, t, true), E.footH(S, t, false)], winBonus: E.winBonus(S, t), wearStyle: E.wearStyle(S), clock: E.clockInfo(S) });
  const f = E.forecast(S, t); q.forecast = { now: windId(f.now), next: windId(f.next), left: f.left, sure: f.sure, p: f.p, list: f.list, after: windId(f.after) };
  q.hints = E.hints(S).map(h => ({ ...h, days: num(h.days), ways: h.ways.map(w => [w.w, w.eta, w.inTime]), coming: h.coming && [h.coming.at, h.coming.n, h.coming.inTime] }));
  q.coming = E.coming(S).map(o => ({ kind: o.kind, i: o.i, at: o.at, done: o.done, ready: o.ready, w: o.w, items: o.items, n: o.n, cost: o.cost, first: o.first, when: o.when }));
  const I = E.showInfo(S, t); q.show = { ...I, left: I.left }; const g = E.sagaInfo(S); q.saga = g && { g: g.g.id, k: g.k, wait: g.wait, a: g.a, q: g.q, ok: g.ok };
  q.up = Object.keys(C.UP).map(i => { const u = E.upInfo(S, i); return u && [u.n, u.lv, u.cost, u.ok]; }); q.perks = C.PERKS.map(p => (E.perkInfo(S, p[0]) || { cost: 0 }).cost); q.props = C.PROPS.map(p => { const x = E.propInfo(S, p.id); return [x.can, x.back, x.week]; });
  q.sk = E.nextSk(S).map(s => [s.id, E.skReady(S, s), s.req.map(r => E.prog(S, r))]); q.skCost = E.skCost(S) || 0; const ti = E.tourInfo(S); q.tour = ti && [ti.cost, ti.city]; q.broke = E.broke(S);
  q.goods = un.map(g => [E.price(S, g), E.stars(S, g.id), E.isNew(S, g), E.dem(S, g.main, t), E.demP(S, g.main, t), C.WAYS.map(w => E.unitCost(S, g, w)), C.WAYS.map(w => E.orderCost(S, g, w)), C.WAYS.map((w, i) => E.wayOk(S, g, i)), E.ownCost(S, g.id)]);
  q.boxes = un.filter((_, i) => i % 3 === (S.lv + S.n.sold) % 3).map(g => [3, 2, 4].map(w => E.capsule(S, g.id, w)));
  q.ways = C.WAYS.map(w => [1, 0, 0].map((_, i) => { const u = t + i * 5.3 * H; return [E.eta(S, w, u), E.cutoff(S, w, u), E.qty(S, w)]; }));
  q.lots = [...S.racks, ...S.store].map(x => x && [E.sellP(S, E.item(S, x.g), x, t), E.fresh(S, x, t)]);
  q.when = [0, 3, 11, 26, 50, 24 * 6, 24 * 9, 24 * 40, -30].map(h => E.when(S, t + h * H)); q.sew = [E.sewQ(S), E.machines(S), ...S.designs.slice(-3).map(d => E.sewCost(S, d))];
  q.ev = S.lev && C.LIFE_EV[S.lev.i].o.map(o => E.evCost(S, o)); q.fit = Object.keys(E.stock(S)).map(i => !!E.dealFit(S, E.item(S, i))); q.looks = ['pose', 'place', 'frame'].map(k => E.unlockedLook(S, k));
  { const have = Object.keys(E.stock(S)).map(i => E.item(S, i)), b = S.reqs[0] && S.reqs[0].b || { style: 'sea', extra: 'light' }; q.scores = []; for (let i = 0; i < have.length && i < 12; i++) for (const d of [1, 2, 3]) { const l = have.filter((_, j) => j === i || j === (i + d) % have.length || d === 3 && j === (i + 5) % have.length), s = E.score(l, b); q.scores.push([l.map(x => x.id), b, s.ok, s.sc, s.st, s.style, s.col, s.ex, s.ok ? E.reqPay(S, l, s.st) : 0, s.ok ? E.why(l, b, s) : null]); } }
  line({ op: 'probe', q }); }

// ---- обезьянка: случайные действия, в том числе бессмысленные, прыжки часов и поясов. Заходит туда, куда разумный игрок не пойдет
function monkey(seed, steps, tz, rich) {
  let s = seed * 7919 + 13; const r = () => (s = (s * 16807) % 2147483647) / 2147483647, n = k => Math.floor(r() * k), pick = a => a[n(a.length)];
  const t0 = Date.UTC(2027, 2, 20, n(24), n(60)), S = E.create(t0, seed, tz); let wall = t0, up = 5e8, boot = 'b1', mono = seed % 3 === 0;
  const G = Object.keys(C.G), anyG = () => r() < .9 ? pick(E.unlocked(S)).id : pick(G), mine = () => { const k = Object.keys(E.stock(S)); return k.length ? pick(k) : 't1a'; };
  const dress = () => { const g = Object.keys(E.stock(S)).map(i => E.item(S, i)), by = c => g.filter(x => x.cat === c), l = []; if (r() < .5 && by('dress').length) l.push(pick(by('dress'))); else for (const c of ['top', 'bottom']) if (by(c).length) l.push(pick(by(c))); for (const c of ['shoes', 'bag', 'outer', 'hose']) if (r() < .5 && by(c).length) l.push(pick(by(c))); return l.map(x => x.id); };
  const go = (ms, online) => { wall += ms; up += ms; E.advance(S, wall, online, null, mono ? up : undefined, mono ? boot : undefined); };
  const acts = [
    [14, () => go(n(40) * 1e4 + n(9999), true)], [8, () => go(n(6 * 60) * MIN, r() < .2)], [3, () => go(n(72) * H, false)], [.4, () => go((3 + n(20)) * D, false)],
    [.5, () => { wall -= n(50) * H; go(0, true); }], [.5, () => { wall += n(30) * H; go(0, true); }], [.3, () => { boot = 'b' + n(1000); up = n(1e6); go(1000, true); }], [.3, () => { mono = !mono; }],
    [12, () => E.order(S, anyG(), n(5))], [1, () => E.order(S, pick(['zzz', 's1', 'd5']), n(5))], [8, () => E.unpack(S, n(S.orders.length + 1), r() < .2)], [6, () => E.hang(S, n(S.racks.length), S.store.length ? pick(S.store).g : mine())], [3, () => E.refill(S, n(S.racks.length))],
    [9, () => S.reqs.length && E.serve(S, pick(S.reqs).id, dress())], [.5, () => E.serve(S, 9999, dress())], [.5, () => E.dismiss(S, S.reqs.length ? pick(S.reqs).id : 1)], [1, () => S.store.length && E.recycle(S, pick(S.store).g)],
    [5, () => E.upgrade(S, pick(Object.keys(C.UP)))], [2, () => E.buyDecor(S, pick(C.DECOR)[1])], [2, () => E.setWindow(S, dress())], [2, () => E.buyPerk(S, pick(C.PERKS)[0])], [2, () => E.letter(S)], [3, () => E.enterShow(S, [dress(), dress(), dress()])],
    [2, () => { const c = pick(Object.keys(C.SILS)); E.design(S, { n: pick(['', 'Ветер', 'Очень длинное название для платья']), sil: pick(C.SILS[c]), c1: pick(Object.keys(C.PAL)), c2: pick(Object.keys(C.PAL)), pr: pick(Object.keys(C.PRINTS)), flip: r() < .3 }); }],
    [3, () => E.sew(S, r() < .3 ? pick(C.SK).id : S.designs.length ? pick(S.designs).id : 't1a')], [3, () => E.sewDone(S, n(S.sew.length + 1), r() < .2)], [2, () => E.dealTake(S)], [.5, () => E.dealSkip(S)], [2, () => E.dealGive(S)],
    [2, () => E.keep(S, mine())], [1, () => E.wear(S, Object.keys(S.closet).filter(() => r() < .4).slice(0, 5))], [.3, () => E.wear(S, ['t8a'])], [8, () => { const q = E.hallGuest(S); if (!q.none && q.opts.length) E.hallServe(S, q, n(q.opts.length)); }],
    [2, () => E.find(S)], [2, () => E.photo(S, pick(Object.keys(C.PLACES)))], [1, () => E.project(S, pick(C.PROJ).id)], [1, () => E.tour(S)], [2, () => E.loan(S)], [3, () => { const k = E.nextSk(S); if (k.length) E.restore(S, pick(k).id); }], [3, () => E.sagaStep(S)],
    [1, () => E.setRent(S, pick(C.RENTS).id)], [1.5, () => E.buyProp(S, pick(C.PROPS).id)], [.4, () => E.sellProp(S, pick(C.PROPS).id)], [.5, () => E.liveIn(S, pick(['', 'h0', 'h1', 'h2']))], [1, () => E.setLife(S, n(7) - 1)], [1.5, () => E.move(S, (r() - .5) * 4 * (r() < .5 ? S.coins : S.purse))], [2, () => E.lifeChoose(S, n(4))],
    [.3, () => E.addRep(S, n(40) - 25)], [.3, () => E.setTz(S, tz === null ? null : pick([null, 0, 240, -300, 330]))], [.4, () => { S.hand = r() < .5 ? 1 : 0; }], [.5, () => { S.pay = r() * .5; }], [.5, () => { S.stmt = 0; S.me.pose = pick(['stand', 'hip', 'walk']); }],
    [.3, () => { S.purse = n(30); if (r() < .6) S.coins = n(30); }], // обнищала: налог не с чего платить, пора просить в долг
    [rich ? 3 : .2, () => E.gain(S, n(3000) * S.lv, E.need(S.lv) * r() * 2)], [rich ? 1 : .1, () => { S.scraps += n(60); S.ribbons += n(12); S.coins += n(20000); }]
  ]; const total = acts.reduce((a, x) => a + x[0], 0);
  for (let i = 0; i < steps; i++) { let x = r() * total; for (const [w, f] of acts) { x -= w; if (x <= 0) { f(); break; } } }
  return S; }

// ---- наборы
const OLD_DAYS = [1, 10, 20, 30, 45, 60, 75, 90, 120];
function oldSave(i, d) { const v = require(OLD + '/sim.js'), O = require(OLD + '/engine.js').E, S = copy(v.run(Object.keys(v.PLAYERS)[i], d, { seed: 7 }).S); if (!S.orders.length) O.order(S, O.unlocked(S)[0].id, 3); return S; }

// Эталоны для EngineTests, чтобы проверки на Java шли без Node: чем кончились прогоны ботов и несколько сохранений первой версии.
function golden(dir) { fs.mkdirSync(dir, { recursive: true }); process.env.TZ = 'UTC'; const runs = [], floor = E.advance; E.advance = (S, wall, ...a) => floor(S, Math.floor(wall), ...a);
  const add = (i, seed, days, o = {}) => { const S = run(NAMES[i], days, { seed, ...o }).S; runs.push({ player: i, seed, days, options: o, keys: Object.fromEntries(keys(S).map((x, j) => [KEYS[j], x])) }); };
  NAMES.forEach((_, i) => { for (const seed of [7, 11, 23]) add(i, seed, 35); add(i, 99, 180); });
  for (const o of [{ strat: 'random' }, { sloppy: 1 }, { strat: 'nostyle' }, { strat: 'mono' }, { strat: 'chase' }, { strat: 'rich' }, { living: 'транжира' }, { living: 'скупо' }, { living: 'нет' }, { away: [8, 30] }, { bad: [10, 20] }, { skill: .25 }, { nowear: 1 }, { tz: -330 }]) add(1, 5, 45, o);
  fs.writeFileSync(path.join(dir, 'golden.json'), '[\n' + runs.map(x => JSON.stringify(x)).join(',\n') + '\n]\n'); fs.writeFileSync(path.join(dir, 'old-saves.json'), '[\n' + [[0, 1], [1, 10], [3, 45], [6, 120], [1, 75]].map(([i, d]) => JSON.stringify(oldSave(i, d))).join(',\n') + '\n]\n'); console.log('эталоны:', runs.length, 'прогонов'); }
const SETS = {
  bots(dir, days) { NAMES.forEach((n, i) => { for (const seed of [7, 11, 23]) job(dir, `bots-${i}-${seed}`, () => run(n, days || 35, { seed })); }); },
  long(dir, days) { job(dir, 'long-1-7', () => run(NAMES[1], days || 180, { seed: 7 })); job(dir, 'long-3-42', () => run(NAMES[3], days || 180, { seed: 42, tz: 240 })); },
  styles(dir, days) { const d = days || 45, o = { random: { strat: 'random' }, sloppy: { sloppy: 1 }, nostyle: { strat: 'nostyle' }, mono: { strat: 'mono' }, chase: { strat: 'chase' }, rich: { living: 'транжира' }, stingy: { living: 'скупо' }, away: { away: [8, 30] }, bad: { bad: [10, 20] }, tz: { tz: -330 } };
    for (const k in o) job(dir, 'styles-' + k, () => run(NAMES[1], d, { seed: 5, ...o[k] })); },
  monkey(dir, count) { probeEvery = 25; for (let i = 1; i <= (count || 12); i++) job(dir, 'monkey-' + i, () => monkey(i, 4000, i % 2 ? null : 240, i % 3 !== 1), i % 2 ? 'Europe/Berlin' : 'UTC'); probeEvery = 0; },
  // сохранения первой версии: сделаны старым движком, переводятся и играют дальше
  old(dir, days) { for (const i of [0, 1, 3, 6]) for (const d of OLD_DAYS) { const S = oldSave(i, d);
    job(dir, `old-${i}-${d}`, () => { S0 = S; shadow = look(S); line({ op: 'load', s: S }); E.advance(S, S.t + MIN, true); run(NAMES[i], days || 12, { seed: 3, S }); }); } }
};
function job(dir, name, f, zone) { const tz = process.env.TZ; process.env.TZ = zone || 'UTC'; const t = Date.now(); open(dir, name, zone); f(); close(); process.env.TZ = tz || 'UTC'; console.log(name, calls, 'вызовов,', ((fs.statSync(path.join(dir, name + '.jsonl')).size) / 1e6).toFixed(1), 'МБ,', Date.now() - t, 'мс'); out = null; }
if (require.main === module) { const dir = process.argv[2]; if (!dir) { console.log('node trace.js <папка> [наборы] [дней]  или  node trace.js --golden [папка]'); process.exit(1); } if (dir === '--golden') { golden(process.argv[3] || path.join(__dirname, '../core/src/test/resources/az/gilavar/core')); process.exit(0); } fs.mkdirSync(dir, { recursive: true }); for (const s of (process.argv[3] || Object.keys(SETS).join()).split(',')) SETS[s](dir, +process.argv[4] || 0); }
module.exports = { KEYS };
