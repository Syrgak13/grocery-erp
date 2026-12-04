import { describe, expect, it } from 'vitest'
import {
  addProduct,
  applyPrices,
  changeDue,
  clientTotal,
  EMPTY_CART,
  quantityValid,
  requestLines,
  stepQuantity,
  updateLine,
} from '@/features/sales/cart'
import { product } from '../support/fixtures'

const kefir = product({ id: 101, name: 'Кефир', retailPrice: '55.55' })
const apples = product({ id: 102, name: 'Яблоки', unit: 'KG', retailPrice: '120.00' })

describe('cart', () => {
  it('AC-POS-06: pieces are whole numbers, weight has at most 3 decimals', () => {
    expect(quantityValid('1.5', 'PCS')).toBe(false)
    expect(quantityValid('2', 'PCS')).toBe(true)
    expect(quantityValid('0,0005', 'KG')).toBe(false)
    expect(quantityValid('0,125', 'KG')).toBe(true)
    expect(quantityValid('0', 'KG')).toBe(false)
    expect(quantityValid('10000', 'PCS')).toBe(false)
  })

  it('P12.1: a repeated scan adds to the line, weight always starts a new line', () => {
    let cart = addProduct(EMPTY_CART, kefir)
    cart = addProduct(cart, kefir)
    expect(cart.lines).toHaveLength(1)
    expect(cart.lines[0]?.quantity).toBe('2')
    cart = addProduct(cart, apples, '')
    cart = addProduct(cart, apples, '')
    expect(cart.lines).toHaveLength(3)
    cart = stepQuantity(cart, cart.lines[0]?.uid ?? '', -1)
    expect(cart.lines[0]?.quantity).toBe('1')
    cart = stepQuantity(cart, cart.lines[0]?.uid ?? '', -1)
    expect(cart.lines[0]?.quantity).toBe('1')
  })

  it('AC-DISC-01, AC-POS-11: the client total uses big.js and the same rounding as the server', () => {
    let cart = addProduct(EMPTY_CART, kefir, '2')
    cart = updateLine(cart, cart.lines[0]?.uid ?? '', { discount: { type: 'PERCENT', value: '10' } })
    expect(clientTotal(cart).toFixed(2)).toBe('99.99')
    cart = addProduct(cart, apples, '0,25')
    expect(clientTotal(cart).toFixed(2)).toBe('129.99')
    expect(requestLines(cart)[1]).toEqual({ productId: 102, quantity: '0.25', clientUnitPrice: '120.00' })
  })

  it('AC-POS-05: change and shortage', () => {
    expect(changeDue('735.50', '1000')?.toFixed(2)).toBe('264.50')
    expect(changeDue('735.50', '700')).toBeNull()
  })

  it('AC-POS-07: new prices from PRICE_CHANGED replace the line price', () => {
    const cart = addProduct(EMPTY_CART, kefir)
    expect(applyPrices(cart, [{ line: 1, price: '60.00' }]).lines[0]?.price).toBe('60.00')
  })
})
