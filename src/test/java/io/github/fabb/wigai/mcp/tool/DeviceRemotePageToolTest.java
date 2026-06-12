package io.github.fabb.wigai.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.fabb.wigai.common.Logger;
import io.github.fabb.wigai.common.data.RemotePagesInfo;
import io.github.fabb.wigai.common.error.BitwigApiException;
import io.github.fabb.wigai.common.error.ErrorCode;
import io.github.fabb.wigai.mcp.McpErrorHandler;
import io.github.fabb.wigai.common.logging.StructuredLogger;
import io.github.fabb.wigai.features.DeviceController;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Unit tests for DeviceRemotePageTool (remote-control page navigation).
 */
class DeviceRemotePageToolTest {

    @Mock
    private DeviceController deviceController;
    @Mock
    private StructuredLogger structuredLogger;
    @Mock
    private Logger baseLogger;
    @Mock
    private StructuredLogger.TimedOperation timedOperation;

    @BeforeEach
    void setUp() {
        MockitoAnnotations.openMocks(this);
        when(structuredLogger.getBaseLogger()).thenReturn(baseLogger);
        when(structuredLogger.generateOperationId()).thenReturn("op-123");
        when(structuredLogger.startTimedOperation(any(), any(), any())).thenReturn(timedOperation);
    }

    @Test
    void testGetDeviceRemotePagesSpecification() {
        McpServerFeatures.SyncToolSpecification spec = DeviceRemotePageTool.getDeviceRemotePagesSpecification(deviceController, structuredLogger);

        assertNotNull(spec);
        assertNotNull(spec.tool());
        assertEquals("get_device_remote_pages", spec.tool().name());
        assertTrue(spec.tool().description().contains("page"));
        assertNotNull(spec.tool().inputSchema());
    }

    @Test
    void testSetDeviceRemotePageSpecification() {
        McpServerFeatures.SyncToolSpecification spec = DeviceRemotePageTool.setDeviceRemotePageSpecification(deviceController, structuredLogger);

        assertNotNull(spec);
        assertNotNull(spec.tool());
        assertEquals("set_device_remote_page", spec.tool().name());
        assertTrue(spec.tool().description().contains("page"));
        assertNotNull(spec.tool().inputSchema());
    }

    @Test
    void testGetDeviceRemotePagesSuccessResponseFormat() throws Exception {
        // Arrange: Mock remote pages response
        RemotePagesInfo mockInfo = new RemotePagesInfo(
            List.of("Osc", "Filter", "Envelope", "LFO"),
            1,
            4
        );

        // Act: Simulate what the tool does - build response data structure
        Map<String, Object> responseData = new LinkedHashMap<>();
        responseData.put("pages", mockInfo.pageNames());
        responseData.put("selected_page_index", mockInfo.selectedPageIndex());
        responseData.put("page_count", mockInfo.pageCount());

        McpSchema.CallToolResult result = McpErrorHandler.createSuccessResponse(responseData);

        // Assert: Validate object response format
        JsonNode dataNode = McpResponseTestUtils.validateObjectResponse(result);
        assertTrue(dataNode.has("pages"));
        assertTrue(dataNode.has("selected_page_index"));
        assertTrue(dataNode.has("page_count"));

        JsonNode pagesNode = dataNode.get("pages");
        assertTrue(pagesNode.isArray());
        assertEquals(4, pagesNode.size());
        assertEquals("Osc", pagesNode.get(0).asText());
        assertEquals("Filter", pagesNode.get(1).asText());
        assertEquals(1, dataNode.get("selected_page_index").asInt());
        assertEquals(4, dataNode.get("page_count").asInt());
    }

    @Test
    void testSetDeviceRemotePageSuccessResponseFormat() throws Exception {
        // Arrange: Mock successful page switch
        doNothing().when(deviceController).setDeviceRemotePage(2);

        // Act: Simulate what the tool does
        Map<String, Object> responseData = Map.of(
            "action", "remote_page_set",
            "page_index", 2,
            "message", "Remote-control page 2 selected."
        );
        McpSchema.CallToolResult result = McpErrorHandler.createSuccessResponse(responseData);

        // Assert: Validate action response format
        JsonNode dataNode = McpResponseTestUtils.validateActionResponse(result, "remote_page_set");
        assertEquals(2, dataNode.get("page_index").asInt());
        assertEquals("Remote-control page 2 selected.", dataNode.get("message").asText());
    }

    @Test
    void testRemotePageErrorResponseFormat() throws Exception {
        // Test error response format when no device is selected
        BitwigApiException exception = new BitwigApiException(
            ErrorCode.DEVICE_NOT_SELECTED,
            "set_device_remote_page",
            "No device is currently selected"
        );

        McpSchema.CallToolResult result = McpErrorHandler.createErrorResponse(exception, structuredLogger);

        JsonNode errorNode = McpResponseTestUtils.validateErrorResponse(result);
        assertEquals("DEVICE_NOT_SELECTED", errorNode.get("code").asText());
        assertEquals("No device is currently selected", errorNode.get("message").asText());
        assertEquals("set_device_remote_page", errorNode.get("operation").asText());
    }
}
