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
                      '--version') echo 'codex-cli test' ;;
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

    @Test
    fun unrunnableCodexReportsVersionProbeOutput() {
        assumeTrue(File("/bin/sh").canExecute())
        val executable =
            directory.newFile("unrunnable").apply {
                writeText(
                    """
                    #!/bin/sh
                    if [ "$1" = "--version" ]; then
                      echo "env: 'node': No such file or directory" >&2
                      exit 127
                    fi
                    exit 1
                    """.trimIndent(),
                )
                check(setExecutable(true))
            }
        val process = launch(executable.path, "/bin/sh")
        process.inputStream.use {
            SshTransport.consumeMarker(it, "test-marker".toByteArray())
            assertEquals('3'.code, it.read())
            assertEquals("env: 'node': No such file or directory", it.reader().readText().trim())
        }
        assertEquals(1, process.waitFor())
    }

    @Test
    fun managedDaemonBinaryIsPreferredForTheDefaultCommand() {
        assumeTrue(File("/bin/sh").canExecute())
        for (entry in listOf("bin/codex", "codex")) {
            val home = directory.newFolder()
            val binary = File(home, ".codex/packages/app-server-daemon/current/$entry")
            val standalone = File(home, ".codex/packages/standalone/current/bin/codex")
            standalone.parentFile?.mkdirs()
            standalone.writeText("#!/bin/sh\nexit 42\n")
            check(standalone.setExecutable(true))
            binary.apply {
                parentFile?.mkdirs()
                writeText(
                    """
                    #!/bin/sh
                    case "$*" in
                      '--version') echo 'codex-cli managed' ;;
                      'app-server daemon start') exit 0 ;;
                      'app-server proxy') printf 'managed proxy' ;;
                      *) exit 1 ;;
                    esac
                    """.trimIndent(),
                )
                check(setExecutable(true))
            }
            val process = launch("codex", "/bin/sh", home)
            process.inputStream.use {
                SshTransport.consumeMarker(it, "test-marker".toByteArray())
                assertEquals("0managed proxy", it.reader().readText())
            }
            assertEquals(0, process.waitFor())
        }
    }

    @Test
    fun standaloneFallbackUsesCustomCodexHomeAndReportsDaemonFailure() {
        assumeTrue(File("/bin/sh").canExecute())
        for (entry in listOf("bin/codex", "codex")) {
            val home = directory.newFolder()
            val codexHome = File(home, "custom codex")
            File(codexHome, "packages/standalone/current/$entry").apply {
                parentFile?.mkdirs()
                writeText(
                    """
                    #!/bin/sh
                    case "$*" in
                      '--version') echo 'codex-cli standalone' ;;
                      'app-server daemon start') echo 'daemon is unavailable' >&2; exit 1 ;;
                      *) exit 42 ;;
                    esac
                    """.trimIndent(),
                )
                check(setExecutable(true))
            }
            val process = launch("codex", "/bin/sh", home, codexHome)
            process.inputStream.use {
                SshTransport.consumeMarker(it, "test-marker".toByteArray())
                assertEquals('2'.code, it.read())
                assertEquals("daemon is unavailable", SshTransport.readDiagnostic(it))
            }
            assertEquals(1, process.waitFor())
        }
    }

    private fun launch(
        executable: String,
        shell: String,
        home: File? = null,
        codexHome: File? = null,
    ): Process =
        ProcessBuilder(shell, "-c", SshTransport.proxyCommand(executable, "test-marker"))
            .apply {
                environment()["SHELL"] = shell
                environment().remove("CODEX_HOME")
                environment().remove("CODEX_SSH_SKIP_APP_SERVER_BOOT")
                home?.let { environment()["HOME"] = it.path }
                codexHome?.let { environment()["CODEX_HOME"] = it.path }
            }.start()
}
