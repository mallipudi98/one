# Razorpay payment gateway

This application now includes Razorpay Standard Checkout for the JSP storefront.

## Configure test credentials

Set the following environment variables in the Tomcat runtime; never commit secrets:
- `RAZORPAY_KEY_ID` — Razorpay test key ID
- `RAZORPAY_KEY_SECRET` — matching test key secret

Restart Tomcat after setting them. Without these values the payment endpoints return a clear configuration error.

## Checkout flow

1. The browser sends product IDs and quantities, never a payment amount.
2. The Java server calculates the INR amount from its own product price catalogue and creates a Razorpay order.
3. Razorpay Checkout handles supported payment methods.
4. The server verifies the checkout signature, fetches the payment from Razorpay, and validates the order ID, amount, currency and status.

Keep the server-side price list in `CreatePaymentOrderServlet.java` synchronized with the storefront catalog in `index.jsp`.

## Test mode

1. Create test API keys in the Razorpay Dashboard.
2. Configure both environment variables on Tomcat.
3. Build and deploy the WAR, add products to the shopping bag, and choose **Continue to secure payment**.
4. Use Razorpay's published test payment details and confirm the transaction in the test Dashboard.

Do not use live credentials until the business account and production deployment are ready.

See [NOTIFICATIONS.md](NOTIFICATIONS.md) for SMTP receipt and Twilio SMS OTP configuration.\n\n## Production follow-up

This is a starter integration: it does not yet persist orders in a database, implement fulfilment/refunds, or reconcile signed webhooks. Payment orders are temporarily associated with the HTTP session. A payment with `authorized` status is not captured; capture it before fulfilling goods. Production should persist order/payment state and reconcile through signed webhooks. Enforce HTTPS.
