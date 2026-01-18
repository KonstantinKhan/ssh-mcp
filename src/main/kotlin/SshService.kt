package com.khan366kos

import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import com.jcraft.jsch.ChannelSftp
import com.jcraft.jsch.ChannelExec
import com.jcraft.jsch.SftpException
import java.util.Properties
import java.io.File
import java.io.ByteArrayOutputStream

data class SshConnectionResult(
    val success: Boolean,
    val message: String,
    val details: Map<String, String> = emptyMap()
)

data class SshCopyFileResult(
    val success: Boolean,
    val message: String,
    val details: Map<String, String> = emptyMap()
)

data class SshExecuteResult(
    val success: Boolean,
    val message: String,
    val exitCode: Int? = null,
    val output: String = "",
    val errorOutput: String = "",
    val details: Map<String, String> = emptyMap()
)

class SshService {
    companion object {
        private const val DEFAULT_PORT = 22
        private const val CONNECTION_TIMEOUT = 10000 // 10 seconds
        private const val CHANNEL_TIMEOUT = 5000 // 5 seconds
        private const val EXECUTION_TIMEOUT = 30000 // 30 seconds
    }

    fun connect(
        ip: String,
        username: String,
        password: String,
        port: Int = DEFAULT_PORT
    ): SshConnectionResult {
        var session: Session? = null

        try {
            // Input validation
            validateInputs(ip, username, password, port)

            // Create JSch instance and session
            val jsch = JSch()
            session = jsch.getSession(username, ip, port)
            session.setPassword(password)

            // Configure session properties
            val config = Properties()
            config["StrictHostKeyChecking"] = "no"
            session.setConfig(config)
            session.timeout = CONNECTION_TIMEOUT

            // Attempt connection
            session.connect()

            // Connection successful
            val serverVersion = session.serverVersion ?: "unknown"

            return SshConnectionResult(
                success = true,
                message = "Successfully connected to SSH server",
                details = mapOf(
                    "ip" to ip,
                    "port" to port.toString(),
                    "username" to username,
                    "serverVersion" to serverVersion,
                    "connected" to "true"
                )
            )

        } catch (e: Exception) {
            return handleConnectionError(e, ip, port, username)
        } finally {
            // Always disconnect to free resources
            session?.disconnect()
        }
    }

    private fun validateInputs(ip: String, username: String, password: String, port: Int) {
        require(ip.isNotBlank()) { "IP address cannot be empty" }
        require(username.isNotBlank()) { "Username cannot be empty" }
        require(password.isNotBlank()) { "Password cannot be empty" }
        require(port in 1..65535) { "Port must be between 1 and 65535" }
    }

    private fun handleConnectionError(
        e: Exception,
        ip: String,
        port: Int,
        username: String
    ): SshConnectionResult {
        val errorMessage = when {
            e.message?.contains("timeout", ignoreCase = true) == true ->
                "Connection timeout: Unable to reach $ip:$port within the timeout period"
            e.message?.contains("Auth fail", ignoreCase = true) == true ||
            e.message?.contains("Authentication", ignoreCase = true) == true ->
                "Authentication failed: Invalid username or password"
            e.message?.contains("UnknownHostException", ignoreCase = true) == true ->
                "Unknown host: Cannot resolve hostname $ip"
            e.message?.contains("Connection refused", ignoreCase = true) == true ->
                "Connection refused: SSH service may not be running on $ip:$port"
            else ->
                "Connection failed: ${e.message ?: "Unknown error"}"
        }

        return SshConnectionResult(
            success = false,
            message = errorMessage,
            details = mapOf(
                "ip" to ip,
                "port" to port.toString(),
                "username" to username,
                "errorType" to e.javaClass.simpleName
            )
        )
    }

    fun copyFile(
        ip: String,
        username: String,
        password: String,
        localPath: String,
        remotePath: String,
        port: Int = DEFAULT_PORT
    ): SshCopyFileResult {
        var session: Session? = null
        var channelSftp: ChannelSftp? = null

        try {
            // Input validation
            validateInputs(ip, username, password, port)
            require(localPath.isNotBlank()) { "Local path cannot be empty" }
            require(remotePath.isNotBlank()) { "Remote path cannot be empty" }

            // Check if local file exists
            val localFile = File(localPath)
            if (!localFile.exists()) {
                return SshCopyFileResult(
                    success = false,
                    message = "Local file not found: $localPath",
                    details = mapOf(
                        "ip" to ip,
                        "localPath" to localPath,
                        "remotePath" to remotePath,
                        "error" to "Local file does not exist"
                    )
                )
            }

            if (!localFile.isFile) {
                return SshCopyFileResult(
                    success = false,
                    message = "Local path is not a file: $localPath",
                    details = mapOf(
                        "ip" to ip,
                        "localPath" to localPath,
                        "remotePath" to remotePath,
                        "error" to "Path is a directory, not a file"
                    )
                )
            }

            // Create SSH session
            val jsch = JSch()
            session = jsch.getSession(username, ip, port)
            session.setPassword(password)

            val config = Properties()
            config["StrictHostKeyChecking"] = "no"
            session.setConfig(config)
            session.timeout = CONNECTION_TIMEOUT

            session.connect()

            // Open SFTP channel
            channelSftp = session.openChannel("sftp") as ChannelSftp
            channelSftp.connect(CHANNEL_TIMEOUT)

            // Copy file
            val localFileSize = localFile.length()
            channelSftp.put(localPath, remotePath)

            // Verify the file was copied successfully
            val remoteFileSize = try {
                channelSftp.stat(remotePath).size
            } catch (e: SftpException) {
                -1L
            }

            val verified = remoteFileSize == localFileSize

            return SshCopyFileResult(
                success = true,
                message = "File copied successfully",
                details = mapOf(
                    "ip" to ip,
                    "localPath" to localPath,
                    "remotePath" to remotePath,
                    "fileSize" to localFileSize.toString(),
                    "verified" to verified.toString()
                )
            )

        } catch (e: SftpException) {
            val errorMessage = when (e.id) {
                ChannelSftp.SSH_FX_NO_SUCH_FILE -> "Remote directory does not exist"
                ChannelSftp.SSH_FX_PERMISSION_DENIED -> "Permission denied: No write access to remote path"
                ChannelSftp.SSH_FX_FAILURE -> "SFTP operation failed: ${e.message}"
                else -> "SFTP error: ${e.message}"
            }

            return SshCopyFileResult(
                success = false,
                message = errorMessage,
                details = mapOf(
                    "ip" to ip,
                    "localPath" to localPath,
                    "remotePath" to remotePath,
                    "errorType" to "SftpException",
                    "errorCode" to e.id.toString()
                )
            )
        } catch (e: Exception) {
            return SshCopyFileResult(
                success = false,
                message = "Failed to copy file: ${e.message}",
                details = mapOf(
                    "ip" to ip,
                    "localPath" to localPath,
                    "remotePath" to remotePath,
                    "errorType" to e.javaClass.simpleName
                )
            )
        } finally {
            channelSftp?.disconnect()
            session?.disconnect()
        }
    }

    fun executeCommand(
        ip: String,
        username: String,
        password: String,
        command: String,
        port: Int = DEFAULT_PORT,
        timeout: Int = EXECUTION_TIMEOUT,
        workingDirectory: String? = null
    ): SshExecuteResult {
        var session: Session? = null
        var channelExec: ChannelExec? = null

        try {
            // Input validation
            validateInputs(ip, username, password, port)
            require(command.isNotBlank()) { "Command cannot be empty" }

            // Create SSH session
            val jsch = JSch()
            session = jsch.getSession(username, ip, port)
            session.setPassword(password)

            val config = Properties()
            config["StrictHostKeyChecking"] = "no"
            session.setConfig(config)
            session.timeout = CONNECTION_TIMEOUT

            session.connect()

            // Open exec channel
            channelExec = session.openChannel("exec") as ChannelExec

            // Prepare command with working directory if specified
            val finalCommand = if (workingDirectory != null) {
                "cd '$workingDirectory' && $command"
            } else {
                command
            }

            channelExec.setCommand(finalCommand)

            // Capture stdout and stderr
            val outputStream = ByteArrayOutputStream()
            val errorStream = ByteArrayOutputStream()
            channelExec.outputStream = outputStream
            channelExec.setErrStream(errorStream)

            // Execute command
            val startTime = System.currentTimeMillis()
            channelExec.connect(CHANNEL_TIMEOUT)

            // Wait for command to complete or timeout
            val endTime = startTime + timeout
            while (!channelExec.isClosed && System.currentTimeMillis() < endTime) {
                Thread.sleep(100)
            }

            val executionTime = System.currentTimeMillis() - startTime

            // Check if timed out
            if (!channelExec.isClosed) {
                return SshExecuteResult(
                    success = false,
                    message = "Command execution timed out after ${timeout}ms",
                    exitCode = null,
                    output = outputStream.toString("UTF-8"),
                    errorOutput = errorStream.toString("UTF-8"),
                    details = mapOf(
                        "ip" to ip,
                        "command" to finalCommand,
                        "timeout" to timeout.toString(),
                        "executionTime" to executionTime.toString()
                    )
                )
            }

            val exitCode = channelExec.exitStatus
            val output = outputStream.toString("UTF-8")
            val errorOutput = errorStream.toString("UTF-8")
            val success = exitCode == 0

            val message = if (success) {
                "Command executed successfully"
            } else {
                "Command failed with exit code $exitCode"
            }

            return SshExecuteResult(
                success = success,
                message = message,
                exitCode = exitCode,
                output = output,
                errorOutput = errorOutput,
                details = mapOf(
                    "ip" to ip,
                    "command" to finalCommand,
                    "executionTime" to executionTime.toString()
                )
            )

        } catch (e: Exception) {
            return SshExecuteResult(
                success = false,
                message = "Failed to execute command: ${e.message}",
                exitCode = null,
                output = "",
                errorOutput = "",
                details = mapOf(
                    "ip" to ip,
                    "command" to command,
                    "errorType" to e.javaClass.simpleName
                )
            )
        } finally {
            channelExec?.disconnect()
            session?.disconnect()
        }
    }

    fun executeFile(
        ip: String,
        username: String,
        password: String,
        filePath: String,
        arguments: String = "",
        port: Int = DEFAULT_PORT,
        timeout: Int = EXECUTION_TIMEOUT,
        makeExecutable: Boolean = true
    ): SshExecuteResult {
        val command = when {
            filePath.endsWith(".jar", ignoreCase = true) -> {
                // JAR files need to be executed with java -jar
                buildString {
                    append("java -jar '$filePath'")
                    if (arguments.isNotBlank()) {
                        append(" $arguments")
                    }
                }
            }
            filePath.endsWith(".py", ignoreCase = true) -> {
                // Python files
                buildString {
                    append("python3 '$filePath'")
                    if (arguments.isNotBlank()) {
                        append(" $arguments")
                    }
                }
            }
            else -> {
                // Default behavior for shell scripts and binaries
                buildString {
                    if (makeExecutable) {
                        append("chmod +x '$filePath' && ")
                    }
                    append("'$filePath'")
                    if (arguments.isNotBlank()) {
                        append(" $arguments")
                    }
                }
            }
        }

        return executeCommand(ip, username, password, command, port, timeout)
    }
}