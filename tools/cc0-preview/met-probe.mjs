// The Met v1.1 搜索 + 公有领域覆盖率探针（只读，不下载）
// 注：v1.1 的 medium 参数取单值有效；写成 "A|B" 会被当作字面量求交集（实测 total 从 4104 掉到 31），不要用。
const UA = "Wallora-Preview/0.1 (contact@example.com)";
const BASE = "https://collectionapi.metmuseum.org/public/collection";

async function j(url, tries = 3) {
  for (let i = 0; i < tries; i++) {
    try {
      const r = await fetch(url, { headers: { "User-Agent": UA, Accept: "application/json" } });
      if (!r.ok) throw new Error(`HTTP ${r.status}`);
      return await r.json();
    } catch (e) {
      if (i === tries - 1) throw e;
      await new Promise((s) => setTimeout(s, 600 * (i + 1)));
    }
  }
}

const QUERIES = ["landscape painting", "botanical", "textile pattern", "ukiyo-e"];
const MEDIUMS = ["Paintings", "Prints"];
const SAMPLE = 6;

const rows = [];
let misses = 0;
for (const q of QUERIES) {
  for (const m of MEDIUMS) {
    const u = `${BASE}/v1.1/search?q=${encodeURIComponent(q)}&hasImages=true&medium=${encodeURIComponent(m)}`;
    const s = await j(u);
    const ids = (s.objectIDs || []).slice(0, SAMPLE);
    let pd = 0, img = 0;
    for (const id of ids) {
      // 搜索结果里有少量 objectID 在 v1 对象端点已不存在（404），按缺失跳过，不中断批次
      let o;
      try {
        o = await j(`${BASE}/v1/objects/${id}`);
      } catch (e) {
        misses++;
        rows.push({ q, m, id, isPD: false, hasImg: false, type: "", title: `<缺失 ${e.message}>`, country: "" });
        continue;
      }
      const isPD = o.isPublicDomain === true;
      const hasImg = !!(o.primaryImage || o.primaryImageSmall);
      if (isPD) pd++;
      if (hasImg) img++;
      rows.push({
        q, m, id, isPD, hasImg,
        type: o.objectName || "", title: (o.title || "").slice(0, 32),
        country: o.culture || o.country || "",
      });
    }
    console.log(`${q} / ${m}: total=${s.total}  取${ids.length}  公有领域=${pd}  有图=${img}`);
  }
}

const n = rows.length;
const pdAll = rows.filter((r) => r.isPD).length;
const pdImg = rows.filter((r) => r.isPD && r.hasImg).length;
console.log(`\n合计 ${n} 条（其中对象端点缺失 ${misses} 条）：公有领域 ${pdAll}（${Math.round(pdAll / n * 100)}%），公有领域且有图 ${pdImg}（${Math.round(pdImg / n * 100)}%）`);

console.log("\n应被过滤（非公有领域）：");
rows.filter((r) => !r.isPD).slice(0, 5).forEach((r) => console.log(`  ${r.id} ${r.type} | ${r.title}`));
console.log("\n可入库样例（公有领域 + 有图）：");
rows.filter((r) => r.isPD && r.hasImg).slice(0, 8).forEach((r) => console.log(`  ${r.id} ${r.type} | ${r.title} | ${r.country}`));
