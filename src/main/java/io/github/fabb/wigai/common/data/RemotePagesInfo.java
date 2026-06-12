package io.github.fabb.wigai.common.data;

import java.util.List;

/**
 * Record representing the remote-control pages of the currently selected device.
 * Used in MCP responses for remote-control page navigation queries.
 */
public record RemotePagesInfo(
    List<String> pageNames,   // Ordered list of page names (may be empty when no device)
    int selectedPageIndex,    // Index of the currently active page, or -1 when no device
    int pageCount             // Total number of pages, or 0 when no device
) {}
