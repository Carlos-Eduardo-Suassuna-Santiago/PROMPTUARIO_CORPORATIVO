import http from 'k6/http'
import { check, sleep } from 'k6'

const baseUrl = __ENV.BASE_URL || 'http://localhost:8000'
const email = __ENV.TEST_EMAIL || 'admin@promptuario.health'
const password = __ENV.TEST_PASSWORD || 'Admin@12345'

export const options = {
  scenarios: {
    smoke: {
      executor: 'ramping-vus',
      startVUs: 1,
      stages: __ENV.PROFILE === 'progressive'
        ? [
            { duration: __ENV.STAGE_1 || '20s', target: 1 },
            { duration: __ENV.STAGE_2 || '30s', target: 5 },
            { duration: __ENV.STAGE_3 || '30s', target: 10 },
            { duration: __ENV.STAGE_4 || '30s', target: 20 },
            { duration: '20s', target: 0 },
          ]
        : [
            { duration: __ENV.RAMP_UP || '30s', target: Number(__ENV.VUS || 1) },
            { duration: __ENV.HOLD || '60s', target: Number(__ENV.VUS || 1) },
            { duration: '10s', target: 0 },
          ],
      gracefulRampDown: '10s',
    },
  },
  thresholds: {
    http_req_failed: ['rate<0.02'],
    http_req_duration: ['p(95)<1000', 'p(99)<2000'],
    checks: ['rate>0.98'],
  },
}

export default function () {
  const health = http.get(`${baseUrl}/healthz`)
  check(health, { 'gateway health is 200': (response) => response.status === 200 })

  const login = http.post(`${baseUrl}/api/v1/auth/login`, JSON.stringify({ email, password }), {
    headers: { 'Content-Type': 'application/json' },
    tags: { endpoint: 'login' },
  })
  check(login, { 'login returns an accepted status': (response) => [200, 401, 403].includes(response.status) })

  if (login.status === 200) {
    const token = login.json('access_token')
    const appointments = http.get(`${baseUrl}/api/v1/appointments?page=1&size=10`, {
      headers: { Authorization: `Bearer ${token}` },
      tags: { endpoint: 'appointments' },
    })
    check(appointments, { 'appointments returns an accepted status': (response) => [200, 401, 403].includes(response.status) })
  }

  sleep(1)
}
