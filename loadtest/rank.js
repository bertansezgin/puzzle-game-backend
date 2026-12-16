// "Where am I this week?" answered two ways under the same load:
// from the Redis sorted set (ZREVRANK) and from PostgreSQL (count of higher scores, indexed).
import http from 'k6/http';
import { check } from 'k6';

const BASE = __ENV.BASE_URL || 'http://localhost:8080';
const PLAYERS = parseInt(__ENV.SEEDED || '1000000');
const RATE = parseInt(__ENV.RATE || '200');

export const options = {
  scenarios: {
    redis: { executor: 'constant-arrival-rate', rate: RATE, timeUnit: '1s', duration: '60s',
             preAllocatedVUs: 50, maxVUs: 400, exec: 'redis' },
    sql:   { executor: 'constant-arrival-rate', rate: RATE, timeUnit: '1s', duration: '60s',
             preAllocatedVUs: 50, maxVUs: 400, exec: 'sql', startTime: '70s' },
  },
  summaryTrendStats: ['p(50)', 'p(95)', 'p(99)', 'max'],
  // Latency has no pass/fail line here; these thresholds only make k6 report each scenario
  // separately and fail the run if any request errors.
  thresholds: {
    'http_req_duration{scenario:redis}': ['p(95)>=0'],
    'http_req_duration{scenario:sql}': ['p(95)>=0'],
    'http_req_failed{scenario:redis}': ['rate==0'],
    'http_req_failed{scenario:sql}': ['rate==0'],
  },
};

export function setup() {
  const tokens = [];
  for (let i = 0; i < 500; i++) {
    const n = 1 + Math.floor(Math.random() * PLAYERS);
    const device = 'loadtest-device-' + String(n).padStart(8, '0');
    const r = http.post(`${BASE}/api/auth/device`, JSON.stringify({ deviceId: device }),
      { headers: { 'Content-Type': 'application/json' } });
    tokens.push(r.json('token'));
  }
  return { tokens };
}

function ask(data, source) {
  const t = data.tokens[Math.floor(Math.random() * data.tokens.length)];
  const r = http.get(`${BASE}/api/leaderboard/weekly/me?source=${source}`,
    { headers: { Authorization: `Bearer ${t}` } });
  check(r, { 'status 200': (x) => x.status === 200, 'has rank': (x) => x.json('rank') !== null });
}

export function redis(data) { ask(data, 'redis'); }
export function sql(data) { ask(data, 'sql'); }
