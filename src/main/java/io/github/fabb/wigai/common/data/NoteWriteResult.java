package io.github.fabb.wigai.common.data;

/**
 * Record representing the result of writing a single MIDI note into a clip.
 * Mirrors {@link ParameterSettingResult} for per-item batch reporting.
 *
 * @param step       The step index that was attempted
 * @param pitch      The MIDI pitch that was attempted
 * @param status     "success" or "error"
 * @param error_code Error code if status is "error" (null for success)
 * @param message    Success message or error description (null for plain success)
 */
public record NoteWriteResult(
    int step,
    int pitch,
    String status,
    String error_code,
    String message
) {}
