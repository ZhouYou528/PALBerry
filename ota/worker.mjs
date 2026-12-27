// The build inserts a closed list of assets. No external responses or file paths.
const files = /*PAYLOAD*/ {};
export default {
  async fetch(request) {
    const key = new URL(request.url).pathname;
    if (!['GET', 'HEAD'].includes(request.method))
      return new Response(null, { status: 405, headers: { Allow: 'GET, HEAD' } });
    const item = files[key === '/index.html' ? '/' : key];
    if (!item) return new Response(null, {status: 404});
    const [type, data] = item;
    const bytes = Uint8Array.from(atob(data), c => c.charCodeAt(0));
    return new Response(request.method === 'HEAD' ? null : bytes, {
      headers: {
        'Content-Type': type,
        'Content-Length': String(bytes.length),
        'Cache-Control': 'no-store, no-transform',
        'X-Content-Type-Options': 'nosniff',
        'Referrer-Policy': 'no-referrer'
      }
    });
  }
};
