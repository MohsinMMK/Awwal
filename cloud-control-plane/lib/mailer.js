import nodemailer from 'nodemailer';

export const createMailer = ({ smtp, transport = null }) => {
  const configured = Boolean(smtp?.host && smtp?.user && smtp?.password);
  const mailTransport = transport || (configured ? nodemailer.createTransport({
    host: smtp.host,
    port: smtp.port,
    secure: smtp.secure,
    auth: { user: smtp.user, pass: smtp.password }
  }) : null);

  return {
    configured: Boolean(mailTransport),
    async sendMagicLink({ email, link }) {
      if (!mailTransport) throw new Error('Email delivery is not configured.');
      await mailTransport.sendMail({
        from: smtp.from,
        to: email,
        subject: 'Sign in to Awwal',
        text: `Open this single-use link within 10 minutes to sign in to Awwal:\n\n${link}\n\nIf you did not request it, ignore this email.`,
        html: `<p>Open this single-use link within 10 minutes to sign in to Awwal:</p><p><a href="${link}">Sign in to Awwal</a></p><p>If you did not request it, ignore this email.</p>`
      });
    }
  };
};
