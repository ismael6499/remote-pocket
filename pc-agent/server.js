const express = require('express');
const http = require('http');
const WebSocket = require('ws');
const dgram = require('dgram');
const os = require('os');
const path = require('path');
const fs = require('fs');
const { spawn, exec, execFile } = require('child_process');
const { H264Streamer, probeEncoder } = require('./h264_streamer');
require('dotenv').config();

process.on('uncaughtException', (err) => {
  try {
    fs.appendFileSync(path.join(__dirname, 'server_err.log'), `[${new Date().toISOString()}] Uncaught: ${err.stack || err}\n`);
  } catch (e) {}
});

process.on('unhandledRejection', (reason) => {
  try {
    fs.appendFileSync(path.join(__dirname, 'server_err.log'), `[${new Date().toISOString()}] Rejection: ${reason}\n`);
  } catch (e) {}
});

process.on('beforeExit', (code) => {
  try {
    fs.appendFileSync(path.join(__dirname, 'server_err.log'), `[${new Date().toISOString()}] beforeExit code=${code}\n`);
  } catch (e) {}
});

process.on('exit', (code) => {
  try {
    fs.appendFileSync(path.join(__dirname, 'server_err.log'), `[${new Date().toISOString()}] exit code=${code}\n`);
  } catch (e) {}
});

// ==========================================
// CONFIGURATION & LOGGING
// ==========================================
const LOGS_DIR = path.join(__dirname, 'logs');
if (!fs.existsSync(LOGS_DIR)) {
  try { fs.mkdirSync(LOGS_DIR, { recursive: true }); } catch (e) {}
}
const AGENT_LOG_PATH = path.join(LOGS_DIR, 'agent.log');

function logAgent(level, message) {
  const ts = new Date().toISOString();
  const line = `[${ts}] [${level}] ${message}\n`;
  try {
    fs.appendFileSync(AGENT_LOG_PATH, line, 'utf-8');
  } catch (err) {
    console.error('[Logger] Failed to write to agent.log:', err.message);
  }
  if (level === 'ERROR') {
    console.error(`[${level}] ${message}`);
  } else if (level === 'WARN') {
    console.warn(`[${level}] ${message}`);
  } else {
    console.log(`[${level}] ${message}`);
  }
}
const CONFIG_PATH = path.join(__dirname, 'config.json');
const SHORTCUTS_PATH = path.join(__dirname, 'shortcuts.json');
const UPDATES_DIR = path.join(__dirname, 'updates');
const INPUT_HELPER_PATH = path.join(__dirname, 'InputHelper.exe');

let config = {
  deviceName: 'PC Personal',
  port: 5050,
  udpPort: 5051,
  pin: ''
};

try {
  if (fs.existsSync(CONFIG_PATH)) {
    const raw = fs.readFileSync(CONFIG_PATH, 'utf-8');
    config = { ...config, ...JSON.parse(raw) };
  }
} catch (err) {
  console.warn('[Config] Failed to load config.json, using defaults:', err.message);
}

if (config.screenOffApp === undefined) {
  const pushMonitorOffExists = fs.existsSync('C:\\Program Files\\PushMonitorOff\\PushMonitOff.exe');
  config.screenOffApp = pushMonitorOffExists;
  try {
    fs.writeFileSync(CONFIG_PATH, JSON.stringify(config, null, 2), 'utf-8');
    console.log(`[Config] One-time detected screenOffApp: ${config.screenOffApp} and saved to config.json`);
  } catch (err) {
    console.warn('[Config] Failed to persist detected screenOffApp:', err.message);
  }
}

if (!fs.existsSync(UPDATES_DIR)) {
  fs.mkdirSync(UPDATES_DIR, { recursive: true });
}

// ==========================================
// PERSISTENT INPUT HELPER PROCESS (--pipe)
// ==========================================
let inputProcess = null;
let inputProcessReady = false;

let restartingInputProcess = false;

function startInputProcess() {
  if (restartingInputProcess) return;
  if (!fs.existsSync(INPUT_HELPER_PATH)) {
    console.error(`[InputHelper] Binary not found at: ${INPUT_HELPER_PATH}. Run install.bat to compile.`);
    return;
  }

  try {
    if (inputProcess) {
      try { inputProcess.kill(); } catch (e) {}
      inputProcess = null;
    }
    inputProcessReady = false;

    inputProcess = spawn(INPUT_HELPER_PATH, ['--pipe'], {
      stdio: ['pipe', 'pipe', 'pipe'],
      windowsHide: true
    });
    logAgent('INFO', '[InputHelper] Spawned pipe PID: ' + inputProcess.pid);

    if (inputProcess.stderr) {
      inputProcess.stderr.on('data', (data) => {
        const str = data.toString().trim();
        if (str) {
          logAgent('ERROR', `InputHelper: ${str}`);
        }
      });
    }

    if (inputProcess.stdin) {
      inputProcess.stdin.on('error', (err) => {
        console.warn('[InputHelper] stdin stream error (prevented crash):', err.message);
      });
    }

    inputProcess.stdout.on('data', (data) => {
      const str = data.toString().trim();
      if (str.includes('READY')) {
        inputProcessReady = true;
        logAgent('INFO', '[InputHelper] Native pipe process ready.');
      } else if (str.includes('ERR')) {
        logAgent('WARN', '[InputHelper] Native pipe error: ' + str);
      }
    });

    inputProcess.on('exit', (code, signal) => {
      logAgent('WARN', `InputHelper pipe process exited (code=${code}, signal=${signal}). Restarting in 250ms...`);
      inputProcessReady = false;
      inputProcess = null;
      if (!restartingInputProcess) {
        restartingInputProcess = true;
        setTimeout(() => {
          restartingInputProcess = false;
          startInputProcess();
        }, 250);
      }
    });

    inputProcess.on('error', (err) => {
      console.error('[InputHelper] Pipe process error:', err.message);
    });
  } catch (err) {
    console.error('[InputHelper] Failed to spawn InputHelper:', err.message);
  }
}

function sendInputCommand(cmd) {
  if (!inputProcess || !inputProcess.stdin || inputProcess.stdin.destroyed) {
    startInputProcess();
  }
  if (inputProcess && inputProcess.stdin && !inputProcess.stdin.destroyed) {
    try {
      inputProcess.stdin.write(cmd + '\n', (err) => {
        if (err) console.warn('[InputHelper] write error callback:', err.message);
      });
      return true;
    } catch (e) {
      console.error('[InputHelper] Write error:', e.message);
    }
  }
  return false;
}

startInputProcess();

// ==========================================
// SCREEN STREAMING & MULTI-MONITOR MANAGER
// ==========================================
let screenStreamProcess = null;
const h264Streamer = new H264Streamer();
let streamCodecPref = 'auto'; // 'auto' | 'h264' | 'mjpeg'
let h264BitrateKbps = 4000;
const screenSubscribers = new Set();

let currentScreenFps = 30;
let currentMonitorIndex = 0;
let showPcCursor = false;
let screenQualityMode = 'auto'; // 'auto' | '540' | '720' | '1080'
let autoStreamHeight = 720;
let autoStreamQuality = 70;
let autoHealthyWindows = 0;
let droppedFramesInWindow = 0;
let maxBufferedInWindow = 0;
let autoAdaptTimer = null;
let lastCursorShape = 'arrow';
let lastPhoneSentClipboard = '';
let lastBroadcastClipboard = '';
let progressiveSharpness = true;
let windowFramesSent = 0;
let windowDeltasSent = 0;
let windowFullsSent = 0;
let windowBytesSent = 0;
let windowDrops = 0;
let windowSharpSent = 0;
const MAX_WS_BUFFER_BYTES = 192 * 1024;
const MAX_WS_BUFFER_SPAN_BYTES = 512 * 1024;
let cachedMonitorsInfo = { count: 1, active: 0, monitors: [{ index: 0, name: 'Display 1', w: 1920, h: 1080, primary: true }] };

let cachedKeyboardLayout = 'ESP';
let cachedKeyboardCulture = 'es-ES';
let cachedKeyboardName = 'Spanish';

function updateKeyboardLayout() {
  execFile(INPUT_HELPER_PATH, ['layout'], { timeout: 2000 }, (err, stdout) => {
    if (!err && stdout) {
      const match = stdout.match(/LAYOUT:([^,\r\n]+),([^\r\n]+)/);
      if (match) {
        cachedKeyboardCulture = match[1].trim();
        cachedKeyboardName = match[2].trim();
        if (cachedKeyboardCulture.toLowerCase().startsWith('es') || cachedKeyboardName.toLowerCase().includes('spanish')) {
          cachedKeyboardLayout = 'ESP';
        } else {
          cachedKeyboardLayout = 'ENG';
        }
        console.log(`[Keyboard] Detected layout: ${cachedKeyboardLayout} (${cachedKeyboardCulture} - ${cachedKeyboardName})`);
      }
    }
  });
}
updateKeyboardLayout();

function fetchMonitorsInfo(cb) {
  if (!fs.existsSync(INPUT_HELPER_PATH)) {
    if (cb) cb(cachedMonitorsInfo);
    return;
  }
  execFile(INPUT_HELPER_PATH, ['--monitors'], (err, stdout) => {
    if (!err && stdout) {
      try {
        const parsed = JSON.parse(stdout.trim());
        if (parsed && typeof parsed.count === 'number') {
          cachedMonitorsInfo = parsed;
          cachedMonitorsInfo.active = currentMonitorIndex;
          cachedMonitorsInfo.isContinuous = (currentMonitorIndex === -1);
        }
      } catch (e) {}
    }
    if (cb) cb(cachedMonitorsInfo);
  });
}

function broadcastMonitors() {
  fetchMonitorsInfo((info) => {
    const payload = JSON.stringify({ type: 'monitors_info', ...info, active: currentMonitorIndex });
    for (const client of wss.clients) {
      if (client.readyState === WebSocket.OPEN) {
        client.send(payload);
      }
    }
  });
}

function qualityForFps(fps) {
  if (fps >= 60) return '70';
  if (fps >= 30) return '75';
  if (fps >= 15) return '80';
  return '85';
}

function getEffectiveStreamParams() {
  if (screenQualityMode === '540') return { height: 540, quality: 62 };
  if (screenQualityMode === '720') return { height: 720, quality: 72 };
  if (screenQualityMode === '1080') return { height: 1080, quality: 80 };
  return { height: autoStreamHeight, quality: autoStreamQuality };
}

function pushStreamParamsToHelper() {
  if (screenStreamProcess && screenStreamProcess.stdin && !screenStreamProcess.stdin.destroyed) {
    const params = getEffectiveStreamParams();
    try {
      screenStreamProcess.stdin.write(`height ${params.height}\n`);
      screenStreamProcess.stdin.write(`quality ${params.quality}\n`);
    } catch (e) {}
  }
}

function startAutoAdaptLoop() {
  if (autoAdaptTimer) return;
  autoAdaptTimer = setInterval(() => {
    if (!screenStreamProcess || screenSubscribers.size === 0 || screenQualityMode !== 'auto') {
      droppedFramesInWindow = 0;
      maxBufferedInWindow = 0;
      return;
    }
    const drops = droppedFramesInWindow;
    const peakBuf = maxBufferedInWindow;
    droppedFramesInWindow = 0;
    maxBufferedInWindow = 0;

    const isSpan = (currentMonitorIndex === -1);
    const stepDownPeak = isSpan ? 320 * 1024 : 96 * 1024;
    const healthyPeak = isSpan ? 128 * 1024 : 32 * 1024;

    if (drops > 0 || peakBuf > stepDownPeak) {
      autoHealthyWindows = 0;
      const prevH = autoStreamHeight;
      if (autoStreamHeight > 720) {
        autoStreamHeight = 720;
        autoStreamQuality = 68;
      } else if (autoStreamHeight > 540) {
        autoStreamHeight = 540;
        autoStreamQuality = 56;
      } else if (autoStreamQuality > 48) {
        autoStreamQuality = Math.max(48, autoStreamQuality - 6);
      }
      if (autoStreamHeight !== prevH || drops > 1) {
        console.log(`[ScreenStream] Auto quality step DOWN -> ${autoStreamHeight}p q=${autoStreamQuality} (drops=${drops}, peakBuf=${peakBuf})`);
        pushStreamParamsToHelper();
      }
    } else if (peakBuf < healthyPeak) {
      autoHealthyWindows++;
      if (autoHealthyWindows >= 3) {
        autoHealthyWindows = 0;
        let changed = false;
        if (autoStreamQuality < 56) {
          autoStreamQuality = 56;
          changed = true;
        } else if (autoStreamHeight < 720) {
          autoStreamHeight = 720;
          autoStreamQuality = 68;
          changed = true;
        } else if (autoStreamHeight < 1080) {
          autoStreamHeight = 1080;
          autoStreamQuality = 76;
          changed = true;
        }
        if (changed) {
          console.log(`[ScreenStream] Auto quality step UP -> ${autoStreamHeight}p q=${autoStreamQuality}`);
          pushStreamParamsToHelper();
        }
      }
    } else {
      autoHealthyWindows = 0;
    }
  }, 1500);
}

function stopAutoAdaptLoop() {
  if (autoAdaptTimer) {
    clearInterval(autoAdaptTimer);
    autoAdaptTimer = null;
  }
  autoHealthyWindows = 0;
  droppedFramesInWindow = 0;
  maxBufferedInWindow = 0;
}

function getActiveMonitorBounds() {
  const info = cachedMonitorsInfo || {};
  if (currentMonitorIndex === -1) {
    if (info.virtualDesktop && info.virtualDesktop.w > 0 && info.virtualDesktop.h > 0) {
      return info.virtualDesktop;
    }
    return { x: 0, y: 0, w: 1920, h: 1080 };
  }
  const list = Array.isArray(info.monitors) ? info.monitors : [];
  const found = list.find(m => m.index === currentMonitorIndex) || list[0];
  if (found && found.w > 0 && found.h > 0) {
    return { x: found.x || 0, y: found.y || 0, w: found.w, h: found.h };
  }
  return { x: 0, y: 0, w: 1920, h: 1080 };
}

function shouldUseH264() {
  if (streamCodecPref === 'mjpeg') return false;
  const info = h264Streamer.getInfo();
  if (!info.available) return false;
  for (const client of screenSubscribers) {
    if (client.readyState === WebSocket.OPEN && client.supportsH264) {
      return true;
    }
  }
  return false;
}

function restartActiveStreamer() {
  if (screenSubscribers.size === 0) return;
  stopScreenStreamer();
  setTimeout(() => {
    if (screenSubscribers.size > 0) {
      startScreenStreamer(currentScreenFps);
    }
  }, 180);
}

function startScreenStreamer(fps = currentScreenFps) {
  if (screenStreamProcess || h264Streamer.isRunning()) return;
  const targetFps = Math.max(1, Math.min(60, fps));
  const { height, quality } = getEffectiveStreamParams();

  if (shouldUseH264()) {
    const bounds = getActiveMonitorBounds();
    const started = h264Streamer.start({
      bounds,
      fps: targetFps,
      targetHeight: height,
      bitrateKbps: h264BitrateKbps,
      showCursor: showPcCursor,
      onPacket: (packet, isKeyframe) => {
        let anyDropped = false;
        for (const client of screenSubscribers) {
          if (client.readyState === WebSocket.OPEN && client.supportsH264) {
            if (isKeyframe) {
              client.h264WaitKeyframe = false;
            } else if (client.h264WaitKeyframe) {
              continue;
            }
            const buf = client.bufferedAmount || 0;
            if (!isKeyframe && buf > 256 * 1024) {
              client.h264WaitKeyframe = true;
              anyDropped = true;
              continue;
            }
            client.send(packet, { binary: true });
          }
        }
        return anyDropped;
      },
      onStats: (st) => {
        let peakBufKB = 0;
        for (const client of screenSubscribers) {
          const kb = Math.round((client.bufferedAmount || 0) / 1024);
          if (kb > peakBufKB) peakBufKB = kb;
        }
        const outPayload = JSON.stringify({
          type: 'stream_stats',
          ...st,
          qualityMode: screenQualityMode,
          bufferedKB: peakBufKB
        });
        for (const client of screenSubscribers) {
          if (client.readyState === WebSocket.OPEN) {
            try { client.send(outPayload); } catch (e) {}
          }
        }
      },
      onFallback: (reason) => {
        console.log(`[H264Stream] Falling back to GDI-Delta (${reason})`);
        if (screenSubscribers.size > 0 && !screenStreamProcess) {
          startMjpegStreamer(targetFps, height, quality);
        }
      }
    });
    if (started) return;
  }

  startMjpegStreamer(targetFps, height, quality);
}

function startMjpegStreamer(targetFps, height, quality) {
  if (screenStreamProcess) return;
  if (!fs.existsSync(INPUT_HELPER_PATH)) return;

  lastCursorShape = '';
  console.log(`[ScreenStream] Starting binary stream (Monitor ${currentMonitorIndex}, ${targetFps} FPS, mode=${screenQualityMode}, ${height}p, ${quality}% quality, showCursor=${showPcCursor})...`);
  try {
    screenStreamProcess = spawn(INPUT_HELPER_PATH, ['--stream-bin', String(targetFps), String(quality), String(height), String(currentMonitorIndex), showPcCursor ? '1' : '0'], {
      stdio: ['pipe', 'pipe', 'ignore']
    });
    startAutoAdaptLoop();

    let rxBuf = Buffer.alloc(0);
    screenStreamProcess.stdout.on('data', (chunk) => {
      rxBuf = rxBuf.length === 0 ? chunk : Buffer.concat([rxBuf, chunk]);

      while (rxBuf.length >= 4) {
        const m0 = rxBuf[0], m1 = rxBuf[1], m2 = rxBuf[2], m3 = rxBuf[3];

        // 'RPB1' binary JPEG frame packet: [4B magic][4B jpegLen][2B cx][2B cy][2B sw][2B sh][jpeg]
        if (m0 === 0x52 && m1 === 0x50 && m2 === 0x42 && m3 === 0x31) {
          if (rxBuf.length < 16) break;
          const jpegLen = rxBuf.readUInt32LE(4);
          if (jpegLen <= 0 || jpegLen > 20 * 1024 * 1024) {
            rxBuf = rxBuf.subarray(4);
            continue;
          }
          const totalLen = 16 + jpegLen;
          if (rxBuf.length < totalLen) break;

          const cx = rxBuf.readUInt16LE(8);
          const cy = rxBuf.readUInt16LE(10);
          const sw = rxBuf.readUInt16LE(12);
          const sh = rxBuf.readUInt16LE(14);

          // Build exact 12-byte legacy-compatible 'RPKT' header + JPEG bytes (zero base64!)
          const payload = Buffer.allocUnsafe(12 + jpegLen);
          payload[0] = 0x52; payload[1] = 0x50; payload[2] = 0x4B; payload[3] = 0x54; // 'RPKT'
          payload.writeUInt16LE(cx, 4);
          payload.writeUInt16LE(cy, 6);
          payload.writeUInt16LE(sw, 8);
          payload.writeUInt16LE(sh, 10);
          rxBuf.copy(payload, 12, 16, totalLen);

          rxBuf = totalLen === rxBuf.length ? Buffer.alloc(0) : rxBuf.subarray(totalLen);

          windowFramesSent++;
          windowFullsSent++;
          windowBytesSent += payload.length;

          for (const client of screenSubscribers) {
            if (client.readyState === WebSocket.OPEN) {
              const buf = client.bufferedAmount || 0;
              if (buf > maxBufferedInWindow) maxBufferedInWindow = buf;
              const maxBuf = (currentMonitorIndex === -1) ? MAX_WS_BUFFER_SPAN_BYTES : MAX_WS_BUFFER_BYTES;
              if (buf > maxBuf) {
                droppedFramesInWindow++;
                windowDrops++;
                continue;
              }
              client.send(payload, { binary: true });
            }
          }
        // 'RPD1' dirty-rect delta JPEG packet: [4B magic][4B jpegLen][2B cx][2B cy][2B sw][2B sh][2B dx][2B dy][2B dw][2B dh][jpeg]
        } else if (m0 === 0x52 && m1 === 0x50 && m2 === 0x44 && m3 === 0x31) {
          if (rxBuf.length < 24) break;
          const jpegLen = rxBuf.readUInt32LE(4);
          if (jpegLen <= 0 || jpegLen > 20 * 1024 * 1024) {
            rxBuf = rxBuf.subarray(4);
            continue;
          }
          const totalLen = 24 + jpegLen;
          if (rxBuf.length < totalLen) break;

          const cx = rxBuf.readUInt16LE(8);
          const cy = rxBuf.readUInt16LE(10);
          const sw = rxBuf.readUInt16LE(12);
          const sh = rxBuf.readUInt16LE(14);
          const dx = rxBuf.readUInt16LE(16);
          const dy = rxBuf.readUInt16LE(18);
          const dw = rxBuf.readUInt16LE(20);
          const dh = rxBuf.readUInt16LE(22);

          // Build 20-byte 'RPKD' packet header + tile JPEG bytes
          const payload = Buffer.allocUnsafe(20 + jpegLen);
          payload[0] = 0x52; payload[1] = 0x50; payload[2] = 0x4B; payload[3] = 0x44; // 'RPKD'
          payload.writeUInt16LE(cx, 4);
          payload.writeUInt16LE(cy, 6);
          payload.writeUInt16LE(sw, 8);
          payload.writeUInt16LE(sh, 10);
          payload.writeUInt16LE(dx, 12);
          payload.writeUInt16LE(dy, 14);
          payload.writeUInt16LE(dw, 16);
          payload.writeUInt16LE(dh, 18);
          rxBuf.copy(payload, 20, 24, totalLen);

          rxBuf = totalLen === rxBuf.length ? Buffer.alloc(0) : rxBuf.subarray(totalLen);

          windowFramesSent++;
          windowDeltasSent++;
          windowBytesSent += payload.length;

          let anyLegacyNeedsForce = false;
          for (const client of screenSubscribers) {
            if (client.readyState === WebSocket.OPEN) {
              if (!client.supportsDelta) {
                anyLegacyNeedsForce = true;
                continue;
              }
              const buf = client.bufferedAmount || 0;
              if (buf > maxBufferedInWindow) maxBufferedInWindow = buf;
              const maxBuf = (currentMonitorIndex === -1) ? MAX_WS_BUFFER_SPAN_BYTES : MAX_WS_BUFFER_BYTES;
              if (buf > maxBuf) {
                droppedFramesInWindow++;
                windowDrops++;
                continue;
              }
              client.send(payload, { binary: true });
            }
          }
          if (anyLegacyNeedsForce && screenStreamProcess && screenStreamProcess.stdin && !screenStreamProcess.stdin.destroyed) {
            try { screenStreamProcess.stdin.write('force\n'); } catch (e) {}
          }
        // 'RPV1' viewport ROI JPEG packet: [4B magic][4B jpegLen][2B cx][2B cy][2B sw][2B sh][2B roiX][2B roiY][2B roiW][2B roiH][jpeg]
        } else if (m0 === 0x52 && m1 === 0x50 && m2 === 0x56 && m3 === 0x31) {
          if (rxBuf.length < 24) break;
          const jpegLen = rxBuf.readUInt32LE(4);
          if (jpegLen <= 0 || jpegLen > 20 * 1024 * 1024) {
            rxBuf = rxBuf.subarray(4);
            continue;
          }
          const totalLen = 24 + jpegLen;
          if (rxBuf.length < totalLen) break;

          const cx = rxBuf.readUInt16LE(8);
          const cy = rxBuf.readUInt16LE(10);
          const sw = rxBuf.readUInt16LE(12);
          const sh = rxBuf.readUInt16LE(14);
          const rx = rxBuf.readUInt16LE(16);
          const ry = rxBuf.readUInt16LE(18);
          const rw = rxBuf.readUInt16LE(20);
          const rh = rxBuf.readUInt16LE(22);

          // Build 20-byte 'RPKV' packet header + native ROI JPEG bytes
          const payload = Buffer.allocUnsafe(20 + jpegLen);
          payload[0] = 0x52; payload[1] = 0x50; payload[2] = 0x4B; payload[3] = 0x56; // 'RPKV'
          payload.writeUInt16LE(cx, 4);
          payload.writeUInt16LE(cy, 6);
          payload.writeUInt16LE(sw, 8);
          payload.writeUInt16LE(sh, 10);
          payload.writeUInt16LE(rx, 12);
          payload.writeUInt16LE(ry, 14);
          payload.writeUInt16LE(rw, 16);
          payload.writeUInt16LE(rh, 18);
          rxBuf.copy(payload, 20, 24, totalLen);

          rxBuf = totalLen === rxBuf.length ? Buffer.alloc(0) : rxBuf.subarray(totalLen);

          windowFramesSent++;
          windowDeltasSent++;
          windowBytesSent += payload.length;

          for (const client of screenSubscribers) {
            if (client.readyState === WebSocket.OPEN && client.supportsDelta) {
              const buf = client.bufferedAmount || 0;
              if (buf > maxBufferedInWindow) maxBufferedInWindow = buf;
              const maxBuf = (currentMonitorIndex === -1) ? MAX_WS_BUFFER_SPAN_BYTES : MAX_WS_BUFFER_BYTES;
              if (buf > maxBuf) {
                droppedFramesInWindow++;
                windowDrops++;
                continue;
              }
              client.send(payload, { binary: true });
            }
          }
        // 'RPST' stream telemetry JSON packet: [4B magic][4B len][utf8]
        } else if (m0 === 0x52 && m1 === 0x50 && m2 === 0x53 && m3 === 0x54) {
          if (rxBuf.length < 8) break;
          const len = rxBuf.readUInt32LE(4);
          if (len > 4096) {
            rxBuf = rxBuf.subarray(4);
            continue;
          }
          const totalLen = 8 + len;
          if (rxBuf.length < totalLen) break;
          const statsStr = rxBuf.toString('utf8', 8, totalLen);
          rxBuf = totalLen === rxBuf.length ? Buffer.alloc(0) : rxBuf.subarray(totalLen);
          try {
            const st = JSON.parse(statsStr);
            if (st.sharp) windowSharpSent++;
            let peakBufKB = 0;
            for (const client of screenSubscribers) {
              const kb = Math.round((client.bufferedAmount || 0) / 1024);
              if (kb > peakBufKB) peakBufKB = kb;
            }
            const outPayload = JSON.stringify({
              type: 'stream_stats',
              fps: windowFramesSent,
              kbps: Math.round((windowBytesSent * 8) / 1000),
              dropped: windowDrops,
              deltas: windowDeltasSent,
              fulls: windowFullsSent,
              sharp: windowSharpSent,
              height: st.height || getEffectiveStreamParams().height,
              quality: st.quality || getEffectiveStreamParams().quality,
              qualityMode: screenQualityMode,
              captureMs: st.captureMs || 0,
              encodeMs: st.encodeMs || 0,
              changedPct: st.changedPct || 0,
              engine: st.engine || 'GDI-Delta',
              bufferedKB: peakBufKB
            });
            windowFramesSent = 0;
            windowDeltasSent = 0;
            windowFullsSent = 0;
            windowBytesSent = 0;
            windowDrops = 0;
            windowSharpSent = 0;
            for (const client of screenSubscribers) {
              if (client.readyState === WebSocket.OPEN) {
                try { client.send(outPayload); } catch (e) {}
              }
            }
          } catch (e) {}
        // 'RPCS' cursor shape packet: [4B magic][1B len][utf8]
        } else if (m0 === 0x52 && m1 === 0x50 && m2 === 0x43 && m3 === 0x53) {
          if (rxBuf.length < 5) break;
          const len = rxBuf[4];
          const totalLen = 5 + len;
          if (rxBuf.length < totalLen) break;
          const shape = rxBuf.toString('utf8', 5, totalLen) || 'arrow';
          rxBuf = totalLen === rxBuf.length ? Buffer.alloc(0) : rxBuf.subarray(totalLen);
          if (shape !== lastCursorShape) {
            lastCursorShape = shape;
            const shapePayload = JSON.stringify({ type: 'cursor_shape', shape });
            for (const client of screenSubscribers) {
              if (client.readyState === WebSocket.OPEN) {
                try { client.send(shapePayload); } catch (e) {}
              }
            }
          }
        // 'RPCL' clipboard changed packet: [4B magic][4B len][utf8]
        } else if (m0 === 0x52 && m1 === 0x50 && m2 === 0x43 && m3 === 0x4C) {
          if (rxBuf.length < 8) break;
          const len = rxBuf.readUInt32LE(4);
          if (len > 65536) {
            rxBuf = rxBuf.subarray(4);
            continue;
          }
          const totalLen = 8 + len;
          if (rxBuf.length < totalLen) break;
          const clipText = rxBuf.toString('utf8', 8, totalLen);
          rxBuf = totalLen === rxBuf.length ? Buffer.alloc(0) : rxBuf.subarray(totalLen);
          if (clipText && clipText !== lastPhoneSentClipboard && clipText !== lastBroadcastClipboard) {
            lastBroadcastClipboard = clipText;
            const preview = clipText.replace(/\s+/g, ' ').trim().slice(0, 64);
            const clipPayload = JSON.stringify({ type: 'clipboard_changed', preview, text: clipText });
            for (const client of wss.clients) {
              if (client.readyState === WebSocket.OPEN) {
                try { client.send(clipPayload); } catch (e) {}
              }
            }
          }
        } else {
          // Resync to next 'R' byte if stray output occurred
          const nextR = rxBuf.indexOf(0x52, 1);
          rxBuf = nextR === -1 ? Buffer.alloc(0) : rxBuf.subarray(nextR);
        }
      }
    });

    screenStreamProcess.on('exit', () => {
      console.log('[ScreenStream] Screen streamer stopped.');
      screenStreamProcess = null;
      stopAutoAdaptLoop();
    });

    screenStreamProcess.on('error', (err) => {
      console.error('[ScreenStream] Stream process error:', err.message);
      screenStreamProcess = null;
      stopAutoAdaptLoop();
    });
  } catch (err) {
    console.error('[ScreenStream] Failed to start stream process:', err.message);
    screenStreamProcess = null;
    stopAutoAdaptLoop();
  }
}

function stopScreenStreamer() {
  stopAutoAdaptLoop();
  h264Streamer.stop();
  if (screenStreamProcess) {
    console.log('[ScreenStream] No subscribers active. Stopping streamer (0% CPU mode)...');
    try {
      if (screenStreamProcess.stdin && !screenStreamProcess.stdin.destroyed) {
        screenStreamProcess.stdin.write('stop\n');
      }
      setTimeout(() => {
        if (screenStreamProcess) {
          try { screenStreamProcess.kill(); } catch (e) {}
          screenStreamProcess = null;
        }
      }, 300);
    } catch (e) {
      screenStreamProcess = null;
    }
  }
}

function subscribeScreen(ws) {
  screenSubscribers.add(ws);
  if (screenSubscribers.size === 1) {
    startScreenStreamer();
  }
}

function unsubscribeScreen(ws) {
  screenSubscribers.delete(ws);
  if (screenSubscribers.size === 0) {
    stopScreenStreamer();
  }
}

// ==========================================
// HELPER FUNCTIONS (Audio, Brightness, Shortcuts)
// ==========================================
let cachedAudio = { volume: 50, muted: false, playing: false };
let cachedBrightness = 100;

function getAudioStatus() {
  return new Promise((resolve) => {
    exec(`"${INPUT_HELPER_PATH}" volume`, { timeout: 2000 }, (err, stdout) => {
      if (err) {
        return resolve(cachedAudio);
      }
      const match = stdout.match(/AUDIO:(.+)/);
      if (match) {
        try {
          cachedAudio = JSON.parse(match[1]);
          return resolve(cachedAudio);
        } catch (e) {}
      }
      resolve(cachedAudio);
    });
  });
}

function setAudioVolume(level) {
  const safeVol = Math.max(0, Math.min(100, parseInt(level, 10) || 0));
  cachedAudio.volume = safeVol;
  sendInputCommand(`vol ${safeVol}`);
}

function toggleAudioMute(muted) {
  if (typeof muted === 'boolean') {
    cachedAudio.muted = muted;
    sendInputCommand(`mute ${muted}`);
  } else {
    cachedAudio.muted = !cachedAudio.muted;
    sendInputCommand('mute');
  }
}

function getBrightness() {
  return new Promise((resolve) => {
    const cmd = `powershell -NoProfile -Command "try { (Get-CimInstance -Namespace root/wmi -ClassName WmiMonitorBrightness -ErrorAction Stop).CurrentBrightness } catch { 100 }"`;
    exec(cmd, { timeout: 3000 }, (err, stdout) => {
      if (err) return resolve(cachedBrightness);
      const val = parseInt(stdout.trim(), 10);
      cachedBrightness = isNaN(val) ? 100 : val;
      resolve(cachedBrightness);
    });
  });
}

let brightnessBusy = false;
let brightnessPending = null;
let monitorianPath = null;

function detectMonitorian() {
  const userProf = process.env.USERPROFILE || 'C:\\Users\\' + (process.env.USERNAME || 'agust');
  const localApp = process.env.LOCALAPPDATA || path.join(userProf, 'AppData', 'Local');
  const progFiles = process.env.ProgramFiles || 'C:\\Program Files';

  const candidates = [
    path.join(localApp, 'Microsoft', 'WindowsApps', 'Monitorian.exe'),
    path.join(localApp, 'Monitorian', 'Monitorian.exe'),
    path.join(localApp, 'Programs', 'Monitorian', 'Monitorian.exe'),
    path.join(progFiles, 'Monitorian', 'Monitorian.exe'),
    path.join(userProf, 'Tools', 'launcher', 'Monitorian.exe'),
    path.join(userProf, 'Tools', 'Monitorian.exe')
  ];
  for (const c of candidates) {
    if (c && fs.existsSync(c)) {
      monitorianPath = c;
      console.log(`[Brightness] Detected Monitorian CLI at: ${c}`);
      return;
    }
  }
}
detectMonitorian();

let cachedMonitorBrightness = {};

function setBrightness(level, monitorIndex = currentMonitorIndex) {
  const safeLevel = Math.max(0, Math.min(100, parseInt(level, 10) || 0));
  const targetMon = (monitorIndex !== undefined && monitorIndex !== null && monitorIndex >= 0)
    ? monitorIndex
    : (currentMonitorIndex >= 0 ? currentMonitorIndex : 0);

  cachedMonitorBrightness[targetMon] = safeLevel;
  cachedBrightness = safeLevel;

  // 1. Send native DDC/CI & Gamma command to persistent InputHelper (0ms latency)
  sendInputCommand(`brightness ${safeLevel} ${targetMon}`);

  // 2. If Monitorian CLI is available, trigger it for this exact monitor
  if (monitorianPath) {
    try {
      const monArg = String(targetMon + 1);
      execFile(monitorianPath, ['/set', monArg, String(safeLevel)], { windowsHide: true }, (err) => {
        if (err) console.warn('[Brightness] Monitorian CLI warning:', err.message);
      });
    } catch (e) {}
  }

  // 3. If primary/internal display (monitor 0) only, invoke WMI
  if (targetMon === 0) {
    if (brightnessBusy) {
      brightnessPending = safeLevel;
      return Promise.resolve(safeLevel);
    }
    brightnessBusy = true;
    return new Promise((resolve) => {
      const cmd = `powershell -NoProfile -NonInteractive -Command "try { Invoke-CimMethod -InputObject (Get-CimInstance -Namespace root/wmi -ClassName WmiMonitorBrightnessMethods -ErrorAction Stop)[0] -MethodName WmiSetBrightness -Arguments @{ Timeout = 1; Brightness = ${safeLevel} } -ErrorAction Stop } catch { try { Invoke-CimMethod -InputObject (Get-CimInstance -Namespace root/wmi -ClassName WmiMonitorBrightnessMethods -ErrorAction Stop) -MethodName WmiSetBrightness -Arguments @{ Timeout = 1; Brightness = ${safeLevel} } -ErrorAction Stop } catch {} }"`;
      exec(cmd, { timeout: 4000, windowsHide: true }, () => {
        brightnessBusy = false;
        resolve(safeLevel);
        if (brightnessPending !== null) {
          const next = brightnessPending;
          brightnessPending = null;
          setBrightness(next, targetMon);
        }
      });
    });
  }

  return Promise.resolve(safeLevel);
}

function getClipboardText() {
  return new Promise((resolve) => {
    exec(`"${INPUT_HELPER_PATH}" clip`, { timeout: 2000 }, (err, stdout) => {
      if (err) return resolve('');
      const match = stdout.match(/CLIP:(.+)/);
      if (match) {
        try {
          const txt = Buffer.from(match[1].trim(), 'base64').toString('utf-8');
          return resolve(txt);
        } catch (e) {}
      }
      resolve('');
    });
  });
}

function setClipboardText(text) {
  const b64 = Buffer.from(text || '', 'utf-8').toString('base64');
  sendInputCommand(`setclip ${b64}`);
}

function getSystemIdleMs() {
  return new Promise((resolve) => {
    execFile(INPUT_HELPER_PATH, ['idle'], { timeout: 2000, windowsHide: true }, (err, stdout) => {
      if (!err && stdout) {
        const match = stdout.match(/IDLE:(\d+)/);
        if (match) {
          return resolve(parseInt(match[1], 10) || 0);
        }
      }
      resolve(0);
    });
  });
}

function expandEnv(str) {
  if (!str || typeof str !== 'string') return str;
  return str.replace(/%([^%]+)%/g, (_, n) => process.env[n] || '');
}

function loadShortcuts() {
  try {
    if (fs.existsSync(SHORTCUTS_PATH)) {
      const items = JSON.parse(fs.readFileSync(SHORTCUTS_PATH, 'utf-8'));
      if (Array.isArray(items)) {
        return items.filter((item) => {
          const check = item.checkPath || (item.checkExists ? item.path : null);
          if (check) {
            const exp = expandEnv(check);
            return fs.existsSync(check) || fs.existsSync(exp);
          }
          return true;
        });
      }
    }
  } catch (err) {
    console.error('[Shortcuts] Load error:', err.message);
  }
  return [];
}

// ==========================================
// EXPRESS & REST API
// ==========================================
const app = express();
app.use(express.json());
app.use(express.urlencoded({ extended: true }));

// Pin verification middleware (if pin configured)
function verifyPin(req, res, next) {
  if (!config.pin || config.pin.trim() === '') return next();
  const reqPin = req.headers['x-pin'] || req.query.pin || req.body?.pin;
  if (reqPin === config.pin) return next();
  const clientIp = req.ip || req.socket?.remoteAddress || 'unknown';
  logAgent('WARN', `Unauthorized HTTP ${req.method} ${req.path} from ${clientIp} - invalid or missing PIN`);
  return res.status(401).json({ error: 'Unauthorized: Invalid PIN' });
}

// Static serve for OTA updates
app.use('/updates', express.static(UPDATES_DIR));

// Status & Info
app.get('/api/status', verifyPin, async (req, res) => {
  const audio = await getAudioStatus();
  const brightness = await getBrightness();
  res.json({
    deviceName: config.deviceName,
    hostname: os.hostname(),
    platform: os.platform(),
    uptime: Math.round(os.uptime()),
    totalMemory: Math.round(os.totalmem() / 1024 / 1024),
    freeMemory: Math.round(os.freemem() / 1024 / 1024),
    audio,
    brightness,
    screenOffApp: Boolean(config.screenOffApp),
    keyboardLayout: cachedKeyboardLayout,
    keyboardCulture: cachedKeyboardCulture,
    keyboardName: cachedKeyboardName,
    version: '1.0.6'
  });
});

// Single screen capture frame (HTTP)
app.get('/api/screen/frame', verifyPin, (req, res) => {
  exec(`"${INPUT_HELPER_PATH}" --capture 65 720`, { timeout: 3000, maxBuffer: 10 * 1024 * 1024 }, (err, stdout) => {
    if (err) return res.status(500).json({ error: 'Failed to capture frame' });
    const match = stdout.match(/FRAME:(.+)/);
    if (!match) return res.status(500).json({ error: 'Invalid frame output' });
    const raw = match[1].trim();
    const colonIdx = raw.indexOf(':');
    let b64 = raw;
    if (colonIdx !== -1) {
      const coords = raw.substring(0, colonIdx).split(',');
      if (coords.length === 4) {
        res.setHeader('X-Cursor-X', coords[0]);
        res.setHeader('X-Cursor-Y', coords[1]);
        res.setHeader('X-Screen-W', coords[2]);
        res.setHeader('X-Screen-H', coords[3]);
      }
      b64 = raw.substring(colonIdx + 1);
    }
    const buffer = Buffer.from(b64, 'base64');
    res.contentType('image/jpeg');
    res.send(buffer);
  });
});

// Audio API
app.get('/api/audio', verifyPin, async (req, res) => {
  const audio = await getAudioStatus();
  res.json(audio);
});

app.post('/api/audio/volume', verifyPin, (req, res) => {
  const { volume } = req.body;
  if (volume !== undefined) {
    setAudioVolume(volume);
    return res.json({ success: true, volume });
  }
  res.status(400).json({ error: 'Missing volume parameter' });
});

app.post('/api/audio/mute', verifyPin, (req, res) => {
  const { muted } = req.body;
  toggleAudioMute(muted);
  res.json({ success: true });
});

app.post('/api/audio/action', verifyPin, (req, res) => {
  const { action } = req.body;
  switch (action) {
    case 'up':
      sendInputCommand('k volume_up');
      break;
    case 'down':
      sendInputCommand('k volume_down');
      break;
    case 'mute':
      sendInputCommand('k volume_mute');
      break;
    case 'play_pause':
    case 'media_play_pause':
      sendInputCommand('k media_play_pause');
      break;
    case 'next':
    case 'media_next':
      sendInputCommand('k media_next');
      break;
    case 'prev':
    case 'media_prev':
      sendInputCommand('k media_prev');
      break;
    default:
      return res.status(400).json({ error: 'Invalid audio action' });
  }
  res.json({ success: true, action });
});

// Brightness API
app.get('/api/brightness', verifyPin, async (req, res) => {
  const brightness = await getBrightness();
  res.json({ brightness });
});

app.post('/api/brightness', verifyPin, async (req, res) => {
  const { brightness, monitor } = req.body;
  if (brightness !== undefined) {
    const mon = monitor !== undefined ? monitor : currentMonitorIndex;
    const val = await setBrightness(brightness, mon);
    return res.json({ success: true, brightness: val, monitor: mon });
  }
  res.status(400).json({ error: 'Missing brightness parameter' });
});

// Clipboard API
app.get('/api/clipboard', verifyPin, async (req, res) => {
  const text = await getClipboardText();
  res.json({ text });
});

app.post('/api/clipboard', verifyPin, (req, res) => {
  const { text } = req.body;
  setClipboardText(text || '');
  res.json({ success: true });
});

// Rename Device API (persists to config.json)
app.post('/api/device/name', verifyPin, (req, res) => {
  const { name } = req.body || {};
  if (!name || typeof name !== 'string' || !name.trim()) {
    return res.status(400).json({ success: false, error: 'Invalid name' });
  }
  config.deviceName = name.trim();
  try {
    fs.writeFileSync(CONFIG_PATH, JSON.stringify(config, null, 2), 'utf-8');
    console.log(`[Config] Device renamed to: "${config.deviceName}" via REST`);
    res.json({ success: true, deviceName: config.deviceName });
  } catch (err) {
    console.error('[Config] Failed to save config:', err);
    res.status(500).json({ success: false, error: err.message });
  }
});

// Mobile Diagnostics & Logs API

app.post('/api/logs', (req, res) => {
  const { logs, deviceName, clientInfo } = req.body || {};
  const ip = req.ip || req.connection.remoteAddress;
  const timestamp = new Date().toISOString();
  console.log(`[MobileLogs] Received logs from ${deviceName || ip} (${timestamp})`);

  const logEntry = `\n======================================================\n` +
                   `[LOG ENTRY] Timestamp: ${timestamp} | IP: ${ip} | Device: ${deviceName || 'Unknown'}\n` +
                   `Client Info: ${JSON.stringify(clientInfo || {})}\n` +
                   `------------------------------------------------------\n` +
                   `${logs || 'No log content'}\n` +
                   `======================================================\n`;

  const logFilePath = path.join(LOGS_DIR, 'mobile_client.log');
  fs.appendFile(logFilePath, logEntry, 'utf8', (err) => {
    if (err) {
      console.error('[MobileLogs] Error saving log file:', err.message);
      return res.status(500).json({ error: 'Failed to write logs to disk' });
    }
    res.json({ success: true, message: 'Logs saved successfully' });
  });
});

app.get('/api/logs', verifyPin, (req, res) => {
  const logFilePath = path.join(LOGS_DIR, 'mobile_client.log');
  if (fs.existsSync(logFilePath)) {
    res.contentType('text/plain');
    res.sendFile(logFilePath);
  } else {
    res.status(404).send('No mobile logs recorded yet.');
  }
});

function runShortcutById(id) {
  const shortcuts = loadShortcuts();
  const target = shortcuts.find((s) => s.id === id);
  if (!target) {
    logAgent('WARN', `Shortcut not found for id: ${id}`);
    return false;
  }

  let cmd = expandEnv(target.command);
  if (target.key || target.action === 'key' || target.id === 'grayscale' || (cmd && cmd.startsWith('InputHelper.exe key '))) {
    const keyToSend = target.key || (target.id === 'grayscale' ? 'grayscale' : cmd.substring('InputHelper.exe key '.length).trim());
    if (keyToSend) {
      logAgent('INFO', `Executing shortcut key via native pipe: ${target.name} (id: ${target.id}, key: ${keyToSend})`);
      sendInputCommand(`k ${keyToSend}`);
      return true;
    }
  }

  let targetCwd = target.cwd ? expandEnv(target.cwd) : null;
  if (!targetCwd && target.checkPath) {
    try {
      const expCheck = expandEnv(target.checkPath);
      targetCwd = fs.existsSync(expCheck) ? path.dirname(expCheck) : (fs.existsSync(target.checkPath) ? path.dirname(target.checkPath) : null);
    } catch (e) {}
  }

  logAgent('INFO', `Executing shortcut: ${target.name} (id: ${target.id}, cmd: ${cmd})`);
  try {
    const child = spawn(cmd, {
      cwd: targetCwd || undefined,
      shell: true,
      detached: true,
      stdio: 'ignore',
      windowsHide: Boolean(target.hideWindow)
    });
    child.unref();
  } catch (err) {
    logAgent('ERROR', `Error spawning shortcut ${target.name}: ${err.message}`);
  }
  return true;
}

// Shortcuts API
app.get('/api/shortcuts', verifyPin, (req, res) => {
  res.json(loadShortcuts());
});

app.post('/api/shortcuts/run', verifyPin, (req, res) => {
  const { id } = req.body;
  const ok = runShortcutById(id);
  if (!ok) {
    return res.status(404).json({ error: 'Shortcut not found' });
  }
  res.json({ success: true, message: `Executed shortcut id: ${id}` });
});

// System Power Controls
app.post('/api/system/lock', verifyPin, (req, res) => {
  console.log('[System] Lock workstation requested');
  exec('rundll32.exe user32.dll,LockWorkStation');
  res.json({ success: true, action: 'lock' });
});

app.post('/api/system/sleep', verifyPin, (req, res) => {
  console.log('[System] Sleep requested');
  res.json({ success: true, action: 'sleep' });
  setTimeout(() => {
    exec('rundll32.exe powrprof.dll,SetSuspendState 0,1,0');
  }, 1000);
});

app.post('/api/system/shutdown', verifyPin, (req, res) => {
  console.log('[System] Shutdown requested');
  res.json({ success: true, action: 'shutdown' });
  setTimeout(() => {
    exec('shutdown /s /t 0');
  }, 1000);
});

app.post('/api/system/restart', verifyPin, (req, res) => {
  console.log('[System] Restart requested');
  res.json({ success: true, action: 'restart' });
  setTimeout(() => {
    exec('shutdown /r /t 0');
  }, 1000);
});

function executeScreenOff() {
  console.log('[System] Screen off sequence (Win -> Win -> Alt+X) requested');
  sendInputCommand('screenoff');
}

app.post('/api/system/screen_off', verifyPin, (req, res) => {
  executeScreenOff();
  res.json({ success: true, action: 'screen_off' });
});

app.get('/api/system/idle', verifyPin, async (req, res) => {
  const idleMs = await getSystemIdleMs();
  res.json({
    idleMs,
    idleSeconds: Math.floor(idleMs / 1000),
    deviceName: config.deviceName,
    hostname: os.hostname()
  });
});

app.post('/api/input/ping', verifyPin, async (req, res) => {
  const { mode = 'both', minIdleSeconds = 45, force = false } = req.body || {};
  const safeMode = ['both', 'mouse', 'shift'].includes(mode) ? mode : 'both';
  const idleMs = await getSystemIdleMs();
  const idleSeconds = Math.floor(idleMs / 1000);

  if (!force && typeof minIdleSeconds === 'number' && minIdleSeconds > 0 && idleSeconds < minIdleSeconds) {
    return res.json({
      success: true,
      executed: false,
      skipped: true,
      reason: 'user_active',
      mode: safeMode,
      idleMs,
      idleSeconds
    });
  }

  sendInputCommand(`input_ping ${safeMode}`);
  res.json({
    success: true,
    executed: true,
    skipped: false,
    mode: safeMode,
    idleMs,
    idleSeconds
  });
});

app.post('/api/input/mouse', verifyPin, (req, res) => {
  const { action = 'move', dx = 0, dy = 0, button = 'left' } = req.body || {};
  if (action === 'ping') {
    sendInputCommand('input_ping mouse');
    return res.json({ success: true, action: 'ping' });
  }
  if (action === 'click') {
    sendInputCommand(`c ${button}`);
    return res.json({ success: true, action: 'click', button });
  }
  sendInputCommand(`m ${Math.round(Number(dx) || 0)} ${Math.round(Number(dy) || 0)}`);
  res.json({ success: true, action: 'move' });
});

app.post('/api/input/key', verifyPin, (req, res) => {
  const { key } = req.body || {};
  if (!key || typeof key !== 'string') {
    return res.status(400).json({ error: 'Missing key parameter' });
  }
  sendInputCommand(`k ${key.trim()}`);
  res.json({ success: true, key: key.trim() });
});

// Multi-Monitor API
app.get('/api/monitors', (req, res) => {
  fetchMonitorsInfo((info) => {
    res.json({ success: true, ...info, active: currentMonitorIndex });
  });
});

app.post('/api/monitors/select', (req, res) => {
  const index = parseInt(req.body.index, 10);
  if (!isNaN(index)) {
    const targetIndex = Math.max(-1, index);
    currentMonitorIndex = targetIndex;
    console.log(`[Monitor] Switched to monitor index ${targetIndex} via REST`);
    sendInputCommand(`monitor ${targetIndex}`);
    if (screenStreamProcess && screenStreamProcess.stdin && !screenStreamProcess.stdin.destroyed) {
      try {
        screenStreamProcess.stdin.write(`monitor ${targetIndex}\n`);
      } catch (e) {}
    }
    broadcastMonitors();
    return res.json({ success: true, active: currentMonitorIndex });
  }
  res.status(400).json({ success: false, error: 'Invalid monitor index' });
});

// Agent Self-Restart Endpoint (Express Gateway style via remote_restart.vbs)
app.post(['/api/server/restart', '/api/agent/restart', '/gateway/restart'], verifyPin, (req, res) => {
  console.log('[Server] Received agent restart request (/api/server/restart)...');
  res.json({ success: true, message: 'Restarting Remote Pocket agent in background...' });

  const vbsPath = path.join(__dirname, 'remote_restart.vbs');
  const child = spawn('wscript.exe', [vbsPath], {
    detached: true,
    stdio: 'ignore'
  });
  child.unref();

  setTimeout(() => {
    cleanup();
    process.exit(0);
  }, 1000);
});

// OTA Updates Endpoint
app.get('/api/version', (req, res) => {
  const apkPath = path.join(UPDATES_DIR, 'app-release.apk');
  const exists = fs.existsSync(apkPath);
  res.json({
    versionCode: 3,
    versionName: '1.0.2',
    hasUpdateFile: exists,
    apkUrl: exists ? '/updates/app-release.apk' : null
  });
});

// ==========================================
// HTTP SERVER & WEBSOCKET SERVER
// ==========================================
const server = http.createServer(app);
const wss = new WebSocket.Server({ server, perMessageDeflate: false });

wss.on('connection', (ws, req) => {
  const clientIp = req.socket?.remoteAddress || 'unknown';

  let reqPin = null;
  try {
    const parsedUrl = new URL(req.url, 'http://localhost');
    reqPin = parsedUrl.searchParams.get('pin');
  } catch (e) {}
  if (!reqPin && req.headers) {
    reqPin = req.headers['x-pin'];
  }

  if (config.pin && config.pin.trim() !== '') {
    if (reqPin !== config.pin) {
      logAgent('WARN', `Rejected WebSocket connection from ${clientIp} - invalid or missing PIN`);
      try {
        ws.close(4401, 'Unauthorized');
      } catch (e) {
        try { ws.terminate(); } catch (ignored) {}
      }
      return;
    }
  }

  logAgent('INFO', `WebSocket client connected from ${clientIp}`);

  ws.isSubscribedToScreen = false;

  if (ws.readyState === WebSocket.OPEN) {
    ws.send(JSON.stringify({
      type: 'device_info',
      deviceName: config.deviceName,
      keyboardLayout: cachedKeyboardLayout,
      keyboardCulture: cachedKeyboardCulture,
      keyboardName: cachedKeyboardName,
      brightness: cachedBrightness,
      audio: cachedAudio,
      screenOffApp: Boolean(config.screenOffApp)
    }));
  }

  fetchMonitorsInfo((info) => {
    if (ws.readyState === WebSocket.OPEN) {
      ws.send(JSON.stringify({ type: 'monitors_info', ...info, active: currentMonitorIndex }));
    }
  });

  ws.on('message', (message, isBinary) => {
    if (isBinary) {
      // Compact 5-byte binary mouse packets (zero JSON/GC overhead)
      if (message.length >= 5) {
        const opcode = message[0];
        if (opcode === 0x01) {
          const dx = message.readInt16LE(1);
          const dy = message.readInt16LE(3);
          sendInputCommand(`m ${dx} ${dy}`);
        } else if (opcode === 0x02) {
          const x = message.readUInt16LE(1);
          const y = message.readUInt16LE(3);
          sendInputCommand(`ma ${x} ${y}`);
        }
      }
      return;
    }
    try {
      const data = JSON.parse(message.toString());
      if (data.type !== 'mouse_move' && data.type !== 'mouse_abs' && data.type !== 'mouse_move_abs') {
        console.log(`[WS Input] Action: ${data.type} ${JSON.stringify(data)}`);
      }
      handleWebSocketMessage(ws, data);
    } catch (err) {
      console.error('[WebSocket] Bad message JSON:', err.message);
    }
  });

  ws.on('close', (code) => {
    logAgent('INFO', `WebSocket client disconnected from ${clientIp} (code=${code})`);
    if (ws.isSubscribedToScreen) {
      unsubscribeScreen(ws);
    }
  });

  ws.on('error', (err) => {
    logAgent('ERROR', `WebSocket error from ${clientIp}: ${err.message}`);
    if (ws.isSubscribedToScreen) {
      unsubscribeScreen(ws);
    }
  });
});

function handleWebSocketMessage(ws, data) {
  switch (data.type) {
    // Mouse
    case 'mouse_move':
      if (typeof data.dx === 'number' && typeof data.dy === 'number') {
        sendInputCommand(`m ${Math.round(data.dx)} ${Math.round(data.dy)}`);
      }
      break;
    case 'mouse_abs':
    case 'mouse_move_abs':
      if (typeof data.x === 'number' && typeof data.y === 'number') {
        sendInputCommand(`ma ${Math.round(data.x)} ${Math.round(data.y)}`);
      }
      break;
    case 'mouse_click':
      sendInputCommand(`c ${data.button || 'left'}`);
      break;
    case 'mouse_double_click':
      sendInputCommand(`dc ${data.button || 'left'}`);
      break;
    case 'mouse_down':
      sendInputCommand(`d ${data.button || 'left'}`);
      break;
    case 'mouse_up':
      sendInputCommand(`u ${data.button || 'left'}`);
      break;
    case 'mouse_scroll':
      if (typeof data.delta === 'number') {
        sendInputCommand(`s ${Math.round(data.delta)}`);
      }
      break;
    case 'mouse_hscroll':
      if (typeof data.delta === 'number') {
        sendInputCommand(`sh ${Math.round(data.delta)}`);
      }
      break;

    // Clipboard
    case 'get_clipboard':
      getClipboardText().then((clipText) => {
        if (ws.readyState === WebSocket.OPEN) {
          ws.send(JSON.stringify({ type: 'clipboard_content', text: clipText }));
        }
      });
      break;
    case 'set_clipboard':
      if (typeof data.text === 'string') {
        lastPhoneSentClipboard = data.text;
        setClipboardText(data.text);
      }
      break;

    // Keyboard
    case 'key_press':
      if (data.key) {
        sendInputCommand(`k ${data.key}`);
      }
      break;
    case 'type_text':
      if (data.text) {
        if (data.text.length > 25 || data.text.includes('\n') || data.text.includes('\r')) {
          const b64 = Buffer.from(data.text, 'utf-8').toString('base64');
          sendInputCommand(`p ${b64}`);
        } else {
          const clean = data.text.replace(/[\r\n]+/g, ' ');
          const b64 = Buffer.from(clean, 'utf-8').toString('base64');
          sendInputCommand(`tb ${b64}`);
        }
      }
      break;
    case 'paste':
      if (data.text) {
        lastPhoneSentClipboard = data.text;
        const b64 = Buffer.from(data.text, 'utf-8').toString('base64');
        sendInputCommand(`p ${b64}`);
      }
      break;
    case 'set_device_name':
    case 'rename_device':
      if (data.name && typeof data.name === 'string' && data.name.trim()) {
        config.deviceName = data.name.trim();
        try {
          fs.writeFileSync(CONFIG_PATH, JSON.stringify(config, null, 2), 'utf-8');
          console.log(`[Config] Device renamed to: "${config.deviceName}" via WS`);
          ws.send(JSON.stringify({ type: 'device_name_updated', deviceName: config.deviceName }));
        } catch (err) {
          console.error('[Config] Failed to save config:', err);
        }
      }
      break;
    case 'release_modifiers':
      sendInputCommand('r');
      break;
    case 'run_shortcut':
      if (data.id) {
        runShortcutById(data.id);
      }
      break;

    // Screen Stream control
    case 'start_screen_stream':
      ws.isSubscribedToScreen = true;
      ws.supportsDelta = Boolean(data.supportsDelta);
      ws.supportsH264 = Boolean(data.supportsH264);
      ws.h264WaitKeyframe = true;
      subscribeScreen(ws);
      if (screenStreamProcess && screenStreamProcess.stdin && !screenStreamProcess.stdin.destroyed) {
        try {
          screenStreamProcess.stdin.write(`sharp ${progressiveSharpness ? 1 : 0}\n`);
          screenStreamProcess.stdin.write('force\n');
        } catch (e) {}
      }
      ws.send(JSON.stringify({ type: 'screen_stream_started' }));
      break;
    case 'set_stream_codec':
      if (typeof data.codec === 'string') {
        const allowed = ['auto', 'h264', 'mjpeg'];
        streamCodecPref = allowed.includes(data.codec) ? data.codec : 'auto';
        console.log(`[ScreenStream] Codec preference set to: ${streamCodecPref}`);
        restartActiveStreamer();
      }
      break;
    case 'set_h264_bitrate':
      if (typeof data.kbps === 'number') {
        h264BitrateKbps = Math.max(500, Math.min(20000, Math.round(data.kbps)));
        console.log(`[ScreenStream] H.264 bitrate set to: ${h264BitrateKbps} kbps`);
        if (h264Streamer.isRunning()) restartActiveStreamer();
      }
      break;
    case 'stop_screen_stream':
      if (ws.isSubscribedToScreen) {
        ws.isSubscribedToScreen = false;
        unsubscribeScreen(ws);
        ws.send(JSON.stringify({ type: 'screen_stream_stopped' }));
      }
      break;
    case 'set_screen_fps':
    case 'screen_fps':
      if (typeof data.fps === 'number') {
        const newFps = Math.max(1, Math.min(60, Math.round(data.fps)));
        currentScreenFps = newFps;
        console.log(`[ScreenStream] Client requested ${newFps} FPS`);
        if (h264Streamer.isRunning()) {
          restartActiveStreamer();
        } else if (screenStreamProcess && screenStreamProcess.stdin && !screenStreamProcess.stdin.destroyed) {
          try {
            screenStreamProcess.stdin.write(`fps ${newFps}\n`);
          } catch (e) {}
        }
        try {
          ws.send(JSON.stringify({ type: 'screen_fps_updated', fps: newFps }));
        } catch (e) {}
      }
      break;

    case 'set_show_pc_cursor':
      showPcCursor = Boolean(data.show);
      console.log(`[ScreenStream] Show PC cursor in frames: ${showPcCursor}`);
      if (h264Streamer.isRunning()) {
        restartActiveStreamer();
      } else if (screenStreamProcess && screenStreamProcess.stdin && !screenStreamProcess.stdin.destroyed) {
        try {
          screenStreamProcess.stdin.write(`cursor ${showPcCursor ? 1 : 0}\n`);
        } catch (e) {}
      }
      try {
        ws.send(JSON.stringify({ type: 'show_pc_cursor_updated', show: showPcCursor }));
      } catch (e) {}
      break;

    case 'set_progressive_sharpness':
      progressiveSharpness = Boolean(data.enabled);
      console.log(`[ScreenStream] Progressive sharpness: ${progressiveSharpness}`);
      if (screenStreamProcess && screenStreamProcess.stdin && !screenStreamProcess.stdin.destroyed) {
        try {
          screenStreamProcess.stdin.write(`sharp ${progressiveSharpness ? 1 : 0}\n`);
        } catch (e) {}
      }
      break;

    case 'set_viewport':
      if (screenStreamProcess && screenStreamProcess.stdin && !screenStreamProcess.stdin.destroyed) {
        try {
          if (data.enabled && typeof data.w === 'number' && typeof data.h === 'number') {
            const rx = Math.max(0, Math.round(data.x || 0));
            const ry = Math.max(0, Math.round(data.y || 0));
            const rw = Math.max(64, Math.round(data.w));
            const rh = Math.max(64, Math.round(data.h));
            screenStreamProcess.stdin.write(`roi ${rx} ${ry} ${rw} ${rh}\n`);
          } else {
            screenStreamProcess.stdin.write('roi off\n');
          }
        } catch (e) {}
      }
      break;

    case 'set_screen_quality':
      if (typeof data.mode === 'string') {
        const allowed = ['auto', '540', '720', '1080'];
        const nextMode = allowed.includes(data.mode) ? data.mode : 'auto';
        screenQualityMode = nextMode;
        if (nextMode === 'auto') {
          autoStreamHeight = 720;
          autoStreamQuality = 70;
          autoHealthyWindows = 0;
          droppedFramesInWindow = 0;
          maxBufferedInWindow = 0;
        }
        console.log(`[ScreenStream] Quality mode set to: ${screenQualityMode}`);
        pushStreamParamsToHelper();
        try {
          ws.send(JSON.stringify({ type: 'screen_quality_updated', mode: screenQualityMode }));
        } catch (e) {}
      }
      break;

    // Multi-Monitor control
    case 'get_monitors':
      fetchMonitorsInfo((info) => {
        if (ws.readyState === WebSocket.OPEN) {
          ws.send(JSON.stringify({ type: 'monitors_info', ...info, active: currentMonitorIndex }));
        }
      });
      break;

    case 'select_monitor':
    case 'set_monitor':
      if (typeof data.index === 'number') {
        const targetIndex = Math.max(-1, Math.round(data.index));
        currentMonitorIndex = targetIndex;
        console.log(`[Monitor] Switched to monitor index ${targetIndex}`);
        sendInputCommand(`monitor ${targetIndex}`);
        if (h264Streamer.isRunning()) {
          fetchMonitorsInfo(() => restartActiveStreamer());
        } else if (screenStreamProcess && screenStreamProcess.stdin && !screenStreamProcess.stdin.destroyed) {
          try {
            screenStreamProcess.stdin.write(`monitor ${targetIndex}\n`);
          } catch (e) {}
        }
        broadcastMonitors();
      }
      break;

    // Audio / Media
    case 'audio_volume':
      if (data.volume !== undefined) {
        setAudioVolume(data.volume);
      }
      break;
    case 'audio_mute':
      toggleAudioMute();
      break;
    case 'media_key':
      if (data.key) {
        sendInputCommand(`k ${data.key}`);
      }
      break;

    // Brightness
    case 'set_brightness':
    case 'brightness':
      if (data.level !== undefined || data.brightness !== undefined) {
        const b = data.brightness !== undefined ? data.brightness : data.level;
        const mon = data.monitor !== undefined ? data.monitor : currentMonitorIndex;
        setBrightness(b, mon);
      }
      break;

    // Ping / Heartbeat
    case 'ping':
      ws.send(JSON.stringify({ type: 'pong', timestamp: Date.now() }));
      break;

    // Agent Self-Restart (Express Gateway style)
    case 'restart_agent':
    case 'restart_server':
      console.log('[WebSocket] Restart agent requested from client');
      try {
        ws.send(JSON.stringify({ type: 'restarting_agent' }));
      } catch (e) {}
      const restartVbs = path.join(__dirname, 'remote_restart.vbs');
      const rChild = spawn('wscript.exe', [restartVbs], {
        detached: true,
        stdio: 'ignore'
      });
      rChild.unref();
      setTimeout(() => {
        cleanup();
        process.exit(0);
      }, 1000);
      break;

    case 'screen_off':
      executeScreenOff();
      break;

    default:
      console.warn('[WebSocket] Unknown command type:', data.type);
  }
}

// ==========================================
// UDP DISCOVERY RESPONDER (Port 5051)
// ==========================================
const udpSocket = dgram.createSocket({ type: 'udp4', reuseAddr: true });

udpSocket.on('error', (err) => {
  console.error('[UDP] Discovery socket error:', err.message);
});

let activePort = config.port || 5050;

udpSocket.on('message', (msg, rinfo) => {
  const text = msg.toString().trim();
  if (text.includes('REMOTE_POCKET_DISCOVER') || text.includes('DISCOVER')) {
    const responsePayload = JSON.stringify({
      deviceName: config.deviceName || 'PC Personal',
      port: activePort,
      version: 1,
      hostname: os.hostname(),
      platform: 'win32',
      hasPin: Boolean(config.pin && config.pin.length > 0)
    });

    const responseBuf = Buffer.from(responsePayload);
    udpSocket.send(responseBuf, 0, responseBuf.length, rinfo.port, rinfo.address, (err) => {
      if (err) {
        console.error(`[UDP] Failed to respond to ${rinfo.address}:${rinfo.port}:`, err.message);
      } else {
        console.log(`[UDP] Responded discovery to ${rinfo.address}:${rinfo.port} (Port ${activePort})`);
      }
    });
  }
});

udpSocket.on('listening', () => {
  const address = udpSocket.address();
  console.log(`[UDP] Discovery responder listening on ${address.address}:${address.port}`);
});

try {
  udpSocket.bind(config.udpPort || 5051);
} catch (err) {
  console.error('[UDP] Bind error:', err.message);
}

// ==========================================
// NGROK TUNNEL SUPPORT (Optional)
// ==========================================
async function initNgrok(portToExpose) {
  const token = process.env.NGROK_AUTHTOKEN || config.ngrokAuthToken;
  if (!token) return;

  try {
    const ngrok = require('@ngrok/ngrok');
    const domain = process.env.NGROK_DOMAIN || config.ngrokDomain;
    const opts = {
      addr: portToExpose,
      authtoken: token
    };
    if (domain) opts.domain = domain;

    const listener = await ngrok.forward(opts);
    const url = listener.url();
    console.log(`[Ngrok] Public Tunnel active: ${url}`);
    fs.writeFileSync(path.join(__dirname, 'ngrok_url.txt'), url, 'utf-8');
  } catch (err) {
    console.warn('[Ngrok] Failed to establish tunnel:', err.message);
  }
}

// ==========================================
// START SERVER (Automatic Port Fallback)
// ==========================================
function startHttpServer(initialPort, maxAttempts = 15) {
  let candidatePort = initialPort;
  let attempts = 0;

  function tryListen() {
    server.removeAllListeners('error');

    server.once('error', (err) => {
      if (err.code === 'EADDRINUSE') {
        attempts++;
        if (attempts < maxAttempts) {
          candidatePort++;
          console.warn(`[Server] Port in use. Trying next available port: ${candidatePort}...`);
          setTimeout(tryListen, 200);
        } else {
          console.error(`[Server] Failed to bind after ${maxAttempts} attempts.`);
        }
      } else {
        console.error('[Server] Fatal error:', err.message);
      }
    });

    server.listen(candidatePort, '0.0.0.0', () => {
      activePort = candidatePort;
      logAgent('INFO', '====================================================');
      logAgent('INFO', `Remote Pocket PC Agent running on port ${activePort}`);
      logAgent('INFO', `Device Name: "${config.deviceName}"`);
      logAgent('INFO', `UDP Discovery: Port ${config.udpPort || 5051}`);
      if (!config.pin || config.pin.trim() === '') {
        logAgent('WARN', 'Security warning: PIN is not configured. Endpoints and WebSocket are unprotected.');
      } else {
        logAgent('INFO', 'Security: PIN protection is enabled for HTTP and WebSocket.');
      }
      logAgent('INFO', '====================================================');
      initNgrok(activePort);
      getAudioStatus().catch(() => {});
      getBrightness().catch(() => {});
    });
  }

  tryListen();
}

function cleanup() {
  if (inputProcess) {
    try {
      inputProcess.stdin.write('exit\n');
      inputProcess.kill();
    } catch (e) {}
    inputProcess = null;
  }
  if (screenStreamProcess) {
    try {
      screenStreamProcess.kill();
    } catch (e) {}
    screenStreamProcess = null;
  }
  try {
    udpSocket.close();
  } catch (e) {}
  try {
    wss.close();
  } catch (e) {}
  try {
    server.close();
  } catch (e) {}
}

process.on('SIGINT', () => {
  cleanup();
  process.exit(0);
});

process.on('SIGTERM', () => {
  cleanup();
  process.exit(0);
});

startHttpServer(config.port || 5050);
