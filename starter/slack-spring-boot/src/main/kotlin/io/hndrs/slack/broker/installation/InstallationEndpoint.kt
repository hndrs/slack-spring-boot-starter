package io.hndrs.slack.broker.installation

import com.slack.api.Slack
import com.slack.api.methods.request.oauth.OAuthV2AccessRequest
import io.hndrs.slack.broker.SlackObservations
import io.hndrs.slack.broker.credentials.BotCredentials
import io.hndrs.slack.broker.credentials.OAuthCredentials
import io.hndrs.slack.broker.store.installation.InstallationStore
import io.hndrs.slack.broker.store.team.Team
import jakarta.servlet.http.HttpServletRequest
import jakarta.servlet.http.HttpSession
import java.net.URI
import java.time.Instant
import org.slf4j.LoggerFactory
import org.springframework.http.CacheControl
import org.springframework.http.HttpStatus
import org.springframework.http.ResponseEntity
import org.springframework.web.bind.annotation.GetMapping
import org.springframework.web.bind.annotation.RequestParam
import org.springframework.web.bind.annotation.RestController
import org.springframework.web.util.UriComponentsBuilder

/** Starts a workspace bot installation and handles Slack's OAuth v2 callback. */
@RestController
class InstallationEndpoint<T : Any>(
    private val installationHandlers: List<InstallationHandler<T>>,
    private val installationStore: InstallationStore,
    private val config: Config,
    private val slack: Slack,
    private val observations: SlackObservations = SlackObservations(),
    private val contextProvider: InstallationContextProvider<T>? = null,
) {
    @GetMapping("\${slack.oauth.install-path:/slack/install}")
    fun install(request: HttpServletRequest): ResponseEntity<Void> = observations.request("install") {
        val context = contextProvider?.provide(request) ?: Unit
        val url = UriComponentsBuilder.fromUriString("https://slack.com/oauth/v2/authorize")
            .queryParam("client_id", config.credentials.clientId)
            .queryParam("scope", config.scopes.joinToString(","))
            .queryParam("state", InstallationState.issue(request.session, context))
        config.redirectUri?.let { url.queryParam("redirect_uri", "{callback}") }
        val destination = url.encode().buildAndExpand(mapOf("callback" to config.redirectUri)).toUri()
        redirect(destination)
    }

    @Suppress("TooGenericExceptionCaught") // SDK and store failures must not expose codes or credentials.
    @GetMapping("\${slack.oauth.path:/slack/oauth/callback}")
    fun onInstall(
        @RequestParam("code", required = false) code: String?,
        @RequestParam("state", required = false) state: String?,
        session: HttpSession,
        @RequestParam("error", required = false) error: String? = null,
    ): ResponseEntity<Void> = observations.request("oauth_callback") { observation ->
        val context = state?.let { InstallationState.consume(session, it) }
        if (context == null || error != null || code.isNullOrBlank()) {
            val declined = context != null && error == "access_denied"
            observation.outcome = if (declined) "declined" else "rejected"
            return@request response(HttpStatus.BAD_REQUEST, config.errorRedirectUrl)
        }
        try {
            val installation = obtainOauthAccess(code)
            observations.describe(observation, installation)
            installationStore.save(installation)
            @Suppress("UNCHECKED_CAST") // Issued by this endpoint and consumed once in the same session.
            notifyHandlers(installation, context as T)
            response(HttpStatus.OK, config.successRedirectUrl)
        } catch (failure: Exception) {
            observation.outcome = "failure"
            LOG.error("Slack installation failed with {}", failure.javaClass.name)
            response(HttpStatus.BAD_GATEWAY, config.errorRedirectUrl)
        }
    }

    @Suppress("TooGenericExceptionCaught") // An optional hook cannot roll back a saved installation.
    private fun notifyHandlers(installation: Installation, context: T) {
        for (handler in installationHandlers) {
            try {
                observations.handler("installation", handler) { handler.onInstallation(installation, context) }
            } catch (failure: Exception) {
                LOG.error("Installation handler failed with {}", failure.javaClass.name)
            }
        }
    }

    private fun obtainOauthAccess(code: String): Installation {
        val request = OAuthV2AccessRequest.builder()
            .clientId(config.credentials.clientId)
            .clientSecret(config.credentials.clientSecret)
            .code(code)
            .redirectUri(config.redirectUri)
            .build()
        val result = slack.methods().oauthV2Access(request)
        check(result.isOk && !result.team?.id.isNullOrBlank() && !result.accessToken.isNullOrBlank()) {
            "Slack did not grant a workspace bot installation"
        }
        val now = Instant.now()
        return Installation(
            team = Team(result.team.id, result.team.name),
            credentials = BotCredentials(result.accessToken, result.refreshToken, result.expiresIn?.let { now.plusSeconds(it.toLong()) }),
            appId = requireNotNull(result.appId),
            botUserId = requireNotNull(result.botUserId),
            installedBy = requireNotNull(result.authedUser?.id),
            installedAt = now,
            scopes = result.scope.orEmpty().split(',').map(String::trim).filter(String::isNotEmpty).toSet(),
        )
    }

    private fun response(status: HttpStatus, destination: URI?): ResponseEntity<Void> {
        if (destination != null) return redirect(destination)
        return ResponseEntity.status(status).cacheControl(CacheControl.noStore()).build()
    }

    private fun redirect(destination: URI): ResponseEntity<Void> {
        return ResponseEntity.status(HttpStatus.FOUND).location(destination)
            .cacheControl(CacheControl.noStore()).header("Referrer-Policy", "no-referrer").build()
    }

    class Config(
        val credentials: OAuthCredentials,
        scopes: List<String>,
        val redirectUri: String? = null,
        val successRedirectUrl: URI? = null,
        val errorRedirectUrl: URI? = null,
    ) {
        val scopes = scopes.map(String::trim).distinct()

        init {
            require(this.scopes.isNotEmpty() && this.scopes.all { SCOPE.matches(it) }) {
                "Set slack.oauth.scopes to a list of bot scopes"
            }
            redirectUri?.let {
                val uri = URI.create(it)
                require(uri.scheme == "https" && uri.host != null && uri.userInfo == null && uri.fragment == null) {
                    "slack.oauth.redirect-uri must be an absolute HTTPS callback URL"
                }
            }
        }
    }

    private companion object {
        val SCOPE = Regex("[a-zA-Z0-9._:-]+")
        val LOG = LoggerFactory.getLogger(InstallationEndpoint::class.java)
    }
}
