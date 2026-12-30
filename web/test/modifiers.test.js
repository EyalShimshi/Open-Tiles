import assert from 'node:assert/strict';
import { existsSync } from 'node:fs';
import { test } from 'node:test';
import {
  MODIFIER_NAMES,
  decodeModifiers,
  encodeModifiers,
  maxRank,
  modifierGroup,
  modifierPercent,
  scoreFactor,
  toggled,
} from '../app/js/modifiers.js';
import { javaHash } from '../app/js/format.js';
import { MODIFIERS as PICTURES } from '../app/js/ui/modifier-icons.js';

test('one of a group turns the others off; others add up', () => {
  let chosen = toggled([], 'FASTER');
  chosen = toggled(chosen, 'GHOST');
  chosen = toggled(chosen, 'SUPER_FAST');
  assert.deepEqual(chosen, ['SUPER_FAST', 'GHOST']);
  chosen = toggled(chosen, 'NO_LONG');
  assert.deepEqual(chosen, ['SUPER_FAST', 'NO_LONG', 'GHOST']);
  assert.deepEqual(toggled(chosen, 'GHOST'), ['SUPER_FAST', 'NO_LONG']);
});

test('settings strings decode as the app does: unknown names skipped, the group rule kept', () => {
  assert.deepEqual(decodeModifiers('SIX_LANES, GHOST,BOGUS,FIVE_LANES'), ['GHOST', 'FIVE_LANES']);
  assert.deepEqual(decodeModifiers(''), []);
  assert.equal(encodeModifiers(['SIX_LANES', 'NO_FAIL']), 'NO_FAIL,SIX_LANES');
});

test('the score factor and the best rank allowed', () => {
  assert.equal(scoreFactor([]), 1);
  assert.equal(Math.round(scoreFactor(['GHOST', 'SIX_LANES']) * 100), 121);
  assert.equal(maxRank(['GHOST']), 'SSS');
  assert.equal(maxRank(['NO_LONG']), 'A');
  assert.equal(scoreFactor(['ZEN', 'GHOST']), 0);
  assert.equal(maxRank(['ZEN']), null);
});

test('every modifier has its picture', () => {
  assert.deepEqual(MODIFIER_NAMES, PICTURES);
});

const enginePath = new URL('../app/engine/opentiles-engine.mjs', import.meta.url);

test("the table and the songs' seeds agree with the tile engine", { skip: !existsSync(enginePath) && 'the engine is not built' }, async () => {
  const E = await import(enginePath.href);
  assert.deepEqual(MODIFIER_NAMES, [...E.modifierNames()]);
  for (const name of MODIFIER_NAMES) {
    assert.equal(modifierPercent(name), E.modifierScorePercent(name), name);
    assert.equal(modifierGroup(name), E.modifierGroup(name) ?? null, name);
  }
  const samples = ['GHOST,SIX_LANES', 'NO_LONG,NO_SLIDES,RELAXED', 'ZEN', 'SLOWER,FASTER,ONE_HAND', ''];
  for (const csv of samples) {
    const web = new E.WebModifiers(csv);
    const chosen = decodeModifiers(csv);
    assert.equal(encodeModifiers(chosen), web.csv, csv);
    assert.ok(Math.abs(scoreFactor(chosen) - web.scoreFactor) < 1e-9, csv);
    assert.equal(maxRank(chosen), web.maxRank ?? null, csv);
  }
  for (const id of ['demo', 'starter-01', '0b7f6a2e-1c2d-4e5f-8a9b-0c1d2e3f4a5b']) assert.equal(javaHash(id), E.seedOf(id), id);
});
