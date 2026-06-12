package io.github.fabb.wigai.mcp.tool;

import io.github.fabb.wigai.common.data.RemotePagesInfo;
import io.github.fabb.wigai.common.logging.StructuredLogger;
import io.github.fabb.wigai.common.validation.ParameterValidator;
import io.github.fabb.wigai.features.DeviceController;
import io.github.fabb.wigai.mcp.McpErrorHandler;
import io.modelcontextprotocol.server.McpServerFeatures;
import io.modelcontextprotocol.server.McpSyncServerExchange;
import io.modelcontextprotocol.spec.McpSchema;
import io.modelcontextprotocol.spec.McpSchema.CallToolRequest;
import com.fasterxml.jackson.annotation.JsonProperty;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiFunction;

/**
 * MCP tool for remote-control page navigation of the user-selected device in Bitwig.
 *
 * <p>Bitwig devices expose their parameters across remote-control pages of 8 controls each
 * (e.g. Polysynth has Osc, Filter, Envelope, LFO pages). The existing
 * get/set_selected_device_parameter tools operate on the currently active page; these tools
 * let an AI enumerate the pages and switch which one is active.</p>
 */
public class DeviceRemotePageTool {

    private static final String GET_PAGES_TOOL = "get_device_remote_pages";
    private static final String SET_PAGE_TOOL = "set_device_remote_page";

    /**
     * Creates a "get_device_remote_pages" tool specification.
     *
     * @param deviceController The controller for device operations
     * @param logger           The structured logger for logging operations
     * @return A SyncToolSpecification for the "get_device_remote_pages" tool
     */
    public static McpServerFeatures.SyncToolSpecification getDeviceRemotePagesSpecification(
            DeviceController deviceController, StructuredLogger logger) {
        var schema = """
            {
              "type": "object",
              "properties": {}
            }""";
        var tool = McpSchema.Tool.builder()
            .name(GET_PAGES_TOOL)
            .description("List the remote-control pages of the user-selected device in Bitwig (page names, currently selected page index, and total page count). Use set_device_remote_page to switch the active page, then get_selected_device_parameters to read that page's parameters.")
            .inputSchema(schema)
            .build();

        BiFunction<McpSyncServerExchange, CallToolRequest, McpSchema.CallToolResult> handler =
            (exchange, req) -> McpErrorHandler.executeWithErrorHandling(
                GET_PAGES_TOOL,
                logger,
                new McpErrorHandler.ToolOperation() {
                    @Override
                    public Object execute() throws Exception {
                        RemotePagesInfo info = deviceController.getDeviceRemotePages();
                        Map<String, Object> responseData = new LinkedHashMap<>();
                        responseData.put("pages", info.pageNames());
                        responseData.put("selected_page_index", info.selectedPageIndex());
                        responseData.put("page_count", info.pageCount());
                        return responseData;
                    }
                }
            );

        return McpServerFeatures.SyncToolSpecification.builder()
            .tool(tool)
            .callHandler(handler)
            .build();
    }

    /**
     * Creates a "set_device_remote_page" tool specification.
     *
     * @param deviceController The controller for device operations
     * @param logger           The structured logger for logging operations
     * @return A SyncToolSpecification for the "set_device_remote_page" tool
     */
    public static McpServerFeatures.SyncToolSpecification setDeviceRemotePageSpecification(
            DeviceController deviceController, StructuredLogger logger) {
        var schema = """
            {
              "type": "object",
              "properties": {
                "page_index": {
                  "type": "integer",
                  "minimum": 0,
                  "description": "The zero-based index of the remote-control page to make active"
                }
              },
              "required": ["page_index"]
            }""";
        var tool = McpSchema.Tool.builder()
            .name(SET_PAGE_TOOL)
            .description("Switch the active remote-control page of the user-selected device in Bitwig (by zero-based index from get_device_remote_pages). After switching, call get_selected_device_parameters in a separate request to read the new page's parameters.")
            .inputSchema(schema)
            .build();

        BiFunction<McpSyncServerExchange, CallToolRequest, McpSchema.CallToolResult> handler =
            (exchange, req) -> McpErrorHandler.executeWithErrorHandling(
                SET_PAGE_TOOL,
                logger,
                new McpErrorHandler.ToolOperation() {
                    @Override
                    public Object execute() throws Exception {
                        SetPageArguments args = parseSetPageArguments(req.arguments());
                        deviceController.setDeviceRemotePage(args.pageIndex());
                        return Map.of(
                            "action", "remote_page_set",
                            "page_index", args.pageIndex(),
                            "message", "Remote-control page " + args.pageIndex() + " selected."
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
     * Parses the arguments for switching the active remote-control page.
     */
    private static SetPageArguments parseSetPageArguments(Map<String, Object> arguments) {
        int pageIndex = ParameterValidator.validateRequiredInteger(arguments, "page_index", SET_PAGE_TOOL);
        return new SetPageArguments(pageIndex);
    }

    /**
     * Data record for validated set page arguments.
     */
    public record SetPageArguments(
        @JsonProperty("page_index") int pageIndex
    ) {}
}
