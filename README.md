<h1 align="center">
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/slack-spring-boot-dark.svg">
    <img src="docs/slack-spring-boot-light.svg" width="220" alt="Slack Spring Boot Starter">
  </picture>
</h1>

<p align="center">
  <strong>Build Slack apps the Spring Boot way.</strong>
</p>

<p align="center">
  <a href="#quick-start">Quick start</a> ·
  <a href="#credential-providers">Configuration</a> ·
  <a href="#http-endpoints">Endpoints</a> ·
  <a href="#handler-contracts">Handlers</a> ·
  <a href="samples/slack-spring-boot-starter-sample/src/main/kotlin/io/hndrs/slack/sample">Examples</a> ·
  <a href="CHANGELOG.md">Changelog</a>
</p>

Handle Slack commands, events and interactive components with Spring MVC and the official Slack Java SDK. Register handlers with annotations or interfaces.

## Quick start

The 4.0 development version targets Spring Boot 4.2 and Java 17+. The latest published release is 3.0.0.

Run `./gradlew check publishToMavenLocal` and add `mavenLocal()` to your consumer's repositories.

```kotlin
implementation("io.hndrs.slack:slack-spring-boot-starter:4.0.0-SNAPSHOT")
```

For a single workspace, put these three settings in `~/.slack/credentials` using Java properties syntax. Replace the example values and keep the file private.

```properties
slack.application.signing-secret=your-signing-secret
slack.application.team-id=T0123456789
slack.application.bot-token=xoxb-your-bot-token
```

The starter reads the file at startup. No token bean or stored installation is required.

Map the Slack slash command to your public HTTPS endpoint at `/commands`. Give the app the scopes required by the command and its API calls. Enable Spring async execution with `@EnableAsync` for the following example.

```kotlin
@Component
class Greetings {
    @Async
    @SlackCommand("/hello")
    fun hello(reply: Reply) {
        reply("Hello!")
    }
}
```

Import `io.hndrs.slack.broker.capability.Reply` to post in the originating channel using the requesting team's bot token. For the full Slack Web API, declare a `com.slack.api.methods.MethodsClient` parameter. The [sample](samples/slack-spring-boot-starter-sample) includes both registration styles.

## Credential providers

### Configuration sources

| Spring property | Environment variable | Used for |
| --- | --- | --- |
| `slack.application.signing-secret` | `SLACK_APP_SIGNING_SECRET` | Incoming MVC requests |
| `slack.application.client-id` | `SLACK_APP_CLIENT_ID` | OAuth installation |
| `slack.application.client-secret` | `SLACK_APP_CLIENT_SECRET` | OAuth installation |
| `slack.application.team-id` | `SLACK_TEAM_ID` | Single-workspace bot |
| `slack.application.bot-token` | `SLACK_BOT_TOKEN` | Single-workspace bot |

For the sources above, command-line settings take priority over JVM system properties, then environment variables, then Spring application files and profiles, then `~/.slack/credentials`. The local file accepts only the five Spring keys in the table. Set `slack.credentials.file.enabled=false` or `SLACK_CREDENTIALS_FILE_ENABLED=false` to skip it in CI or production. Inject secrets through your deployment's secret manager.

Use credentials from the same Slack app. For a single workspace, set both team ID and bot token. Requests for other teams are rejected. Supplying only one setting fails provider initialization, even if the other is in the local credentials file.

For multi-workspace OAuth installations, omit both settings. The starter then resolves each workspace's latest token and name from `InstallationStore` on every delivery. A configured single-workspace token takes precedence over stored installations until you remove it and restart the app.

### Custom beans

Register a Spring bean for any of the following interfaces to replace its default. The signing and OAuth providers live in `io.hndrs.slack.broker.credentials`. The workspace resolver lives in `io.hndrs.slack.broker.installation`.

| Bean | When the starter calls it |
| --- | --- |
| `SigningSecretProvider` | MVC request verification shares the result of `signingSecret()` across endpoints. |
| `OAuthCredentialsProvider` | The installation endpoint calls `credentials()` for an `OAuthCredentials(clientId, clientSecret)` when enabled. |
| `SlackWorkspaceResolver` | Commands, events and interactive callbacks call `resolve(teamId)` once per delivery to obtain a `SlackWorkspace`. |

The default resolver uses `SlackWorkspaceResolver.singleWorkspace(teamId, token)` for a configured bot or `SlackWorkspaceResolver.fromStore(store)` for stored installations. To use your own token source, return a `ConfiguredWorkspace` from a resolver bean.

```kotlin
@Bean
fun slackWorkspaceResolver(vault: WorkspaceVault) = SlackWorkspaceResolver { teamId ->
    ConfiguredWorkspace(Team(teamId), BotCredentials(vault.botTokenFor(teamId)))
}
```

Here `WorkspaceVault` is an application service that looks up the token for the requested team. If your service stores full OAuth grants, return the corresponding `Installation` instead. Dispatch rejects blank tokens and mismatched workspace IDs.

## HTTP endpoints

The starter registers these controllers in servlet MVC applications. Set the corresponding `.enabled` property to turn each controller on or off. Override `.path` to change its URL and update the matching URL in Slack.

| Property prefix | Enabled by default | Default path |
| --- | --- | --- |
| `slack.commands` | Yes | `/commands` |
| `slack.events` | Yes | `/events` |
| `slack.interactivity` | Yes | `/interactive-components` |
| `slack.oauth` | No | `/slack/install` and `/slack/oauth/callback` |

For example, to accept only events at `/bot/events`, use the following settings alongside your signing secret.

```properties
slack.commands.enabled=false
slack.interactivity.enabled=false
slack.events.path=/bot/events
```

With all three signed endpoints off, MVC can start without a signing secret. Non-web applications can discover handlers without registering controllers. Providing your own bean of the corresponding controller type replaces the default. Use `slack.enabled=false` to disable all Slack auto-configuration, including webhooks and local credential discovery.

Set `slack.commands.unknown-command.enabled=false` to disable the default response to unknown commands. Set `slack.logging.enabled=false` to disable the built-in logging interceptor.

## Add to Slack

For workspace bot installations, configure the app's client ID and secret using the [credential settings](#configuration-sources). Enable OAuth and request only the bot scopes your handlers need.

```yaml
slack:
  oauth:
    enabled: true
    scopes: [commands, "chat:write"]
    redirect-uri: https://app.example.org/slack/oauth/callback
```

Register that public HTTPS callback URL in Slack under **OAuth & Permissions**. Link your Add to Slack button to `/slack/install`. The starter handles both steps of the [Slack OAuth v2 flow](https://docs.slack.dev/authentication/installing-with-oauth/).

1. `GET /slack/install` issues a single-use state in the browser's HTTP session and redirects to Slack. Starting another installation in the same session replaces the previous state.
2. `GET /slack/oauth/callback` validates the state within ten minutes, exchanges the code, saves the workspace bot grant in `InstallationStore` and calls the installation handlers. A matching state is consumed even when the user declines. Handler failures are logged after the installation has been saved.

If Slack already has the correct default callback registered, omit `slack.oauth.redirect-uri`. When supplied, the starter sends that exact URI during both authorization and token exchange. Set `slack.oauth.install-path` and `slack.oauth.path` to change the local start and callback routes. Changing a local route does not update Slack's registration.

Optionally set `slack.oauth.success-redirect-url` and `slack.oauth.error-redirect-url` to your own landing pages. Without them the callback returns HTTP 200 on success, 400 on denial or invalid input, and 502 on exchange or storage failure.

Use a durable `InstallationStore` in production and omit the single-workspace token settings. The callback must reach the same HTTP session as the start request. Across replicas, configure session affinity or shared session storage. This flow stores workspace bot tokens only. Enterprise-wide installs and automatic token rotation are outside its scope.

### Link a Slack workspace to a project

Link your button to `/slack/install?projectId=123`. An optional `InstallationContextProvider<T>` receives the initiating servlet request. Use your application's authorization service to verify the current user can connect that project before returning a context.

```kotlin
data class ProjectContext(val projectId: Long)

@Bean
fun projectContext(projects: ProjectService) =
    InstallationContextProvider<ProjectContext> { request ->
        val id = requireNotNull(request.getParameter("projectId")).toLong()
        projects.requireInstallationPermission(id)
        ProjectContext(id)
    }

@Bean
fun linkWorkspace(links: WorkspaceLinks) =
    InstallationHandler<ProjectContext> { installation, context ->
        links.link(context.projectId, installation.team.id)
    }

@Bean
fun auditInstallations(audit: AuditService) =
    InstallationHandler<Unit> { installation, _ ->
        audit.recordInstallation(installation.team.id)
    }
```

The services in the example belong to your application. Register one provider and as many matching handlers as you need. Spring checks their declared types at startup. `InstallationHandler<Unit>` runs with or without a provider.

Use a small immutable context compatible with your HTTP session store. For example, implement `Serializable` if your store uses Java serialization. The context stays in the session and Slack receives only an opaque state value. Starting another installation in the same session replaces the pending one.

Your application owns the durable association and decides how to handle a workspace already linked to another project. The starter saves the grant before invoking handlers, so a failed link does not roll back the grant.

## Workspace installations

`Team(id, name)` identifies a Slack workspace. Use it in an annotated handler when you only need workspace identity. Request `MethodsClient` to make Slack calls without handling tokens. Command, event and interaction interfaces receive the current `SlackWorkspace` and can use the `io.hndrs.slack.broker.util.methods` extension on the SDK's `Slack` bean.

Both forms of `SlackWorkspace` expose `team` and `credentials`.

- `Installation` represents an OAuth grant. It requires the app ID, bot user ID, installing Slack user ID, installation time and granted scopes. A callback missing a required ID fails before replacing the previous grant.
- `ConfiguredWorkspace` represents a configured token or a legacy record without complete OAuth metadata.

Annotated methods that request `Installation` only match OAuth workspaces. For configured tokens, the dispatcher skips these methods before checking for an unknown command. Use `SlackWorkspace` to support both modes.

Treat workspace credentials as sensitive. The starter stores refresh tokens and expiration times when Slack supplies them but does not refresh tokens automatically.

Register an `io.hndrs.slack.broker.store.installation.InstallationStore` bean to provide durable storage. Each store serves one Slack app. Implement `findByTeamId` (return a `SlackWorkspace` or null when missing), `save` (accept an `Installation` and replace the entire grant on reinstall) and `deleteByTeamId`. Store customer associations in your application using `workspace.team.id`.

The default store is in memory. For local development, set `slack.store.installation.type=file` to use `~/.slack/team-store.json`. This file accepts older workspace records and stores both access and refresh tokens in plaintext.

## Handler contracts

| Slack request | POST path | Annotation in `io.hndrs.slack.broker.annotation` | Interface |
| --- | --- | --- | --- |
| Slash command | `/commands` | `@SlackCommand("/hello")` | `CommandHandler` |
| Event | `/events` | `@SlackEvent("app_mention")` | `EventHandler` |
| Block action | `/interactive-components` | `@SlackAction("approve")` | `BlockActionReceiver` |
| Modal close | `/interactive-components` | `@SlackViewClosed("feedback")` | `ViewClosedReceiver` |
| Modal submission | `/interactive-components` | `@SlackViewSubmission("feedback")` | `ViewSubmissionReceiver` |

Use public instance methods on Spring singleton beans. Lazy annotated beans are resolved on the first matching request. For lazy factory methods, declare the handler type as the return type so Spring can discover its annotations. Methods return Kotlin `Unit` or Java `void`. Parameters may include the matching payload, `Team`, `SlackWorkspace`, `Installation`, `HttpHeaders` and `MethodsClient` in any order. The event annotation and the event payload share a simple name. Use an import alias or qualify one of them.

For custom matching, implement an interface instead.

```kotlin
@Component
class HelpCommand : CommandHandler {
    override fun supportsCommand(slashCommand: SlashCommand) =
        slashCommand.command == "/demo" && slashCommand.text == "help"

    override fun onSlashCommand(slashCommand: SlashCommand, headers: HttpHeaders, workspace: SlackWorkspace) {
        // Enqueue work for workspace.team.id.
    }
}
```

Every matching handler runs. Lower order values run first. Use Spring `@Order` on mapped methods, `order()` on command/event handlers and `Ordered` on interactive receivers. Avoid registering the same operation twice. The endpoint acknowledges once after synchronous dispatch. Keep work within Slack's three-second budget or delegate to an executor or queue. Async completion order is independent of dispatch order. Modal submissions receive an empty acknowledgement unless a handler calls `UpdateModal`.

Requests are verified against the raw body before decoding. Avoid filters that consume form data first. The default event store remembers up to 10,000 IDs for ten minutes per process. Tune these limits with `slack.store.event.capacity` and `slack.store.event.ttl` (for example, `15m`). An event ID is recorded after synchronous dispatch succeeds. A completed duplicate receives HTTP 200. The in-memory store rejects concurrent duplicates with HTTP 503 while the first delivery is in progress. Installation lookup, store or handler failures also return HTTP 503 and allow redelivery.

A retry runs the entire event again. Make side effects idempotent by event ID. Interface handlers can return `false` from `shouldThrowException` to acknowledge a best-effort failure and continue. Async failures after dispatch require application-level retries. Custom stores inherit a single-instance, serialized implementation of `EventStore.process`. For multiple replicas, override it with atomic claims in shared storage, release on failure and record completion on success.

### Handler filters and typed events

Use `@SlackEvent` without a name to infer the mapping from a concrete Slack SDK event parameter. Use an explicit name such as `@SlackEvent("message")` if the method only requests a capability or the event envelope. Missing, ambiguous and conflicting event types fail at startup.

A mapped method can request a concrete Slack SDK event, the full event envelope, or both. For example, `MessageEvent` provides typed fields such as `channelType`. Request `io.hndrs.slack.broker.event.SlackEvent` for the event ID, workspace ID and original event map. The SDK event's `TYPE_NAME` must match the mapping. Models with a `SUBTYPE_NAME`, such as `MessageChangedEvent`, only match that subtype.

The built-in filters in `io.hndrs.slack.broker.annotation` work directly on handler methods or together on a custom annotation.

```kotlin
@DirectMessage
@IgnoreBots
@TopLevel
annotation class IncomingDM

@Component
class Inbox {
    @SlackEvent
    @IncomingDM
    @Matches("(?i)help")
    fun help(message: MessageEvent, reply: Reply) {
        reply("Hi <@${message.user}>! Try /feedback.")
    }
}
```

| Filter | Matches |
| --- | --- |
| `@DirectMessage`, `@GroupMessage` | One-to-one or group DMs (`im` or `mpim`) |
| `@PublicChannel`, `@PrivateChannel` | Public or private channels (`channel` or `group`) |
| `@InThread`, `@TopLevel` | Thread replies or top-level messages. A parent with its own timestamp as `thread_ts` is top-level. |
| `@IgnoreBots` | Excludes identifiable bot messages, including this app |
| `@IgnoreSelf` | Excludes this app even when global self-message protection is disabled |
| `@DirectMention` | Text starts with a mention of this workspace's bot, allowing leading whitespace |
| `@Matches("staging\|production")` | Full regex match against message text or slash command arguments |
| `@FromMessage` | Block actions from messages, including ephemeral posts |
| `@FromModal`, `@FromModal("deploy")` | Block actions from any modal or only the specified modal callback ID |

Message filters apply to `message` and `app_mention` events. Conversation filters require Slack's `channel_type`. Direct mentions require a known bot user ID from the installation or the event's bot authorizations. Edited messages use the nested message for sender, thread and text checks. A filter can match an edit as well as a new post.

Use surface filters to reuse an action ID in different places. An ephemeral action can match `@FromMessage`, but handlers requesting a `SlackMessage` still require a non-ephemeral message with a channel and timestamp.

```kotlin
@SlackAction("approve")
@FromMessage
fun approvePost(message: SlackMessage) {
    message.update("Approved")
}

@SlackAction("approve")
@FromModal("deploy")
fun approveDeployment(action: BlockActionPayload) {
    // Handle the approval inside the deployment modal.
}
```

Incompatible surfaces, conflicting filters and invalid regexes fail at startup.

### Custom predicates

Implement `io.hndrs.slack.broker.filter.SlackPredicate<T>` as a Spring bean. Apply `@SlackFilter(MyPredicate::class)` to a method or combine it with built-in filters on a custom annotation. Use `SlashCommand`, `BlockActionPayload`, `ViewSubmissionPayload` or `ViewClosedPayload` as the predicate input for the corresponding mappings. Predicates can inject application services such as a workspace settings repository.

To reuse a rule across commands, events, actions and views, declare a `SlackPredicate<SlackWorkspace>`. It receives the workspace already resolved for the delivery, including both configured tokens and OAuth installations. Here the application supplies its own feature settings.

```kotlin
@Component
class ReportsEnabled(private val settings: WorkspaceSettings) : SlackPredicate<SlackWorkspace> {
    override fun matches(payload: SlackWorkspace) = settings.reportsEnabled(payload.team.id)
}

@SlackFilter(ReportsEnabled::class)
annotation class WithReports
```

Apply `@WithReports` to any mapped method. Payload matching runs before workspace predicates so unrelated handlers skip the settings lookup. This order also applies to interface handlers implementing `WorkspaceMatcher`.

All filters must match. Evaluation stops at the first rejection, before resolving handler arguments. A rejected handler is skipped and other matching handlers can run. If no command handler matches, the configured unknown-command handler runs. Enable debug logging for `io.hndrs.slack.broker.autoconfiguration.HandlerFilters` to see which predicate declined a handler. Missing beans and incompatible predicate types fail at startup.

### Self-message protection

By default the events endpoint acknowledges and skips `message` and `app_mention` events attributed to this app, including edits to its own messages. This applies to annotated and interface handlers. Skipped events count as delivered for deduplication and have the observation outcome `declined`.

The endpoint checks the sender's app ID or bot profile and the installation's bot user ID. With a configured token, it can also match a bot user from the event's same-team authorizations. Other bots and senders without enough identity information still pass through. The check makes no Slack API call.

Set `slack.events.ignore-self=false` to receive your own messages. Guard replies against loops when opting in.

### Handler capabilities

Annotated methods can declare the operations they need from `io.hndrs.slack.broker.capability`. The starter binds them to the current delivery. They share the handler's authenticated `MethodsClient`.

| Handler | Available operations |
| --- | --- |
| `@SlackCommand` | `Reply`, `Ephemeral`, `OpenModal` |
| `@SlackAction` | `SlackMessage`, `Reply`, `Ephemeral`, `OpenModal`, `UpdateModal` |
| `@SlackViewSubmission` | `UpdateModal` |
| `@SlackEvent("app_mention")`, `@SlackEvent("message")` | `Reply`, `Ephemeral` |

`Reply` posts a new channel message with `chat.postMessage`. `Ephemeral` calls `chat.postEphemeral` for the initiating user in that channel. Both are synchronous Web API calls, separate from the HTTP acknowledgement. For response URLs or custom delivery options, use the SDK or [webhooks](#webhooks-only). Use a predicate to exclude messages from other bots when needed.

```kotlin
@SlackCommand("/preview")
fun preview(command: SlashCommand, reply: Reply, ephemeral: Ephemeral) {
    if (command.text.isBlank()) {
        ephemeral("Enter a message to preview.")
    } else {
        reply("Preview ready.")
    }
}
```

`reply("Started")` returns a `SlackMessage`. Use `update(text)`, `react("tada")`, `replyInThread(text)` or `delete()` on that message. Each thread reply returns its own handle. See [handler capabilities and the Slack client](docs/handler-capabilities.md) for examples and design decisions.

For a button on an existing message, inject `SlackMessage` to act on the message that contains the button.

```kotlin
@SlackAction("approve")
fun approve(message: SlackMessage) {
    message.update("Approved")
    message.react("white_check_mark")
    message.replyInThread("Approval recorded.")
}
```

Handlers requiring `SlackMessage` skip views, ephemeral messages, app unfurls and actions without a channel or message timestamp. Slack enforces the bot's permissions for each operation. Use `Reply` to post a separate top-level message.

`OpenModal` accepts a Slack SDK `View` or a Kotlin builder. The builder delegates `blocks` to [Slack's Block Kit DSL](https://docs.slack.dev/tools/java-slack-sdk/guides/composing-messages/). Open the modal promptly using the incoming trigger. Include a [submit button for input blocks](https://docs.slack.dev/reference/views/modal-views/).

```kotlin
@SlackCommand("/feedback")
fun feedback(openModal: OpenModal) {
    openModal {
        callbackId = "feedback"
        title("Feedback")
        submit("Send")
        close("Cancel")
        blocks {
            input {
                blockId("feedback")
                label("Your feedback")
                plainTextInput {
                    actionId("message")
                    multiline(true)
                }
            }
        }
    }
}
```

Use `UpdateModal` to replace the current view with the same builder or an SDK `View`.

```kotlin
@SlackAction("review")
fun review(update: UpdateModal) {
    update {
        callbackId = "confirm"
        title("Review")
        submit("Confirm")
        blocks { section { markdownText("Ready to continue?") } }
    }
}

@SlackViewSubmission("confirm")
fun confirm(update: UpdateModal) {
    update {
        title("Done")
        blocks { section { markdownText("Confirmed!") } }
    }
}
```

For a button inside a modal, the starter calls `views.update` with the current view ID and hash. For a submission, it sends the first update in the [Slack acknowledgement](https://docs.slack.dev/surfaces/modals/) and logs a warning for additional updates. Call it synchronously. An empty acknowledgement closes the submitted view. Interface handlers receive `UpdateModal` as the fourth argument of `ViewSubmissionReceiver.onViewSubmission`.

Unsupported signatures fail at startup. Some actions originate in views without a channel, and some message events lack a user. An operation that needs a missing ID fails when called, before sending a request. Slack responses with `ok=false` raise `IllegalStateException` and follow the handler's normal error policy.

To test a handler directly, use MockK as in [HelloCommandTest](samples/slack-spring-boot-starter-sample/src/test/kotlin/io/hndrs/slack/sample/HelloCommandTest.kt).

```kotlin
val reply = mockk<Reply>(relaxed = true)
Greetings().hello(reply)
verify(exactly = 1) { reply("Hello!") }
```

### Bind button values and submitted forms

Use `@SlackActionValue` and `@SlackForm` from `io.hndrs.slack.broker.annotation` to receive typed inputs alongside capabilities and the raw payload.

Import the Kotlin `value` extension to pass a typed object directly to a button in the SDK's Block Kit DSL. It encodes the object as JSON and checks Slack's [2,000-character button limit](https://docs.slack.dev/reference/block-kit/block-elements/button-element/). Plain strings use the SDK's existing overload. Outside the DSL, use `io.hndrs.slack.broker.interactive.ActionValue.encode` explicitly.

```kotlin
import io.hndrs.slack.broker.interactive.value

data class ProjectRef(val id: Long)

// Inside an actions block
button {
    actionId("feedback.open")
    text("Leave feedback")
    value(ProjectRef(42))
}
```

Open a modal with the project reference in its metadata. Slack carries the reference through the interaction. The submitted form supplies the text the user entered.

```kotlin
data class Feedback(val message: String)

@SlackAction("feedback.open")
fun open(@SlackActionValue project: ProjectRef, modal: OpenModal) {
    modal {
        callbackId = "feedback.submit"
        metadata = project
        title("Feedback")
        submit("Send")
        blocks {
            input {
                blockId("comments")
                label("Your feedback")
                plainTextInput { actionId("message") }
            }
        }
    }
}

@SlackViewSubmission("feedback.submit")
fun submit(
    @SlackForm form: Feedback,
    @SlackMetadata project: ProjectRef,
    payload: ViewSubmissionPayload
) {
    feedback.saveIfAuthorized(payload.team.id, payload.user.id, project.id, form.message)
}
```

Here `feedback` is an application service. Recheck permissions before saving and keep sensitive data out of button values and metadata.

- **Action values** come from the single action whose `action_id` matches `@SlackAction`. A `String` parameter receives the original text. Selects supply option values or IDs. Multi-selects and checkboxes supply lists.
- **Forms** use the input's `action_id` as the property name across all blocks in [the submitted view state](https://docs.slack.dev/reference/interaction-payloads/view-interactions-payload/). Use unique action IDs within the view. Text and numeric inputs, dates, times, selections and file IDs bind to the declared property types. Null fields are omitted so nullable properties and Kotlin defaults work. Empty selections remain empty lists.
- Declare each input annotation at most once on a separate parameter. Invalid signatures fail at startup. Missing required inputs, duplicate IDs and conversion failures prevent handler invocation. Binding does not return field-level errors to Slack. For custom validation or reused action IDs across blocks, inspect `payload.view.state.values` directly.

### Carry typed data between views

Set `metadata` in an `OpenModal` or `UpdateModal` builder. The starter serializes it as JSON in Slack's `private_metadata`. Use `io.hndrs.slack.broker.annotation.SlackMetadata` to read it as the declared parameter type.

```kotlin
data class Deployment(val environment: String)

@SlackAction("choose-production")
fun review(update: UpdateModal) {
    update {
        callbackId = "deploy"
        metadata = Deployment("production")
        title("Review")
        submit("Deploy")
        blocks { section { markdownText("Deploy to production?") } }
    }
}

@SlackViewSubmission("deploy")
fun deploy(payload: ViewSubmissionPayload, @SlackMetadata deployment: Deployment) {
    deployments.enqueueIfAuthorized(payload.team.id, payload.user.id, deployment.environment)
}
```

Here, `deployments` is an application service. Recheck permissions before acting. Keep metadata small and free of secrets. Slack receives the encoded value and [limits it to 3,000 characters](https://docs.slack.dev/reference/views/modal-views/). Assign `metadata` again on each replacement view if you need it in the next step.

A handler can declare one `@SlackMetadata` parameter on `@SlackAction`, `@SlackViewSubmission` or `@SlackViewClosed`. Missing or invalid JSON prevents invocation. For optional data, inspect `payload.view?.privateMetadata` directly. Actions on [App Home views](https://docs.slack.dev/reference/views/home-tab-views/) support the same binding. When building a view with the SDK, use `.privateMetadata(ViewMetadata.encode(data))` from `io.hndrs.slack.broker.interactive.views.ViewMetadata`.

## Interceptors

Register `io.hndrs.slack.broker.SlackInterceptor` beans to apply a policy once per command, event or interaction. The context provides the workspace ID, decoded payload and request headers. Treat payloads and headers as sensitive.

```kotlin
@Component
@Order(10)
class WorkspacePolicy(private val policy: WorkspaceAccess) : SlackInterceptor {
    override fun preHandle(context: SlackContext): Boolean =
        policy.allows(context.teamId)
}
```

Spring runs interceptors in order after workspace resolution and before matching handlers. Returning `false` acknowledges the delivery and skips the remaining interceptors, handlers and unknown-command fallback. For events this records the ID as completed. Throw an exception for a retryable event failure. Duplicate events and URL verification challenges bypass interceptors.

Each interceptor that returned `true` receives `afterCompletion(context, exception)` in reverse order. The exception is null on success, a later veto or a handled failure. Completion errors are logged and do not change the acknowledgement. Completion covers synchronous dispatch only.

## Observability

The starter uses your application's Micrometer `ObservationRegistry`. Add `org.springframework.boot:spring-boot-starter-actuator` to get Spring Boot's metrics integration. Without a registry the starter skips instrumentation. Set `slack.observability.enabled=false` to turn off Slack observations while keeping the rest of your application's telemetry.

| Timer | What it measures | Useful tags |
| --- | --- | --- |
| `slack.acknowledgement` | MVC handling of commands, events and interactions, including signature verification and response rendering | `type`, `retry`, `outcome` |
| `slack.request` | Processing a command, event callback, interaction, installation start or OAuth callback | `type`, `outcome` |
| `slack.handler` | One invocation of a matching handler, including unknown-command and post-installation hooks | `type`, `handler`, `outcome` |

Use timer counts for throughput and errors. For example, divide `slack.handler` counts with `outcome=failure` by all invocations of the same handler. A best-effort handler can fail even when the acknowledgement succeeds. With a tracing bridge configured, handler observations run within the request observation.

- **Acknowledgements** use `success` for HTTP 2xx and `failure` otherwise. The `retry` tag records whether the request included `X-Slack-Retry-Num`. Allow for network latency and time spent in filters when assessing Slack's [delivery deadline](https://docs.slack.dev/apis/events-api/).
- **Deliveries** can be `success`, `failure`, `unmatched`, `unsupported` or `duplicate`. An event retry that succeeds after a failure counts as a successful delivery. A replay skipped by the event store counts as a duplicate and runs no handlers. URL verification challenges and invalid signatures only contribute to acknowledgement timing.
- **OAuth** uses `type=install` and `type=oauth_callback`. A callback can succeed, fail, be declined by the user (`declined`) or fail validation (`rejected`). A failed post-installation hook leaves a successful grant intact.
- **Handler names** come from registered bean methods or handler classes. Slack payloads, workspace IDs, credentials and raw retry values are excluded from metric tags.

### Tracing

With a Micrometer tracing bridge configured, a synchronous delivery to an annotated handler can produce the following trace.

```text
HTTP POST /events
└── slack.acknowledgement
    └── slack.event app_mention
        └── slack.handler mentions.onMention
```

The HTTP span comes from Spring MVC instrumentation. Only registered annotation values contribute to operation names. Unregistered commands and events use generic names. Each matching handler gets its own span. A best-effort handler failure marks that span as failed even when Slack receives HTTP 200. The starter redacts exception messages on its own spans.

Look for `slack.retry.received`, `slack.event.duplicate`, `slack.handler.unmatched` and `slack.installation.declined` on request spans. Valid retry numbers and recognized retry reasons are trace attributes. A duplicate delivery has no handler span.

To correlate deliveries by Slack identifiers, set `slack.observability.include-identifiers=true`. This opts into `slack.team.id`, `slack.user.id`, `slack.channel.id` and `slack.event.id` when available. They are high-cardinality attributes excluded from the default meter tags. Leave the setting off if your tracing backend should not receive these identifiers.

### Customize observations

The acknowledgement timer records MVC duration. Choose latency targets in your application or monitoring backend. For example, to publish two histogram buckets with Spring Boot, set the following property.

```properties
management.metrics.distribution.slo.slack.acknowledgement=100ms,700ms
```

Register a convention bean to customize a single observation. This example adds a status tag and keeps the default acknowledgement tags. The HTTP status becomes available when MVC completes.

```kotlin
import io.hndrs.slack.broker.observation.SlackAcknowledgementObservationContext
import io.hndrs.slack.broker.observation.SlackAcknowledgementObservationConvention
import org.springframework.context.annotation.Bean

@Bean
fun acknowledgementConvention(): SlackAcknowledgementObservationConvention =
    object : SlackAcknowledgementObservationConvention() {
        override fun getLowCardinalityKeyValues(context: SlackAcknowledgementObservationContext) =
            super.getLowCardinalityKeyValues(context)
                .and("status", context.status?.toString() ?: "unknown")
    }
```

Use `SlackRequestObservationConvention` or `SlackHandlerObservationConvention` to customize request or handler telemetry. Override `getName()` to rename a meter and `getContextualName(context)` to change the span name. `SlackObservationDocumentation` lists each default convention and its tag keys.

## Workspace user synchronization

Registering a `UserStore` alone makes no Slack API calls. Set `slack.users.synchronization.enabled=true` to fetch the directory after OAuth installation or reinstallation. The default destination is an in-memory store. Supply a custom `UserStore` for persistence or use `slack.store.user.type=file` for local development. The file stores profile data in plaintext.

Grant `users:read` for [Slack users.list](https://docs.slack.dev/reference/methods/users.list/). Email addresses also require `users:read.email`. Synchronization runs synchronously during installation and buffers all pages before writing. A failed fetch leaves existing data intact and the installation still succeeds. There is no scheduled refresh or automatic retry. Both built-in stores update users by ID and exclude deleted accounts from `findByTeam` unless `includeDeleted=true`.

## Webhooks only

Use `io.hndrs.slack:slack-spring-boot-webhook:4.0.0-SNAPSHOT` for outbound delivery without MVC, bot credentials or a signing secret. The full starter already includes this module.

```yaml
slack:
  webhooks:
    alerts:
      url: ${SLACK_ALERTS_WEBHOOK}
```

Inject `io.hndrs.slack.webhook.SlackWebhooks` and call `send("alerts", "Deployment complete")` or pass an SDK `Payload` for Block Kit. Use `respond(command.responseUrl, payload)` only with verified Slack response URLs. Delivery is synchronous. Handle `WebhookDeliveryException` for transport and non-2xx errors. Treat webhook URLs as secrets.
