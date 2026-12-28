# Play Billing recovery

## External configuration

The Play Console contract is one consumable `developer_support` product
with several active Buy options. Use Play's eligible offers, formatted
prices and description. The `highlighted` tag controls emphasis. Check
regional availability and option activation before diagnosing missing
prices in the app.

For end-to-end testing the Play debug package has a different ID. Use
the matching internal-track build. Track membership alone doesn't make
charges simulated. Confirm the purchasing account is a licence tester
and the sheet shows a test payment method. See
[Billing testing](https://developer.android.com/google/play/billing/test).
The [preview tool](../distribution.md) only tests presentation.

## Payment can outlive the dialog

A contribution buys no entitlement. Consume completed purchases so users
can support again. Pending payments block further checkout and must remain
unconsumed. Show thanks only after successful consumption. A failed consume
can follow a real charge, so avoid telling users the payment failed.
Cancellation is silent. From release notes, Back from options returns to
the announcement while Close after success dismisses the whole flow.

Play owns purchase state. Persist only a recovery generation before launch.
Opening support reconciles outstanding purchases. Foreground recovery runs
when marked, including after process death or delayed approval. Keep the
marker through pending states and query or consume failures. Clear only
the generation checked by a successful clean query. A late response could
otherwise erase a newer checkout.

## Regression cases

See `SupportBillingCoordinatorTest` and the Play ViewModel tests.

- Closing a dialog cancels presentation, while process-scoped settlement
  continues. A late result must never open thanks in a new session.
- Serialise launches through the terminal callback. Handle immediate and
  asynchronous `ITEM_ALREADY_OWNED` alike, including recovery into pending.
- Coalesce overlapping consumption by token and complete all waiters.
  Test delayed approval and decline across restart and offline recovery.
- Stale connections and product queries mustn't invalidate newer connections
  or SDK offer tokens. Exercise rapid dismiss/reopen and repeated taps.
