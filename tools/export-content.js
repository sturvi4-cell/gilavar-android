// Выгружает content.js в content.json для Java. Функции заменяются таблицами значений.
// node export-content.js [content.js] [content.json]
const fs = require('fs'), path = require('path');
const from = path.resolve(process.argv[2] || '/home/user/game2/content.js');
const to = path.resolve(process.argv[3] || path.join(__dirname, '../core/src/main/resources/az/gilavar/core/content.json'));
const { C } = require(from), out = {}, table = (n, f) => Array.from({ length: n }, (_, i) => f(i));
for (const k in C) if (typeof C[k] !== 'function') out[k] = C[k];
out.PERKS = C.PERKS.map(p => [p[0], p[1], p[2], p[3], table(p[3], p[4])]);
out.UP = Object.fromEntries(Object.entries(C.UP).map(([k, u]) => [k, { n: u.n, d: u.d, max: u.max, lv: table(u.max, u.lv), cost: table(u.max, u.cost) }]));
out.TOUR_COST = table(400, C.tourCost);
// доход опытной хозяйки в день по уровням: дальше последнего числа таблицы не растет
let n = 1; while (C.INC(n) !== C.INC(n + 1)) n++;
out.INCOME = table(n + 1, C.INC);
fs.mkdirSync(path.dirname(to), { recursive: true });
fs.writeFileSync(to, JSON.stringify(out));
console.log(to, fs.statSync(to).size, 'байт, уровней в таблице дохода', n);
