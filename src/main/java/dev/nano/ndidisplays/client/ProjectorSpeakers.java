package dev.nano.ndidisplays.client;

import com.mojang.logging.LogUtils;
import dev.nano.ndidisplays.ClientConfig;
import dev.nano.ndidisplays.NdiDisplays;
import dev.nano.ndidisplays.block.ProjectorBlockEntity;
import dev.nano.ndidisplays.client.ndi.NdiAudio;
import dev.nano.ndidisplays.client.ndi.NdiManager;
import dev.nano.ndidisplays.client.ndi.NdiStream;
import dev.nano.ndidisplays.client.render.ProjectorLight;
import net.minecraft.client.Minecraft;
import net.minecraft.client.resources.sounds.AbstractTickableSoundInstance;
import net.minecraft.client.resources.sounds.Sound;
import net.minecraft.client.sounds.AudioStream;
import net.minecraft.client.sounds.SoundBufferLibrary;
import net.minecraft.client.sounds.SoundManager;
import net.minecraft.client.sounds.WeighedSoundEvents;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.util.valueproviders.ConstantFloat;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

import org.slf4j.Logger;

import javax.sound.sampled.AudioFormat;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

/**
 * The sound of a projector's NDI source, out of the projector itself. It goes through the game's own
 * sound engine: it fades with distance and follows the Jukebox volume.
 *
 * A source is played once however many projectors show it. Copies of one sound are never quite in step,
 * and cancel each other out; so it is one sound that leans towards whichever projectors are nearest.
 */
public final class ProjectorSpeakers {

    /** The game has about eight channels for streamed sound, and music wants some of them. */
    private static final int MOST = 4;
    private static final int RANGE = 48;
    private static final int CLASSROOM_RANGE = 24;
    private static final long QUIET_MS = 1_500L;
    private static final long RETRY_MS = 1_000L;
    /** Length of a queued piece. It grows on a machine that stutters too much for it. */
    private static int pieceMs = 30;
    private static final int LONGEST_MS = 60;
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final ResourceLocation NAME = new ResourceLocation(NdiDisplays.MODID, "projector_speaker");

    /** What reaches the player of one source. */
    private static final class Heard {
        private double loudest;
        private double sum;
        private Vec3 from = Vec3.ZERO;
        private float volume;
    }

    private static final Map<NdiAudio, Speaker> SPEAKERS = new HashMap<>();

    private ProjectorSpeakers() {
    }

    public static int range(ProjectorBlockEntity be) {
        return be.isClassroom() ? CLASSROOM_RANGE : RANGE;
    }

    /** How many are playing right now. */
    public static int playing() {
        SoundManager sounds = Minecraft.getInstance().getSoundManager();
        return (int) SPEAKERS.values().stream().filter(sounds::isActive).count();
    }

    public static void tick() {
        Minecraft mc = Minecraft.getInstance();
        Level level = mc.level;
        Vec3 ear = mc.gameRenderer.getMainCamera().getPosition();
        Map<String, Heard> sources = new HashMap<>();
        if (level != null && ClientConfig.PROJECTOR_SOUND.get()) {
            for (ProjectorBlockEntity be : ProjectorBlockEntity.inClientLevel(level)) {
                hear(sources, be, Vec3.atLowerCornerOf(be.getBlockPos()).add(be.lens()), ear);
            }
            ProjectorLight.forEachRiding((be, at) -> hear(sources, be, at, ear));
        }
        List<Map.Entry<String, Heard>> loudest = new ArrayList<>(sources.entrySet());
        loudest.sort(Comparator.comparingDouble(e -> -e.getValue().loudest));

        Map<NdiAudio, Speaker> before = new HashMap<>(SPEAKERS);
        SPEAKERS.clear();
        for (Map.Entry<String, Heard> source : loudest) {
            if (SPEAKERS.size() >= MOST) {
                break;
            }
            NdiStream stream = NdiManager.acquire(source.getKey());
            if (stream == null) {
                continue;
            }
            NdiAudio audio = stream.listen();
            if (!audio.heard(QUIET_MS)) {
                continue;
            }
            Speaker speaker = before.remove(audio);
            boolean start = speaker == null
                    || speaker.done(mc) && System.currentTimeMillis() - speaker.startedAt > RETRY_MS;
            if (start) {
                if (speaker != null && !speaker.isStopped() && pieceMs < LONGEST_MS) {
                    pieceMs += 10;
                    LOGGER.debug("Projector sound broke off, now in pieces of {} ms", pieceMs);
                }
                speaker = new Speaker(audio);
            }
            speaker.place(source.getValue(), ear);
            if (start) {
                mc.getSoundManager().play(speaker);
            }
            SPEAKERS.put(audio, speaker);
        }
        before.values().forEach(Speaker::end);
    }

    private static void hear(Map<String, Heard> sources, ProjectorBlockEntity be, Vec3 at, Vec3 ear) {
        if (!be.hasSpeaker() || be.getTestPattern() != 0 || be.getSourceName().isBlank()) {
            return;
        }
        double distance = at.distanceTo(ear);
        double near = 1.0 - distance / range(be);
        double loud = be.getVolume() * near * near; // drops fast at first, as from a real speaker
        if (near <= 0.0 || loud <= 0.0) {
            return;
        }
        Heard heard = sources.computeIfAbsent(be.getSourceName(), k -> new Heard());
        heard.from = heard.from.add(at.subtract(ear).normalize().scale(loud));
        heard.sum += loud;
        heard.loudest = Math.max(heard.loudest, loud);
        heard.volume = Math.max(heard.volume, be.getVolume());
    }

    private static final class Speaker extends AbstractTickableSoundInstance {
        private final NdiAudio audio;
        private final long startedAt = System.currentTimeMillis();

        Speaker(NdiAudio audio) {
            super(SoundEvent.createVariableRangeEvent(NAME), SoundSource.RECORDS, RandomSource.create());
            this.audio = audio;
        }

        /** In its direction, as far off as it takes the engine to play it that loud. */
        void place(Heard heard, Vec3 ear) {
            Vec3 way = heard.from.scale(1.0 / heard.sum);
            // from all around: overhead, so that it crosses from one side to the other without a jump
            way = way.add(0.0, Math.sqrt(Math.max(0.0, 1.0 - way.lengthSqr())), 0.0);
            Vec3 at = ear.add(way.normalize().scale((1.0 - heard.loudest / heard.volume) * RANGE));
            x = at.x;
            y = at.y;
            z = at.z;
            volume = heard.volume;
        }

        void end() {
            stop();
        }

        /** Whether the engine has let go of it: a long hitch, a new sound device, or no channel was free. */
        boolean done(Minecraft mc) {
            return isStopped() || System.currentTimeMillis() - startedAt > 500L && !mc.getSoundManager().isActive(this);
        }

        @Override
        public void tick() {
        }

        /** There is no file behind it, so nothing to look up. */
        @Override
        public WeighedSoundEvents resolve(SoundManager manager) {
            sound = new Sound(NAME.toString(), ConstantFloat.of(1.0F), ConstantFloat.of(1.0F), 1, Sound.Type.FILE,
                    true, false, RANGE);
            return new WeighedSoundEvents(NAME, null);
        }

        @Override
        public CompletableFuture<AudioStream> getStream(SoundBufferLibrary library, Sound of, boolean looping) {
            return CompletableFuture.completedFuture(new Feed(audio));
        }
    }

    /**
     * The game keeps four pieces queued and refills them once a tick, so their length is what sound
     * lags by. Longer would trail the picture more, shorter would break up
     * whenever the game stutters. It must never come up empty, or the engine takes the sound for finished.
     */
    private static final class Feed implements AudioStream {
        private static final AudioFormat FORMAT = new AudioFormat(NdiAudio.OUT_RATE, 16, 1, true, false);
        private static final int QUEUED = 4;
        private final NdiAudio.Reader reader;
        private final float[] piece = new float[NdiAudio.OUT_RATE / 1000 * pieceMs];
        private int first;

        Feed(NdiAudio audio) {
            reader = audio.new Reader();
        }

        @Override
        public AudioFormat getFormat() {
            return FORMAT;
        }

        @Override
        public ByteBuffer read(int size) {
            ByteBuffer out = ByteBuffer.allocateDirect(piece.length * 2).order(ByteOrder.nativeOrder());
            if (first < QUEUED) {
                first++; // all asked for at once, long before there is that much to play
            } else {
                reader.read(piece);
                for (int i = 0; i < piece.length; i++) {
                    out.putShort(i * 2, (short) Math.round(piece[i] * 32767.0F));
                }
            }
            return out;
        }

        @Override
        public void close() {
        }
    }
}
