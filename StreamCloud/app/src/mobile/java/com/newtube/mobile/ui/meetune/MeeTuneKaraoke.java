package com.newtube.mobile.ui.streamcloudmusic;

import android.content.Context;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import androidx.annotation.Nullable;
import androidx.annotation.OptIn;
import androidx.media3.common.C;
import androidx.media3.common.audio.AudioProcessor;
import androidx.media3.common.audio.BaseAudioProcessor;
import androidx.media3.common.util.UnstableApi;
import androidx.media3.exoplayer.audio.AudioSink;
import androidx.media3.exoplayer.audio.ForwardingAudioSink;

import java.nio.ByteBuffer;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.function.Consumer;

/**
 * Starting a song, turning karaoke on, or seeking shows a loading indicator while the
 * YkAI Model processes its first chunk. The song then plays with vocals removed while
 * the worker stays ahead of playback. If the phone falls behind, that part plays with vocals.
 */
class StreamCloudMusicKaraokeBase {
    private static volatile boolean sOn;
    private static volatile int sEnableGeneration;
    private static int sPreparingProcessors;
    @Nullable
    private static LoadedModel sLoaded;
    private static final CopyOnWriteArrayList<Runnable> sStateListeners = new CopyOnWriteArrayList<>();

    protected StreamCloudMusicKaraokeBase() {
    }

    public static boolean isOn() {
        return sOn;
    }

    public static synchronized boolean isPreparing() {
        return sOn && sPreparingProcessors > 0;
    }

    public static synchronized void setOn(boolean on) {
        if (sOn == on) return;
        if (on) sEnableGeneration++;
        sOn = on;
        postStateChange();
        KaraokePack.notifyListeners();
    }

    private static final class LoadedModel {
        final KaraokeModel model;
        final Runnable closeSessions;
        int workers;

        LoadedModel(KaraokeModel model, Runnable closeSessions) {
            this.model = model;
            this.closeSessions = closeSessions;
        }
    }

    // Only in-memory bookkeeping takes this lock. The pack opens and closes native sessions off-thread.
    static synchronized boolean isLoaded() {
        return sLoaded != null;
    }

    static synchronized void modelLoaded(KaraokeModel model, Runnable closeSessions) {
        sLoaded = new LoadedModel(model, closeSessions);
    }

    /** The model was deleted: stop, and close its sessions once no song is separating with them. */
    static synchronized void removeModel() {
        LoadedModel removed = sLoaded;
        sLoaded = null;
        setOn(false);
        if (removed != null && removed.workers == 0) removed.closeSessions.run();
    }

    @Nullable
    private static synchronized LoadedModel bind(Processor processor, @Nullable LoadedModel reusable) {
        if (!sOn || !StreamCloudMusicEq.isPlaying() || sLoaded == null) return null;
        if (sLoaded != reusable) sLoaded.workers++;
        processor.mEnableGeneration = sEnableGeneration;
        return sLoaded;
    }

    private static synchronized void workerStopped(LoadedModel used) {
        // Deletion removes the model from the lookup immediately, even during inference.
        if (--used.workers == 0 && sLoaded != used) used.closeSessions.run();
    }

    /** Each title chip listens for the lifetime of its attachment to a window. */
    static void addStateListener(Runnable listener) {
        sStateListeners.addIfAbsent(listener);
    }

    static void removeStateListener(Runnable listener) {
        sStateListeners.remove(listener);
    }

    private static void postStateChange() {
        if (!sStateListeners.isEmpty()) {
            new Handler(Looper.getMainLooper()).post(() -> {
                for (Runnable listener : sStateListeners) listener.run();
            });
        }
    }

    public static AudioProcessor processor(Context context) {
        KaraokePack.prepareStorage(context);
        return processorWithEngineFactory(KaraokeEngine::new);
    }

    /**
     * The player's sink, telling {@code karaoke} where in the song the first buffer after each flush
     * starts, so a seek back plays what was separated before instead of separating it again.
     */
    @OptIn(markerClass = UnstableApi.class)
    public static AudioSink withSongPosition(AudioProcessor karaoke, AudioSink sink) {
        Processor processor = (Processor) karaoke;
        return new ForwardingAudioSink(sink) {
            private long mOffsetUs;
            private boolean mNewBuffer = true;

            @Override
            public void setOutputStreamOffsetUs(long outputStreamOffsetUs) {
                mOffsetUs = outputStreamOffsetUs;
                super.setOutputStreamOffsetUs(outputStreamOffsetUs);
            }

            @Override
            public boolean handleBuffer(ByteBuffer buffer, long presentationTimeUs, int encodedAccessUnitCount)
                    throws InitializationException, WriteException {
                // Each buffer is offered until taken; the sink flushes its processors only before a new one.
                if (mNewBuffer) processor.mBufferStartUs = presentationTimeUs - mOffsetUs;
                mNewBuffer = super.handleBuffer(buffer, presentationTimeUs, encodedAccessUnitCount);
                return mNewBuffer;
            }

            @Override
            public void flush() {
                mNewBuffer = true;
                super.flush();
            }

            @Override
            public void reset() {
                mNewBuffer = true;
                super.reset();
            }
        };
    }

    interface EngineFactory {
        KaraokeEngine create(KaraokeModel model, int rate, int leadFrames, Consumer<Throwable> onError);
    }

    static AudioProcessor processorWithEngineFactory(EngineFactory factory) {
        return new Processor(factory);
    }

    private static final class Processor extends BaseAudioProcessor {
        private static final int BLOCK = 4096;
        private static final long PREPARE_READY_SECONDS = 2;
        private static final long MAX_BUFFER_SECONDS = 40;
        private final EngineFactory mEngineFactory;
        private final float[] mSamples = new float[2 * BLOCK];
        private KaraokeEngine mEngine;
        private LoadedModel mEngineModel;
        private boolean mSeparating;
        private boolean mPreparing;
        private int mEnableGeneration;
        // The song's separated instrumental, kept across seeks and engines. Frames are song frames.
        private final KaraokeEngine.Cache mCache = new KaraokeEngine.Cache();
        /** Song time of the newest buffer the sink took, from {@link #withSongPosition}. */
        volatile long mBufferStartUs = C.TIME_UNSET;
        /** Song frame of the next input frame, or -1 until the first buffer after a flush says. */
        private long mNextFrame = -1;
        private int mCacheRate;
        private LoadedModel mCacheModel;

        Processor(EngineFactory engineFactory) {
            mEngineFactory = engineFactory;
        }

        private long mPrepareStartNs;

        private void setPreparing(boolean preparing) {
            if (mPreparing == preparing) return;
            mPreparing = preparing;
            if (preparing) mPrepareStartNs = System.nanoTime();
            synchronized (StreamCloudMusicKaraoke.class) {
                boolean wasPreparing = isPreparing();
                sPreparingProcessors += preparing ? 1 : -1;
                if (wasPreparing != isPreparing()) postStateChange();
            }
        }

        @Override
        protected AudioFormat onConfigure(AudioFormat format) {
            if (format.channelCount != 2
                    || (format.encoding != C.ENCODING_PCM_16BIT && format.encoding != C.ENCODING_PCM_FLOAT)) {
                return AudioFormat.NOT_SET;
            }
            if (format.sampleRate != mCacheRate) {
                mCache.clear();
                mCacheRate = format.sampleRate;
            }
            return format;
        }

        private void updateMode(boolean hasInput) {
            if (sOn && StreamCloudMusicEq.isPlaying()) {
                if (mSeparating && mEnableGeneration == sEnableGeneration) return;
                if ((hasInput || mEngine != null) && startEngine(false)) return;
            }
            if (mSeparating) {
                mEngine.beginRawDrain();
                mSeparating = false;
                setPreparing(false);
            }
            if (mEngine != null && mEngine.bufferedInputFrames() == 0) {
                releaseEngine();
            }
        }

        private boolean startEngine(boolean flush) {
            int rate = inputAudioFormat.sampleRate;
            LoadedModel reusable = mEngine != null && mEngine.sampleRate == rate && !mEngine.hasFailed()
                    ? mEngineModel : null;
            LoadedModel next = bind(this, reusable);
            if (next == null) return false;
            if (next != mCacheModel) { // another model's instrumental never plays as this one's
                mCache.clear();
                mCacheModel = next;
            }
            if (next == reusable) {
                if (flush) mEngine.reset();
                else mEngine.restartAtReadPosition();
            } else {
                KaraokeEngine replacement;
                try {
                    replacement = mEngineFactory.create(next.model, rate, 0,
                            error -> Log.e("StreamCloudMusicKaraoke", "Vocal removal failed", error));
                } catch (RuntimeException | Error e) {
                    workerStopped(next);
                    throw e;
                }
                if (mEngine != null) {
                    // A quick off/on can leave original PCM at the read cursor. Only a flush discards it.
                    if (!flush) mEngine.moveUnreadInputTo(replacement);
                    else if (mNextFrame >= 0) replacement.startAt(mNextFrame, mCache);
                    stopWorker();
                }
                if (mEngine == null && mNextFrame >= 0) replacement.startAt(mNextFrame, mCache);
                mEngine = replacement;
                mEngineModel = next;
            }
            mSeparating = true;
            setPreparing(true);
            return true;
        }

        @Override
        public void queueInput(ByteBuffer input) {
            if (!input.hasRemaining() || hasPendingOutput()) {
                return;
            }
            int frameBytes = inputAudioFormat.bytesPerFrame;
            int frames = Math.min(BLOCK, input.remaining() / frameBytes);
            if (frames == 0) {
                return;
            }
            if (mNextFrame < 0 && mBufferStartUs != C.TIME_UNSET && mBufferStartUs >= 0) {
                // The first input since the flush: the buffer the sink just took starts here in the song.
                mNextFrame = (mBufferStartUs * inputAudioFormat.sampleRate + 500_000) / 1_000_000;
                if (mEngine != null) mEngine.startAt(mNextFrame, mCache);
                Log.d("StreamCloudMusicKaraoke", "input at song frame " + mNextFrame + (mEngine != null ? ", separating" : ""));
            }
            updateMode(true);
            if (!mSeparating && mEngine != null) return; // Drain accepted frames before passthrough.
            if (mEngine == null) {
                int limit = input.limit();
                input.limit(input.position() + frames * frameBytes);
                ByteBuffer output = replaceOutputBuffer(input.remaining());
                output.put(input).flip();
                input.limit(limit);
                if (mNextFrame >= 0) mNextFrame += frames;
                return;
            }

            long capacity = Math.max(MAX_BUFFER_SECONDS * inputAudioFormat.sampleRate, mEngine.prepareInputFrames());
            long space = capacity - mEngine.bufferedInputFrames();
            if (space <= 0) {
                return;
            }
            frames = (int) Math.min(frames, space);
            if (inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT) {
                for (int i = 0; i < 2 * frames; i++) {
                    mSamples[i] = input.getFloat();
                }
            } else {
                for (int i = 0; i < 2 * frames; i++) {
                    mSamples[i] = input.getShort() / 32768f;
                }
            }
            mEngine.write(mSamples, frames);
            if (mNextFrame >= 0) mNextFrame += frames;
            if (!mPreparing) {
                // The sink exhausts pending output before offering more input. Returning one
                // frame per new frame keeps the worker's head start until the stream ends.
                produceOutput(frames);
            }
        }

        @Override
        public ByteBuffer getOutput() {
            if (hasPendingOutput()) {
                return super.getOutput();
            }
            updateMode(false);
            if (mEngine == null) {
                return EMPTY_BUFFER;
            }
            boolean ended = super.isEnded();
            if (mPreparing) {
                int buffered = mEngine.bufferedInputFrames();
                int rate = inputAudioFormat.sampleRate;
                long target = PREPARE_READY_SECONDS * rate;
                // Cached frames need no head start of input for the model.
                boolean inputReady = ended || buffered >= mEngine.prepareInputFrames() || mEngine.playsFromCache();
                if ((!inputReady || mEngine.readyFrames() < Math.min(target, buffered)) && !mEngine.hasFailed()) {
                    return EMPTY_BUFFER;
                }
                System.out.println("StreamCloudMusicKaraoke ready in " + (System.nanoTime() - mPrepareStartNs) / 1_000_000 + " ms"
                        + (mEngine.playsFromCache() ? " from the cache" : ""));
                setPreparing(false);
                produceOutput(BLOCK);
            } else if (ended || !mSeparating) {
                produceOutput(BLOCK);
            }
            return super.getOutput();
        }

        private void produceOutput(int maxFrames) {
            int frames = mSeparating ? mEngine.read(mSamples, maxFrames) : mEngine.readRaw(mSamples, maxFrames);
            if (frames == 0) {
                return;
            }
            ByteBuffer output = replaceOutputBuffer(frames * inputAudioFormat.bytesPerFrame);
            if (inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT) {
                for (int i = 0; i < 2 * frames; i++) {
                    output.putFloat(mSamples[i]);
                }
            } else {
                for (int i = 0; i < 2 * frames; i++) {
                    int pcm = Math.round(mSamples[i] * 32768f);
                    output.putShort((short) Math.max(Short.MIN_VALUE, Math.min(Short.MAX_VALUE, pcm)));
                }
            }
            output.flip();
            if (!mSeparating && mEngine.bufferedInputFrames() == 0) releaseEngine();
        }

        @Override
        protected void onQueueEndOfStream() {
            if (mEngine != null) {
                mEngine.endOfStream();
                if (mEngine.isDrained()) setPreparing(false);
            }
        }

        @Override
        public boolean isEnded() {
            return super.isEnded() && (mEngine == null || mEngine.isDrained());
        }

        @Override
        protected void onFlush() {
            mNextFrame = -1;
            if (mEngine != null && (!isActive() || !startEngine(true))) {
                releaseEngine();
            }
        }

        @Override
        protected void onReset() {
            mCache.clear();
            mBufferStartUs = C.TIME_UNSET;
            releaseEngine();
        }

        private void releaseEngine() {
            if (mEngine != null) {
                stopWorker();
            }
            mSeparating = false;
            setPreparing(false);
        }

        private void stopWorker() {
            LoadedModel used = mEngineModel;
            mEngine.release(() -> workerStopped(used));
            mEngine = null;
            mEngineModel = null;
        }
    }
}
