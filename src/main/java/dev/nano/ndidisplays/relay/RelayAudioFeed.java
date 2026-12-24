package dev.nano.ndidisplays.relay;

import dev.nano.ndidisplays.net.RelayAudioPacket;

import java.util.function.Consumer;

/** Packs what a source sounds like for the relay. While it is silent nothing is sent. */
public final class RelayAudioFeed {

    private final String name;
    private final RelayAudio.Gate gate = new RelayAudio.Gate();
    private final RelayAudio.Encoder encoder = new RelayAudio.Encoder();

    public RelayAudioFeed(String name) {
        this.name = name;
    }

    public void pass(RelayAudio.Mono sound, Consumer<RelayAudioPacket> out) {
        float[] samples = sound.samples();
        if (!gate.open(samples, System.currentTimeMillis())) {
            return;
        }
        for (int from = 0; from < samples.length; from += RelayAudio.BLOCK) {
            out.accept(new RelayAudioPacket(name, sound.rate(),
                    encoder.encode(samples, from, Math.min(RelayAudio.BLOCK, samples.length - from))));
        }
    }
}
