package dev.riftevents.core;

public enum RiftState {
    /** Portal is open, nobody has entered yet. */
    OPEN,
    /** First player entered; arena is being prepared / start delay running. */
    STARTING,
    /** Challenges are running. */
    ACTIVE,
    COMPLETED,
    FAILED,
    /** Portal closed unused, or everybody abandoned the rift. */
    EXPIRED,
    CANCELLED;

    public boolean isTerminal() {
        return this == COMPLETED || this == FAILED || this == EXPIRED || this == CANCELLED;
    }
}
