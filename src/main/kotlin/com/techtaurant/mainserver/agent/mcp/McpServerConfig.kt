package com.techtaurant.mainserver.agent.mcp

import com.fasterxml.jackson.annotation.JsonIgnoreProperties
import com.fasterxml.jackson.databind.ObjectMapper
import io.modelcontextprotocol.json.jackson2.JacksonMcpJsonMapper
import io.modelcontextprotocol.server.McpServer
import io.modelcontextprotocol.server.McpStatelessSyncServer
import io.modelcontextprotocol.server.transport.DefaultServerTransportSecurityValidator
import io.modelcontextprotocol.server.transport.HttpServletStatelessServerTransport
import io.modelcontextprotocol.spec.McpError
import io.modelcontextprotocol.spec.McpSchema.ServerCapabilities
import org.springframework.boot.web.servlet.ServletRegistrationBean
import org.springframework.context.annotation.Bean
import org.springframework.context.annotation.Configuration

@Configuration
class McpServerConfig {
    @JsonIgnoreProperties("stackTrace", "cause", "suppressed", "localizedMessage")
    private interface McpErrorMixin

    @Bean
    fun mcpServlet(objectMapper: ObjectMapper): ServletRegistrationBean<HttpServletStatelessServerTransport> {
        val mapper = objectMapper.copy().addMixIn(McpError::class.java, McpErrorMixin::class.java)
        val transport =
            HttpServletStatelessServerTransport.builder()
                .messageEndpoint("/mcp")
                .jsonMapper(JacksonMcpJsonMapper(mapper))
                .httpHeaderValidator(DefaultServerTransportSecurityValidator.builder().build())
                .maxRequestSize(1024 * 1024)
                .build()
        return ServletRegistrationBean(transport, "/mcp")
    }

    @Bean
    fun mcpServer(mcpServlet: ServletRegistrationBean<HttpServletStatelessServerTransport>): McpStatelessSyncServer =
        McpServer.sync(mcpServlet.servlet)
            .serverInfo("buzzet", "1.0.0")
            .capabilities(ServerCapabilities.builder().tools(false).build())
            .immediateExecution(true)
            .build()
}
