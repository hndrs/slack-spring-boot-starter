# Slack Spring Boot Starter

Build a Slack app with Spring MVC and the official Slack Java SDK. The 4.0 development branch targets Spring Boot 4.2 and Java 17+. The latest published version is 3.0.0.

## Try the development version

Run `./gradlew check publishToMavenLocal` and add `mavenLocal()` to your consumer's repositories.

```kotlin
implementation("io.hndrs.slack:slack-spring-boot-starter:4.0.0-SNAPSHOT")
```

Set `SLACK_APP_CLIENT_ID`, `SLACK_APP_CLIENT_SECRET` and `SLACK_APP_SIGNING_SECRET`, or supply the equivalent Spring properties under `slack.application` (`client-id`, `client-secret`, `signing-secret`). A custom `CredentialsProvider` overrides the default chain.

The starter looks up each workspace in a `TeamStore`. For one workspace, register a bean with the Slack team ID and bot token.

```kotlin
@Bean
fun teamStore(
    @Value("\${SLACK_TEAM_ID}") id: String,
    @Value("\${SLACK_BOT_TOKEN}") token: String,
): TeamStore = InMemoryTeamStore().apply { put(Team(id, null, token)) }
```

Map the Slack slash command to your public HTTPS endpoint at `/commands`. Give the app the scopes required by the command and its API calls. Enable Spring async execution with `@EnableAsync` for the following example.

```kotlin
@Component
class Greetings {
    @Async
    @SlackCommand("/hello")
    fun hello(command: SlashCommand, client: MethodsClient) {
        client.chatPostMessage { it.channel(command.channelId).text("Hello!") }
    }
}
```

The starter supplies the official `com.slack.api.methods.MethodsClient` using the requesting team's token. The [sample](samples/slack-spring-boot-starter-sample) includes both registration styles.

## Handler contracts

| Slack request | POST path | Annotation in `io.hndrs.slack.broker.annotation` | Interface |
| --- | --- | --- | --- |
| Slash command | `/commands` | `@SlackCommand("/hello")` | `CommandHandler` |
| Event | `/events` | `@SlackEvent("app_mention")` | `EventHandler` |
| Block action | `/interactive-components` | `@SlackAction("approve")` | `BlockActionReceiver` |
| Modal close | `/interactive-components` | `@SlackViewClosed("feedback")` | `ViewClosedReceiver` |
| Modal submission | `/interactive-components` | `@SlackViewSubmission("feedback")` | `ViewSubmissionReceiver` |

Use public instance methods on eager Spring singleton beans. Methods return Kotlin `Unit` or Java `void`. Parameters may include the matching payload, `Team`, `HttpHeaders` and `MethodsClient` in any order. The event annotation and the event payload share a simple name. Use an import alias or qualify one of them.

For custom matching, implement an interface instead.

```kotlin
@Component
class HelpCommand : CommandHandler {
    override fun supportsCommand(slashCommand: SlashCommand) =
        slashCommand.command == "/demo" && slashCommand.text == "help"

    override fun onSlashCommand(slashCommand: SlashCommand, headers: HttpHeaders, team: Team) {
        // Enqueue work for this team.
    }
}
```

Every matching handler runs. Lower order values run first. Use Spring `@Order` on mapped methods, `order()` on command/event handlers and `Ordered` on interactive receivers. Avoid registering the same operation twice. The endpoint acknowledges once after synchronous dispatch. Keep work within Slack's three-second budget or delegate to an executor or queue. Async completion order is independent of dispatch order. Modal submissions currently receive an empty acknowledgement.

Requests are verified against the raw body before decoding. Avoid filters that consume form data first. The default event store remembers up to 10,000 IDs for ten minutes per process. For multiple replicas, override `EventStore.claim` with an atomic operation in shared storage. An ID is claimed before processing, so failed handlers need their own retry policy.

## Webhooks only

Use `io.hndrs.slack:slack-spring-boot-webhook:4.0.0-SNAPSHOT` for outbound delivery without MVC, bot credentials or a signing secret. The full starter already includes this module.

```yaml
slack:
  webhooks:
    alerts:
      url: ${SLACK_ALERTS_WEBHOOK}
```

Inject `io.hndrs.slack.webhook.SlackWebhooks` and call `send("alerts", "Deployment complete")` or pass an SDK `Payload` for Block Kit. Use `respond(command.responseUrl, payload)` only with verified Slack response URLs. Delivery is synchronous. Handle `WebhookDeliveryException` for transport and non-2xx errors. Treat webhook URLs as secrets.

## Migrating from 3.0

- Replace `SlackClient` and `SpringSlackClient` with the SDK's `Slack` bean and `slack.methods(team.accessToken)`. Replace custom message models with SDK models.
- Move `SlashCommandReceiver.onReceiveSlashCommand` to `CommandHandler.onSlashCommand` and change the parameter from `SlackCommand` to `SlashCommand`. Replace `EventReceiver` with `EventHandler` and split interactive receivers by payload type.
- Check Slack's request URLs against the table above. Enable OAuth by setting both `slack.installation-endpoint.success-redirect-url` and `slack.installation-endpoint.error-redirect-url`. Generate the Slack authorization URL's state with `InstallationState.issue(session)`. The callback at `GET /installation` requires the same browser session and consumes the state once within ten minutes.
- Provide a durable `TeamStore` for production installations. The default store is in memory. The development file store writes tokens to disk in plaintext.
- Use the Boot 4 dependency platform and Jackson 3. Applications using Actuator must add it explicitly.

See the [changelog](CHANGELOG.md) for historical releases.
