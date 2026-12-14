package dev.hallonia.spike.core;

/**
 * Which way something faces: yaw and pitch, in the game's degrees. Yaw 0 faces +Z and turns towards -X as it grows;
 * pitch 0 is level, and grows looking down. Floats, as the game holds them on both platforms, so the arithmetic on them
 * is the game's own to the last bit.
 */
public record Facing(float yaw, float pitch) {
}
