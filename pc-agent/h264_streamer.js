const { spawn, execFileSync } = require('child_process');
const fs = require('fs');
const path = require('path');

let cachedFfmpegPath = undefined;
let cachedEncoderInfo = undefined;

function findFfmpegPath() {
  if (cachedFfmpegPath !== undefined) return cachedFfmpegPath;

  const candidates = [
    path.join(__dirname, 'bin', 'ffmpeg.exe'),
    path.join(__dirname, 'ffmpeg.exe'),
    'C:\\ffmpeg\\bin\\ffmpeg.exe',
    'C:\\ffmpeg\\ffmpeg.exe'
  ];

  for (const c of candidates) {
    if (fs.existsSync(c)) {
      cachedFfmpegPath = c;
      return cachedFfmpegPath;
    }
  }

  // Check PATH via where.exe
  try {
    const out = execFileSync('where.exe', ['ffmpeg'], { encoding: 'utf8', timeout: 2500, windowsHide: true });
    const first = out.split(/\r?\n/).map(s => s.trim()).find(Boolean);
    if (first && fs.existsSync(first)) {
      cachedFfmpegPath = first;
      return cachedFfmpegPath;
    }
  } catch (e) {}

  // Check WinGet Packages folder (shallow, fast)
  try {
    const wingetDir = path.join(process.env.LOCALAPPDATA || '', 'Microsoft', 'WinGet', 'Packages');
    if (fs.existsSync(wingetDir)) {
      const dirs = fs.readdirSync(wingetDir).filter(d => d.toLowerCase().includes('ffmpeg'));
      for (const d of dirs) {
        const pkgRoot = path.join(wingetDir, d);
        const direct = path.join(pkgRoot, 'bin', 'ffmpeg.exe');
        if (fs.existsSync(direct)) {
          cachedFfmpegPath = direct;
          return cachedFfmpegPath;
        }
        try {
          const subs = fs.readdirSync(pkgRoot);
          for (const sub of subs) {
            const nested = path.join(pkgRoot, sub, 'bin', 'ffmpeg.exe');
            if (fs.existsSync(nested)) {
              cachedFfmpegPath = nested;
              return cachedFfmpegPath;
            }
          }
        } catch (e) {}
      }
    }
  } catch (e) {}

  cachedFfmpegPath = null;
  return null;
}

function testEncoder(ffmpegPath, encoderName, extraArgs) {
  try {
    const args = [
      '-hide_banner', '-loglevel', 'error',
      '-f', 'lavfi', '-i', 'color=c=black:s=256x256:r=30',
      '-frames:v', '1',
      '-c:v', encoderName,
      ...extraArgs,
      '-f', 'null', '-'
    ];
    execFileSync(ffmpegPath, args, { timeout: 4500, windowsHide: true, stdio: 'ignore' });
    return true;
  } catch (e) {
    return false;
  }
}

function probeEncoder(forceRefresh = false) {
  if (forceRefresh) {
    cachedFfmpegPath = undefined;
    cachedEncoderInfo = undefined;
  }
  if (cachedEncoderInfo !== undefined) return cachedEncoderInfo;

  const ffmpegPath = findFfmpegPath();
  if (!ffmpegPath) {
    cachedEncoderInfo = { available: false, ffmpegPath: null, encoder: null, label: null };
    return cachedEncoderInfo;
  }

  const candidates = [
    { name: 'h264_nvenc', label: 'nvenc', testArgs: ['-preset', 'p1', '-tune', 'll'] },
    { name: 'h264_qsv', label: 'qsv', testArgs: ['-preset', 'veryfast'] },
    { name: 'h264_amf', label: 'amf', testArgs: ['-usage', 'ultralowlatency'] },
    { name: 'libx264', label: 'x264', testArgs: ['-preset', 'ultrafast', '-tune', 'zerolatency'] }
  ];

  for (const cand of candidates) {
    if (testEncoder(ffmpegPath, cand.name, cand.testArgs)) {
      cachedEncoderInfo = {
        available: true,
        ffmpegPath,
        encoder: cand.name,
        label: cand.label
      };
      return cachedEncoderInfo;
    }
  }

  cachedEncoderInfo = { available: false, ffmpegPath, encoder: null, label: null };
  return cachedEncoderInfo;
}

function buildEncoderArgs(encoderName, fps, bitrateKbps) {
  const gop = Math.max(15, fps * 2);
  const maxRate = bitrateKbps;
  const bufSize = Math.max(500, Math.round(bitrateKbps / 2));

  if (encoderName === 'h264_nvenc') {
    return [
      '-c:v', 'h264_nvenc',
      '-preset', 'p1',
      '-tune', 'll',
      '-zerolatency', '1',
      '-profile:v', 'baseline',
      '-bf', '0',
      '-g', String(gop),
      '-rc', 'cbr',
      '-b:v', `${bitrateKbps}k`,
      '-maxrate', `${maxRate}k`,
      '-bufsize', `${bufSize}k`
    ];
  }
  if (encoderName === 'h264_qsv') {
    return [
      '-c:v', 'h264_qsv',
      '-preset', 'veryfast',
      '-profile:v', 'baseline',
      '-bf', '0',
      '-g', String(gop),
      '-b:v', `${bitrateKbps}k`,
      '-maxrate', `${maxRate}k`,
      '-bufsize', `${bufSize}k`,
      '-look_ahead', '0'
    ];
  }
  if (encoderName === 'h264_amf') {
    return [
      '-c:v', 'h264_amf',
      '-usage', 'ultralowlatency',
      '-profile:v', 'baseline',
      '-bf', '0',
      '-g', String(gop),
      '-b:v', `${bitrateKbps}k`,
      '-maxrate', `${maxRate}k`,
      '-bufsize', `${bufSize}k`
    ];
  }
  return [
    '-c:v', 'libx264',
    '-preset', 'ultrafast',
    '-tune', 'zerolatency',
    '-profile:v', 'baseline',
    '-bf', '0',
    '-g', String(gop),
    '-b:v', `${bitrateKbps}k`,
    '-maxrate', `${maxRate}k`,
    '-bufsize', `${bufSize}k`
  ];
}

function findNextStartCode(buf, startIdx) {
  for (let i = startIdx; i < buf.length - 3; i++) {
    if (buf[i] === 0 && buf[i + 1] === 0) {
      if (buf[i + 2] === 1) return { pos: i, len: 3 };
      if (i < buf.length - 3 && buf[i + 2] === 0 && buf[i + 3] === 1) return { pos: i, len: 4 };
    }
  }
  return null;
}

class H264Streamer {
  constructor() {
    this.proc = null;
    this.statsTimer = null;
    this.cachedSps = null;
    this.cachedPps = null;
    this.rxBuf = Buffer.alloc(0);
    this.width = 1280;
    this.height = 720;
    this.fps = 30;
    this.bitrateKbps = 4000;
    this.framesSent = 0;
    this.bytesSent = 0;
    this.keyframesSent = 0;
    this.droppedFrames = 0;
  }

  getInfo() {
    return probeEncoder(false);
  }

  isRunning() {
    return this.proc !== null;
  }

  start({ bounds, fps, targetHeight, bitrateKbps, showCursor, onPacket, onStats, onFallback }) {
    this.stop();

    const info = probeEncoder(false);
    if (!info.available) {
      if (onFallback) onFallback('ffmpeg_or_encoder_unavailable');
      return false;
    }

    const srcX = Math.round(bounds.x || 0);
    const srcY = Math.round(bounds.y || 0);
    let srcW = Math.max(64, Math.round(bounds.w || 1920));
    let srcH = Math.max(64, Math.round(bounds.h || 1080));
    if (srcW % 2 !== 0) srcW--;
    if (srcH % 2 !== 0) srcH--;

    let outH = Math.min(srcH, Math.max(360, Math.round(targetHeight || srcH)));
    if (outH % 2 !== 0) outH--;
    let outW = Math.round((srcW * outH) / srcH);
    if (outW % 2 !== 0) outW++;

    this.width = outW;
    this.height = outH;
    this.fps = Math.max(1, Math.min(60, Math.round(fps || 30)));
    this.bitrateKbps = Math.max(500, Math.min(20000, Math.round(bitrateKbps || 4000)));
    this.cachedSps = null;
    this.cachedPps = null;
    this.rxBuf = Buffer.alloc(0);
    this.framesSent = 0;
    this.bytesSent = 0;
    this.keyframesSent = 0;
    this.droppedFrames = 0;

    const args = [
      '-hide_banner', '-loglevel', 'error',
      '-fflags', 'nobuffer',
      '-flags', 'low_delay',
      '-f', 'gdigrab',
      '-framerate', String(this.fps),
      '-draw_mouse', showCursor ? '1' : '0',
      '-offset_x', String(srcX),
      '-offset_y', String(srcY),
      '-video_size', `${srcW}x${srcH}`,
      '-i', 'desktop'
    ];

    if (outW !== srcW || outH !== srcH) {
      args.push('-vf', `scale=${outW}:${outH}:flags=fast_bilinear,format=yuv420p`);
    } else {
      args.push('-pix_fmt', 'yuv420p');
    }

    args.push(...buildEncoderArgs(info.encoder, this.fps, this.bitrateKbps));
    args.push('-f', 'h264', '-an', 'pipe:1');

    console.log(`[H264Stream] Starting ${info.encoder} (${outW}x${outH} @ ${this.fps} FPS, ${this.bitrateKbps} kbps, cursor=${showCursor ? 1 : 0})`);

    try {
      this.proc = spawn(info.ffmpegPath, args, {
        stdio: ['pipe', 'pipe', 'pipe'],
        windowsHide: true
      });
    } catch (err) {
      console.error('[H264Stream] Spawn error:', err.message);
      this.proc = null;
      if (onFallback) onFallback(err.message);
      return false;
    }

    let gotAnyData = false;
    let stderrBuf = '';

    this.proc.stderr.on('data', (chunk) => {
      stderrBuf += chunk.toString();
      if (stderrBuf.length > 2048) stderrBuf = stderrBuf.slice(-2048);
    });

    this.proc.stdout.on('data', (chunk) => {
      gotAnyData = true;
      this.rxBuf = this.rxBuf.length === 0 ? chunk : Buffer.concat([this.rxBuf, chunk]);
      this.parseAnnexB(onPacket);
    });

    this.proc.on('exit', (code) => {
      console.log(`[H264Stream] ffmpeg exited (code=${code})${stderrBuf ? ': ' + stderrBuf.trim().slice(0, 200) : ''}`);
      const wasRunning = this.proc !== null;
      this.stopTimers();
      this.proc = null;
      if (wasRunning && !gotAnyData && onFallback) {
        onFallback('ffmpeg_exited_without_frames');
      }
    });

    this.proc.on('error', (err) => {
      console.error('[H264Stream] Process error:', err.message);
      this.stopTimers();
      this.proc = null;
      if (onFallback) onFallback(err.message);
    });

    this.statsTimer = setInterval(() => {
      if (!onStats) return;
      onStats({
        engine: `H264-${info.label}`,
        fps: this.framesSent,
        kbps: Math.round((this.bytesSent * 8) / 1000),
        dropped: this.droppedFrames,
        deltas: Math.max(0, this.framesSent - this.keyframesSent),
        fulls: this.keyframesSent,
        height: this.height,
        quality: Math.round(this.bitrateKbps / 100), // shown compactly as bitrate marker
        captureMs: 0,
        encodeMs: 0,
        changedPct: 0
      });
      this.framesSent = 0;
      this.bytesSent = 0;
      this.keyframesSent = 0;
      this.droppedFrames = 0;
    }, 1000);

    return true;
  }

  parseAnnexB(onPacket) {
    let sc = findNextStartCode(this.rxBuf, 0);
    if (!sc) {
      if (this.rxBuf.length > 2 * 1024 * 1024) this.rxBuf = Buffer.alloc(0);
      return;
    }

    while (sc) {
      const next = findNextStartCode(this.rxBuf, sc.pos + sc.len);
      if (!next) {
        if (sc.pos > 0) this.rxBuf = this.rxBuf.subarray(sc.pos);
        return;
      }

      const nalStart = sc.pos;
      const nalEnd = next.pos;
      const nalHeaderIdx = nalStart + sc.len;
      if (nalHeaderIdx < nalEnd) {
        const nalType = this.rxBuf[nalHeaderIdx] & 0x1F;
        // Normalize every NAL with a 4-byte Annex-B start code for MediaCodec
        const body = this.rxBuf.subarray(nalHeaderIdx, nalEnd);
        const startCode = Buffer.from([0x00, 0x00, 0x00, 0x01]);
        const fullNal = Buffer.concat([startCode, body]);

        if (nalType === 7) {
          this.cachedSps = fullNal;
        } else if (nalType === 8) {
          this.cachedPps = fullNal;
        } else if (nalType === 5) {
          // IDR keyframe: prepend SPS+PPS so late-joining clients decode instantly
          const parts = [];
          if (this.cachedSps) parts.push(this.cachedSps);
          if (this.cachedPps) parts.push(this.cachedPps);
          parts.push(fullNal);
          this.emitAccessUnit(Buffer.concat(parts), true, onPacket);
        } else if (nalType === 1) {
          this.emitAccessUnit(fullNal, false, onPacket);
        }
      }

      sc = next;
    }
  }

  emitAccessUnit(nalData, isKeyframe, onPacket) {
    const header = Buffer.allocUnsafe(12);
    header[0] = 0x52; header[1] = 0x50; header[2] = 0x48; header[3] = 0x31; // 'RPH1'
    header[4] = isKeyframe ? 0x01 : 0x00;
    header[5] = 0x00;
    header.writeUInt16LE(this.width, 6);
    header.writeUInt16LE(this.height, 8);
    header.writeUInt16LE(0, 10);

    const packet = Buffer.concat([header, nalData]);
    this.framesSent++;
    this.bytesSent += packet.length;
    if (isKeyframe) this.keyframesSent++;

    if (onPacket) {
      const dropped = onPacket(packet, isKeyframe);
      if (dropped) this.droppedFrames++;
    }
  }

  stopTimers() {
    if (this.statsTimer) {
      clearInterval(this.statsTimer);
      this.statsTimer = null;
    }
  }

  stop() {
    this.stopTimers();
    if (this.proc) {
      const p = this.proc;
      this.proc = null;
      try {
        if (p.stdin && !p.stdin.destroyed) p.stdin.write('q\n');
      } catch (e) {}
      setTimeout(() => {
        try { p.kill('SIGTERM'); } catch (e) {}
      }, 200);
    }
    this.rxBuf = Buffer.alloc(0);
  }
}

module.exports = {
  H264Streamer,
  probeEncoder
};
