// Run only against an authorized non-production environment using provisioned demo staff JWTs.
// k6 run -e BASE_URL=http://localhost:8081 -e DEMO_TOKEN=... scripts/enterprise-smoke.js
import http from 'k6/http';
import { check } from 'k6';
export const options={vus:5,duration:'20s',thresholds:{http_req_failed:['rate<0.01'],http_req_duration:['p(95)<1500']}};
export default function(){
  if(!__ENV.BASE_URL||!__ENV.DEMO_TOKEN)throw Error('Set authorized test BASE_URL and DEMO_TOKEN');
  const r=http.get(__ENV.BASE_URL+'/api/enterprise/dashboard',{headers:{Authorization:'Bearer '+__ENV.DEMO_TOKEN}});
  check(r,{'dashboard HTTP 200':res=>res.status===200,'database metrics':res=>res.json('syntheticCustomers')!==undefined});
}
