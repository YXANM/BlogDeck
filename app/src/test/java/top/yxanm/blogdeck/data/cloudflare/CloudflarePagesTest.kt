package top.yxanm.blogdeck.data.cloudflare

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CloudflarePagesTest {

    private val successJson = """
        {
          "success": true,
          "errors": [],
          "result": [
            {
              "id": "f64788e9-fccd-4d4a-a28a-cb84f88f6",
              "environment": "production",
              "url": "https://my-blog.pages.dev",
              "created_on": "2026-12-12T23:00:00.000Z",
              "deployment_trigger": {
                "metadata": {
                  "branch": "main",
                  "commit_hash": "213066e1234567890",
                  "commit_message": "cleanup\nsecond line"
                }
              },
              "latest_stage": {
                "name": "deploy",
                "status": "success",
                "started_on": "2026-12-12T23:00:05.000Z",
                "ended_on": "2026-12-12T23:01:12.000Z"
              },
              "is_skipped": false
            }
          ]
        }
    """.trimIndent()

    @Test
    fun parsesSuccessfulProductionDeployment() {
        val deployment = CloudflarePages.parseDeployments(successJson).getOrThrow().single()

        assertEquals("production", deployment.environment)
        assertEquals(PagesDeployment.State.SUCCESS, deployment.state)
        assertEquals("213066e", deployment.commitShort)
        assertEquals("cleanup", deployment.commitMessage)
        assertEquals("main", deployment.branch)
        assertEquals(67_000L, deployment.durationMillis)
        assertEquals("https://my-blog.pages.dev", deployment.url)
    }

    @Test
    fun activeDeploymentHasNoDurationAndIsBuilding() {
        val json = successJson
            .replace("\"status\": \"success\"", "\"status\": \"active\"")
            .replace("\"ended_on\": \"2026-12-12T23:01:12.000Z\"", "\"ended_on\": null")
        val deployment = CloudflarePages.parseDeployments(json).getOrThrow().single()

        assertEquals(PagesDeployment.State.BUILDING, deployment.state)
        assertNull(deployment.durationMillis)
    }

    @Test
    fun failureCanceledAndSkippedAreDistinct() {
        fun stateOf(status: String, skipped: Boolean = false): PagesDeployment.State {
            val json = successJson
                .replace("\"status\": \"success\"", "\"status\": \"$status\"")
                .replace("\"is_skipped\": false", "\"is_skipped\": $skipped")
            return CloudflarePages.parseDeployments(json).getOrThrow().single().state
        }

        assertEquals(PagesDeployment.State.FAILED, stateOf("failure"))
        assertEquals(PagesDeployment.State.CANCELED, stateOf("canceled"))
        assertEquals(PagesDeployment.State.SKIPPED, stateOf("success", skipped = true))
    }

    @Test
    fun emptyDeploymentListIsSuccessWithNullLatest() {
        val json = """{"success":true,"errors":[],"result":[]}"""
        assertNull(CloudflarePages.parseDeployments(json).getOrThrow().firstOrNull())
    }

    @Test
    fun apiFailureCarriesMessage() {
        val json = """{"success":false,"errors":[{"code":10000,"message":"Authentication error"}],"result":null}"""
        val error = CloudflarePages.parseDeployments(json).exceptionOrNull()
        assertTrue(error?.message.orEmpty().contains("Authentication error"))
    }

    @Test
    fun parsesLogLines() {
        val json = """
            {
              "success": true,
              "result": {
                "data": [
                  {"line": "Cloning repository...", "ts": "2026-12-12T23:00:01Z"},
                  {"line": "Success: Finished cloning repository files", "ts": "2026-12-12T23:00:02Z"}
                ],
                "total": 2,
                "includes_container_logs": false
              }
            }
        """.trimIndent()
        val lines = CloudflarePages.parseLogs(json).getOrThrow()

        assertEquals(2, lines.size)
        assertEquals("Cloning repository...", lines.first().line)
    }

    @Test
    fun buildsApiAndDashboardUrls() {
        assertEquals(
            "https://api.cloudflare.com/client/v4/accounts/abc/pages/projects/my-blog/deployments",
            CloudflarePages.deploymentsUrl("abc", "my-blog")
        )
        assertEquals(
            "https://api.cloudflare.com/client/v4/accounts/abc/pages/projects/my-blog/deployments/d1/history/logs",
            CloudflarePages.logsUrl("abc", "my-blog", "d1")
        )
        assertEquals(
            "https://dash.cloudflare.com/?to=/:account/pages/view/my-blog/d1",
            CloudflarePages.dashboardUrl("my-blog", "d1")
        )
    }

    @Test
    fun normalizesPastedAccountIdAndProjectName() {
        assertEquals(
            "0123456789abcdef0123456789abcdef",
            CloudflarePages.normalizeAccountId("https://dash.cloudflare.com/0123456789abcdef0123456789abcdef/workers-and-pages")
        )
        assertEquals("my-blog", CloudflarePages.normalizeProjectName("  My-Blog  "))
        assertNull(CloudflarePages.normalizeProjectName("my blog"))
        assertNull(CloudflarePages.normalizeAccountId("not-an-account"))
    }

    @Test
    fun clientSendsBearerTokenAndReadsLatestProduction() {
        val requests = mutableListOf<Pair<String, Map<String, String>>>()
        val client = CloudflarePagesClient { url, headers ->
            requests += url to headers
            HttpResponse(200, successJson)
        }
        val config = CloudflarePagesConfig(
            accountId = "0123456789abcdef0123456789abcdef",
            projectName = "my-blog",
            token = "cf-token"
        )

        val deployment = client.latestProduction(config).getOrThrow()

        assertEquals("213066e", deployment?.commitShort)
        assertTrue(requests.single().first.endsWith("/deployments?env=production&per_page=1"))
        assertEquals("Bearer cf-token", requests.single().second["Authorization"])
    }

    @Test
    fun clientMapsForbiddenToReadableError() {
        val client = CloudflarePagesClient { _, _ ->
            HttpResponse(403, """{"success":false,"errors":[{"message":"Forbidden"}]}""")
        }
        val config = CloudflarePagesConfig("a".repeat(32), "my-blog", "bad")

        val error = client.latestProduction(config).exceptionOrNull()

        assertTrue(error?.message.orEmpty().contains("Pages: Read"))
    }

    @Test
    fun logsRequestUsesDeploymentPath() {
        val urls = mutableListOf<String>()
        val client = CloudflarePagesClient { url, _ ->
            urls += url
            HttpResponse(200, """{"success":true,"result":{"data":[],"total":0}}""")
        }
        val config = CloudflarePagesConfig("a".repeat(32), "my-blog", "t")

        assertTrue(client.logs(config, "dep-1").isSuccess)
        assertTrue(urls.single().endsWith("/deployments/dep-1/history/logs"))
    }
}
