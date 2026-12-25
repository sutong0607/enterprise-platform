import { describe, expect, it } from 'vitest'
import { legacyRedirects } from '../legacyRedirects'

describe('legacy placeholder redirects', () => {
  it('maps every retired placeholder path to a live route', () => {
    const mapping = Object.fromEntries(legacyRedirects.map((route) => [route.path, route.redirect]))

    expect(mapping).toEqual({
      '/extend/openplatform': '/open/app',
      '/extend/knowledge': '/kb/doc',
      '/extend/search': '/dashboard',
      '/system/tenant': '/dashboard',
      '/system/permission': '/dashboard',
    })
  })
})
