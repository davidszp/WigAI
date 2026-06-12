package io.github.fabb.wigai.common.data;

/**
 * Record representing a single MIDI note to write into a clip's step grid.
 *
 * @param step     Zero-based step index along the grid (time = step * stepSize beats)
 * @param pitch    MIDI note number (0-127)
 * @param velocity MIDI velocity (1-127; 0 would clear the step, so it is disallowed)
 * @param length   Note duration in beats (> 0)
 */
public record NoteData(
    int step,
    int pitch,
    int velocity,
    double length
) {}
