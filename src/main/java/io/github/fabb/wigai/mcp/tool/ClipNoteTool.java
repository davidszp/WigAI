package io.github.fabb.wigai.mcp.tool;

import io.github.fabb.wigai.common.data.NoteData;
import io.github.fabb.wigai.common.data.NoteWriteResult;
import io.github.fabb.wigai.common.logging.StructuredLogger;
import io.github.fabb.wigai.common.validation.ParameterValidator;
import io.github.fabb.wigai.features.ClipSceneController;
import io.github.fabb.wigai.mcp.McpErrorHandler;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.server.McpSyncServerExchange;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiFunction;

/**
 * MCP tools for writing MIDI notes into Bitwig launcher clips (step-grid model).
 *
 * <p>Usage is two-step because the writable cursor clip follows the selected slot and
 * selection propagates on the host's next update cycle:
 * <ol>
 *   <li>{@code create_clip} — create + select an empty clip in a track slot.</li>
 *   <li>{@code write_notes} — write notes into the now-selected clip (a SEPARATE request).</li>
 * </ol>
 */
public class ClipNoteTool {

    private static final String CREATE_CLIP_TOOL = "create_clip";
    private static final String WRITE_NOTES_TOOL = "write_notes";
    private static final String CLEAR_CLIP_TOOL = "clear_clip";

    private static final int MAX_STEP_INDEX = 255; // matches Constants.MAX_CLIP_STEPS (256) - 1

    /**
     * Creates a "create_clip" tool specification.
     */
    public static McpServerFeatures.SyncToolSpecification createClipSpecification(
            ClipSceneController clipSceneController, StructuredLogger logger) {
        var schema = """
            {
              "type": "object",
              "properties": {
                "track_name": {
                  "type": "string",
                  "description": "Track to create the clip on. Omit to use the currently selected track."
                },
                "clip_index": {
                  "type": "integer",
                  "minimum": 0,
                  "description": "Zero-based clip slot index"
                },
                "length_beats": {
                  "type": "integer",
                  "minimum": 1,
                  "description": "Length of a newly created clip in beats (default 4)"
                }
              },
              "required": ["clip_index"]
            }""";
        var tool = McpSchema.Tool.builder()
            .name(CREATE_CLIP_TOOL)
            .description("Create (if needed) and select an empty launcher clip in a track slot, ready for note writing. Call write_notes in a SEPARATE request afterwards (the clip selection updates between calls).")
            .inputSchema(schema)
            .build();

        BiFunction<McpSyncServerExchange, CallToolRequest, McpSchema.CallToolResult> handler =
            (exchange, req) -> McpErrorHandler.executeWithErrorHandling(
                CREATE_CLIP_TOOL,
                logger,
                new McpErrorHandler.ToolOperation() {
                    @Override
                    public Object execute() throws Exception {
                        Map<String, Object> args = req.arguments();
                        int clipIndex = ParameterValidator.validateRequiredInteger(args, "clip_index", CREATE_CLIP_TOOL);
                        clipIndex = ParameterValidator.validateRange(clipIndex, 0, Integer.MAX_VALUE, "clip_index", CREATE_CLIP_TOOL);
                        String trackName = optionalString(args, "track_name");
                        int lengthBeats = optionalInt(args, "length_beats", 4);
                        lengthBeats = ParameterValidator.validateRange(lengthBeats, 1, Integer.MAX_VALUE, "length_beats", CREATE_CLIP_TOOL);

                        clipSceneController.createClip(trackName, clipIndex, lengthBeats);
                        return Map.of(
                            "action", "clip_created",
                            "clip_index", clipIndex,
                            "length_beats", lengthBeats,
                            "message", "Clip ready at slot " + clipIndex + (trackName != null ? " on '" + trackName + "'" : " on selected track") + "."
                        );
                    }
                }
            );

        return McpServerFeatures.SyncToolSpecification.builder()
            .tool(tool)
            .callHandler(handler)
            .build();
    }

    /**
     * Creates a "write_notes" tool specification.
     */
    public static McpServerFeatures.SyncToolSpecification writeNotesSpecification(
            ClipSceneController clipSceneController, StructuredLogger logger) {
        var schema = """
            {
              "type": "object",
              "properties": {
                "step_size": {
                  "type": "number",
                  "minimum": 0.0,
                  "description": "Grid resolution in beats (default 0.25 = 1/16 note)"
                },
                "clear_existing": {
                  "type": "boolean",
                  "description": "Clear existing notes before writing (default true)"
                },
                "notes": {
                  "type": "array",
                  "minItems": 1,
                  "items": {
                    "type": "object",
                    "properties": {
                      "step": {
                        "type": "integer",
                        "minimum": 0,
                        "description": "Step index; start time = step * step_size beats"
                      },
                      "pitch": {
                        "type": "integer",
                        "minimum": 0,
                        "maximum": 127,
                        "description": "MIDI note number (0-127, 60 = middle C)"
                      },
                      "velocity": {
                        "type": "integer",
                        "minimum": 1,
                        "maximum": 127,
                        "description": "MIDI velocity (1-127)"
                      },
                      "length": {
                        "type": "number",
                        "minimum": 0.0,
                        "description": "Note duration in beats"
                      }
                    },
                    "required": ["step", "pitch", "velocity", "length"]
                  },
                  "description": "Notes to write into the selected clip"
                }
              },
              "required": ["notes"]
            }""";
        var tool = McpSchema.Tool.builder()
            .name(WRITE_NOTES_TOOL)
            .description("Write MIDI notes into the currently selected clip as a step grid. Requires a clip selected first (call create_clip). pitch/velocity are 0-127; step start time = step * step_size beats.")
            .inputSchema(schema)
            .build();

        BiFunction<McpSyncServerExchange, CallToolRequest, McpSchema.CallToolResult> handler =
            (exchange, req) -> McpErrorHandler.executeWithErrorHandling(
                WRITE_NOTES_TOOL,
                logger,
                new McpErrorHandler.ToolOperation() {
                    @Override
                    public Object execute() throws Exception {
                        Map<String, Object> args = req.arguments();
                        double stepSize = optionalDouble(args, "step_size", 0.25);
                        stepSize = ParameterValidator.validateRange(stepSize, 0.0001, 64.0, "step_size", WRITE_NOTES_TOOL);
                        boolean clearExisting = optionalBoolean(args, "clear_existing", true);
                        List<NoteData> notes = parseNotes(args);

                        List<NoteWriteResult> results = clipSceneController.writeNotes(stepSize, clearExisting, notes);

                        List<Map<String, Object>> resultsArray = new ArrayList<>();
                        for (NoteWriteResult r : results) {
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
                        long ok = results.stream().filter(r -> "success".equals(r.status())).count();
                        long failed = results.size() - ok;
                        return Map.of(
                            "action", "notes_written",
                            "results", resultsArray,
                            "message", "Wrote " + ok + " note(s), " + failed + " failed."
                        );
                    }
                }
            );

        return McpServerFeatures.SyncToolSpecification.builder()
            .tool(tool)
            .callHandler(handler)
            .build();
    }

    /**
     * Creates a "clear_clip" tool specification.
     */
    public static McpServerFeatures.SyncToolSpecification clearClipSpecification(
            ClipSceneController clipSceneController, StructuredLogger logger) {
        var schema = """
            {
              "type": "object",
              "properties": {}
            }""";
        var tool = McpSchema.Tool.builder()
            .name(CLEAR_CLIP_TOOL)
            .description("Clear all notes from the currently selected clip.")
            .inputSchema(schema)
            .build();

        BiFunction<McpSyncServerExchange, CallToolRequest, McpSchema.CallToolResult> handler =
            (exchange, req) -> McpErrorHandler.executeWithErrorHandling(
                CLEAR_CLIP_TOOL,
                logger,
                new McpErrorHandler.ToolOperation() {
                    @Override
                    public Object execute() throws Exception {
                        clipSceneController.clearClip();
                        return Map.of(
                            "action", "clip_cleared",
                            "message", "Selected clip cleared."
                        );
                    }
                }
            );

        return McpServerFeatures.SyncToolSpecification.builder()
            .tool(tool)
            .callHandler(handler)
            .build();
    }

    // ---- argument parsing helpers ----

    @SuppressWarnings("unchecked")
    private static List<NoteData> parseNotes(Map<String, Object> arguments) {
        Object notesObj = ParameterValidator.validateRequired(arguments, "notes", WRITE_NOTES_TOOL);
        if (!(notesObj instanceof List)) {
            throw new IllegalArgumentException("'notes' must be an array");
        }
        List<Object> notesArray = (List<Object>) notesObj;
        if (notesArray.isEmpty()) {
            throw new IllegalArgumentException("'notes' array cannot be empty");
        }

        List<NoteData> notes = new ArrayList<>();
        for (Object noteObj : notesArray) {
            if (!(noteObj instanceof Map)) {
                throw new IllegalArgumentException("Each note entry must be an object");
            }
            Map<String, Object> noteMap = (Map<String, Object>) noteObj;

            int step = ParameterValidator.validateRequiredInteger(noteMap, "step", WRITE_NOTES_TOOL);
            step = ParameterValidator.validateRange(step, 0, MAX_STEP_INDEX, "step", WRITE_NOTES_TOOL);

            int pitch = ParameterValidator.validateRequiredInteger(noteMap, "pitch", WRITE_NOTES_TOOL);
            pitch = ParameterValidator.validateRange(pitch, 0, 127, "pitch", WRITE_NOTES_TOOL);

            int velocity = ParameterValidator.validateRequiredInteger(noteMap, "velocity", WRITE_NOTES_TOOL);
            velocity = ParameterValidator.validateRange(velocity, 1, 127, "velocity", WRITE_NOTES_TOOL);

            double length = ParameterValidator.validateRequiredDouble(noteMap, "length", WRITE_NOTES_TOOL);
            length = ParameterValidator.validateRange(length, 0.0001, 1024.0, "length", WRITE_NOTES_TOOL);

            notes.add(new NoteData(step, pitch, velocity, length));
        }
        return notes;
    }

    private static String optionalString(Map<String, Object> args, String key) {
        Object v = args.get(key);
        return (v instanceof String && !((String) v).trim().isEmpty()) ? (String) v : null;
    }

    private static int optionalInt(Map<String, Object> args, String key, int def) {
        Object v = args.get(key);
        return (v instanceof Number) ? ((Number) v).intValue() : def;
    }

    private static double optionalDouble(Map<String, Object> args, String key, double def) {
        Object v = args.get(key);
        return (v instanceof Number) ? ((Number) v).doubleValue() : def;
    }

    private static boolean optionalBoolean(Map<String, Object> args, String key, boolean def) {
        Object v = args.get(key);
        return (v instanceof Boolean) ? (Boolean) v : def;
    }
}
