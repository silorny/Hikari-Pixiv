package moe.huiguang.pixiv.data.net

import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class WebDavClientHttpTest {

    private lateinit var server: HttpServer
    private lateinit var client: WebDavClient
    private lateinit var baseUrl: String
    private val lastMethod = AtomicReference<String>()
    private val lastAuth = AtomicReference<String?>()
    private val lastCookie = AtomicReference<String?>()
    private val lastReferer = AtomicReference<String?>()

    @Before
    fun setUp() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/dav/") { ex ->
            lastMethod.set(ex.requestMethod)
            lastAuth.set(ex.requestHeaders.getFirst("Authorization"))
            lastCookie.set(ex.requestHeaders.getFirst("Cookie"))
            lastReferer.set(ex.requestHeaders.getFirst("Referer"))
            val path = ex.requestURI.path
            ex.requestBody.readBytes()
            when {
                ex.requestMethod == "PUT" -> {
                    ex.sendResponseHeaders(201, -1)
                }
                ex.requestMethod == "GET" && path.endsWith("missing.json") -> {
                    ex.sendResponseHeaders(404, -1)
                }
                ex.requestMethod == "PROPFIND" -> {
                    val xml = """
                        <?xml version="1.0" encoding="utf-8"?>
                        <d:multistatus xmlns:d="DAV:">
                          <d:response>
                            <d:href>/dav/huiguang/backups/</d:href>
                            <d:propstat><d:prop><d:resourcetype><d:collection/></d:resourcetype></d:prop></d:propstat>
                          </d:response>
                          <d:response>
                            <d:href>/dav/huiguang/backups/backup-20261219-010203.json</d:href>
                            <d:propstat><d:prop><d:getcontentlength>4096</d:getcontentlength><d:getlastmodified>Sat, 19 Dec 2026 01:02:03 GMT</d:getlastmodified></d:prop></d:propstat>
                          </d:response>
                        </d:multistatus>
                    """.trimIndent().toByteArray(Charsets.UTF_8)
                    ex.responseHeaders.add("Content-Type", "application/xml; charset=utf-8")
                    ex.sendResponseHeaders(207, xml.size.toLong())
                    ex.responseBody.use { it.write(xml) }
                }
                else -> {
                    ex.sendResponseHeaders(404, -1)
                }
            }
            ex.close()
        }
        server.start()
        baseUrl = "http://127.0.0.1:${server.address.port}/dav/"
        client = WebDavClient()
    }

    @After
    fun tearDown() {
        server.stop(0)
    }

    @Test
    fun getPutAndListFiles_workAgainstLoopbackWebDav() = runBlocking {
        val creds = WebDavCredentials(
            serverUrl = baseUrl,
            username = "alice",
            password = "app-password",
            remoteDir = "huiguang",
        )
        client.putFile(creds, "huiguang/settings.json", """{"v":1}""")
        assertEquals("PUT", lastMethod.get())
        assertTrue(lastAuth.get()?.startsWith("Basic ") == true)
        assertNull(lastCookie.get())
        assertNull(lastReferer.get())

        assertNull(client.getFile(creds, "huiguang/missing.json"))

        val entries = client.listFiles(creds, "huiguang/backups")
        assertEquals(1, entries.size)
        assertEquals("backup-20261219-010203.json", entries[0].name)
        assertEquals(4096L, entries[0].sizeBytes)
        assertFalse(entries[0].isDirectory)
    }

    @Test(expected = WebDavException::class)
    fun nonLoopbackHttpUrl_isRejected(): Unit = runBlocking {
        val creds = WebDavCredentials(
            serverUrl = "http://example.com/dav/",
            username = "alice",
            password = "secret",
        )
        client.testConnection(creds)
    }

    @Test(expected = WebDavException::class)
    fun propfindXmlWithDoctype_isRejectedAgainstXxe() {
        val malicious = """<!DOCTYPE foo [<!ENTITY xxe SYSTEM "file:///etc/passwd">]><d:multistatus xmlns:d="DAV:"/>"""
        client.parsePropfindEntries(malicious, "https://example.com/dav/backups/")
    }

    @Test(expected = WebDavException::class)
    fun serverUrlWithQueryOrFragment_isRejected(): Unit = runBlocking {
        val creds = WebDavCredentials(
            serverUrl = "https://example.com/dav/?token=abc",
            username = "alice",
            password = "secret",
        )
        client.testConnection(creds)
    }

    @Test(expected = WebDavException::class)
    fun serverUrlWithEmbeddedCredentials_isRejected(): Unit = runBlocking {
        val creds = WebDavCredentials(
            serverUrl = "https://user:pass@example.com/dav/",
            username = "alice",
            password = "secret",
        )
        client.testConnection(creds)
    }

    @Test
    fun localNetworkWithoutPermission_failsFastForLiteralAndSplitDns() = runBlocking {
        val literalClient = WebDavClient { false }
        val t0 = System.nanoTime()
        val literalErr = runCatching {
            literalClient.testConnection(
                WebDavCredentials(
                    serverUrl = "https://192.168.50.5:5006/dav/",
                    username = "alice",
                    password = "secret",
                ),
            )
        }.exceptionOrNull()
        val elapsedMs = (System.nanoTime() - t0) / 1_000_000L
        assertTrue(
            "expected WebDavLocalNetworkPermissionException, got $literalErr",
            literalErr is WebDavLocalNetworkPermissionException,
        )
        assertTrue(literalErr!!.isLocalNetworkPermissionRequired())
        assertTrue("expected fast failure (<1000ms), took ${elapsedMs}ms", elapsedMs < 1000L)

        val splitDnsClient = WebDavClient(
            WebDavClient.defaultClient { false }
                .newBuilder()
                .dns(
                    LocalNetworkAddress.createGuardedDns(
                        delegate = {
                            listOf(java.net.InetAddress.getByAddress(byteArrayOf(-64, -88, 50, 5)))
                        },
                        isGranted = { false },
                    ),
                )
                .build(),
        )
        val splitErr = runCatching {
            splitDnsClient.testConnection(
                WebDavCredentials(
                    serverUrl = "https://nas.example.com:5006/dav/",
                    username = "alice",
                    password = "secret",
                ),
            )
        }.exceptionOrNull()
        assertTrue(
            "expected WebDavLocalNetworkPermissionException, got $splitErr",
            splitErr is WebDavLocalNetworkPermissionException,
        )
        assertTrue(splitErr!!.isLocalNetworkPermissionRequired())
    }
}
