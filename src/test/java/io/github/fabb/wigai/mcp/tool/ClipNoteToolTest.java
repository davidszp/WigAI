package io.github.fabb.wigai.mcp.tool;

import com.fasterxml.jackson.databind.JsonNode;
import io.github.fabb.wigai.common.Logger;
import io.github.fabb.wigai.common.data.NoteWriteResult;
import io.github.fabb.wigai.common.error.BitwigApiException;
import io.github.fabb.wigai.common.error.ErrorCode;
import io.github.fabb.wigai.mcp.McpErrorHandler;
import io.github.fabb.wigai.common.logging.StructuredLogger;
import io.github.fabb.wigai.features.ClipSceneController;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.spec.McpSchema;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.Mock;
import org.mockito.MockitoAnnotations;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Unit tests for ClipNoteTool (MIDI note writing).
 */
class ClipNoteToolTest {

    @Mock
    private ClipSceneController clipSceneController;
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
    void testCreateClipSpecification() {
        McpServerFeatures.SyncToolSpecification spec = ClipNoteTool.createClipSpecification(clipSceneController, structuredLogger);
        assertNotNull(spec);
        assertNotNull(spec.tool());
        assertEquals("create_clip", spec.tool().name());
        assertTrue(spec.tool().description().contains("clip"));
        assertNotNull(spec.tool().inputSchema());
    }

    @Test
    void testWriteNotesSpecification() {
        McpServerFeatures.SyncToolSpecification spec = ClipNoteTool.writeNotesSpecification(clipSceneController, structuredLogger);
        assertNotNull(spec);
        assertNotNull(spec.tool());
        assertEquals("write_notes", spec.tool().name());
        assertTrue(spec.tool().description().contains("note"));
        assertNotNull(spec.tool().inputSchema());
    }

    @Test
    void testClearClipSpecification() {
        McpServerFeatures.SyncToolSpecification spec = ClipNoteTool.clearClipSpecification(clipSceneController, structuredLogger);
        assertNotNull(spec);
        assertNotNull(spec.tool());
        assertEquals("clear_clip", spec.tool().name());
        assertNotNull(spec.tool().inputSchema());
    }

    @Test
    void testCreateClipSuccessResponseFormat() throws Exception {
        // Act: Simulate what the tool builds on success
        Map<String, Object> responseData = Map.of(
            "action", "clip_created",
            "clip_index", 0,
            "length_beats", 4,
            "message", "Clip ready at slot 0 on selected track."
        );
        McpSchema.CallToolResult result = McpErrorHandler.createSuccessResponse(responseData);

        JsonNode dataNode = McpResponseTestUtils.validateActionResponse(result, "clip_created");
        assertEquals(0, dataNode.get("clip_index").asInt());
        assertEquals(4, dataNode.get("length_beats").asInt());
    }

    @Test
    void testWriteNotesSuccessResponseFormat() throws Exception {
        // Arrange: per-note results (one success, one error)
        List<NoteWriteResult> mockResults = List.of(
            new NoteWriteResult(0, 60, "success", null, null),
            new NoteWriteResult(4, 67, "error", "OPERATION_FAILED", "out of range")
        );

        // Act: Simulate what the tool does to shape the response
        List<Map<String, Object>> resultsArray = new ArrayList<>();
        for (NoteWriteResult r : mockResults) {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("step", r.step());
            m.put("pitch", r.pitch());
            m.put("status", r.status());
            if (!"success".equals(r.status())) {
                m.put("error_code", r.error_code());
                m.put("message", r.message());
            }
            resultsArray.add(m);
        }
        long ok = mockResults.stream().filter(r -> "success".equals(r.status())).count();
        long failed = mockResults.size() - ok;
        Map<String, Object> responseData = Map.of(
            "action", "notes_written",
            "results", resultsArray,
            "message", "Wrote " + ok + " note(s), " + failed + " failed."
        );
        McpSchema.CallToolResult result = McpErrorHandler.createSuccessResponse(responseData);

        JsonNode dataNode = McpResponseTestUtils.validateActionResponse(result, "notes_written");
        JsonNode resultsNode = dataNode.get("results");
        assertTrue(resultsNode.isArray());
        assertEquals(2, resultsNode.size());
        assertEquals(60, resultsNode.get(0).get("pitch").asInt());
        assertEquals("success", resultsNode.get(0).get("status").asText());
        assertEquals("error", resultsNode.get(1).get("status").asText());
        assertEquals("OPERATION_FAILED", resultsNode.get(1).get("error_code").asText());
    }

    @Test
    void testWriteNotesNoClipErrorResponseFormat() throws Exception {
        BitwigApiException exception = new BitwigApiException(
            ErrorCode.CLIP_NOT_FOUND,
            "write_notes",
            "No clip is currently selected; call create_clip first"
        );
        McpSchema.CallToolResult result = McpErrorHandler.createErrorResponse(exception, structuredLogger);

        JsonNode errorNode = McpResponseTestUtils.validateErrorResponse(result);
        assertEquals("CLIP_NOT_FOUND", errorNode.get("code").asText());
        assertEquals("write_notes", errorNode.get("operation").asText());
    }
}
