import { describe, expect, it } from 'vitest'
import { atlas, contains, fill, line } from '../../src/services/pixels'

describe('skin drawing', () => {
  it('draws the same diagonal in both directions', () => {
    const left: string[] = [], right: string[] = []
    line(0, 0, 3, 3, (x,y) => left.push(`${x},${y}`))
    line(3, 3, 0, 0, (x,y) => right.push(`${x},${y}`))
    expect(left).toEqual(right.reverse())
  })
  it('fills only contiguous pixels within the selected body part', () => {
    const pixels = new Uint8ClampedArray(64*64*4)
    pixels.set([4,5,6,255], 8*4)
    fill(pixels, 7, 0, [120,40,210,255], { x:7,y:0,w:2,h:1 })
    expect([...pixels.slice(7*4,9*4)]).toEqual([120,40,210,255,4,5,6,255])
    expect(pixels[6*4]).toBe(0)
  })
  it('addresses base and outer skin layers independently', () => {
    expect(contains(atlas.head.base,8,8)).toBe(true)
    expect(contains(atlas.head.outer,8,8)).toBe(false)
    expect(contains(atlas.head.outer,40,8)).toBe(true)
  })
})
