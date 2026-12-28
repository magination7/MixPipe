package org.schabi.newpipe.player;

import android.app.Instrumentation;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.content.SharedPreferences;
import android.net.Uri;
import android.os.IBinder;
import android.os.SystemClock;

import androidx.preference.PreferenceManager;
import androidx.test.platform.app.InstrumentationRegistry;

import com.google.android.exoplayer2.ExoPlaybackException;
import com.google.android.exoplayer2.ExoPlayer;
import com.google.android.exoplayer2.PlaybackException;
import com.google.android.exoplayer2.source.ProgressiveMediaSource;
import com.google.android.exoplayer2.upstream.DataSpec;
import com.google.android.exoplayer2.upstream.DefaultBandwidthMeter;
import com.google.android.exoplayer2.upstream.HttpDataSource;

import org.junit.Assume;
import org.junit.Test;
import org.schabi.newpipe.R;
import org.schabi.newpipe.extractor.MediaFormat;
import org.schabi.newpipe.extractor.ServiceList;
import org.schabi.newpipe.extractor.services.youtube.ItagItem;
import org.schabi.newpipe.extractor.stream.AudioStream;
import org.schabi.newpipe.extractor.stream.StreamInfo;
import org.schabi.newpipe.extractor.stream.StreamType;
import org.schabi.newpipe.extractor.stream.VideoStream;
import org.schabi.newpipe.player.helper.PlayerDataSource;
import org.schabi.newpipe.player.playqueue.PlayQueueItem;
import org.schabi.newpipe.player.playqueue.SinglePlayQueue;
import org.schabi.newpipe.player.resolver.VideoPlaybackResolver;
import org.schabi.newpipe.util.ExtractorHelper;
import org.schabi.newpipe.util.InfoCache;
import org.schabi.newpipe.util.NavigationHelper;

import java.io.File;
import java.io.FileOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.function.BooleanSupplier;

import io.reactivex.rxjava3.core.Single;

import static org.junit.Assert.assertTrue;

/** Runs on a disposable emulator. Network playback requires an explicit youtubeId. */
public final class CrossfadePlaybackTest {
    private final Instrumentation driver = InstrumentationRegistry.getInstrumentation();
    private final Context context = driver.getTargetContext();
    private volatile PlayerService service;
    private Player player;
    private ExoPlayer first;
    private ExoPlayer second;
    private ExoPlayer third;
    private ExoPlayer preloaded;
    private long pausedPosition;

    private final ServiceConnection connection = new ServiceConnection() {
        @Override
        public void onServiceConnected(final ComponentName name, final IBinder binder) {
            service = ((PlayerService.LocalBinder) binder).getService();
        }

        @Override
        public void onServiceDisconnected(final ComponentName name) {
            service = null;
        }
    };

    private PlayQueueItem tone(final int hz) throws Exception {
        final int rate = 16000;
        final int seconds = hz == 330 ? 65 : 34;
        final int length = rate * seconds * 2;
        final ByteBuffer wave = ByteBuffer.allocate(44 + length).order(ByteOrder.LITTLE_ENDIAN);
        wave.putInt(0x46464952).putInt(36 + length).putInt(0x45564157).putInt(0x20746d66)
                .putInt(16).putShort((short) 1).putShort((short) 1).putInt(rate)
                .putInt(rate * 2).putShort((short) 2).putShort((short) 16)
                .putInt(0x61746164).putInt(length);
        for (int i = 0; i < rate * seconds; i++) {
            wave.putShort((short) (1400 * Math.sin(2.0 * Math.PI * i * hz / rate)));
        }
        final File file = new File(context.getCacheDir(), "tone-" + hz + ".wav");
        try (FileOutputStream out = new FileOutputStream(file)) {
            out.write(wave.array());
        }
        // Different lengths must never reuse the same cached media from a previous test build.
        final String fixture = hz + "-" + seconds;
        final String url = "https://example.invalid/track/" + fixture;
        final int id = ServiceList.SoundCloud.getServiceId();
        final StreamInfo info = new StreamInfo(id, url, url, StreamType.AUDIO_STREAM,
                "test-" + fixture, "Tone " + hz, 0);
        info.setDuration(seconds);
        info.setUploaderName("Playback test");
        info.setAudioStreams(Collections.singletonList(new AudioStream.Builder()
                .setId("pcm-" + fixture).setContent(Uri.fromFile(file).toString(), true)
                .setMediaFormat(MediaFormat.WAV).setAverageBitrate(256).build()));
        InfoCache.getInstance().putInfo(id, info.getUrl(), info, InfoCache.Type.STREAM);
        return new PlayQueueItem(info);
    }

    private void await(final String message, final long timeout, final BooleanSupplier check) {
        final long end = SystemClock.elapsedRealtime() + timeout;
        final AtomicBoolean ok = new AtomicBoolean();
        do {
            driver.runOnMainSync(() -> ok.set(check.getAsBoolean()));
            if (ok.get()) {
                return;
            }
            SystemClock.sleep(70);
        } while (SystemClock.elapsedRealtime() < end);
        assertTrue(message, ok.get());
    }

    /** A repeatable response from the extractor, including after cache invalidation. */
    private static final class LocalStreams extends PlayQueueItem {
        private final StreamInfo info;

        LocalStreams(final StreamInfo info) {
            super(info);
            this.info = info;
        }

        @Override
        public Single<StreamInfo> getStream() {
            return Single.just(info);
        }
    }

    @Test
    public void progressiveVideoDoesNotRequestDashChunks() throws Exception {
        final String url = "https://example.invalid/videoplayback?itag=136";
        final StreamInfo info = new StreamInfo(ServiceList.YouTube.getServiceId(), url, url,
                StreamType.VIDEO_STREAM, "test-video", "Progressive video", 0);
        info.setDuration(180);
        final ItagItem itag = new ItagItem(ItagItem.getItag(136));
        itag.setBitrate(1000000);
        itag.setWidth(1280);
        itag.setHeight(720);
        itag.setFps(30);
        itag.setCodec("avc1.4d401f");
        itag.setInitStart(0);
        itag.setInitEnd(739);
        itag.setIndexStart(740);
        itag.setIndexEnd(1227);
        itag.setContentLength(22500000L);
        final VideoStream video = new VideoStream.Builder().setId("136")
                .setContent(url, true).setMediaFormat(MediaFormat.MPEG_4)
                .setResolution("720p").setIsVideoOnly(true).setItagItem(itag).build();
        final PlayerDataSource sources = new PlayerDataSource(context,
                new DefaultBandwidthMeter.Builder(context).build());
        info.setVideoOnlyStreams(Collections.singletonList(video));
        final VideoPlaybackResolver resolver = new VideoPlaybackResolver(context, sources,
                new VideoPlaybackResolver.QualityResolver() {
                    @Override
                    public int getDefaultResolutionIndex(final List<VideoStream> videos) {
                        return 0;
                    }

                    @Override
                    public int getOverrideResolutionIndex(final List<VideoStream> videos,
                                                          final String quality) {
                        return 0;
                    }
                });
        assertTrue(resolver.resolve(info) instanceof ProgressiveMediaSource);
    }

    /** Opt in with -e youtubeId ID on a disposable emulator with an empty media cache. */
    @Test
    public void youtubeVideoPlaysPastOneMinuteAndSeeks() throws Exception {
        final String id = InstrumentationRegistry.getArguments().getString("youtubeId");
        Assume.assumeTrue(id != null && id.matches("[a-zA-Z0-9_-]{11}"));
        final long startMs = Long.parseLong(InstrumentationRegistry.getArguments()
                .getString("startMs", "0"));
        assertTrue(startMs >= 0 && startMs <= 60000);
        final String url = "https://www.youtube.com/watch?v=" + id;
        final StreamInfo info = ExtractorHelper.getStreamInfo(
                ServiceList.YouTube.getServiceId(), url, true).blockingGet();
        assertTrue("Use a recording longer than 135 seconds", info.getDuration() > 135);
        final Intent intent = new Intent(context, PlayerService.class)
                .setAction(PlayerService.BIND_PLAYER_HOLDER_ACTION);
        assertTrue(context.bindService(intent, connection, Context.BIND_AUTO_CREATE));
        try {
            await("bind", 20000, () -> service != null);
            driver.runOnMainSync(() -> context.startService(NavigationHelper.getPlayerIntent(
                    context, PlayerService.class, new SinglePlayQueue(info, startMs),
                    PlayerIntentType.AllOthers).putExtra(Player.RESUME_PLAYBACK, false)));
            await("player ready", 10000, () -> {
                player = service.getPlayer();
                return player != null && player.getPlayQueue() != null
                        && player.getExoPlayer() != null;
            });
            // The service starts in audio-only mode without a visible detail fragment.
            driver.runOnMainSync(() -> player.useVideoAndSubtitles(true));
            await("video started", 45000, () -> player.isPlaying()
                    && player.getExoPlayer().getVideoFormat() != null
                    && player.getExoPlayer().getAudioFormat() != null);
            driver.runOnMainSync(() -> assertTrue("started at the requested position",
                    Math.abs(player.getExoPlayer().getCurrentPosition() - startMs) < 4000));
            await("continuous playback past 75 seconds", 180000,
                    () -> player.isPlaying() && player.getExoPlayer().getCurrentPosition() >= 75000
                            && player.getPlayQueue().getIndex() == 0
                            && player.getExoPlayer().getVideoFormat() != null
                            && player.getExoPlayer().getAudioFormat() != null);
            driver.runOnMainSync(() -> player.seekTo(120000));
            await("continued after seeking to two minutes", 35000,
                    () -> player.isPlaying() && player.getExoPlayer().getCurrentPosition() >= 125000
                            && player.getPlayQueue().getIndex() == 0
                            && player.getExoPlayer().getVideoFormat() != null
                            && player.getExoPlayer().getAudioFormat() != null);
        } finally {
            driver.runOnMainSync(() -> {
                if (player != null) {
                    player.pause();
                }
                context.unbindService(connection);
                context.stopService(new Intent(context, PlayerService.class));
            });
        }
    }

    @Test
    public void forbiddenAudioRetriesAnotherRepresentationAtTheSavedPosition() throws Exception {
        // Only the format metadata and failure are simulated. Both media files play locally.
        tone(880);
        tone(990);
        final String url = "https://example.invalid/track/alternate";
        final StreamInfo info = new StreamInfo(ServiceList.YouTube.getServiceId(), url, url,
                StreamType.VIDEO_STREAM, "test-mix4", "Alternate formats", 0);
        info.setDuration(34);
        info.setUploaderName("Playback test");
        info.setAudioStreams(Arrays.asList(
                new AudioStream.Builder().setId("first").setMediaFormat(MediaFormat.WAV)
                        .setAverageBitrate(256).setContent(Uri.fromFile(
                                new File(context.getCacheDir(), "tone-880.wav")).toString(), true).build(),
                new AudioStream.Builder().setId("second").setMediaFormat(MediaFormat.WAV)
                        .setAverageBitrate(128).setContent(Uri.fromFile(
                                new File(context.getCacheDir(), "tone-990.wav")).toString(), true).build()));
        final SinglePlayQueue queue = new SinglePlayQueue(new LocalStreams(info));
        final Intent intent = new Intent(context, PlayerService.class)
                .setAction(PlayerService.BIND_PLAYER_HOLDER_ACTION);
        assertTrue(context.bindService(intent, connection, Context.BIND_AUTO_CREATE));
        try {
            await("bind", 20000, () -> service != null);
            driver.runOnMainSync(() -> NavigationHelper.playOnBackgroundPlayer(context, queue, false));
            await("first format playing", 15000, () -> {
                player = service.getPlayer();
                return player != null && player.isPlaying() && player.getSelectedAudioStream().isPresent();
            });
            driver.runOnMainSync(() -> player.seekTo(8000));
            await("seek before failure", 4000, () -> player.isPlaying()
                    && player.getExoPlayer().getCurrentPosition() >= 7800);
            final int[] original = new int[1];
            driver.runOnMainSync(() -> {
                original[0] = player.getSelectedAudioStream().get().getAverageBitrate();
                final var failure = new HttpDataSource.InvalidResponseCodeException(403, "Forbidden",
                        null, Collections.emptyMap(), new DataSpec(Uri.parse(url)), new byte[0]);
                player.onPlayerError(ExoPlaybackException.createForSource(failure,
                        PlaybackException.ERROR_CODE_IO_BAD_HTTP_STATUS));
            });
            await("same queue item playing with alternate audio after 403", 8000,
                    () -> player.isPlaying() && player.getPlayQueue().getIndex() == 0
                            && player.getExoPlayer().getCurrentPosition() >= 7800
                            && player.getSelectedAudioStream().isPresent()
                            && player.getSelectedAudioStream().get().getAverageBitrate() != original[0]);
        } finally {
            driver.runOnMainSync(() -> {
                if (player != null) {
                    player.pause();
                }
                context.unbindService(connection);
                context.stopService(new Intent(context, PlayerService.class));
            });
        }
    }

    // Inspect the real standby decoder without adding a test-only API to production playback.
    private ExoPlayer standby() {
        try {
            final var controller = Player.class.getDeclaredField("crossfade");
            controller.setAccessible(true);
            final var field = AudioCrossfade.class.getDeclaredField("ready");
            field.setAccessible(true);
            final var deck = (AudioCrossfade.Deck) field.get(controller.get(player));
            return deck == null ? null : deck.player;
        } catch (final ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    @Test
    public void realPlayersOverlapPauseResumeSkipAndDisable() throws Exception {
        final SharedPreferences prefs = PreferenceManager.getDefaultSharedPreferences(context);
        final String auto = context.getString(R.string.crossfade_auto_key);
        final String manual = context.getString(R.string.crossfade_manual_key);
        prefs.edit().putInt(auto, 12).putInt(manual, 0).commit();
        final SinglePlayQueue queue = new SinglePlayQueue(tone(330));
        queue.append(Arrays.asList(tone(440), tone(550), tone(660), tone(770)));
        final Intent intent = new Intent(context, PlayerService.class)
                .setAction(PlayerService.BIND_PLAYER_HOLDER_ACTION);
        assertTrue(context.bindService(intent, connection, Context.BIND_AUTO_CREATE));
        try {
            await("bind", 20000, () -> service != null);
            driver.runOnMainSync(() -> NavigationHelper.playOnBackgroundPlayer(context, queue, false));
            await("initial audio playback", 30000, () -> {
                player = service.getPlayer();
                return player != null && player.isPlaying();
            });
            await("automatic-only preload more than 30 seconds before the end", 9000, () -> {
                first = player.getExoPlayer();
                preloaded = standby();
                return first.getDuration() == 65000 && first.getCurrentPosition() < 35000
                        && preloaded != null
                        && preloaded.getPlaybackState() == ExoPlayer.STATE_READY;
            });
            driver.runOnMainSync(() -> player.seekTo(49000));
            await("seek retained the same preloaded decoder", 2500,
                    () -> first.isPlaying() && first.getCurrentPosition() >= 48500
                            && standby() == preloaded);
            await("automatic overlap at 12 seconds", 16000, () -> {
                second = player.getExoPlayer();
                return second == preloaded && first.isPlaying() && second.isPlaying()
                        && first.getCurrentPosition() >= 52500 && first.getCurrentPosition() < 57500
                        && second.getCurrentMediaItemIndex() == 1
                        && player.getPlayQueue().getIndex() == 1
                        && first.getVolume() < 1 && second.getVolume() > 0.05f;
            });
            driver.runOnMainSync(() -> {
                player.pause();
                pausedPosition = second.getCurrentPosition();
            });
            SystemClock.sleep(600);
            await("both paused", 2000, () -> !first.isPlaying() && !second.isPlaying()
                    && Math.abs(second.getCurrentPosition() - pausedPosition) < 200);
            driver.runOnMainSync(() -> player.play());
            await("both resumed", 3500, () -> first.isPlaying() && second.isPlaying());
            await("equal power midpoint", 9000, () -> first.getVolume() > 0.55f
                    && first.getVolume() < 0.82f && second.getVolume() > 0.55f
                    && Math.abs(first.getVolume() * first.getVolume()
                    + second.getVolume() * second.getVolume() - 1f) < 0.01f);
            await("incoming continues without restarting", 12000, () -> player.getExoPlayer() == second
                    && second.isPlaying() && second.getCurrentPosition() > 11000 && second.getVolume() == 1);
            prefs.edit().putInt(auto, 0).putInt(manual, 4).commit();
            driver.runOnMainSync(() -> player.playNext());
            await("manual overlap with automatic off", 9000, () -> {
                third = player.getExoPlayer();
                return third != second && third.isPlaying() && second.isPlaying()
                        && third.getVolume() > 0.1f && third.getVolume() < 0.85f
                        && player.getPlayQueue().getIndex() == 2;
            });
            await("manual ramp completes", 6000, () -> third.getVolume() == 1 && third.isPlaying()
                    && third.getCurrentPosition() >= 3700 && third.getCurrentPosition() < 6000);
            prefs.edit().putInt(auto, 12).putInt(manual, 0).commit();
            driver.runOnMainSync(() -> player.playNext());
            await("manual off preserves original player", 7000, () -> player.getExoPlayer() == third
                    && third.getCurrentMediaItemIndex() == 3 && third.getVolume() == 1 && third.isPlaying());
            await("next preloaded after skip", 8000, () -> {
                preloaded = standby();
                return preloaded != null && preloaded.getPlaybackState() == ExoPlayer.STATE_READY;
            });
            driver.runOnMainSync(() -> player.seekTo(31000));
            await("late seek gives a shorter overlap", 2700,
                    () -> player.getExoPlayer() == preloaded && preloaded.isPlaying()
                            && third.isPlaying() && preloaded.getVolume() > 0.05f
                            && third.getVolume() < 1);
            await("last track continues at full gain", 5500,
                    () -> preloaded.isPlaying() && preloaded.getVolume() == 1f);
        } finally {
            driver.runOnMainSync(() -> {
                if (player != null) {
                    player.pause();
                }
                context.unbindService(connection);
                context.stopService(new Intent(context, PlayerService.class));
            });
            prefs.edit().remove(auto).remove(manual).commit();
        }
    }
}
