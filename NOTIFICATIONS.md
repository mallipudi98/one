# Email receipts and SMS OTP

The checkout now supports:
- A required customer email address. After Razorpay reports a captured payment and the server verifies its signature and payment details, the app sends an email receipt.
- Optional mobile-number verification using a six-digit SMS OTP. If a customer enters a phone number during checkout, that number must be verified before the server creates the Razorpay order.

## Configure email (SMTP)

Set these environment variables in the Tomcat runtime:

- `SMTP_HOST` — SMTP server hostname
- `SMTP_PORT` — SMTP port (defaults to `587`)
- `SMTP_USERNAME` — SMTP account username
- `SMTP_PASSWORD` — SMTP account password or provider app password
- `SMTP_FROM` — verified sender email address

The service uses SMTP authentication and STARTTLS. Keep credentials out of source control. Receipt delivery is best-effort: a mail-provider outage does not undo a verified payment; the server logs the delivery failure.

## Configure SMS OTP (Twilio)

Set these environment variables in the Tomcat runtime:

- `TWILIO_ACCOUNT_SID` — Twilio Account SID
- `TWILIO_AUTH_TOKEN` — Twilio Auth Token
- `TWILIO_PHONE_NUMBER` — Twilio number enabled for SMS, in E.164 format

Restart Tomcat after configuring the environment. The SMS sender uses Twilio's HTTPS Messages API.

## OTP API

Both endpoints accept JSON and use the same HTTP session cookie.

### Send a code

`POST /api/otp/send`

```json
{"phone":"+919876543210"}
```

Phone numbers must use E.164 format. The code expires after five minutes; resend is limited to once per minute and five sends per session per hour.

### Verify a code

`POST /api/otp/verify`

```json
{"phone":"+919876543210","code":"123456"}
```

A successful verification stores the verified phone number in the current session. The checkout order endpoint checks that session value before accepting a supplied phone number. OTP verification allows at most five attempts per code.

## Security and deployment notes

- Use HTTPS in every deployed environment so email addresses, phone numbers, and OTPs are not exposed in transit.
- Configure provider credentials as server environment variables; do not put them in JSP or JavaScript.
- OTP verification is session-bound and is not a full customer-account or identity-management system.
- Email receipts are sent only for payments that the server verifies as `captured`; `authorized` payments are not treated as completed purchases.
