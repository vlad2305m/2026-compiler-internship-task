# Known Bugs Samples

These samples are intentionally kept out of the active test suite because they describe known, currently unfixable limitations for this project.

## Current known bugs

- `zero_arg_call.mini`
  - Valid Kotlin allows zero-argument function calls, but MiniKotlin grammar disallows empty `argumentList`.

- `string_escaped_quote.mini`
  - Valid Kotlin allows escaped quotes (`\"`) in string literals, but MiniKotlin string tokenization does not support this form.

- `while_many_iterations.mini`
  - CPS lowering for `while` is recursively self-calling and does not return between iterations, causing stack overflow on large loop counts.
