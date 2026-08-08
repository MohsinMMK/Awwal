import assert from 'node:assert/strict';
import test from 'node:test';
import { normalizeAndroidCertFingerprint } from '../config.js';

test('normalizes Android certificate fingerprints for Digital Asset Links', () => {
  assert.equal(
    normalizeAndroidCertFingerprint(
      'acf3cd0d4e72ba432845face619cedebd2cb9f87ab65d02330cf60acca1abb4c'
    ),
    'AC:F3:CD:0D:4E:72:BA:43:28:45:FA:CE:61:9C:ED:EB:D2:CB:9F:87:AB:65:D0:23:30:CF:60:AC:CA:1A:BB:4C'
  );
  assert.equal(normalizeAndroidCertFingerprint('not-a-certificate'), '');
});
