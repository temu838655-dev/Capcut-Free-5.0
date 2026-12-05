package dev.capcap.mobile;

import android.content.Context;
import android.net.Uri;
import androidx.media3.common.Effect;
import androidx.media3.common.MediaItem;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.ChannelMixingAudioProcessor;
import androidx.media3.common.audio.ChannelMixingMatrix;
import androidx.media3.transformer.Composition;
import androidx.media3.transformer.EditedMediaItem;
import androidx.media3.transformer.EditedMediaItemSequence;
import androidx.media3.transformer.Effects;
import androidx.media3.transformer.ExportException;
import androidx.media3.transformer.ExportResult;
import androidx.media3.transformer.ProgressHolder;
import androidx.media3.transformer.Transformer;
import com.google.common.collect.ImmutableList;
import java.io.File;
import java.util.List;

/** Media3 export without any UI. Every method must be called on the main thread. */
@androidx.annotation.OptIn(markerClass = androidx.media3.common.util.UnstableApi.class)
public final class HeadlessMix {
    public interface Listener {
        void onDone();

        void onFailed(String message);
    }

    public static final class Request {
        public Uri video;
        /** Null keeps only the original soundtrack. */
        public File voice;
        public File output;
        /** Null or blank means no burned-in captions. */
        public String captions;
        /** Cues used to lower the original audio; null or blank disables ducking. */
        public String duckCues;
        public float originalGain = 1f;
        public float voiceGain = 1f;
        public int height;
        public int captionSize = 32;
        public int captionColor = 0xffffffff;
        public int captionPosition;
        public boolean captionBackground = true;
    }

    private final Transformer transformer;

    private HeadlessMix(Transformer transformer) {
        this.transformer = transformer;
    }

    public static HeadlessMix start(Context context, Request request, Listener listener) {
        ImmutableList.Builder<Effect> video = ImmutableList.builder();
        if (request.height != 0) video.add(androidx.media3.effect.Presentation.createForHeight(request.height));
        if (request.captions != null && !request.captions.trim().isEmpty()) {
            video.add(new androidx.media3.effect.OverlayEffect(ImmutableList.of(new CaptionOverlay(
                    Srt.parse(request.captions), request.captionSize, request.captionColor,
                    request.captionPosition, request.captionBackground))));
        }
        List<Srt.Cue> ducking = request.duckCues == null ? null : Srt.parse(request.duckCues);
        ImmutableList<AudioProcessor> originalAudio = ducking == null || ducking.isEmpty()
                ? ImmutableList.<AudioProcessor>of(gain(request.originalGain))
                : ImmutableList.<AudioProcessor>of(new DuckProcessor(ducking, request.originalGain));
        EditedMediaItem original = new EditedMediaItem.Builder(MediaItem.fromUri(request.video))
                .setEffects(new Effects(originalAudio, video.build()))
                .build();

        ImmutableList.Builder<EditedMediaItemSequence> sequences = ImmutableList.builder();
        sequences.add(new EditedMediaItemSequence(ImmutableList.of(original)));
        if (request.voice != null) {
            EditedMediaItem voice = new EditedMediaItem.Builder(MediaItem.fromUri(Uri.fromFile(request.voice)))
                    .setRemoveVideo(true)
                    .setEffects(new Effects(
                            ImmutableList.<AudioProcessor>of(gain(request.voiceGain)), ImmutableList.<Effect>of()))
                    .build();
            sequences.add(new EditedMediaItemSequence(ImmutableList.of(voice)));
        }
        Transformer transformer = new Transformer.Builder(context.getApplicationContext())
                .addListener(new Transformer.Listener() {
                    @Override
                    public void onCompleted(Composition composition, ExportResult result) {
                        listener.onDone();
                    }

                    @Override
                    public void onError(Composition composition, ExportResult result, ExportException error) {
                        String message = error.getMessage();
                        listener.onFailed(message == null ? error.getClass().getSimpleName() : message);
                    }
                })
                .build();
        transformer.start(new Composition.Builder(sequences.build()).build(), request.output.getAbsolutePath());
        return new HeadlessMix(transformer);
    }

    /** Percent complete, or -1 while unknown. */
    public int progress() {
        ProgressHolder holder = new ProgressHolder();
        return transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE ? holder.progress : -1;
    }

    public void cancel() {
        transformer.cancel();
    }

    private static ChannelMixingAudioProcessor gain(float value) {
        ChannelMixingAudioProcessor processor = new ChannelMixingAudioProcessor();
        processor.putChannelMixingMatrix(ChannelMixingMatrix.create(1, 1).scaleBy(value));
        processor.putChannelMixingMatrix(ChannelMixingMatrix.create(2, 2).scaleBy(value));
        return processor;
    }
}
