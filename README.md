# GeeAgentFactChecker

[ProjectGee.com](https://projectgee.com/) · [How Gee works](https://projectgee.com/rights/how-it-works) · [Technical documentation](https://github.com/Project-Gee-MH-Advocacy/GeeTechnicalDocumentation#readme) · [Fact Checker decisions](https://github.com/Project-Gee-MH-Advocacy/GeeTechnicalDocumentation/blob/main/README.md#reproduce-a-fact-checker-decision)

Check each factual claim against the original passages in a reviewed catalogue. This Java 21 library
returns a verdict and supporting passage IDs to [GeeAgentOrchestrator](https://github.com/Project-Gee-MH-Advocacy/GeeAgentOrchestrator).
An unsupported claim withholds the whole draft, even when the supplied audit approves it.

**Table of contents**

1. [Run the tests](#1-run-the-tests)
2. [Follow a claim](#2-follow-a-claim)
3. [Integrate the library](#3-integrate-the-library)
4. [Investigate a withheld answer](#4-investigate-a-withheld-answer)

> **Local verification** · Run `bash scripts/test.sh` with JDK 21.
>
> GitHub Actions is paused. This repository has no workflow files. Record the revision, commands and local results in your review.
> Keep Actions disabled until the owner explicitly resumes it.

**Evidence coverage and confidence.** This library calculates evidence coverage across factual claims.
The [website’s confidence meter](https://github.com/Project-Gee-MH-Advocacy/GeeTechnicalDocumentation/blob/main/README.md#what-confidence-means)
uses a separate grading rule after a second call to the same Bedrock model.

```mermaid
flowchart TD
    accTitle: A valid audit can still fail the evidence check
    accDescr: The verifier checks the edition and draft, then tests each factual row against the exact passage. A failed row blocks the whole answer.
    A["Reviewed passages"] --> B{"Same edition and unique IDs?"}
    B -->|Yes| C{"Safe draft and complete audit?"}
    D["Draft and audit rows"] --> C
    C -->|Yes| E["Resolve each cited passage"]
    E --> F{"Wording, numbers and conditions match?"}
    F -->|Yes| G{"All citations covered and no conflict?"}
    G -->|Yes| H["VERIFIED with passage IDs"]
    B -->|No| R["Withhold entire draft"]
    C -->|No| R
    F -->|No| R
    G -->|No| R
    H --> caller["Caller"]
    R --> caller
```

The caller supplies a trusted source snapshot and an independent audit of the same draft.
An audit can veto a claim. A favourable audit still requires a current passage, a valid citation and
an exact match to the passage or to wording approved by the catalogue owner.

## 1. Run the tests

Use Bash and Java Development Kit (JDK) 21. From the repository root run

```bash
bash scripts/test.sh
```

The [test wrapper](scripts/test.sh) compiles the library and its synthetic fixtures with
`javac --source 21 --target 21 -Xlint:all -Werror`. It runs assertions and removes the temporary classes on exit.
A successful run prints `GeeAgentFactChecker checks passed.` No network, account or model is required.

## 2. Follow a claim

Can a reader walk in at 10:00? The fictional May schedule says **“The room opens at 10:00 by appointment only.”**
Dropping the last three words changes what the reader can do. The verifier checks both the number
and any condition the catalogue marks as required.

The example uses one passage, one draft sentence and one audit row. Read the verdict before showing the draft.

```java
import com.projectgee.factchecker.FactChecker;
import com.projectgee.factchecker.FactChecker.Audit;
import com.projectgee.factchecker.FactChecker.Claim;
import com.projectgee.factchecker.FactChecker.Draft;
import com.projectgee.factchecker.FactChecker.Passage;
import java.util.List;

class Example {
    public static void main(String[] args) {
        check();
    }

    static boolean check() {
        String text = "The room opens at 10:00 by appointment only.";
        Passage passage = new Passage("hours:1", "may-2030", text);
        Draft draft = new Draft(List.of(text), "Could you explain my options?", List.of("hours"));
        Audit audit = new Audit(List.of(new Claim(1, "S", "hours:1")), true, true, "X");
        var verdict = FactChecker.verify("may-2030", List.of(passage), draft, audit);
        System.out.println(verdict.status());
        return verdict.accepted();
    }
}
```

To run it, save the block as `Example.java` in a new temporary directory. From the repository root,
set `EXAMPLE` to its absolute path and use JDK 21.

~~~bash
: "${EXAMPLE:?Set EXAMPLE to the directory containing Example.java}"
sources=src/com/projectgee/factchecker
if [ ! -d "$sources" ]; then sources=src/main/java/com/projectgee/factchecker; fi
javac --release 21 -d "$EXAMPLE" "$sources"/*.java "$EXAMPLE/Example.java"
java -cp "$EXAMPLE" Example
~~~

Expect `VERIFIED`. Remove the temporary directory when you finish both runs.

`check()` returns `true`. In the `Draft` constructor only, replace `List.of(text)` with
`List.of(text.replace("10:00", "11:00"))`. Keep the trusted passage unchanged. Now `check()` returns
`false` and the verdict’s `status()` is `NUMBER_MISMATCH`.
The [executable examples](src/test/java/com/projectgee/factchecker/FactCheckerTest.java) also cover these decisions.

Recompile and rerun to see the changed verdict. The condition test below uses a richer passage
that marks “by appointment only” as required.

- **Change to the fixture** — A trusted paraphrase preserves the hour and appointment restriction
  - **Expected decision** — `VERIFIED`
- **Change to the fixture** — A paraphrase drops a required appointment condition
  - **Expected decision** — `MISSING_QUALIFICATION`
- **Change to the fixture** — The April edition arrives for a May request
  - **Expected decision** — `STALE_EDITION`
- **Change to the fixture** — A reviewed bulletin conflicts with the Saturday schedule
  - **Expected decision** — `CONFLICT` in either source order
- **Change to the fixture** — A second sentence has no audit row
  - **Expected decision** — `INCOMPLETE`
- **Change to the fixture** — A citation appears twice or has no supporting row
  - **Expected decision** — `INVALID_CITATION`
- **Change to the fixture** — The checking thread has been interrupted
  - **Expected decision** — `INTERRUPTED` and the interrupt flag remains set

## 3. Integrate the library

Compile the Java sources under `src/main/java` at a reviewed Git revision. Keep the revision with the
consumer build until a versioned library is published. The only runtime dependency is the Java standard library.
Call [FactChecker.verify](src/main/java/com/projectgee/factchecker/FactChecker.java) once per draft.

**Private DEV integration.** `GeeAgentBusinessLogicImpl` sends only passages from cited sources
to the reviewer. The `GeeRpcFormat` v1 contract checks the shape of the returned audit.
The Fact Checker receives the full set of retrieved originals to check the claims. Finally, the orchestrator
verifies the proof references and checks its deadline. These adapters live in the private backend.
The example above exercises the same public verifier in isolation.

### 3.1 Trusted evidence

The standalone verifier accepts at most 256 passages. When the orchestrator calls it, the tighter
limit applies to retrieval of up to 128 passages from at most seven sources.

The caller resolves the jurisdiction, publisher, effective date and source edition before retrieval.
Use a single immutable catalogue edition for a request. Preserve the original passages, source metadata and
date of review in the authoritative catalogue. Supply passage IDs such as `hours:1` with a one-based ordinal.
The caller must supply the complete set of relevant conflicts. A conflict declared on either side blocks that passage.

The three-argument `Passage` permits only the original text. The six-argument overload also accepts lists of
approved paraphrases, required phrases and conflicting passage IDs, in that order. These fields come exclusively
from the trusted catalogue. Never derive them from generated wording. A missing qualifier or changed number
can still block a previously approved paraphrase.

### 3.2 Untrusted draft and audit

Validate transport fields and reject extra keys before constructing records. Bind the audit to the same request,
source snapshot and exact draft. Split once into ordered segments and preserve that order for rendering.
See the [generation and audit contracts](https://github.com/Project-Gee-MH-Advocacy/GeeTechnicalDocumentation/blob/main/documentation/ENGINEERING.md#generation-and-audit-contracts)
or, with private access, the [v2 prompt contract](https://github.com/Project-Gee-MH-Advocacy/GeeLargeLanguageModelPrompts/blob/main/evaluations/ask-gee.md).
The earlier three-boolean audit cannot supply claim evidence.

- `Draft` carries up to 12 segments, 580 combined Java string units including spaces, a question of up to 195
  units and one to three distinct source keys. Each cited source must support at least one claim.
- `Audit` carries one to 12 rows, relevance, safety and a separate suggestion verdict. The suggestion must be
  an open question with verdict `X`. The model must inspect the meaning of that question.
- `Claim` carries a one-based segment number, verdict and passage ID. `S` requires a matching passage.
  Use `-` for contradiction (`C`), insufficient support (`U`), lost qualification (`L`), wrong number (`D`)
  or a neutral request (`X`). A request alone cannot establish a factual answer.
- The caller bounds incoming data before decoding. The library accepts up to 256 distinct passages,
  up to 720 Java string units each, and requires at least four words for support.

[EvidenceRules](src/main/java/com/projectgee/factchecker/EvidenceRules.java) validates the input and wording.
[AuditReview](src/main/java/com/projectgee/factchecker/AuditReview.java) resolves the references and checks coverage.
The library cannot discover unreported contradictions, authenticate a catalogue or judge clinical or legal merit.

### 3.3 Use the decision

Check `accepted()` before using any draft. Then confirm that the request remains active and within its deadline.
Discard late results after cancellation. The library observes thread interruption and leaves expiry, retries,
client disconnection and attempt metrics to the orchestrator.

The result includes a status, distinct supporting passage IDs in lexical order, and counts of supported and total
factual audit rows. Neutral requests do not enter the denominator. One supported row out of two gives
50% evidence coverage and the **entire draft stays withheld**. Coverage measures the supplied audit rows only.
It gives no probability that an answer is true. A zero denominator indicates unavailable coverage.

**Try a wrong passage within the right source.** In the [binding and recovery test](src/test/java/com/projectgee/factchecker/FactCheckerTest.java),
the audit approves a map claim against paper tickets in `guide:1`. The cited source is correct and the passage is wrong.
Keep the schedule row fixed and change only the map reference.

- **Map claim refers to** — `guide:1` · ticket policy
  - **Supported rows** — 1 of 2
  - **Caller action** — Withhold both claims
- **Map claim refers to** — `guide:2` · location of maps
  - **Supported rows** — 2 of 2
  - **Caller action** — Check the deadline and active request before display

Changing the row order leaves both decisions unchanged. A check that compares only the source
key would miss this error. Preserve the passage ordinal when converting an audit into Java records.

## 4. Investigate a withheld answer

Check the status first. Reproduce the case with synthetic evidence. Compare the requested edition with the
catalogue, then match each segment to its audit row and passage ID. Resolve disagreements with the source owner.
Review any changed wording or passage again and add a regression case before rerunning the test wrapper.

The library works in memory and performs no logging, telemetry or persistence. Never log raw inputs, passage
references or draft content. Pass only approved aggregate outcomes to telemetry. Report defects through repository
issues with fictional examples. If a change rejects a known-good case, restore the last reviewed library and
compatible prompt revision together, then rerun the affected fixtures and the consumer integration suite.

[Engineering standards](https://github.com/Project-Gee-MH-Advocacy/GeeTechnicalDocumentation/blob/main/documentation/standards/engineering.md)
· [Review and release](https://github.com/Project-Gee-MH-Advocacy/GeeTechnicalDocumentation/blob/main/documentation/standards/review-and-release.md)
