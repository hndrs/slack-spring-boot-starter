# Changelog

All notable changes to this project will be documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.0.0/), and this project adheres
to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

- Bind the matching action value with `@SlackActionValue` and submitted modal fields with `@SlackForm`. Pass typed values directly to `button { value(project) }` with the Kotlin `value` extension.
- Filter annotated handlers by conversation type, thread, sender, leading mention, text pattern or action surface. Combine built-in filters on custom annotations.
- Compose Spring-managed payload and workspace predicates with `@SlackFilter`. Payload matching now precedes workspace matching. Infer `@SlackEvent` mappings from typed Slack SDK event parameters.
- Skip identifiable self-generated messages and app mentions by default. Set `slack.events.ignore-self=false` to receive them.
- Carry typed data in Slack view metadata and bind it with `@SlackMetadata` on actions, modal submissions and close handlers.
- Inject `Reply`, `Ephemeral`, `OpenModal` and `UpdateModal` into annotated Slack handlers. `Reply` returns a `SlackMessage` for editing, deleting, reacting and replying in a thread. Inject `SlackMessage` into `@SlackAction` handlers to act on the originating message. Build modals with the official Block Kit DSL or pass an SDK view. `ViewSubmissionReceiver.onViewSubmission` now receives an `UpdateModal` argument.
- Nest Slack request and handler spans under MVC acknowledgement timing. Trace retries, duplicates and unmatched deliveries, with optional Slack identifiers.
- Add optional Micrometer observations for Slack acknowledgement latency, retries, duplicate events, handler execution and OAuth outcomes. Customize names and tags with Spring convention beans and configure latency targets through Spring Boot.
- Pass typed metadata from the initiating OAuth request to `InstallationHandler<T>` through an optional `InstallationContextProvider<T>`. Use `InstallationHandler<Unit>` for hooks that always run.
- Replace `TeamStore` with `InstallationStore`. Separate workspace identity from bot credentials and persist OAuth metadata. Command, event and interaction handlers receive `SlackWorkspace`. OAuth grants use `Installation`, while static tokens and legacy records use `ConfiguredWorkspace`.
- Add ordered `SlackInterceptor` beans for commands, events and interactive callbacks. Logging no longer counts as a matching command handler.
- Make workspace user imports opt-in with `slack.users.synchronization.enabled=true`. Fetch every page before saving, update existing users and honor `includeDeleted`.
- Limit HTTP controllers to servlet MVC applications and allow individual overrides, paths and switches. Disable the entire starter with `slack.enabled=false`.
- Move command settings to `slack.commands` and installation settings to `slack.oauth`. OAuth now requires `slack.oauth.enabled=true`.
- Start workspace bot installation at `GET /slack/install` with configured bot scopes and session-bound state. The callback defaults to `GET /slack/oauth/callback`. Success and error landing pages are optional.
- Discover interface and annotation handlers independently of HTTP. Configure the in-memory event store with `slack.store.event.capacity` and `slack.store.event.ttl`.
- Replace the combined credentials chain with independent `SigningSecretProvider`, `OAuthCredentialsProvider` and `SlackWorkspaceResolver` beans.
- Load `~/.slack/credentials` as a fallback using `slack.application.*` keys. Environment variables override application files.
- Configure a single workspace with `SLACK_TEAM_ID` and `SLACK_BOT_TOKEN` or use `InstallationStore` for multiple installations.
- Allow signing-secret-only MVC apps and discover annotated handlers under lazy initialization.
- Replace existing workspace installations on reinstall and read the newest token from legacy files.
- Record events after synchronous success. Failures return HTTP 503 for retry by default. See the [event delivery notes](README.md#handler-contracts).

- Target Spring Boot 4.2, Java 17+, Kotlin 2.4 and Jackson 3.
- Replace the 3.x client with Slack Java SDK 1.61 and workspace-authenticated MethodsClient injection.
- Support both interface and annotation handlers for commands, events, block actions and modal callbacks.
- Add a standalone webhook module for incoming webhooks and delayed responses.
- Verify signed request bytes before parsing, require single-use OAuth state and bound in-memory event deduplication.
- Migrate publishing to the Maven Central Portal.

## [3.0.0]

- Added ApplicationEnvironmentCredentialsProvider
- Replaced oauth.access with oauth.v2.access
- Removed deprecated im method group
- Removed deprecated channels method group
- Removed deprecated groups method group
- Fixed conversations.setPurpose Request
- Fixed conversations.setTopic Request

## [2.0.0] - 2020-08-26

- Added Pins API methods
- Added JsonIgnore on unknown properties to DTOs
- Unified Message objects into one
- Added app_home_opened event
- Added subteam_created event
- Added subteam_members_changed event
- Added team_join event
- Added user_change event
- Introdced Instant Type mapping in UserGroup
- Added TypedEventReceiver to make generic event type mapping possible
- Added various sample methods for testing

## [1.0.0] - 2019-10-25

Initial Release
