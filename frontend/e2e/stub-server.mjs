// Local stand-in for GitHub OAuth and the Turnstile siteverify API, used by e2e/admin.spec.ts.
// Plain Node, no dependencies. Binds to the loopback interface only; never expose it.
// Point the backend at it with GITHUB_WEB_BASE / GITHUB_API_BASE=http://localhost:9099 and
// TURNSTILE_VERIFY_URL=http://localhost:9099/turnstile/siteverify (see README).
import { createServer } from 'node:http'

const HOST = '127.0.0.1'
const PORT = 9099

function json(res, status, body) {
  res.writeHead(status, { 'Content-Type': 'application/json' })
  res.end(JSON.stringify(body))
}

function readBody(req) {
  return new Promise((resolve, reject) => {
    let data = ''
    req.setEncoding('utf8')
    req.on('data', (chunk) => {
      data += chunk
      if (data.length > 64 * 1024) req.destroy(new Error('body too large'))
    })
    req.on('end', () => resolve(data))
    req.on('error', reject)
  })
}

const server = createServer(async (req, res) => {
  try {
    const url = new URL(req.url ?? '/', `http://${HOST}:${PORT}`)
    const route = `${req.method} ${url.pathname}`

    if (route === 'GET /login/oauth/authorize') {
      const redirectUri = url.searchParams.get('redirect_uri')
      const state = url.searchParams.get('state') ?? ''
      if (!redirectUri) return json(res, 400, { error: 'missing redirect_uri' })
      const target = new URL(redirectUri)
      target.searchParams.set('code', 'stub')
      target.searchParams.set('state', state)
      res.writeHead(302, { Location: target.toString() })
      return res.end()
    }

    if (route === 'POST /login/oauth/access_token') {
      await readBody(req)
      return json(res, 200, { access_token: 'stub-token', token_type: 'bearer' })
    }

    if (route === 'GET /user') {
      return json(res, 200, { id: 4242, login: 'stub-admin' })
    }

    if (route === 'POST /turnstile/siteverify') {
      const form = new URLSearchParams(await readBody(req))
      const response = form.get('response') ?? ''
      return json(res, 200, { success: response.length > 0 })
    }

    json(res, 404, { error: 'not found' })
  } catch (e) {
    json(res, 500, { error: String(e) })
  }
})

server.listen(PORT, HOST, () => {
  console.log(`e2e stub server listening on http://${HOST}:${PORT}`)
})
