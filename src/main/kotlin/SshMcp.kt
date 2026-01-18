package com.khan366kos

import io.ktor.server.application.Application
import io.modelcontextprotocol.kotlin.sdk.server.Server
import io.modelcontextprotocol.kotlin.sdk.server.ServerOptions
import io.modelcontextprotocol.kotlin.sdk.server.mcp
import io.modelcontextprotocol.kotlin.sdk.types.CallToolResult
import io.modelcontextprotocol.kotlin.sdk.types.Implementation
import io.modelcontextprotocol.kotlin.sdk.types.ServerCapabilities
import io.modelcontextprotocol.kotlin.sdk.types.TextContent
import io.modelcontextprotocol.kotlin.sdk.types.ToolSchema
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

fun Application.configureMcpServer() {
    mcp {
        return@mcp configureServer()
    }
}

fun configureServer(): Server {
    val server = Server(
        Implementation(
            name = "SSH mcp server",
            version = "0.0.1"
        ),
        ServerOptions(
            capabilities = ServerCapabilities(
                tools = ServerCapabilities.Tools()
            )
        )
    )

    server.addTool(
        name = ("ssh_connect_tool"),
        description = "SSH Connect",
        ToolSchema(
            properties = buildJsonObject {
                put("ip", buildJsonObject {
                    put("type", "string")
                    put("description", "SSH server IP address or hostname")
                })
            },
            required = listOf("ip", "username", "password")
        )
    ) { callToolRequest ->
        println("SSH connection tool called: $callToolRequest")

        val arguments = callToolRequest.arguments ?: buildJsonObject {}
        val ip = arguments["ip"]?.jsonPrimitive?.content ?: ""
        val username = System.getenv("SSH_LOGIN")
        val password = System.getenv("SSH_PASSWORD")

        val sshService = SshService()
        val result = sshService.connect(ip, username, password)

        val responseText = if (result.success) {
            buildString {
                appendLine(result.message)
                appendLine()
                appendLine("Connection Details:")
                result.details.forEach { (key, value) ->
                    appendLine("- ${key.replaceFirstChar { it.uppercase() }}: $value")
                }
            }
        } else {
            buildString {
                appendLine(result.message)
                appendLine()
                appendLine("Attempted Connection:")
                result.details.forEach { (key, value) ->
                    appendLine("- ${key.replaceFirstChar { it.uppercase() }}: $value")
                }
            }
        }

        println("response: $responseText")

        CallToolResult(
            content = listOf(TextContent(responseText)),
            isError = !result.success
        )
    }

    server.addTool(
        name = "ssh_copy_file_tool",
        description = "Copy a file to a remote SSH server via SFTP",
        ToolSchema(
            properties = buildJsonObject {
                put("ip", buildJsonObject {
                    put("type", "string")
                    put("description", "SSH server IP address or hostname")
                })
                put("localPath", buildJsonObject {
                    put("type", "string")
                    put("description", "Absolute path to the local file to copy")
                })
                put("remotePath", buildJsonObject {
                    put("type", "string")
                    put("description", "Absolute path where to save the file on remote server")
                })
                put("port", buildJsonObject {
                    put("type", "number")
                    put("description", "SSH port (default: 22)")
                })
            },
            required = listOf("ip", "localPath", "remotePath")
        )
    ) { callToolRequest ->
        println("SSH copy file tool called: $callToolRequest")

        val arguments = callToolRequest.arguments ?: buildJsonObject {}
        val ip = arguments["ip"]?.jsonPrimitive?.content ?: ""
        val localPath = arguments["localPath"]?.jsonPrimitive?.content ?: ""
        val remotePath = arguments["remotePath"]?.jsonPrimitive?.content ?: ""
        val port = arguments["port"]?.jsonPrimitive?.content?.toIntOrNull() ?: 22

        val username = System.getenv("SSH_LOGIN")
        val password = System.getenv("SSH_PASSWORD")

        if (username.isNullOrBlank() || password.isNullOrBlank()) {
            val errorText = buildString {
                appendLine("Missing SSH credentials")
                appendLine()
                appendLine("Please set the following environment variables:")
                appendLine("- SSH_LOGIN: SSH username")
                appendLine("- SSH_PASSWORD: SSH password")
            }
            return@addTool CallToolResult(
                content = listOf(TextContent(errorText)),
                isError = true
            )
        }

        val sshService = SshService()
        val result = sshService.copyFile(ip, username, password, localPath, remotePath, port)

        val responseText = if (result.success) {
            buildString {
                appendLine(result.message)
                appendLine()
                appendLine("File Transfer Details:")
                result.details.forEach { (key, value) ->
                    appendLine("- ${key.replaceFirstChar { it.uppercase() }}: $value")
                }
            }
        } else {
            buildString {
                appendLine(result.message)
                appendLine()
                appendLine("Transfer Failed:")
                result.details.forEach { (key, value) ->
                    appendLine("- ${key.replaceFirstChar { it.uppercase() }}: $value")
                }
            }
        }

        println("response: $responseText")

        CallToolResult(
            content = listOf(TextContent(responseText)),
            isError = !result.success
        )
    }

    server.addTool(
        name = "ssh_execute_file_tool",
        description = "Execute a file on a remote SSH server and get the results. Automatically detects file type: .jar files use 'java -jar', .py files use 'python3', other files are executed directly",
        ToolSchema(
            properties = buildJsonObject {
                put("ip", buildJsonObject {
                    put("type", "string")
                    put("description", "SSH server IP address or hostname")
                })
                put("filePath", buildJsonObject {
                    put("type", "string")
                    put("description", "Absolute path to the file to execute on remote server")
                })
                put("arguments", buildJsonObject {
                    put("type", "string")
                    put("description", "Command line arguments (default: \"\")")
                })
                put("port", buildJsonObject {
                    put("type", "number")
                    put("description", "SSH port (default: 22)")
                })
                put("timeout", buildJsonObject {
                    put("type", "number")
                    put("description", "Execution timeout in milliseconds (default: 30000)")
                })
                put("makeExecutable", buildJsonObject {
                    put("type", "boolean")
                    put("description", "Add execute permissions before running (default: true)")
                })
            },
            required = listOf("ip", "filePath")
        )
    ) { callToolRequest ->
        println("SSH execute file tool called: $callToolRequest")

        val arguments = callToolRequest.arguments ?: buildJsonObject {}
        val ip = arguments["ip"]?.jsonPrimitive?.content ?: ""
        val filePath = arguments["filePath"]?.jsonPrimitive?.content ?: ""
        val args = arguments["arguments"]?.jsonPrimitive?.content ?: ""
        val port = arguments["port"]?.jsonPrimitive?.content?.toIntOrNull() ?: 22
        val timeout = arguments["timeout"]?.jsonPrimitive?.content?.toIntOrNull() ?: 30000
        val makeExecutable = arguments["makeExecutable"]?.jsonPrimitive?.content?.toBooleanStrictOrNull() ?: true

        val username = System.getenv("SSH_LOGIN")
        val password = System.getenv("SSH_PASSWORD")

        if (username.isNullOrBlank() || password.isNullOrBlank()) {
            val errorText = buildString {
                appendLine("Missing SSH credentials")
                appendLine()
                appendLine("Please set the following environment variables:")
                appendLine("- SSH_LOGIN: SSH username")
                appendLine("- SSH_PASSWORD: SSH password")
            }
            return@addTool CallToolResult(
                content = listOf(TextContent(errorText)),
                isError = true
            )
        }

        println("before calling SSH command")

        val sshService = SshService()
        val result = sshService.executeFile(ip, username, password, filePath, args, port, timeout, makeExecutable)

        println("after calling SSH command")
        println("result: $result")

        val responseText = buildString {
            appendLine(result.message)
            appendLine()

            if (result.exitCode != null) {
                appendLine("Exit Code: ${result.exitCode}")
                appendLine()
            }

            if (result.output.isNotBlank()) {
                appendLine("Standard Output:")
                appendLine("---")
                appendLine(result.output.trim())
                appendLine("---")
                appendLine()
            }

            if (result.errorOutput.isNotBlank()) {
                appendLine("Error Output:")
                appendLine("---")
                appendLine(result.errorOutput.trim())
                appendLine("---")
                appendLine()
            }

            appendLine("Execution Details:")
            result.details.forEach { (key, value) ->
                appendLine("- ${key.replaceFirstChar { it.uppercase() }}: $value")
            }
        }

        println("response: $responseText")

        CallToolResult(
            content = listOf(TextContent(responseText)),
            isError = !result.success
        )
    }

    return server
}