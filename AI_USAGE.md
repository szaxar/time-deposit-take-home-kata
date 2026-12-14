# AI usage

## Agent setup

**A single agent: Claude Code** (Anthropic's coding agent), run from the terminal alongside IntelliJ IDEA, with its
IDE integration so that code selected in the editor is shared with the agent. No other agents were used: no
sub-agents, no parallel agents, no review bots.

What the agent did:

- **Reading and changing the code:** read the repository, edited files and ran shell commands, chiefly the Maven build
  and tests, after every change.
- **Proposing designs before writing them:** each larger step (reactive stack, paged and asynchronous balance update,
  paged retrieval) started as a written explanation of the options and trade-offs, and the decisions were mine,
  for example R2DBC entities rather than JPA, or the first page as the default of `GET /time-deposits`.
- **Checking that tests can fail:** for important tests, the agent temporarily broke the production code (switched
  the rounding mode to `HALF_EVEN`, made the worker process one page at a time) to confirm the tests catch it, then
  restored the code.
- **Throwaway checks:** without Docker on the machine, the agent started the application against a fake database
  connection to inspect the SQL that Spring Data generates and to confirm that the background worker polls; these
  temporary tests were deleted afterwards.

How the harness was configured:

- **Persistent working rules** (Claude Code's memory) set the order of work and the quality bar for the whole
  exercise: requirements, then code analysis, then tests before refactoring; characterization tests with literal
  expected values; no abstraction without a clear benefit; scalability considered first in every design decision;
  open questions asked rather than assumed.
- **A plan-review hook:** when asked for a plan, the agent wrote it to a file shown in a sidebar for my comments, and
  changed nothing until told to start.
- **Permission checks** on the agent's commands: one blocked `mvn clean`, which would have deleted the only remaining
  copy of the seed data at that moment.



## Models

- **Claude Opus 5.5** (`claude-opus-5-5`) for all of the work.

## Cost

- **Subscription / API spend:** _to be filled in_
- **Tokens:** about **33.7 million** over 4 Claude Code sessions on 13–14 December 2026, all Claude Opus 5.5,
  counted from Claude Code's local session logs:

  | Token type   | Tokens     |
  |--------------|------------|
  | Output       | 324,131    |
  | Cache write  | 566,688    |
  | Cache read   | 32,840,197 |
  | Input        | 432        |

  Cache reads are 97% of the total: on every response the model re-reads the conversation so far, served from
  Claude Code's prompt cache, which is billed at a fraction of normal input. Most of the cost is therefore in output
  and cache writes. The last session was still running when this was counted, so the figures are approximate.
