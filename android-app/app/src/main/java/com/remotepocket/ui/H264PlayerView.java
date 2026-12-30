package com.remotepocket.ui;

import android.content.Context;
import android.graphics.SurfaceTexture;
import android.media.MediaCodec;
import android.media.MediaFormat;
import android.os.Build;
import android.util.AttributeSet;
import android.util.Log;
import android.view.Surface;
import android.view.TextureView;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import java.nio.ByteBuffer;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

public class H264PlayerView extends TextureView implements TextureView.SurfaceTextureListener {

    private static final String TAG = "H264PlayerView";
    private static final String MIME_AVC = "video/avc";

    private Surface surface;
    private MediaCodec codec;
    private int currentWidth = 0;
    private int currentHeight = 0;
    private int videoAspectW = 16;
    private int videoAspectH = 9;
    private boolean waitingForKeyframe = true;
    private final Object codecLock = new Object();
    private final ExecutorService decodeExecutor = Executors.newSingleThreadExecutor();
    private final MediaCodec.BufferInfo bufferInfo = new MediaCodec.BufferInfo();

    public H264PlayerView(@NonNull Context context) {
        super(context);
        init();
    }

    public H264PlayerView(@NonNull Context context, @Nullable AttributeSet attrs) {
        super(context, attrs);
        init();
    }

    public H264PlayerView(@NonNull Context context, @Nullable AttributeSet attrs, int defStyleAttr) {
        super(context, attrs, defStyleAttr);
        init();
    }

    private void init() {
        setSurfaceTextureListener(this);
    }

    public void setVideoAspect(int w, int h) {
        if (w > 0 && h > 0 && (videoAspectW != w || videoAspectH != h)) {
            videoAspectW = w;
            videoAspectH = h;
            post(this::requestLayout);
        }
    }

    @Override
    protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
        int maxW = MeasureSpec.getSize(widthMeasureSpec);
        int maxH = MeasureSpec.getSize(heightMeasureSpec);
        if (maxW > 0 && maxH > 0 && videoAspectW > 0 && videoAspectH > 0) {
            float scale = Math.min(maxW / (float) videoAspectW, maxH / (float) videoAspectH);
            int w = Math.max(1, Math.round(videoAspectW * scale));
            int h = Math.max(1, Math.round(videoAspectH * scale));
            setMeasuredDimension(w, h);
        } else {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec);
        }
    }

    public void feedH264Packet(byte[] packet) {
        if (packet == null || packet.length <= 12) return;
        final boolean isKeyframe = (packet[4] & 0x01) != 0;
        final int width = (packet[6] & 0xFF) | ((packet[7] & 0xFF) << 8);
        final int height = (packet[8] & 0xFF) | ((packet[9] & 0xFF) << 8);
        if (width <= 0 || height <= 0) return;

        decodeExecutor.execute(() -> decodeInternal(packet, 12, packet.length - 12, width, height, isKeyframe));
    }

    private void decodeInternal(byte[] data, int offset, int length, int width, int height, boolean isKeyframe) {
        synchronized (codecLock) {
            if (surface == null || !surface.isValid()) return;

            if (codec == null || currentWidth != width || currentHeight != height) {
                if (!isKeyframe) return; // wait cleanly for SPS+PPS+IDR before configuring
                releaseCodecLocked();
                if (!configureCodecLocked(width, height)) {
                    return;
                }
                waitingForKeyframe = false;
            }

            if (waitingForKeyframe) {
                if (!isKeyframe) return;
                waitingForKeyframe = false;
            }

            try {
                int inIdx = codec.dequeueInputBuffer(10_000L);
                if (inIdx >= 0) {
                    ByteBuffer inBuf = codec.getInputBuffer(inIdx);
                    if (inBuf != null) {
                        inBuf.clear();
                        int copyLen = Math.min(length, inBuf.remaining());
                        inBuf.put(data, offset, copyLen);
                        int flags = isKeyframe ? MediaCodec.BUFFER_FLAG_KEY_FRAME : 0;
                        long ptsUs = System.nanoTime() / 1000L;
                        codec.queueInputBuffer(inIdx, 0, copyLen, ptsUs, flags);
                    }
                }

                int outIdx;
                while ((outIdx = codec.dequeueOutputBuffer(bufferInfo, 0L)) >= 0) {
                    // Render immediately to TextureView GPU Surface with zero copy
                    codec.releaseOutputBuffer(outIdx, true);
                }
            } catch (Throwable t) {
                Log.w(TAG, "Decode error, resetting codec: " + t.getMessage());
                releaseCodecLocked();
                waitingForKeyframe = true;
            }
        }
    }

    private boolean configureCodecLocked(int width, int height) {
        try {
            MediaCodec c = MediaCodec.createDecoderByType(MIME_AVC);
            MediaFormat format = MediaFormat.createVideoFormat(MIME_AVC, width, height);
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                format.setInteger(MediaFormat.KEY_LOW_LATENCY, 1);
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                format.setInteger(MediaFormat.KEY_PRIORITY, 0);
                format.setInteger(MediaFormat.KEY_OPERATING_RATE, 60);
            }
            c.configure(format, surface, null, 0);
            c.start();
            codec = c;
            currentWidth = width;
            currentHeight = height;
            setVideoAspect(width, height);
            return true;
        } catch (Throwable t) {
            Log.e(TAG, "Failed to configure MediaCodec: " + t.getMessage());
            releaseCodecLocked();
            return false;
        }
    }

    public void resetDecoder() {
        synchronized (codecLock) {
            releaseCodecLocked();
            waitingForKeyframe = true;
        }
    }

    private void releaseCodecLocked() {
        if (codec != null) {
            try { codec.stop(); } catch (Throwable ignored) {}
            try { codec.release(); } catch (Throwable ignored) {}
            codec = null;
        }
        currentWidth = 0;
        currentHeight = 0;
    }

    public void release() {
        synchronized (codecLock) {
            releaseCodecLocked();
            if (surface != null) {
                try { surface.release(); } catch (Throwable ignored) {}
                surface = null;
            }
        }
        try { decodeExecutor.shutdownNow(); } catch (Throwable ignored) {}
    }

    @Override
    public void onSurfaceTextureAvailable(@NonNull SurfaceTexture st, int width, int height) {
        synchronized (codecLock) {
            if (surface != null) {
                try { surface.release(); } catch (Throwable ignored) {}
            }
            surface = new Surface(st);
            waitingForKeyframe = true;
        }
    }

    @Override
    public void onSurfaceTextureSizeChanged(@NonNull SurfaceTexture st, int width, int height) {}

    @Override
    public boolean onSurfaceTextureDestroyed(@NonNull SurfaceTexture st) {
        synchronized (codecLock) {
            releaseCodecLocked();
            if (surface != null) {
                try { surface.release(); } catch (Throwable ignored) {}
                surface = null;
            }
        }
        return true;
    }

    @Override
    public void onSurfaceTextureUpdated(@NonNull SurfaceTexture st) {}
}
