# NOTES

## Bugs I Found and How I Fixed Them

### Financial Calculation Bugs

- **`QuoteHandler.kt:26` - Fee rate stored as a `Double`**: Floating point can't represent `0.015` exactly. Switched to `BigDecimal("0.015")`.
- **`QuoteHandler.kt:37` - Fee calculations**: The fee was converting to `Double`, multiplying, then wrapping back into a `BigDecimal`. Since all values are `BigDecimal` use `.multiply()`.
- **`QuoteHandler.kt:40` - Receive amount calculations with no scale or rounding mode**: `divide()` had no scale or rounding mode set which crashes with a `ArithmeticException`. Added the highest precision for now and rounded down to not give out more currency than expected.

## Logic Bugs

- **`QuoteHandler.kt:40-` - `createQuote` was not using `side`**: BUY / SELL made no difference to the calculations, found via flipping working quote test. calculate fee based on side/direction and set scale and rounding appropriately. 4 for Fiat 18 for crypto.

## My Approach to the Refund Endpoint

Uncommented the line in the `PaymentRouter.kt` and created the associated `refundPayment` function in the `PaymentHandler.kt`.
Implemented via a TDD approach first creating the `404` payment not found test, followed by `409` and `200` tests for invalid and valid refunds.
As a result I had to add additional states to the `PaymentStatus` enum.

## My Approach to the Payment Status Endpoint

Uncommented the line in the `PaymentRouter.kt` and created the associated `getPaymentStatus` function in the `PaymentHandler.kt`.
Implemented via a TDD approach first creating the `404` payment not found test.
During the implementation of `statusChangeHistory` I had to make some changes due to an instruction to simulate async behaviour.
Implemented the happy path tests for the refund and history state.

## My Test Strategy and What I Covered

I typically used a TDD style testing approach where I would implement a failing test first and then implement the code to make that test pass.
Tests in this assessment were done in an integration style where they all are calling the API layer.
The Valr market rates were mocked as suggested and to have more repeatability and reproducibility.
I mostly tested the happy path with some common errors testing.

## Improvements I Made and Why

**Validation order in `createPayment`**

Moved input validation before the quote lookup because a missing field should be a 400, not a 404.

## What I Would Do Differently With More Time

- Add a TTL (Time-to-Live) for quotes so users cannot have indefinite quotes
- Persist quotes and payments to a real store rather than in-memory.
- Add null guards on request body fields in `PaymentHandler` so missing fields return 400 instead of 500.
- Extract repeated testing code into helper functions or into the `@BeforeEach` function.
- Look up the actual decimal places per currency from the Valr public API `/v1/public/currencies` endpoint rather than hardcoding `18`.
- Add a cancellation flow for `PENDING` and `PROCESSING` payments separate from refund.
