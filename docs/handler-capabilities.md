# Handler capabilities and the Slack client

A handler can ask for the incoming data, a specific operation, the authenticated Slack SDK client, or a combination. The design question is **who already knows enough to perform the operation?**

Consider a command that starts a build. The handler knows which build to run. The incoming command identifies the channel. Only after Slack accepts the first post do we know which message to edit.

```kotlin
@Async
@SlackCommand("/build")
fun build(command: SlashCommand, reply: Reply) {
    val status = reply("Build started")
    val result = builds.run(command.text)
    status.update("Build finished")
    status.replyInThread(result.summary)
}
```

Here `builds` is an application service. The handler can ignore the return value for a one-off greeting. For a longer workflow, the same call gives it a handle for subsequent operations.

## Three sources of context

| Source | What it provides | Example |
| --- | --- | --- |
| Workspace | Credentials for the installation or configured bot | `MethodsClient` can post to an explicitly chosen channel |
| Incoming interaction | Channel, initiating user, trigger, current view or acknowledgement | `reply("Started")` uses the incoming channel |
| Result of an operation | Identity of the resource Slack just created | `status.update("Done")` edits the posted message |

**Contextless** means independent of the incoming interaction. An authenticated operation still belongs to a workspace. A scheduled job needs to choose that workspace explicitly. A handler can use the workspace already resolved for its delivery. Neither should rely on a global current team.

These are design distinctions, not separate Spring scopes or marker interfaces.

## How a handler gets its dependencies

1. The starter resolves the workspace through `SlackWorkspaceResolver`. A configured token and an OAuth installation both provide workspace credentials.
2. For an annotated handler, the registry inspects the method signature. A payload parameter supplies input data. A capability parameter supplies a callable operation. Requesting `MethodsClient` gives direct access to the official Slack Java SDK.
3. For each invocation, the registry creates the authenticated client lazily. Operations that need the Web API share that client with the handler. A submission acknowledgement can complete without creating one.
4. The handler returns `Unit`. A capability can return a value to the handler without changing the HTTP response.

This keeps Spring singleton handlers free of mutable request state. Pass a capability or a result explicitly to a helper that needs it. Interface-based handlers continue to receive their declared arguments. Parameter injection applies to annotated methods.

## When the interaction supplies the target

| Capability | Information supplied by the starter | Result |
| --- | --- | --- |
| `SlackMessage` on `@SlackAction` | Channel, message timestamp and thread root | Handle for the existing message |
| `Reply` | Originating channel | A new top-level `SlackMessage` |
| `Ephemeral` | Originating channel and initiating user | `Unit` |
| `OpenModal` | Trigger ID from a command or action | `Unit` |
| `UpdateModal` | Current modal ID and hash, or the pending submission acknowledgement | `Unit` |

`UpdateModal` illustrates why a capability can be more than a shorter SDK call. A button inside a modal requires a Web API request against a particular view revision. A view submission requires a synchronous response to Slack. Both handlers can express the same intent. Only the submission handler must provide its replacement before the acknowledgement closes.

The registry rejects incompatible parameter types at startup. Some details are available only at runtime. For example, an action can come from a message or a modal. Calling `UpdateModal` on a message action fails before making an API call.

## When the application chooses the target

Suppose someone shares a URL in a public channel and the app wants to thank them privately. Replying to the channel would expose the response to everyone. Once the application has identified the person, the delivery operation needs only a workspace client and a recipient.

```kotlin
fun thankAuthor(client: MethodsClient, userId: String) {
    val response = client.chatPostMessage {
        it.channel(userId).text("Thanks for sharing that link!")
    }
    check(response.isOk) { "Slack rejected chat.postMessage" }
}
```

The same helper works from an event handler or a background job with an authenticated client. The event handler owns the decision about which links qualify and whom to contact. The SDK exposes the full request and response for cases where the application needs control.

A handler can combine both styles. For example, it can acknowledge a command privately with `Ephemeral` and use `MethodsClient` to publish an announcement in a configured channel.

## When the result supplies the target

A `SlackMessage` can come from two places. Calling `reply("Started")` creates a new post. Asking for `SlackMessage` directly in an `@SlackAction` handler targets the message that contains the clicked control, without posting or fetching anything.

```kotlin
@SlackAction("approve")
fun approve(message: SlackMessage) {
    message.update("Approved")
    message.replyInThread("Approval recorded.")
}
```

Only regular message actions with a channel and timestamp match this signature. The dispatcher skips views, ephemeral messages and app unfurls. If the button is in a thread reply, edits target that reply and follow-ups use the root timestamp when provided. The handle identifies a target. Slack still decides whether the bot can edit or delete it.

`SlackMessage` is a lightweight handle. It retains the authenticated client, Slack's returned channel ID and timestamp, and the root timestamp for thread replies.

```kotlin
val status = reply("Running checks")
val detail = status.replyInThread("Checking dependencies")
detail.update("Dependencies checked")
detail.react("white_check_mark")
detail.replyInThread("Checking configuration")
status.update("Checks finished")
```

- `update(text)` edits that message and returns the same handle.
- `react(emoji)` adds a reaction to that message using an emoji name without colons.
- `replyInThread(text)` returns a new handle. Calling it on a reply keeps the original thread root. In the example, both details appear under the status message.
- `delete()` deletes the targeted message. Slack determines whether later operations succeed.

Each operation is synchronous. A rejected Slack response raises `IllegalStateException`. A later failure does not undo earlier successful posts. The handle is neither a live copy of message contents nor a durable job record. For work resumed later, persist workspace and message identifiers and resolve fresh credentials. Keep authenticated handles out of storage and modal metadata.

Ephemeral posts have different lifecycle constraints, so `Ephemeral` does not return a regular message handle. Typed `@SlackMetadata` carries application data between view interactions. It serves a separate purpose from selecting a workspace or identifying a posted message.

## How to decide what to add

Start with an actual handler and identify repeated work or a common mistake. A capability earns a place when it can reliably supply missing context, coordinate Slack-specific steps, or return a useful result that multiple workflows can share.

| Candidate | Potential value | Status |
| --- | --- | --- |
| `DirectMessage(userId, text)` | Resolve a private destination and return a reusable `SlackMessage` | Idea |
| `SendMessage(channelId, text)` | Offer the same message lifecycle for an explicit destination | Idea |
| `Respond` | Use an interaction's response URL and its delivery rules | Idea |
| Block Kit message builders | Compose rich messages with the official Kotlin DSL across posting and editing | Idea |

An explicit destination alone is no reason to exclude a capability. Equally, a new name for every SDK method would create a second client to maintain. Keep the official client available alongside focused operations. Introduce a shared abstraction only when concrete workflows benefit from it.

For supported signatures and examples, see the [README](../README.md).
