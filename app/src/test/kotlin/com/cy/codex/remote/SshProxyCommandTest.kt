package com.cy.codex.remote

import org.junit.Assert.assertEquals
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

class SshProxyCommandTest {
    @get:Rule
    val directory = TemporaryFolder()

    @Test
    fun startupKeepsLoginOutputOutOfTheWebSocketAndQuotesTheExecutable() {
        val executable =
            directory.newFile("codex ' test").apply {
                writeText(
                    """
                    #!/bin/sh
                    case "$*" in
                      'app-server daemon start') echo 'daemon is ready' ;;
                      'app-server proxy') printf 'proxy data' ;;
                      *) exit 1 ;;
                    esac
                    """.trimIndent(),
                )
                check(setExecutable(true))
            }
        for (shell in listOf("/bin/sh", "/bin/bash", "/bin/fish").filter { File(it).canExecute() }) {
            val process = launch(executable.path, shell)
            process.inputStream.use {
                SshTransport.consumeMarker(it, "test-marker".toByteArray())
                assertEquals("0proxy data", it.reader().readText())
            }
            assertEquals(0, process.waitFor())
        }
    }

    @Test
    fun missingCodexProducesActionableStartupStatus() {
        assumeTrue(File("/bin/sh").canExecute())
        val process = launch(directory.root.resolve("missing").path, "/bin/sh")
        process.inputStream.use {
            SshTransport.consumeMarker(it, "test-marker".toByteArray())
            assertEquals('1'.code, it.read())
        }
        assertEquals(127, process.waitFor())
    }

    private fun launch(
        executable: String,
        shell: String,
    ): Process =
        ProcessBuilder(shell, "-c", SshTransport.proxyCommand(executable, "test-marker"))
            .apply { environment()["SHELL"] = shell }
            .start()
}
