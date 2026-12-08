import http from 'k6/http';
import { check, sleep } from 'k6';

export const options = {
  vus: 5,
  duration: '30m',
  thresholds: {
    http_req_failed: ['rate<0.50'], // soft threshold for alerting scenarios
  },
};

const BASE_URL = __ENV.TARGET_URL || 'http://localhost:8081';

export default function () {
  const url = `${BASE_URL}/orders`;
  const randomProduct = 'PROD-' + (Math.floor(Math.random() * 50) + 1);
  const randomQuantity = Math.floor(Math.random() * 3) + 1;
  const randomAmount = (Math.random() * 100 + 10).toFixed(2);

  const payload = JSON.stringify({
    productId: randomProduct,
    quantity: randomQuantity,
    amount: parseFloat(randomAmount)
  });

  const params = {
    headers: {
      'Content-Type': 'application/json',
      'User-Agent': 'k6-AutoTriage-TrafficGenerator/1.0',
    },
    timeout: '6s',
  };

  const response = http.post(url, payload, params);

  check(response, {
    'request handled': (r) => r.status > 0,
    'status is 2xx': (r) => r.status >= 200 && r.status < 300,
  });

  // Maintain 10-20 requests/sec across 5 VUs (~300ms sleep per VU)
  sleep(0.3);
}
