# OneChatBox

One chat box. One wallet. Every model.

OneChatBox is a pay-per-use AI model router for ordinary users. You type into one chat box, pick
text, image or video and a size (Saver, Balanced or Best), and the application picks the model,
tells you the price when the price matters, charges a prepaid wallet for exactly what was used,
and moves on to another provider when one fails.

![The chat page asking before an expensive video](docs/img/screenshot.png)

The screenshot shows simulated mode: no API key, no real model, nothing spent. With an
[OpenRouter](https://openrouter.ai) key in the environment the same page talks to real models.

## Contents

- [Where the idea came from](#where-the-idea-came-from)
- [Run it](#run-it)
- [Architecture](#architecture)
- [What happens to one request](#what-happens-to-one-request)
- [The types that carry the design](#the-types-that-carry-the-design)
- [Class diagram](#class-diagram)
- [HTTP interface](#http-interface)
- [Project layout](#project-layout)
- [Tests](#tests)
- [Limits of this version](#limits-of-this-version)

## Where the idea came from

There are two ways to pay for AI models today, and each gets one half right.

**Subscriptions** have the right interface, a chat box, and the wrong billing. You pay in the
months you don't use them, you hit the limits in the weeks you need them most, and text, images
and video are three separate subscriptions.

**Pay-per-use APIs** have the right billing, you pay for what you use, and the wrong interface.
They are made for developers: API keys, model ids, prices per million tokens.

The right billing and the right interface are not in the same product. OneChatBox puts
pay-per-use behind one simple chat box. That idea brings four problems of its own, and each one
became a feature:

| Problem | Feature |
|---|---|
| Users don't know model ids. | **Tiers.** Pick a size instead: Saver, Balanced or Best. The application picks the model. |
| The cost is not known in advance. | **Budget control.** The user sets a confirmation line and a spending limit for a time window. |
| A quote for every message is noise. | **A quote only when it matters.** Text just sends. An image or a video above the confirmation line asks first. |
| Any provider can fail. | **Failover.** The next provider that offers the model takes over, and the user is charged once. |

## Run it

You need JDK 25 and Maven.

```bash
cd backend
cp -R ../frontend/web .      # the server serves the page from ./web
mvn -q compile exec:java -Dexec.mainClass=modelrouter.ServerMain
```

Then open <http://localhost:8080/>. Stop the server with Ctrl+C.

Without a key the server runs in **simulated mode**: text is echoed back, pictures and videos are
placeholders, and the wallet, the quotes and the limits all work. The first time, the balance is
$0.00, so top up on the page first. The wallet is bookkeeping inside the application; a top-up
moves no real money.

The balance, the ledger and the spending rules are kept in one SQLite file,
`backend/data/modelrouter.db`, which the server creates on its first start. Stop the server, start
it again, and they are still there. To start from nothing, stop the server and delete that file.

To use real models, set an OpenRouter key in the same terminal before starting:

```bash
export OPENROUTER_API_KEY=...   # your own key; it is read from the environment only
```

| Environment variable | Meaning | Default |
|---|---|---|
| `OPENROUTER_API_KEY` | Switches from simulated to real models. | not set |
| `OPENROUTER_BASE_URL` | Where the OpenRouter API is. The tests point it at a local fake. | OpenRouter's public address |
| `PORT` | The port the server listens on. | `8080` |

With a real key every generation spends credit on your OpenRouter account, whatever the wallet in
the application says. The server listens on the loopback address only and has no login. Do not
expose it to a network as it is; see [Limits of this version](#limits-of-this-version).

There is also a console demo that needs neither a key nor a browser. It sends five requests
through the kernel and prints the ledger:

```bash
mvn -q compile exec:java
```

## Architecture

![Architecture: the page, the HTTP layer, the kernel, the real providers and the database](docs/img/architecture.png)

The centre is a **kernel** of plain Java with no network and no framework: 35 types in five
packages, behind one facade. Everything else stands around it and reaches it through that one
class, `GenerationService`.

| Package | What it does |
|---|---|
| `modelrouter` | `GenerationService`, the single entry (Facade). `ServerMain` starts the server, `Main` is the console demo. |
| `routing` | The steps a request goes through, one class each (Chain of Responsibility). |
| `catalog` | Which models exist, who offers them, what they cost (Strategy for the pricing rules). |
| `wallet` | Holds the money, then charges or releases it. Keeps the ledger and each user's spending rules behind two interfaces (Repository). |
| `provider` | The interface every provider implements, and the memory of which ones are failing (Circuit Breaker). |
| `core` | The words every package shares: request, result, money, the listener (Builder, Callback). |
| `provider.openrouter` | Three adapters from `ModelProvider` to OpenRouter's HTTP interface, and the HTTP client they share. |
| `storage` | Keeps the ledger and the spending rules in a SQLite database. Its two stores implement the interfaces of `wallet`. |
| `media` | Keeps generated pictures and videos as files and hands out their addresses. |
| `web` | The HTTP service. It translates between JSON and the kernel and decides nothing. |

Inside the kernel the dependencies go one way: `routing` uses `catalog`, `wallet` and `provider`;
each of those uses only `core`; `core` uses nothing. The kernel knows nothing about HTTP, JSON,
OpenRouter, files or databases: every import in it is either the JDK or the kernel itself.

Two things have been attached from outside so far. Replacing the simulated provider with real
ones added classes and did not change a line of the kernel. Moving the ledger and the spending
rules into a database added the `storage` package the same way, and this time the kernel did
change, in three places: a new interface `PolicyStore` with its implementation in memory, so
that the rules have a store of their own like the ledger has; `Accounts`, which now asks that
store; and the order of two lines in `Wallet.topUp` and `Wallet.settle`, so that an entry is
saved before the balance changes. No kernel class names the database.

## What happens to one request

![The two chains and where a request can stop](docs/img/chain.png)

A request travels along a chain of handlers. Each handler makes one decision: answer now, which
stops the chain, or pass the request on.

1. **Pick the model.** The catalog finds the model for this kind of content and this tier.
2. **Estimate.** The model's pricing rule says the most this request can cost.
3. **Confirm** (image and video only). Above the user's confirmation line the request comes back
   as `NEEDS_CONFIRMATION` with the price, and nothing has been sent or charged.
4. **Spending limit.** A request that would pass the limit of the current time window is rejected.
5. **Hold and charge.** The estimate is put on hold in the wallet. When the result comes back,
   the actual cost is charged and the rest is released. A failed request is released in full.
6. **Call a provider.** The providers that offer the model are tried in order. One whose circuit
   breaker is open is skipped; a failure counts against the provider and the next one is tried.

Every request ends in one of four ways: `COMPLETED`, `NEEDS_CONFIRMATION`, `REJECTED` or `FAILED`.
Only a completed request is charged.

The facade builds one chain for each kind of content. The text chain leaves the confirmation step
out, and that is the whole difference:

```java
// GenerationService.java
private RoutingHandler buildChain(Modality modality) {
    RoutingHandler first = new ModelSelectionHandler(catalog);
    RoutingHandler last = first.linkTo(new EstimateHandler());
    if (modality != Modality.TEXT) {
        last = last.linkTo(new ConfirmationHandler(accounts));
    }
    last.linkTo(new SpendingLimitHandler(accounts)).linkTo(new BillingHandler(accounts)).linkTo(new ProviderHandler(providers));
    return first;
}
```

A handler is small. This is the whole decision of the confirmation step:

```java
// routing/ConfirmationHandler.java
@Override
public GenerationResult handle(RoutingContext context) {
    BudgetPolicy policy = accounts.policyOf(context.request().userId());
    boolean expensive = context.estimate().isMoreThan(policy.confirmAbove());
    if (expensive && !context.request().confirmed()) {
        return GenerationResult.needsConfirmation(context.model().id(), context.estimate());
    }
    return passOn(context);
}
```

## The types that carry the design

### Interfaces and the base class

These six are the places where the design bends. Everything new is meant to arrive as one more
implementation of one of them.

| Type | Kind | What it promises | Implemented by |
|---|---|---|---|
| `routing.RoutingHandler` | abstract class | One step of a request. `handle(context)` either returns a result or calls `passOn(context)`. `linkTo(next)` returns the next handler, so a chain is linked in one line. | `ModelSelectionHandler`, `EstimateHandler`, `ConfirmationHandler`, `SpendingLimitHandler`, `BillingHandler`, `ProviderHandler` |
| `provider.ModelProvider` | interface | Everything the application knows about a company that runs models: `id()` and `generate(upstreamModel, request, listener)`. It returns the output with the usage, or throws a `ProviderException` that says whether another provider may be tried. | `SimulatedProvider`, `OpenRouterTextProvider`, `OpenRouterImageProvider`, `OpenRouterVideoProvider` |
| `catalog.PricingRule` | interface | What a request costs: `estimate(request)` before the call, the upper bound that is put on hold, and `actual(usage)` after it. | `PerTokenPricing` (text), `PerImagePricing`, `PerSecondPricing` (video) |
| `wallet.Ledger` | interface | Where ledger entries are kept: `save(entry)` and `entriesOf(userId)`. The wallet does not know how they are stored. | `InMemoryLedger`, `storage.DatabaseLedger` |
| `wallet.PolicyStore` | interface | Where each user's spending rules are kept: `save(userId, policy)` and `policyOf(userId)`, which is empty for a user who never changed them. | `InMemoryPolicyStore`, `storage.DatabasePolicyStore` |
| `core.GenerationListener` | interface | The way a running request hands over partial output: `onChunk(text)` and `onProgress(message)`. The kernel never knows who is listening. | the tests, the console demo, `WebServer.EventStream` |

`RoutingHandler` is the base class of the main pattern, and it has three small methods:

```java
// routing/RoutingHandler.java (comments left out)
public abstract class RoutingHandler {

    private RoutingHandler next;

    public final RoutingHandler linkTo(RoutingHandler nextHandler) {
        if (nextHandler == null) {
            throw new IllegalArgumentException("the next handler is required");
        }
        this.next = nextHandler;
        return nextHandler;
    }

    public abstract GenerationResult handle(RoutingContext context);

    protected final GenerationResult passOn(RoutingContext context) {
        if (next == null) {
            throw new IllegalStateException("the chain ended before any handler gave a result");
        }
        return next.handle(context);
    }
}
```

### The classes around them

| Type | Role |
|---|---|
| `GenerationService` | The single entry to the kernel (Facade): `generate`, `quote`, `topUp`, `balanceOf`, `ledgerOf`, `budgetPolicyOf`, `updateBudgetPolicy`, `models`. It also assembles the chains. A user interface talks to this class and to nothing else. |
| `core.GenerationRequest` and its `Builder` | What the user asks for. The builder collects the optional values and checks them all in `build()`, so a request that exists is always valid. |
| `core.GenerationResult` | How a request ended (`Status`), why (`Reason`), and what came out of it: model, provider, output, usage, cost. |
| `core.Money` | An exact amount, counted in millionths of a US dollar. No floating point anywhere near money. |
| `routing.RoutingContext` | What the handlers of one chain share while one request travels through them: the request, the listener, the chosen model, the estimate. |
| `catalog.ModelCatalog`, `catalog.ModelSpec` | The catalog and one line of it: a model, its tier, its pricing rule, and the offers, meaning the providers that can run it and the name each provider uses for it. |
| `wallet.Accounts`, `wallet.Wallet`, `wallet.BudgetPolicy` | One wallet and one policy for each user. The wallet has three moves: `hold`, then `settle` or `release`. Its balance is not a column in the database: a new wallet adds up the user's ledger entries and keeps the sum in memory, so the ledger is the only record of the money. The policy holds the confirmation line and the spending limit with its time window. |
| `provider.ProviderRegistry`, `provider.CircuitBreaker` | The providers that are switched on, each with a breaker of its own. After three failures in a row a provider is left alone for 30 seconds, then gets one trial call. |
| `provider.openrouter.OpenRouterClient` | Sends the HTTP requests, holds the API key, and turns every failure into a `ProviderException`. It is not a provider: it is the tool the three OpenRouter providers share. |
| `storage.Database`, `storage.StorageException` | The database file and the only place that opens connections to it; all SQL stays inside `storage`. A failed read or write becomes a `StorageException`, an unchecked exception that travels up to `WebServer`, which logs it and answers with status 500. |
| `media.MediaStore` | Saves a generated file and returns the address the page can load it from. |
| `web.WebServer`, `web.StaticFiles` | The HTTP service on the JDK's built-in `HttpServer`, and the handler that serves the page and the media files. |

## Class diagram

![UML class diagram](backend/uml/UML.png)

The same diagram as a PDF: [backend/uml/UML.pdf](backend/uml/UML.pdf).

## HTTP interface

The page is static and talks to five addresses on the same origin. Bodies are JSON.

| Request | Answer |
|---|---|
| `GET /api/state` | Everything the page shows: balance, policy, the models with their prices, the ledger, and whether real models are on. |
| `POST /api/topup` `{amount}` | The new state. |
| `POST /api/policy` `{confirmAbove, spendingLimit, windowHours}` | The new state. |
| `POST /api/quote` (a request) | `{available, quote, needsConfirmation}`. Nothing is generated. |
| `POST /api/generate` (a request) | A stream of Server-Sent Events: `chunk` for each piece of text, `progress` for long jobs, and exactly one final `result`. |

A request is `{modality, tier, prompt, history, imageCount, durationSeconds, confirmed}`.
Generated pictures and videos are served under `/media/`, with range requests so a video can be
scrubbed.

A request the page got wrong is answered with a status in the 400s and a message. A failure on
the server's side, for example a database file that cannot be written, is answered with status
500; the details go to the log and not to the page.

## Project layout

```
backend/
  pom.xml
  config/                       Checkstyle rules
  uml/                          the class diagram
  src/main/java/modelrouter/    the ten packages described above
  src/test/java/modelrouter/    the tests, same package layout
  data/                         created when the server runs, not in git:
                                modelrouter.db (the database) and media/
frontend/
  web/                          the chat page: index.html, style.css, app.js, icons.js
  tools/                        the scripts that drew the icons
docs/img/                       the pictures of this README
```

The backend uses three libraries: Log4j for logging, Gson for JSON and the SQLite JDBC driver
(`org.xerial:sqlite-jdbc`), which carries SQLite itself, so nothing has to be installed. JUnit 4
is used for the tests. The page uses none.

## Tests

```bash
cd backend
mvn clean test
```

98 tests. They need no key and no network: the kernel is tested with the simulated provider and
the stores in memory, the OpenRouter providers are tested against a small fake OpenRouter that
the tests start on a local port, and the database stores are tested on a file in a temporary
folder, including a restart: a second ledger opened on the same file has to give back the same
balance. No test calls the real service or touches `backend/data/`.

## Limits of this version

This is a working prototype for one person on one machine.

- **One user, no login.** Whoever can reach the server is the single built-in user. That is why
  it listens on the loopback address only.
- **One server process.** The database is a single file, and each wallet keeps its balance in
  the memory of the process that reads it. Two servers on the same file would not see each
  other's charges.
- **A hold does not survive a stop.** The amount held for a running request is kept in memory. If
  the server stops in the middle of a request, the hold is gone and nothing is charged, although
  the provider may have done the work.
- **A charge that cannot be saved is not taken.** If the ledger cannot be written when a request
  finishes, the request ends as failed and the user pays nothing, even though the result existed.
  The books stay right; the page reports it as "providers unavailable", which is the wrong reason.
- **The whole ledger of a user is read** every time the page loads its state. Fine for thousands
  of entries, not for millions.
- **The tables have no version.** There is no migration step yet, and no backup of the file.
- **Top-ups are not payments.** The wallet is bookkeeping; no payment provider is connected.
- **Prices are typed in by hand.** The catalog in `ServerMain` holds the models and their prices.
  When a provider changes a price, the catalog has to be edited.
- **The conversation history is text only.** A text model does not see a picture generated
  earlier in the same conversation, and image and video requests do not see the conversation.
- **Media files are never cleaned up.** They collect in `backend/data/media/`.
- **A video request holds a thread** until the video is ready, which can take minutes.
