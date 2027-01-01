package com.techtaurant.mainserver.agent

import io.modelcontextprotocol.client.McpClient
import io.modelcontextprotocol.client.McpSyncClient
import io.modelcontextprotocol.client.transport.HttpClientStreamableHttpTransport
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest
import io.modelcontextprotocol.spec.McpSchema.CallToolResult
import io.restassured.RestAssured.given
import io.restassured.response.Response
import io.restassured.specification.RequestSpecification

fun mcpClient(
    baseUrl: String,
    token: String,
): McpSyncClient {
    val transport =
        HttpClientStreamableHttpTransport.builder(baseUrl)
            .endpoint("/mcp")
            .openConnectionOnStartup(false)
            .addHttpRequestCustomizer { request, _, _, _, _ -> request.header("Authorization", "Bearer $token") }
            .build()
    return McpClient.sync(transport).build()
}

fun McpSyncClient.callMcpTool(
    name: String,
    arguments: Map<String, Any> = emptyMap(),
): CallToolResult = callTool(CallToolRequest.builder(name).arguments(arguments).build())

fun mcpRequest(
    token: String? = null,
    accept: String = "application/json, text/event-stream",
): RequestSpecification =
    given().contentType("application/json").accept(accept).apply {
        token?.let { header("Authorization", "Bearer $it") }
    }

fun RequestSpecification.initializeMcp(): Response =
    postMcp(
        "initialize",
        mapOf(
            "protocolVersion" to "2025-11-25",
            "capabilities" to emptyMap<String, Any>(),
            "clientInfo" to mapOf("name" to "test", "version" to "1"),
        ),
    )

fun RequestSpecification.postMcp(
    method: String,
    params: Map<String, Any> = emptyMap(),
): Response = body(mapOf("jsonrpc" to "2.0", "id" to 1, "method" to method, "params" to params)).post("/mcp")
