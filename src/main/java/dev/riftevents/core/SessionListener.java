package dev.riftevents.core;

import dev.riftevents.challenge.Challenge;

public interface SessionListener {
    void onStateChanged(RiftSession session, RiftState from, RiftState to);

    void onChallengeStarted(RiftSession session, int index, Challenge challenge);

    void onChallengeCompleted(RiftSession session, int index, Challenge challenge);
}
