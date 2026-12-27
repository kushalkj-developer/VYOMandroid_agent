package com.example

import com.example.firebase.DeveloperAuthClient
import com.example.firebase.DeveloperLoginResult
import com.example.firebase.DeveloperSession
import com.example.firebase.DeveloperSessionStore
import com.example.firebase.EndpointValidation
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class DeveloperAuthSpecTest {

    @After
    fun tearDown() {
        DeveloperSessionStore.clear()
    }

    @Test
    fun `deriveDefaultEndpoint appends dev-login route and skips placeholder urls`() {
        assertEquals("", DeveloperAuthClient.deriveDefaultEndpoint(""))
        assertEquals("", DeveloperAuthClient.deriveDefaultEndpoint("https://your-hub.example.com"))
        assertEquals(
            "https://my-vyom-hub.workers.dev/api/dev-login",
            DeveloperAuthClient.deriveDefaultEndpoint("https://my-vyom-hub.workers.dev/"),
        )
        assertEquals(
            "https://my-vyom-hub.workers.dev/api/dev-login",
            DeveloperAuthClient.deriveDefaultEndpoint("https://my-vyom-hub.workers.dev/health"),
        )
        assertEquals(
            "https://my-vyom-hub.workers.dev/api/dev-login",
            DeveloperAuthClient.deriveDefaultEndpoint("https://my-vyom-hub.workers.dev/api/dev-login"),
        )
    }

    @Test
    fun `validateEndpointUrl enforces HTTPS and rejects plaintext or placeholder hosts`() {
        assertTrue(DeveloperAuthClient.validateEndpointUrl("") is EndpointValidation.Invalid)
        assertTrue(DeveloperAuthClient.validateEndpointUrl("http://my-hub.workers.dev/api/dev-login") is EndpointValidation.Invalid)
        assertTrue(DeveloperAuthClient.validateEndpointUrl("https://your-hub.example.com/api/dev-login") is EndpointValidation.Invalid)
        assertTrue(DeveloperAuthClient.validateEndpointUrl("not a url") is EndpointValidation.Invalid)

        val valid = DeveloperAuthClient.validateEndpointUrl("https://my-hub.workers.dev/api/dev-login/")
        assertTrue(valid is EndpointValidation.Valid)
        assertEquals("https://my-hub.workers.dev/api/dev-login", (valid as EndpointValidation.Valid).normalizedUrl)
    }

    @Test
    fun `parseBackendResponse handles success, generic 401, 429 rate limit, 404 unconfigured, and bad json`() {
        val ok = DeveloperAuthClient.parseBackendResponse(
            200,
            """{"ok":true,"role":"developer","label":"Owner Dev","token":"tok_abc","expiresAt":9999999999999}""",
        )
        assertTrue(ok is DeveloperLoginResult.Success)
        val session = (ok as DeveloperLoginResult.Success).session as DeveloperSession.BackendToken
        assertEquals("Owner Dev", session.displayLabel)
        assertEquals("tok_abc", session.token)

        // Reject 200 without developer role or token
        assertTrue(
            DeveloperAuthClient.parseBackendResponse(200, """{"ok":true,"role":"user","token":"tok"}""")
                is DeveloperLoginResult.InvalidCredentials,
        )
        assertTrue(
            DeveloperAuthClient.parseBackendResponse(200, """{"ok":true,"role":"developer","token":""}""")
                is DeveloperLoginResult.InvalidCredentials,
        )

        val unauth = DeveloperAuthClient.parseBackendResponse(401, """{"ok":false,"message":"Bad username"}""")
        assertTrue(unauth is DeveloperLoginResult.InvalidCredentials)
        assertEquals("Invalid developer credentials.", (unauth as DeveloperLoginResult.InvalidCredentials).message)

        assertTrue(
            DeveloperAuthClient.parseBackendResponse(429, "{}") is DeveloperLoginResult.RateLimited,
        )
        assertTrue(
            DeveloperAuthClient.parseBackendResponse(404, "{}") is DeveloperLoginResult.NotConfigured,
        )
        assertTrue(
            DeveloperAuthClient.parseBackendResponse(500, "not-json") is DeveloperLoginResult.NetworkError,
        )
    }

    @Test
    fun `DeveloperSessionStore enforces expiration and clears cleanly`() {
        val futureMs = System.currentTimeMillis() + 60_000L
        DeveloperSessionStore.setSession(
            DeveloperSession.BackendToken(
                displayLabel = "Dev",
                token = "short_lived_token",
                expiresAtMs = futureMs,
            ),
        )
        assertNotNull(DeveloperSessionStore.currentValidSession())
        assertNull(DeveloperSessionStore.currentValidSession(nowMs = futureMs + 1L))
        assertNull(DeveloperSessionStore.activeSession.value)

        DeveloperSessionStore.setSession(
            DeveloperSession.GoogleVerified(uid = "uid_123", email = "dev@example.org"),
        )
        assertNotNull(DeveloperSessionStore.currentValidSession())
        DeveloperSessionStore.clear()
        assertNull(DeveloperSessionStore.currentValidSession())
    }
}
