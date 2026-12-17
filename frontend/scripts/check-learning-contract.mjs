// Contract-only tests: no network requests, database writes, or fake app results.
import fs from 'node:fs';
import ts from 'typescript';
import assert from 'node:assert/strict';

const input = fs.readFileSync(new URL('../src/api/learningApi.ts', import.meta.url), 'utf8')
  .replace(/^import .*;\r?\n/gm, '');
const code = ts.transpileModule(input, {
  compilerOptions: { module: ts.ModuleKind.CommonJS, target: ts.ScriptTarget.ES2022 }
}).outputText;
class ApiError extends Error {
  constructor(status) { super('fixture error'); this.status = status; }
}
let response, failure, requestedPath;
const make = (mock = false) => {
  const e = {};
  new Function('exports', 'apiRequest', 'ApiError', 'USE_MOCK_API', code)(
    e, async p => { requestedPath = p; if (failure) throw failure; return response; }, ApiError, mock
  );
  return e;
};
const api = make();
response = [];
assert.deepEqual(await api.getDiagnosisHistory(), []);
response = [{
  diagnosisId: 5, timing: 'PRE', assessmentMode: 'LEVEL',
  stageId: 'BASIC', status: 'IN_PROGRESS', details: null
}];
assert.equal((await api.getDiagnosisHistory())[0].assessmentMode, 'LEVEL');
response[0].details = {
  beforePosterior: 0.3, afterPosterior: 0.6,
  items: [{ position: 1, difficulty: 'EASY', correct: true }],
  unlock: { target: 'PROMOTION', completed: 1, unlocked: false }
};
response[0].status = 'COMPLETED';
assert.equal((await api.getDiagnosisHistory())[0].details.items[0].correct, true);
response[0].details.items[0].position = 2;
await assert.rejects(api.getDiagnosisHistory());
response[0].details.items[0].position = 1;
response[0].details.unlock.unlocked = true;
await assert.rejects(api.getDiagnosisHistory());
response[0].details.unlock.completed = 3;
assert.equal((await api.getDiagnosisHistory())[0].details.unlock.unlocked, true);
response[0].details = null;
await assert.rejects(api.getDiagnosisHistory());
response[0].status = 'IN_PROGRESS';
assert.equal((await api.getDiagnosisHistory())[0].details, null);
response[0].completedAt = 'bad';
await assert.rejects(api.getDiagnosisHistory());
response[0].completedAt = '2026-11-23T10:00:00+09:00';
response[0].timing = 'PROMOTION';
await assert.rejects(api.getDiagnosisHistory());
response = {
  diagnosisId: 5, timing: 'PRE', assessmentMode: 'LEVEL',
  stageId: 'BASIC', parameterVersion: '2.3.0',
  details: { beforePosterior: 0.3, afterPosterior: null, items: [], unlock: null },
  stages: [{
    stageId: 'BASIC', observedPosterior: null, nextQuestionPrior: null,
    evidenceCount: 0, status: 'DEFERRED', reasonCodes: ['INSUFFICIENT_RESPONSES']
  }],
  conceptEvidence: [{ conceptId: 'PY-BAS-01', evidenceCount: 0 }]
};
assert.equal((await api.getDiagnosisResult(5)).stages[0].observedPosterior, null);
response.details.beforePosterior = 1.2;
await assert.rejects(api.getDiagnosisResult(5));
response.details.beforePosterior = 0.3;
response.details.afterPosterior = 0;
assert.equal((await api.getDiagnosisResult(5)).details.afterPosterior, 0);
response.stages[0].observedPosterior = 0;
response.stages[0].nextQuestionPrior = 0.1;
response.stages[0].status = 'AVAILABLE';
assert.equal((await api.getDiagnosisResult(5)).stages[0].observedPosterior, 0);
response.stages[0].observedPosterior = 1.2;
await assert.rejects(api.getDiagnosisResult(5));
response.stages[0].observedPosterior = 0.4;
response.stages[0].nextQuestionPrior = -0.1;
await assert.rejects(api.getDiagnosisResult(5));
response.stages[0].nextQuestionPrior = 0.4;
response.conceptEvidence[0].estimate = 0.7;
await assert.rejects(api.getDiagnosisResult(5));
delete response.conceptEvidence[0].estimate;
await assert.rejects(api.getDiagnosisResult(-1));

const unavailable = { status: 'UNAVAILABLE', reasonCodes: ['LEVEL_EVIDENCE_INSUFFICIENT'], items: [] };
const available = { status: 'AVAILABLE', reasonCodes: [], items: [] };
response = {
  level: structuredClone(unavailable),
  mentor: structuredClone(unavailable),
  topic: { status: 'AVAILABLE', reasonCodes: [], items: [
    { postId: 1, reason: '관심 주제', reasonCodes: ['RELATED_TOPIC'] }
  ] },
  algorithmVersion: '1.0.0', calculatedAt: '2026-11-23T10:00:00+09:00',
  basisStage: 'BEGINNER', unlockedStages: ['BASIC', 'BEGINNER']
};
assert.equal((await api.getRecommendations()).topic.items[0].postId, 1);
assert.equal(requestedPath, '/api/recommendations/me');
response.level.items = [{ postId: 1, reasonCodes: [] }];
await assert.rejects(api.getRecommendations());
response = {
  level: structuredClone(available), mentor: structuredClone(available),
  topic: structuredClone(available),
  algorithmVersion: '1.0.0', calculatedAt: '2026-11-23T10:00:00+09:00',
  basisStage: 'BEGINNER', unlockedStages: ['BASIC', 'BEGINNER']
};
assert.equal((await api.getRecommendations()).mentor.items.length, 0);
assert.equal((await api.getRecommendations('BEGINNER')).basisStage, 'BEGINNER');
assert.equal(requestedPath, '/api/recommendations/me?stage=BEGINNER');
await assert.rejects(api.getRecommendations('ADVANCED'));
response.unlockedStages = ['BASIC'];
await assert.rejects(api.getRecommendations());
response.unlockedStages = ['BASIC', 'BEGINNER'];
failure = new ApiError(404);
await assert.rejects(api.getDiagnosisHistory(), api.LearningUnavailable);
failure = new ApiError(401);
await assert.rejects(api.getRecommendations(), error => error === failure);
failure = new ApiError(500);
await assert.rejects(api.getRecommendations(), error => error === failure);
failure = null;
await assert.rejects(make(true).getRecommendations(), error => error.message.includes('실제 서버 연결'));
console.log('PASS: timing/mode, stage-only BKT, live assessment history/unlock, posterior/prior, concept evidence, level/mentor/topic, null/zero, errors');
