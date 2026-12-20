package org.schabi.newpipe.player;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import com.google.android.exoplayer2.ExoPlayer;
import com.google.android.exoplayer2.trackselection.DefaultTrackSelector;

import org.schabi.newpipe.R;
import org.schabi.newpipe.player.helper.LoadController;
import org.schabi.newpipe.player.helper.PlayerHelper;
import org.schabi.newpipe.player.mediasource.LoadedMediaSource;
import org.schabi.newpipe.player.mediasource.ManagedMediaSourcePlaylist;
import org.schabi.newpipe.player.playqueue.PlayQueue;
import org.schabi.newpipe.player.playqueue.PlayQueueItem;
import org.schabi.newpipe.util.StreamTypeUtil;

import io.reactivex.rxjava3.android.schedulers.AndroidSchedulers;
import io.reactivex.rxjava3.disposables.Disposable;

/**
 * All transitions run on the application looper. The active deck always owns media controls
 * and focus. The other deck is either silently preparing or finishing its last few seconds.
 */
final class AudioCrossfade implements Runnable {
    // The existing mute toggle reserves exactly zero for user mute.
    static final float MIN_GAIN = 0.0001f;
    private static final int FRAME_MS = 25;
    private static final int MANUAL_TIMEOUT_MS = 5000;
    private static final String TAG = "AudioCrossfade";

    static final class Deck {
        final int index;
        final PlayQueueItem item;
        final ManagedMediaSourcePlaylist playlist = new ManagedMediaSourcePlaylist();
        final LoadController control = new LoadController();
        final DefaultTrackSelector selector;
        final ExoPlayer player;

        Deck(final Player owner, final int index, final LoadedMediaSource source) {
            this.index = index;
            item = source.getStream();
            final int count = owner.getPlayQueue().size();
            for (int i = 0; i < count; i++) {
                if (i == index) {
                    playlist.append(source);
                } else {
                    playlist.expand();
                }
            }
            selector = new DefaultTrackSelector(owner.getContext(), PlayerHelper.getQualitySelector());
            control.setStandby(true);
            player = owner.newAudioDeck(selector, control);
        }

        void prepare() {
            player.setMediaSource(playlist.getParentMediaSource());
            player.seekTo(index, Math.max(0, item.getRecoveryPosition()));
            player.prepare();
        }
    }

    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Player owner;
    private Disposable resolving;
    private PlayQueueItem origin;
    private PlayQueueItem target;
    private int targetIndex;
    private int queueSize;
    private Deck ready;
    private long skipDeadline;
    private long retryAfter;
    private PlayQueueItem failedTarget;
    private int failureCount;
    private ExoPlayer outgoing;
    private long fadeMillis;
    private long lastPosition;
    private double elapsed;
    private int outgoingIndex;

    AudioCrossfade(final Player owner) {
        this.owner = owner;
    }

    private int setting(final boolean manual) {
        final int key = manual ? R.string.crossfade_manual_key : R.string.crossfade_auto_key;
        return FadeTiming.millis(owner.getPrefs().getInt(
                owner.getContext().getString(key), manual ? 0 : 12));
    }

    private boolean eligible() {
        final PlayQueue q = owner.getPlayQueue();
        return owner.audioPlayerSelected() && owner.sources() != null && q != null
                && q.size() > 1 && q.getItem() != null && owner.isPlaying() && !owner.isMuted()
                && owner.getExoPlayer().getCurrentMediaItemIndex() == q.getIndex()
                && !owner.getExoPlayer().isCurrentMediaItemLive()
                && owner.getExoPlayer().getDuration() > 0;
    }

    void wake() {
        handler.removeCallbacks(this);
        if (owner.audioPlayerSelected()) {
            handler.post(this);
        }
    }

    void onPlayIntent(final boolean play) {
        if (!play) {
            handler.removeCallbacks(this);
            if (outgoing != null) {
                outgoing.pause();
            }
            if (skipDeadline != 0) {
                discardPreload();
            }
        } else {
            wake();
        }
    }

    /** A seek changes the outgoing position, not the next track or its prepared decoder. */
    void onSeek() {
        finishFade();
        if (skipDeadline != 0 || (target != null && !valid())) {
            discardPreload();
        }
        wake();
    }

    void queueChanged() {
        if (target != null && !valid()) {
            discardPreload();
        }
        wake();
    }

    boolean skipTo(final int requestedIndex) {
        if (!eligible() || setting(true) == 0) {
            reset();
            return false;
        }
        final PlayQueue q = owner.getPlayQueue();
        int index = requestedIndex;
        if (skipDeadline != 0 && index == q.getIndex() + 1) {
            index = targetIndex + 1;
        }
        if (index == q.size() && q.isComplete()) {
            index = 0;
        }
        final PlayQueueItem item = q.getItem(index);
        if (item == null || item == q.getItem() || StreamTypeUtil.isLiveStream(item.getStreamType())) {
            reset();
            return false;
        }
        finishFade();
        request(index, item);
        skipDeadline = SystemClock.elapsedRealtime() + MANUAL_TIMEOUT_MS;
        wake();
        return true;
    }

    private boolean valid() {
        final PlayQueue q = owner.getPlayQueue();
        return q != null && origin == q.getItem() && q.size() == queueSize
                && target != null && target == q.getItem(targetIndex);
    }

    private void request(final int index, final PlayQueueItem item) {
        if (target == item && targetIndex == index && valid()) {
            return;
        }
        discardPreload();
        origin = owner.getPlayQueue().getItem();
        queueSize = owner.getPlayQueue().size();
        target = item;
        targetIndex = index;
        resolving = owner.sources().getLoadedMediaSource(item)
                .observeOn(AndroidSchedulers.mainThread())
                .subscribe(source -> {
                    if (!valid() || target != item || !owner.audioPlayerSelected()) {
                        discardPreload();
                        return;
                    }
                    if (!(source instanceof LoadedMediaSource)) {
                        fallback();
                        return;
                    }
                    try {
                        ready = new Deck(owner, index, (LoadedMediaSource) source);
                        ready.prepare();
                    } catch (final RuntimeException error) {
                        Log.w(TAG, "Cannot prepare the secondary audio decoder", error);
                        fallback();
                    }
                }, error -> fallback());
    }

    private void fallback() {
        final int index = targetIndex;
        final boolean skip = skipDeadline != 0 && valid();
        if (target != failedTarget) {
            failedTarget = target;
            failureCount = 0;
        }
        failureCount++;
        final var error = ready == null ? null : ready.player.getPlayerError();
        final int status = error == null ? -1 : Player.responseStatus(error);
        if (error != null && status != 429 && failureCount == 1) {
            owner.invalidateAudio(target, ready.player, status);
        }
        // Give a transient failure one more chance, without repeatedly requesting a bad link.
        retryAfter = status == 429 || failureCount >= 2 ? Long.MAX_VALUE
                : SystemClock.elapsedRealtime() + (status == 403 ? 500 : 2500);
        discardPreload();
        if (skip) {
            owner.saveStreamProgressState();
            owner.getPlayQueue().setIndex(index);
        }
    }

    private void discardPreload() {
        if (resolving != null) {
            resolving.dispose();
            resolving = null;
        }
        if (ready != null) {
            ready.player.release();
            ready = null;
        }
        origin = null;
        target = null;
        skipDeadline = 0;
    }

    void reset() {
        handler.removeCallbacks(this);
        discardPreload();
        finishFade();
        retryAfter = 0;
        failedTarget = null;
        failureCount = 0;
    }

    @Override
    public void run() {
        handler.removeCallbacks(this);
        if (!owner.audioPlayerSelected() || owner.exoPlayerIsNull()) {
            reset();
            return;
        }
        if (outgoing != null) {
            mix();
        } else if (eligible()) {
            poll();
        } else if (target != null && !valid()) {
            discardPreload();
        }

        handler.removeCallbacks(this);
        if (owner.getPlayWhenReady() && owner.audioPlayerSelected() && owner.isPlaying()) {
            handler.postDelayed(this, outgoing != null || skipDeadline != 0 ? FRAME_MS
                    : target != null ? 80 : 500);
        }
    }

    private void poll() {
        final PlayQueue q = owner.getPlayQueue();
        final ExoPlayer current = owner.getExoPlayer();
        final long now = SystemClock.elapsedRealtime();
        final float speed = current.getPlaybackParameters().speed;
        final long left = FadeTiming.remaining(current.getDuration(), current.getCurrentPosition(),
                speed);
        if (target != null && !valid()) {
            discardPreload();
        }
        final boolean manual = skipDeadline != 0;
        final int requested = setting(manual);
        if (manual) {
            if (now >= skipDeadline || requested == 0 || left < 250) {
                fallback();
                return;
            }
        } else {
            final boolean preloadForSkips = setting(true) > 0;
            final boolean automatic = requested > 0 && owner.getRepeatMode() != ExoPlayer.REPEAT_MODE_ONE;
            if (!automatic && !preloadForSkips) {
                discardPreload();
                return;
            }
            int index = q.getIndex() + 1;
            if (index == q.size() && q.isComplete()
                    && (owner.getRepeatMode() == ExoPlayer.REPEAT_MODE_ALL || preloadForSkips)) {
                index = 0;
            }
            final PlayQueueItem next = q.getItem(index);
            if (next == null || next == q.getItem() || (failedTarget == next && now < retryAfter)
                    || StreamTypeUtil.isLiveStream(next.getStreamType())) {
                discardPreload();
                return;
            }
            // Prepare as soon as the current song plays, even when manual fades are off.
            request(index, next);
            if (ready != null && ready.player.getPlayerError() != null) {
                fallback();
                return;
            }
            if (ready != null && ready.playlist.get(index) instanceof LoadedMediaSource
                    && ready.playlist.get(index).shouldBeReplacedWith(next, true)) {
                discardPreload();
                return;
            }
            if (!automatic || left > requested
                    || (index == 0 && owner.getRepeatMode() != ExoPlayer.REPEAT_MODE_ALL)) {
                return;
            }
        }
        if (ready == null) {
            return;
        }
        final ExoPlayer next = ready.player;
        if (next.getPlayerError() != null || next.getPlaybackState() == ExoPlayer.STATE_ENDED) {
            fallback();
            return;
        }
        if (next.getPlaybackState() != ExoPlayer.STATE_READY) {
            return;
        }
        final var source = ready.playlist.get(targetIndex);
        if (next.getCurrentMediaItemIndex() != targetIndex || next.isCurrentMediaItemLive()
                || next.getDuration() <= 0 || source == null
                || source.shouldBeReplacedWith(target, true)) {
            fallback();
            return;
        }
        final long incoming = FadeTiming.remaining(next.getDuration(), next.getCurrentPosition(),
                speed);
        final long length = FadeTiming.overlap(requested, left, incoming, manual);
        if (length == 0) {
            if (manual) {
                fallback();
            }
            return;
        }
        // Keep playing at full volume while a slow connection catches up.
        final long buffered = next.getBufferedPosition() - next.getCurrentPosition();
        if (buffered < Math.min(length, manual ? 2000L : 5000L) * speed) {
            return;
        }

        final Deck deck = ready;
        ready = null;
        discardPreload();
        failedTarget = null;
        failureCount = 0;
        retryAfter = 0;
        outgoing = current;
        outgoingIndex = current.getCurrentMediaItemIndex();
        lastPosition = next.getCurrentPosition();
        elapsed = 0;
        fadeMillis = length;
        owner.promote(deck, manual);
        if (!owner.getPlayWhenReady()) {
            finishFade();
        }
    }

    private void mix() {
        final ExoPlayer main = owner.getExoPlayer();
        if (!main.isPlaying()) {
            outgoing.pause();
            return;
        }
        if (outgoing.getCurrentMediaItemIndex() != outgoingIndex
                || outgoing.getPlaybackState() != ExoPlayer.STATE_READY
                || outgoing.getPlayerError() != null) {
            finishFade();
            return;
        }
        if (!outgoing.getPlayWhenReady()) {
            outgoing.play();
        }
        // Sample the actual playhead. Pauses, buffering and late callbacks cannot advance a fade.
        final long position = main.getCurrentPosition();
        elapsed += Math.max(0, position - lastPosition) / (double) main.getPlaybackParameters().speed;
        lastPosition = position;
        final double fraction = elapsed / fadeMillis;
        if (fraction >= 1) {
            finishFade();
            return;
        }
        outgoing.setVolume(FadeTiming.gain(1 - fraction));
        main.setVolume(Math.max(MIN_GAIN, FadeTiming.gain(fraction)));
    }

    private void finishFade() {
        if (outgoing != null) {
            owner.getExoPlayer().setVolume(1);
            outgoing.setVolume(0);
            outgoing.release();
            outgoing = null;
        }
    }
}
