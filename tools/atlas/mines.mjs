// Cuts the C mine and the B mine out of an Atlas recording of the server, for the test game:
//
//     ATLAS_HOME=~/Developer/Atlas/out/pc node tools/atlas/mines.mjs
//
// Only blocks, and the signs that tell how a mine works. No names of players.
import { gzipSync } from "node:zlib";
import { writeFileSync } from "node:fs";
import { homedir } from "node:os";
import { join } from "node:path";
const { worlds, world, signLines, nameOf } = await import(join(homedir(), "Developer/Atlas/mcp/world.js"));

const MINES = { c: { from: [-64, 0, -96], to: [-5, 74, -48], mine: [-46, 3, -88, -16, 64, -57] },
                b: { from: [16, 36, -726], to: [68, 72, -670], mine: [32, 41, -696, 57, 60, -673] } };
const KEEP = /Minen|\[Disposal\]|Skraldespand|\[Buy\]|\[Sell\]|Klik her|^Mine \d|\|Mine \d/;

const w = world(worlds()[0].id);
for (const [name, m] of Object.entries(MINES)) {
    const [x0, y0, z0] = m.from, W = m.to[0] - x0 + 1, H = m.to[1] - y0 + 1, L = m.to[2] - z0 + 1;
    const blocks = Buffer.alloc(W * H * L * 2), signs = [], count = {};
    let unknown = 0;
    for (let y = 0; y < H; y++) for (let z = 0; z < L; z++) for (let x = 0; x < W; x++) {
        const s = w.state(x0 + x, y0 + y, z0 + z);
        if (s == null || s < 0) { unknown++; continue; }
        blocks.writeUInt16BE(s, (y * L * W + z * W + x) * 2);
        const [a, b, c, d, e, f] = m.mine;
        if (x0 + x >= a && x0 + x <= d && y0 + y === e && z0 + z >= c && z0 + z <= f) count[nameOf(s >> 4)] = (count[nameOf(s >> 4)] ?? 0) + 1;
    }
    for (let cx = x0 >> 4; cx <= m.to[0] >> 4; cx++) for (let cz = z0 >> 4; cz <= m.to[2] >> 4; cz++) {
        for (const t of w.chunk(cx, cz)?.tiles ?? []) {
            const lines = t.id === "Sign" ? signLines(t).map(String) : null;
            if (!lines || !KEEP.test(lines.join("|"))) continue;
            if (t.x < x0 || t.x > m.to[0] || t.y < y0 || t.y > m.to[1] || t.z < z0 || t.z > m.to[2]) continue;
            signs.push([t.x, t.y, t.z, lines]);
        }
    }
    const int = n => { const b = Buffer.alloc(4); b.writeInt32BE(n); return b; };
    const text = s => { const b = Buffer.from(s, "utf8"), n = Buffer.alloc(2); n.writeUInt16BE(b.length); return Buffer.concat([n, b]); };
    const out = Buffer.concat([...[x0, y0, z0, W, H, L].map(int), blocks, int(signs.length),
        ...signs.flatMap(([x, y, z, l]) => [int(x), int(y), int(z), ...[0, 1, 2, 3].map(i => text(l[i] ?? ""))])]);
    writeFileSync(join(import.meta.dirname, `../../src/gametest/resources/miner/${name}.gz`), gzipSync(out, { level: 9 }));
    console.log(name, W, H, L, "unknown", unknown, "signs", signs.length, "top layer", count);
    for (const s of signs) console.log("  ", s.slice(0, 3).join(" "), s[3].join(" / "));
}
