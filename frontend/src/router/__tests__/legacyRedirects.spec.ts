import { describe, expect, it } from 'vitest'
import { legacyRedirects } from '../legacyRedirects'

describe('legacy placeholder redirects', () => {
  it('keeps the three retired extend paths pointing to live pages', () => {
    const mapping = Object.fromEntries(legacyRedirects.map((route) => [route.path, route.redirect]))

    expect(mapping).toEqual({
      '/extend/openplatform': '/open/app',
      '/extend/knowledge': '/kb/doc',
      '/extend/search': '/dashboard',
    })
  })
})
