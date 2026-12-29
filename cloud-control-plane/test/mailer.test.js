import assert from 'node:assert/strict';
import test from 'node:test';
import nodemailer from 'nodemailer';
import { config } from '../config.js';
import { createMailer } from '../lib/mailer.js';

// Uses nodemailer's own JSON transport, so its real address parsing runs without a server.
const jsonMailer = (from) => {
  const transport = nodemailer.createTransport({ jsonTransport: true });
  const sent = [];
  const sendMail = transport.sendMail.bind(transport);
  transport.sendMail = async (message) => {
    const info = await sendMail(message);
    sent.push(JSON.parse(info.message));
    return info;
  };
  return { sent, mailer: createMailer({ smtp: { from }, transport }) };
};

test('magic links are sent from the configured default sender', async () => {
  const { sent, mailer } = jsonMailer(config.smtp.from);
  const link = 'https://cloud.awwal.test/auth/email/verify?token=abc';

  await mailer.sendMagicLink({ email: 'owner@example.com', link });

  assert.equal(sent.length, 1);
  assert.deepEqual(sent[0].to, [{ address: 'owner@example.com', name: '' }]);
  assert.match(sent[0].from.address, /^[^\s@]+@[^\s@]+$/);
  assert.ok(sent[0].text.includes(link));
});

test('a malformed sender fails instead of sending without a return path', async () => {
  const { sent, mailer } = jsonMailer('login@example.com Awwal');

  await assert.rejects(
    mailer.sendMagicLink({ email: 'owner@example.com', link: 'https://cloud.awwal.test/x' }),
    { code: 'EENVELOPE' }
  );
  assert.equal(sent.length, 0);
});
