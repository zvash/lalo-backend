export function target(profile) {
  const local = profile === 'local';
  const api = __ENV.LOAD_API || 'http://127.0.0.1:8080';
  const issuer = __ENV.LOAD_ISSUER || 'http://localhost:8180/realms/comms';
  const loopback = /^http:\/\/(localhost|127\.0\.0\.1):[1-9]\d{0,4}$/;
  if (local) {
    if ((__ENV.LOAD_TARGET || 'local') !== 'local' || !loopback.test(api) ||
        !issuer.endsWith('/realms/comms') || !loopback.test(issuer.slice(0, -12))) throw Error('Use loopback only');
  } else if (profile !== 'staging' || __ENV.LOAD_TARGET !== 'staging' ||
      !api.startsWith('https://') || !issuer.startsWith('https://') ||
      !/^http:\/\/127\.0\.0\.1:\d+$/.test(__ENV.BROKER) || !__ENV.BROKER_KEY) {
    throw Error('Use the approved staging runner');
  }
  return {api, issuer, local};
}
