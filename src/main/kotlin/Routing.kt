package com.khan366kos

import io.ktor.http.*
import io.ktor.serialization.kotlinx.json.*
import io.ktor.server.application.*
import io.ktor.server.plugins.contentnegotiation.*
import io.ktor.server.plugins.cors.routing.*
import io.ktor.server.request.*
import io.ktor.server.response.*
import io.ktor.server.routing.*
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject

@Serializable
data class ToolCallRequest(
    val jsonrpc: String,
    val id: Int,
    val method: String,
    val params: ToolCallParams
)

@Serializable
data class ToolCallParams(
    val name: String,
    val arguments: JsonObject
)

@Serializable
data class ToolCallResponse(
    val jsonrpc: String = "2.0",
    val id: Int,
    val result: ToolCallResult
)

@Serializable
data class ToolCallResult(
    val content: List<ToolContent>,
    val isError: Boolean = false
)

@Serializable
data class ToolContent(
    val type: String = "text",
    val text: String
)

fun Application.configureRouting() {
    routing {
        post("/") {
            println("=== POST / received ===")
            println("Content-Type: ${call.request.headers["Content-Type"]}")

            try {
                val request = call.receive<ToolCallRequest>()

                println("Received JSON-RPC request:")
                println("Method: ${request.method}")
                println("Tool: ${request.params.name}")
                println("Arguments: ${request.params.arguments}")

            // Execute SSH connection tool
            val response = when (request.params.name) {
                "ssh_connect_tool" -> {
                    val ip = request.params.arguments["ip"]?.toString()?.trim('"') ?: ""
                    val username = request.params.arguments["username"]?.toString()?.trim('"') ?: ""
                    val password = request.params.arguments["password"]?.toString()?.trim('"') ?: ""
                    val port = request.params.arguments["port"]?.toString()?.toIntOrNull() ?: 22

                    val sshService = SshService()
                    val result = sshService.connect(ip, username, password, port)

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

                    ToolCallResponse(
                        id = request.id,
                        result = ToolCallResult(
                            content = listOf(
                                ToolContent(text = responseText)
                            ),
                            isError = !result.success
                        )
                    )
                }
                else -> {
                    ToolCallResponse(
                        id = request.id,
                        result = ToolCallResult(
                            content = listOf(
                                ToolContent(text = "Unknown tool: ${request.params.name}")
                            ),
                            isError = true
                        )
                    )
                }
            }

                call.respond(response)
            } catch (e: Exception) {
                println("ERROR processing request: ${e.message}")
                e.printStackTrace()
                call.respond(HttpStatusCode.BadRequest, "Error: ${e.message}")
            }
        }
    }
}
