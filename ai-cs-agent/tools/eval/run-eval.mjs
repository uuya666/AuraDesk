#!/usr/bin/env node
/**
 * AI 回复质量评测脚本（第 6 阶段作业 6）
 *
 * 为什么需要它：改一句提示词、换一个模型、加一个工具，人眼很难判断"到底变好了还是变差了"。
 * 把 20 条真实问题 + 期望关键词固定下来，每次改完跑一遍，命中率就是一个可比对的数字。
 *
 * 用法：
 *   node tools/eval/run-eval.mjs                       # 默认打 localhost:8080
 *   node tools/eval/run-eval.mjs --base http://localhost:8083
 *   node tools/eval/run-eval.mjs --only 5,6,15         # 只跑指定用例（调试时快）
 *   node tools/eval/run-eval.mjs --mode stream         # 走 SSE 链路评测
 *   node tools/eval/run-eval.mjs --threshold 0.9       # 低于阈值时退出码为 1，方便接 CI
 *
 * 判定规则：expectAll 全部出现、且 expectAny 至少出现一个，才算通过。
 * 关键词只查"事实"（金额、单号、天数），不查语气——否则评测会被模型的措辞牵着走。
 */

import { readFile } from 'node:fs/promises';
import { writeFile } from 'node:fs/promises';
import { fileURLToPath } from 'node:url';
import { dirname, join } from 'node:path';

const HERE = dirname(fileURLToPath(import.meta.url));

/* ---------------- 命令行参数 ---------------- */
const args = process.argv.slice(2);
function arg(name, fallback) {
    const i = args.indexOf('--' + name);
    return i >= 0 && args[i + 1] ? args[i + 1] : fallback;
}

const BASE = arg('base', 'http://localhost:8080').replace(/\/$/, '');
const MODE = arg('mode', 'sync');
const THRESHOLD = Number(arg('threshold', '0.8'));
const ONLY = arg('only', '')
    .split(',')
    .map((s) => Number(s.trim()))
    .filter((n) => Number.isFinite(n) && n > 0);

const KEEP = args.includes('--keep');
const createdConversations = new Set();

const suite = JSON.parse(await readFile(join(HERE, 'cases.json'), 'utf8'));
const cases = suite.cases.filter((c) => ONLY.length === 0 || ONLY.includes(c.id));
const customerId = Number(arg('customer', String(suite.customerId || 1)));

/* ---------------- 单条用例：同步链路 ---------------- */
async function askSync(question) {
    const res = await fetch(BASE + '/api/chat', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ customerId, message: question })
    });
    const payload = await res.json().catch(() => null);
    if (!res.ok || !payload || payload.code !== 200) {
        throw new Error((payload && payload.message) || `HTTP ${res.status}`);
    }
    createdConversations.add(payload.data.conversationId);
    return payload.data.answer || '';
}

/* ---------------- 单条用例：SSE 链路 ---------------- */
async function askStream(question) {
    const res = await fetch(BASE + '/api/chat/stream', {
        method: 'POST',
        headers: { 'Content-Type': 'application/json' },
        body: JSON.stringify({ customerId, message: question })
    });
    if (!res.ok || !res.body) throw new Error(`HTTP ${res.status}`);

    const reader = res.body.getReader();
    const decoder = new TextDecoder('utf-8');
    let buffer = '';
    let answer = '';
    while (true) {
        const { value, done } = await reader.read();
        if (done) break;
        buffer += decoder.decode(value, { stream: true }).replace(/\r\n/g, '\n');
        let index;
        while ((index = buffer.indexOf('\n\n')) !== -1) {
            const raw = buffer.slice(0, index);
            buffer = buffer.slice(index + 2);
            const event = (raw.match(/^event:(.*)$/m) || [, ''])[1].trim();
            const dataLine = (raw.match(/^data:(.*)$/m) || [, ''])[1].trim();
            if (!dataLine) continue;
            const data = JSON.parse(dataLine);
            if (event === 'meta' && data.conversationId) createdConversations.add(data.conversationId);
            if (event === 'delta') answer += data.content || '';
            if (event === 'error') throw new Error(data.message || 'AI 调用失败');
        }
    }
    return answer;
}

/* ---------------- 判定 ---------------- */
function judge(answer, testCase) {
    const text = answer.toLowerCase();
    const expectAny = (testCase.expectAny || []).map((k) => k.toLowerCase());
    const expectAll = (testCase.expectAll || []).map((k) => k.toLowerCase());
    const missingAll = expectAll.filter((k) => !text.includes(k));
    const hitAny = expectAny.filter((k) => text.includes(k));
    const pass = missingAll.length === 0 && (expectAny.length === 0 || hitAny.length > 0);
    return {
        pass,
        detail: pass
            ? `命中：${hitAny.join(' / ') || expectAll.join(' / ')}`
            : `缺：${[...missingAll, ...(expectAny.length && hitAny.length === 0 ? expectAny : [])].join(' / ')}`
    };
}

/* ---------------- 控制台排版：中文占两格，自己算宽度 ---------------- */
function displayWidth(text) {
    let width = 0;
    for (const ch of text) {
        width += /[\u1100-\u115f\u2e80-\ua4cf\uac00-\ud7a3\uf900-\ufaff\ufe30-\ufe4f\uff00-\uff60\uffe0-\uffe6]/.test(ch) ? 2 : 1;
    }
    return width;
}

function pad(text, width) {
    const gap = width - displayWidth(text);
    return text + ' '.repeat(Math.max(0, gap));
}

function clip(text, width) {
    let out = '';
    let used = 0;
    for (const ch of text) {
        const w = displayWidth(ch);
        if (used + w > width - 1) return out + '…';
        out += ch;
        used += w;
    }
    return out;
}

/* ---------------- 跑批 ---------------- */
const results = [];
console.log(`\n评测目标：${BASE}   模式：${MODE}   用例：${cases.length} 条   客户：${customerId}\n`);

for (const testCase of cases) {
    const started = Date.now();
    let answer = '';
    let error = null;
    try {
        answer = MODE === 'stream' ? await askStream(testCase.question) : await askSync(testCase.question);
    } catch (e) {
        error = e.message;
    }
    const cost = Date.now() - started;
    const verdict = error
        ? { pass: false, detail: `异常：${error}` }
        : judge(answer, testCase);

    results.push({
        id: testCase.id,
        question: testCase.question,
        pass: verdict.pass,
        costMs: cost,
        detail: verdict.detail,
        answer
    });

    console.log([
        (verdict.pass ? '✅' : '❌') + ' #' + String(testCase.id).padStart(2),
        pad(clip(testCase.question, 38), 40),
        String(cost + 'ms').padStart(7),
        verdict.detail
    ].join('  '));
}

const passed = results.filter((r) => r.pass).length;
const rate = results.length ? passed / results.length : 0;
const avgCost = Math.round(results.reduce((sum, r) => sum + r.costMs, 0) / (results.length || 1));

console.log(`\n命中率：${passed}/${results.length} = ${(rate * 100).toFixed(1)}%   平均耗时：${avgCost} ms`);
if (passed < results.length) {
    console.log('\n未通过的用例：');
    results.filter((r) => !r.pass).forEach((r) => {
        console.log(`  #${r.id} ${r.question}\n      ${r.detail}\n      回答：${(r.answer || '').slice(0, 120).replace(/\n/g, ' ')}`);
    });
}

if (!KEEP && createdConversations.size > 0) {
    let removed = 0;
    for (const conversationId of createdConversations) {
        try {
            await fetch(BASE + '/api/chat/conversations/' + encodeURIComponent(conversationId), { method: 'DELETE' });
            removed += 1;
        } catch (e) { /* 清理失败不影响评测结论 */ }
    }
    console.log(`已清理评测产生的 ${removed} 个会话（加 --keep 可保留，用于人工看回答）`);
}

const reportPath = join(HERE, `report-${new Date().toISOString().replace(/[:.]/g, '-')}.json`);
await writeFile(reportPath, JSON.stringify({ base: BASE, mode: MODE, threshold: THRESHOLD, rate, avgCost, results }, null, 2), 'utf8');
console.log(`\n报告已写入：${reportPath}`);

process.exit(rate >= THRESHOLD ? 0 : 1);
