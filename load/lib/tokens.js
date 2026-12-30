import http from 'k6/http';

export function localTokens(issuer) {
  return ['olivia','ines','ahmed','mehmet','sara'].map(name => {
    const response = http.post(issuer + '/protocol/openid-connect/token', {
      client_id:'comms-dev-cli', grant_type:'password', username:name+'@acme.test', password:'Local-dev-pass-1'
    });
    if (response.status !== 200 || !response.json('access_token')) throw Error('Local sign-in failed');
    return response.json('access_token');
  });
}

export function token(data, user) {
  if (data.tokens) return data.tokens[user];
  const response = http.get(__ENV.BROKER + '/' + user, {
    headers:{Authorization:'Bearer '+__ENV.BROKER_KEY}, tags:{name:'access'}
  });
  if (response.status !== 200) throw Error('Access token unavailable');
  return response.body;
}

export function largeTokens(issuer, count) {
  return Array.from({length:count}, (_, index) => {
    const response = http.post(issuer + '/protocol/openid-connect/token', {
      client_id:'comms-dev-cli', grant_type:'password', username:'load-'+String(index+1).padStart(3,'0')+'@load.test', password:'Local-dev-pass-1'
    });
    if (response.status !== 200 || !response.json('access_token')) throw Error('Local sign-in failed');
    return response.json('access_token');
  });
}
