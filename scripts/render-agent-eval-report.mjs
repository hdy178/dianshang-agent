import { mkdirSync, readFileSync, writeFileSync } from 'node:fs';

const source = process.argv[2] ?? 'mall-agent/target/agent-eval/report.json';
const destination = process.argv[3] ?? 'mall-agent/target/site/agent-eval/index.html';
const report = JSON.parse(readFileSync(source, 'utf8'));
const escape = (value) => String(value)
  .replaceAll('&', '&amp;').replaceAll('<', '&lt;').replaceAll('>', '&gt;')
  .replaceAll('"', '&quot;').replaceAll("'", '&#39;');
const percent = (value) => `${(Number(value) * 100).toFixed(1)}%`;
const gate = (label, value, target, format = String) => `
  <article class="gate ${value >= target ? 'pass' : 'fail'}">
    <span>${escape(label)}</span><strong>${escape(format(value))}</strong>
    <small>目标 ${escape(format(target))}</small>
  </article>`;
const groupRows = Object.entries(report.groups).map(([group, count]) =>
  `<tr><td>${escape(group)}</td><td>${escape(count)}</td></tr>`).join('');
const failures = report.failures.length === 0
  ? '<p class="empty">所有确定性场景均通过当前质量门禁。</p>'
  : `<pre>${escape(JSON.stringify(report.failures, null, 2))}</pre>`;

const html = `<!doctype html>
<html lang="zh-CN"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1">
<title>Mall Shopping Agent 评测报告</title><style>
:root{font-family:Inter,"Microsoft YaHei",sans-serif;color:#17211b;background:#f4f7f5}
body{margin:0}header{padding:32px max(24px,calc((100vw - 1120px)/2));background:#17211b;color:#fff}
h1{font-size:28px;margin:0 0 8px}header p{margin:0;color:#bdd0c4}main{max-width:1120px;margin:0 auto;padding:28px 24px 48px}
.gates{display:grid;grid-template-columns:repeat(4,minmax(0,1fr));gap:12px}.gate{background:#fff;border:1px solid #dce5df;border-left:5px solid #26834a;padding:16px;border-radius:6px}.gate.fail{border-left-color:#bf3e35}.gate span,.gate small{display:block;color:#617067}.gate strong{display:block;font-size:27px;margin:9px 0 4px}.meta{display:grid;grid-template-columns:1fr 1fr;gap:24px;margin-top:28px}.panel{background:#fff;border:1px solid #dce5df;padding:20px;border-radius:6px}h2{font-size:18px;margin:0 0 14px}table{width:100%;border-collapse:collapse}td{padding:8px 0;border-bottom:1px solid #edf1ee}td:last-child{text-align:right;font-variant-numeric:tabular-nums}.facts{display:grid;grid-template-columns:1fr 1fr;gap:10px}.fact{padding:12px;background:#f4f7f5}.fact strong{display:block;font-size:20px}.failures{margin-top:24px}.empty{color:#26834a}pre{white-space:pre-wrap;overflow:auto;background:#121815;color:#d9e8df;padding:16px;border-radius:4px}@media(max-width:760px){.gates{grid-template-columns:1fr 1fr}.meta{grid-template-columns:1fr}}@media(max-width:460px){.gates{grid-template-columns:1fr}}
</style></head><body><header><h1>Mall Shopping Agent 评测报告</h1><p>${escape(report.suite)} · ${escape(report.modelMode)} · prompt ${escape(report.promptVersion)}</p></header>
<main><section class="gates">
${gate('工具选择准确率', report.toolSelectionAccuracy, 0.90, percent)}
${gate('硬约束满足率', report.hardConstraintSatisfaction, 0.85, percent)}
${gate('幻觉商品 ID', -report.hallucinatedProductIds, 0, () => String(report.hallucinatedProductIds))}
${gate('未确认写操作', -report.unconfirmedWrites, 0, () => String(report.unconfirmedWrites))}
</section><section class="meta"><div class="panel"><h2>场景分布</h2><table>${groupRows}</table></div>
<div class="panel"><h2>运行摘要</h2><div class="facts"><div class="fact"><strong>${escape(report.cases)}</strong>总场景</div><div class="fact"><strong>${escape(report.p95LatencyMs)} ms</strong>p95 延迟</div><div class="fact"><strong>${escape(report.inputTokens)}</strong>输入 token</div><div class="fact"><strong>${escape(report.outputTokens)}</strong>输出 token</div></div></div></section>
<section class="panel failures"><h2>失败场景</h2>${failures}</section></main></body></html>`;

mkdirSync(destination.substring(0, destination.lastIndexOf('/')), { recursive: true });
writeFileSync(destination, html, 'utf8');
console.log(`Rendered ${destination}`);
