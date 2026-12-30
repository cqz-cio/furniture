import test from 'node:test'
import assert from 'node:assert/strict'
import { fields, quantity, available } from '../src/views/crm/clue/detail/websiteCaseFields.ts'

test('a paper bag without a capacity has only its actual dimensions', () => {
  const result = fields({
    capacity: { unit: 'mL', value: null },
    dimensions: '21 × 11 × 27',
    dimension_unit: 'cm'
  })
  assert.deepEqual(result, [{ key: 'dimensions', label: '尺寸', text: '21 × 11 × 27 cm' }])
  assert.equal(fields({ capacity: { value: 500, unit: 'mL' } })[0].text, '500 mL')
  assert.equal(fields({ sample_type: 'proof' })[0].text, '印刷校样')
})

test('cartons alone can be converted to pieces, sets and pending amounts are independent', () => {
  const known = { state: 'known', value: 2 }
  assert.equal(quantity({ ...known, unit: 'piece' }, 300), '2 件')
  assert.equal(quantity({ ...known, unit: 'set' }, 300), '2 套')
  assert.equal(quantity({ ...known, unit: 'carton' }, 300), '2 箱（共 600 件）')
  assert.equal(quantity({ ...known, unit: 'carton' }), '2 箱')
  assert.equal(quantity({ state: 'advice', unit: 'carton' }, 300), '请协助建议数量')
})

test('only the responsible salesperson processes a case, even for a manager', () => {
  const item = { workflow: { status: 'submitted' }, snapshot: { purpose: 'sales_question' } }
  assert.deepEqual(available({ ...item, canAssign: true }), ['assign'])
  assert.deepEqual(available(item), [])
  const actions = available({ ...item, canHandle: true })
  assert.ok(actions.includes('reply') && actions.includes('note') && actions.includes('check'))
  assert.ok(!actions.includes('assign') && !actions.includes('quote') && !actions.includes('share'))
})

test('sample approval, published terms and production handover are separate steps', () => {
  const workflow = { status: 'quoted', spec: 1, activeQuote: 1 }
  const item = { canHandle: true, snapshot: { purpose: 'samples' }, workflow }
  assert.ok(available(item).includes('share'))
  assert.ok(!available(item).includes('confirm'))
  workflow.publishedQuote = 1
  assert.ok(available(item).includes('confirm') && !available(item).includes('proof'))
  workflow.sampleConfirmed = 1
  workflow.status = 'confirmed'
  assert.ok(available(item).includes('proof') && !available(item).includes('produce'))
  workflow.activeProof = 1
  assert.ok(available(item).includes('produce'))
  workflow.status = 'closed'
  assert.deepEqual(available(item), [])
})
