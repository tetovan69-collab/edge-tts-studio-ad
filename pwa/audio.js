/**
 * Edge TTS Studio — Audio DSP, SFX Synthesizer, Silence Trimmer, BGM Mixer,
 * Broadcast Mastering Engine, Multi-Tier TTS Synthesis, & Sleep-Timer Player.
 * Mirrors Android SilenceTrimmer, AudioMixer, AudioMasteringEngine,
 * SfxAudioProcessor, ResilientSynthesizer, and StudioAudioPlayer.
 */
(function (root, factory) {
  const Engine =
    typeof module === 'object' && module.exports
      ? require('./engine.js')
      : root.StudioEngine;
  const api = factory(Engine);
  if (typeof module === 'object' && module.exports) {
    module.exports = api;
  }
  if (typeof window !== 'undefined') {
    window.StudioAudio = api;
  } else if (root) {
    root.StudioAudio = api;
  }
})(typeof self !== 'undefined' ? self : this, function (Engine) {
  'use strict';

  const DEFAULT_SAMPLE_RATE = 24000;

  function getAudioContextCtor() {
    if (typeof window === 'undefined') return null;
    return window.AudioContext || window.webkitAudioContext || null;
  }

  let sharedCtx = null;
  function ensureAudioContext(sampleRate = DEFAULT_SAMPLE_RATE) {
    const Ctor = getAudioContextCtor();
    if (!Ctor) throw new Error('Web Audio API is not supported in this browser.');
    if (!sharedCtx || sharedCtx.state === 'closed') {
      sharedCtx = new Ctor({ sampleRate });
    }
    return sharedCtx;
  }

  // -------------------- Resampling & Channel Downmix --------------------
  function audioBufferToMonoPcm16(audioBuffer, targetSampleRate = DEFAULT_SAMPLE_RATE) {
    const srcRate = audioBuffer.sampleRate;
    const channels = audioBuffer.numberOfChannels;
    const srcFrames = audioBuffer.length;
    if (srcFrames <= 0 || channels <= 0) {
      return { sampleRate: targetSampleRate, channels: 1, samples: new Int16Array(0) };
    }

    // Mix down to mono float first
    const mono = new Float32Array(srcFrames);
    for (let ch = 0; ch < channels; ch++) {
      const chData = audioBuffer.getChannelData(ch);
      for (let i = 0; i < srcFrames; i++) {
        mono[i] += chData[i] / channels;
      }
    }

    if (srcRate === targetSampleRate) {
      const out = new Int16Array(srcFrames);
      for (let i = 0; i < srcFrames; i++) {
        const s = Math.max(-1, Math.min(1, mono[i]));
        out[i] = Math.round(s * 32767);
      }
      return { sampleRate: targetSampleRate, channels: 1, samples: out };
    }

    const ratio = targetSampleRate / srcRate;
    const dstFrames = Math.max(1, Math.round(srcFrames * ratio));
    const out = new Int16Array(dstFrames);
    for (let i = 0; i < dstFrames; i++) {
      const srcPos = Math.min(srcFrames - 1, Math.max(0, i / ratio));
      const idx0 = Math.floor(srcPos);
      const idx1 = Math.min(idx0 + 1, srcFrames - 1);
      const frac = srcPos - idx0;
      const interp = mono[idx0] + (mono[idx1] - mono[idx0]) * frac;
      const clamped = Math.max(-1, Math.min(1, interp));
      out[i] = Math.round(clamped * 32767);
    }
    return { sampleRate: targetSampleRate, channels: 1, samples: out };
  }

  // -------------------- Built-In & Custom SFX Generator --------------------
  function generateBuiltInSfxPcm16(sfxId, sampleRate = DEFAULT_SAMPLE_RATE) {
    if (sfxId === 'pause') {
      return { sampleRate, channels: 1, samples: new Int16Array(Math.round(sampleRate * 1.5)) };
    }

    if (sfxId === 'whoosh') {
      const durSec = 0.42;
      const len = Math.round(sampleRate * durSec);
      const out = new Int16Array(len);
      let lpf = 0;
      let seed = 1337;
      for (let i = 0; i < len; i++) {
        const t = i / len;
        seed = (seed * 16807) % 2147483647;
        const noise = (seed / 1073741823.5) - 1.0;
        const env = Math.sin(Math.PI * t) ** 1.6;
        const alpha = 0.04 + 0.25 * Math.sin(Math.PI * t);
        lpf = lpf + alpha * (noise - lpf);
        const sweep = Math.sin(2 * Math.PI * (140 + 480 * t) * (i / sampleRate)) * 0.25;
        const val = (lpf * 0.85 + sweep) * env * 0.45;
        out[i] = Math.max(-32768, Math.min(32767, Math.round(val * 32767)));
      }
      return { sampleRate, channels: 1, samples: out };
    }

    if (sfxId === 'chime') {
      const durSec = 0.65;
      const len = Math.round(sampleRate * durSec);
      const out = new Int16Array(len);
      const freqs = [523.25, 659.25, 783.99, 1046.5];
      for (let i = 0; i < len; i++) {
        const tSec = i / sampleRate;
        let sum = 0;
        freqs.forEach((f, idx) => {
          const offset = idx * 0.055;
          if (tSec >= offset) {
            const dt = tSec - offset;
            const env = Math.min(1, dt / 0.01) * Math.exp(-5.5 * dt);
            sum += Math.sin(2 * Math.PI * f * dt) * env * 0.28;
          }
        });
        out[i] = Math.max(-32768, Math.min(32767, Math.round(sum * 32767)));
      }
      return { sampleRate, channels: 1, samples: out };
    }

    // Default: 'ding'
    const durSec = 0.45;
    const len = Math.round(sampleRate * durSec);
    const out = new Int16Array(len);
    for (let i = 0; i < len; i++) {
      const tSec = i / sampleRate;
      const env = Math.min(1, tSec / 0.008) * Math.exp(-7.5 * tSec);
      const tone = Math.sin(2 * Math.PI * 880 * tSec) * 0.65 + Math.sin(2 * Math.PI * 1760 * tSec) * 0.2;
      const val = tone * env * 0.45;
      out[i] = Math.max(-32768, Math.min(32767, Math.round(val * 32767)));
    }
    return { sampleRate, channels: 1, samples: out };
  }

  function playBuiltInOrCustomSfxLive(sfxTag, customSfxBlob, controller = null) {
    const resolved = Engine.SfxCatalog.resolveTag(sfxTag);
    if (resolved.isSilentPause) {
      return new Promise((resolve) => {
        const timer = setTimeout(() => {
          if (controller) controller._activeSfxAbort = null;
          resolve(1500);
        }, 1500);
        if (controller) {
          controller._activeSfxAbort = () => {
            clearTimeout(timer);
            controller._activeSfxAbort = null;
            resolve(0);
          };
        }
      });
    }
    return (async () => {
      try {
        const ctx = ensureAudioContext(DEFAULT_SAMPLE_RATE);
        if (ctx.state === 'suspended') await ctx.resume();
        let buffer;
        if (resolved.id === 'custom' && customSfxBlob) {
          const ab = await customSfxBlob.arrayBuffer();
          buffer = await ctx.decodeAudioData(ab);
        } else {
          const pcm = generateBuiltInSfxPcm16(resolved.id, ctx.sampleRate);
          buffer = ctx.createBuffer(1, pcm.samples.length, ctx.sampleRate);
          const ch = buffer.getChannelData(0);
          for (let i = 0; i < pcm.samples.length; i++) ch[i] = pcm.samples[i] / 32768;
        }
        await new Promise((resolve) => {
          let settled = false;
          const finish = () => {
            if (settled) return;
            settled = true;
            if (controller) controller._activeSfxAbort = null;
            resolve();
          };
          const src = ctx.createBufferSource();
          src.buffer = buffer;
          src.connect(ctx.destination);
          src.onended = finish;
          if (controller) {
            controller._activeSfxAbort = () => {
              try {
                src.onended = null;
                src.stop();
              } catch (_) {}
              finish();
            };
          }
          src.start();
        });
        return Math.round(buffer.duration * 1000);
      } catch (_) {
        if (controller) controller._activeSfxAbort = null;
        return 450;
      }
    })();
  }

  // -------------------- Silence Trimmer (Exact Kotlin Port) --------------------
  const SilenceTrimmer = {
    DEFAULT_THRESHOLD_DB: -40.0,
    DEFAULT_PADDING_MS: 50,
    DEFAULT_WINDOW_MS: 10,
    DEFAULT_MAX_SILENCE_MS: 300,

    dbToAmplitude(thresholdDb) {
      return 32767.0 * Math.pow(10.0, thresholdDb / 20.0);
    },

    trimLongSilences(pcm, maxSilenceMs = 300, thresholdDb = -40.0, paddingMs = 50) {
      const channels = pcm.channels || 1;
      const sampleRate = pcm.sampleRate || DEFAULT_SAMPLE_RATE;
      const totalFrames = Math.floor(pcm.samples.length / channels);
      if (totalFrames <= 0 || channels <= 0 || sampleRate <= 0) return pcm;

      const safeMaxSilenceMs = Math.max(paddingMs * 2, maxSilenceMs);
      const windowFrames = Math.max(1, Math.floor((sampleRate * 10) / 1000));
      const paddingFrames = Math.max(1, Math.floor((sampleRate * paddingMs) / 1000));
      const maxSilenceFrames = Math.max(paddingFrames * 2, Math.floor((sampleRate * safeMaxSilenceMs) / 1000));
      const thresholdAmp = this.dbToAmplitude(thresholdDb);

      const numWindows = Math.floor((totalFrames + windowFrames - 1) / windowFrames);
      const isActiveWindow = new Uint8Array(numWindows);
      let anyActive = false;

      for (let w = 0; w < numWindows; w++) {
        const startFrame = w * windowFrames;
        const endFrame = Math.min(totalFrames, startFrame + windowFrames);
        let sumSq = 0.0;
        let count = 0;
        for (let f = startFrame; f < endFrame; f++) {
          const base = f * channels;
          for (let ch = 0; ch < channels; ch++) {
            const s = pcm.samples[base + ch];
            sumSq += s * s;
            count++;
          }
        }
        const rms = count > 0 ? Math.sqrt(sumSq / count) : 0.0;
        if (rms >= thresholdAmp) {
          isActiveWindow[w] = 1;
          anyActive = true;
        }
      }

      if (!anyActive) {
        const keepFrames = Math.min(totalFrames, maxSilenceFrames);
        if (keepFrames >= totalFrames) return pcm;
        return {
          sampleRate,
          channels,
          samples: pcm.samples.slice(0, keepFrames * channels)
        };
      }

      const speechIntervals = [];
      let w = 0;
      while (w < numWindows) {
        if (!isActiveWindow[w]) { w++; continue; }
        const startW = w;
        while (w < numWindows && isActiveWindow[w]) w++;
        speechIntervals.push([startW * windowFrames, Math.min(totalFrames, w * windowFrames) - 1]);
      }

      const keptIntervals = [];
      const firstSpeechStart = speechIntervals[0][0];
      if (firstSpeechStart > 0) {
        const leadStart = Math.max(0, firstSpeechStart - paddingFrames);
        keptIntervals.push([leadStart, firstSpeechStart - 1]);
      }

      for (let i = 0; i < speechIntervals.length; i++) {
        const current = speechIntervals[i];
        keptIntervals.push(current);
        if (i < speechIntervals.length - 1) {
          const next = speechIntervals[i + 1];
          const gapStart = current[1] + 1;
          const gapEnd = next[0];
          const gapFrames = gapEnd - gapStart;
          if (gapFrames <= 0) continue;
          if (gapFrames <= maxSilenceFrames) {
            keptIntervals.push([gapStart, gapEnd - 1]);
          } else {
            const headKeep = Math.min(gapFrames, Math.max(paddingFrames, Math.floor(maxSilenceFrames / 2)));
            const remaining = gapFrames - headKeep;
            const tailKeep = Math.min(remaining, Math.max(paddingFrames, maxSilenceFrames - headKeep));
            if (headKeep > 0) keptIntervals.push([gapStart, gapStart + headKeep - 1]);
            if (tailKeep > 0) keptIntervals.push([gapEnd - tailKeep, gapEnd - 1]);
          }
        }
      }

      const lastSpeechEnd = speechIntervals[speechIntervals.length - 1][1] + 1;
      if (lastSpeechEnd < totalFrames) {
        const trailEnd = Math.min(totalFrames, lastSpeechEnd + paddingFrames);
        keptIntervals.push([lastSpeechEnd, trailEnd - 1]);
      }

      const merged = [];
      for (const iv of keptIntervals) {
        if (iv[0] > iv[1]) continue;
        if (merged.length === 0) {
          merged.push([iv[0], iv[1]]);
        } else {
          const prev = merged[merged.length - 1];
          if (iv[0] <= prev[1] + 1) {
            prev[1] = Math.max(prev[1], iv[1]);
          } else {
            merged.push([iv[0], iv[1]]);
          }
        }
      }

      let outFrames = 0;
      for (const iv of merged) outFrames += iv[1] - iv[0] + 1;
      if (outFrames <= 0 || outFrames >= totalFrames) return pcm;

      const outSamples = new Int16Array(outFrames * channels);
      const seamFadeFrames = Math.max(1, Math.min(Math.floor((sampleRate * 4) / 1000), Math.floor(paddingFrames / 2)));
      let writeCursor = 0;

      merged.forEach((iv, idx) => {
        const segFrames = iv[1] - iv[0] + 1;
        outSamples.set(
          pcm.samples.subarray(iv[0] * channels, (iv[1] + 1) * channels),
          writeCursor * channels
        );
        const hasCutBefore = idx > 0 && merged[idx - 1][1] + 1 < iv[0];
        const hasCutAfter = idx < merged.length - 1 && iv[1] + 1 < merged[idx + 1][0];
        if (hasCutBefore) {
          const fadeLen = Math.min(seamFadeFrames, segFrames);
          for (let f = 0; f < fadeLen; f++) {
            const gain = f / fadeLen;
            const base = (writeCursor + f) * channels;
            for (let ch = 0; ch < channels; ch++) outSamples[base + ch] = Math.round(outSamples[base + ch] * gain);
          }
        }
        if (hasCutAfter) {
          const fadeLen = Math.min(seamFadeFrames, segFrames);
          for (let f = 0; f < fadeLen; f++) {
            const gain = (fadeLen - 1 - f) / fadeLen;
            const base = (writeCursor + segFrames - fadeLen + f) * channels;
            for (let ch = 0; ch < channels; ch++) outSamples[base + ch] = Math.round(outSamples[base + ch] * gain);
          }
        }
        writeCursor += segFrames;
      });

      return { sampleRate, channels, samples: outSamples };
    }
  };

  // -------------------- Audio Mixer (BGM Loop + 2s Fade-Out) --------------------
  const AudioMixer = {
    DEFAULT_FADE_OUT_SECONDS: 2.0,

    alignBgmToTarget(bgm, targetRate, targetChannels) {
      const srcChannels = bgm.channels || 1;
      const srcFrames = Math.floor(bgm.samples.length / srcChannels);
      if (srcFrames <= 0 || srcChannels <= 0) return bgm;
      if (bgm.sampleRate === targetRate && srcChannels === targetChannels) return bgm;

      const ratio = targetRate / bgm.sampleRate;
      const dstFrames = Math.max(1, Math.round(srcFrames * ratio));
      const out = new Int16Array(dstFrames * targetChannels);

      for (let i = 0; i < dstFrames; i++) {
        const srcPos = Math.min(srcFrames - 1, Math.max(0, i / ratio));
        const idx0 = Math.floor(srcPos);
        const idx1 = Math.min(idx0 + 1, srcFrames - 1);
        const frac = srcPos - idx0;

        if (targetChannels === 1 && srcChannels > 1) {
          let sum0 = 0;
          let sum1 = 0;
          for (let c = 0; c < srcChannels; c++) {
            sum0 += bgm.samples[idx0 * srcChannels + c];
            sum1 += bgm.samples[idx1 * srcChannels + c];
          }
          const avg0 = sum0 / srcChannels;
          const avg1 = sum1 / srcChannels;
          out[i] = Math.max(-32768, Math.min(32767, Math.round(avg0 + (avg1 - avg0) * frac)));
        } else {
          for (let ch = 0; ch < targetChannels; ch++) {
            const srcCh = Math.min(ch, srcChannels - 1);
            const s0 = bgm.samples[idx0 * srcChannels + srcCh];
            const s1 = bgm.samples[idx1 * srcChannels + srcCh];
            out[i * targetChannels + ch] = Math.max(-32768, Math.min(32767, Math.round(s0 + (s1 - s0) * frac)));
          }
        }
      }
      return { sampleRate: targetRate, channels: targetChannels, samples: out };
    },

    mixPcm16(speech, bgm, bgmVolume, fadeOutSeconds = 2.0) {
      const channels = speech.channels || 1;
      const speechFrames = Math.floor(speech.samples.length / channels);
      const clampedVol = Math.max(0, Math.min(1, bgmVolume));
      const bgmChannels = bgm ? bgm.channels || 1 : 0;
      const bgmRawFrames = bgm ? Math.floor(bgm.samples.length / bgmChannels) : 0;
      if (speechFrames <= 0 || clampedVol <= 0 || bgmRawFrames <= 0) return speech;

      const alignedBgm = this.alignBgmToTarget(bgm, speech.sampleRate, channels);
      const bgmFrames = Math.floor(alignedBgm.samples.length / channels);
      if (bgmFrames <= 0) return speech;

      const outSamples = new Int16Array(speechFrames * channels);
      const fadeFrames =
        fadeOutSeconds <= 0
          ? 0
          : Math.min(speechFrames, Math.max(1, Math.round(speech.sampleRate * fadeOutSeconds)));
      const fadeStartFrame = speechFrames - fadeFrames;

      for (let frame = 0; frame < speechFrames; frame++) {
        let fadeFactor = 1.0;
        if (fadeFrames > 0 && frame >= fadeStartFrame) {
          fadeFactor = fadeFrames === 1 ? 0.0 : Math.max(0.0, Math.min(1.0, (speechFrames - 1 - frame) / (fadeFrames - 1)));
        }
        const bgmGain = clampedVol * fadeFactor;
        const bgmFrame = frame % bgmFrames;
        const sBase = frame * channels;
        const bBase = bgmFrame * channels;
        for (let ch = 0; ch < channels; ch++) {
          const mixed = speech.samples[sBase + ch] + Math.round(alignedBgm.samples[bBase + ch] * bgmGain);
          outSamples[sBase + ch] = Math.max(-32768, Math.min(32767, mixed));
        }
      }
      return { sampleRate: speech.sampleRate, channels, samples: outSamples };
    }
  };

  // -------------------- Audio Mastering Engine (Exact Kotlin Port) --------------------
  const AudioMasteringEngine = {
    FULL_SCALE_16BIT: 32768.0,
    MAX_NORMALIZATION_GAIN: 24.0,
    DEFAULT_KNEE_WIDTH_DB: 6.0,

    masterPcm16(pcm, level = Engine.MasteringLevel.STANDARD) {
      if (!pcm || !pcm.samples || pcm.samples.length === 0) return pcm;
      const channels = pcm.channels || 1;
      const sampleRate = pcm.sampleRate || DEFAULT_SAMPLE_RATE;
      const work = new Float64Array(pcm.samples.length);
      for (let i = 0; i < pcm.samples.length; i++) {
        work[i] = pcm.samples[i] / this.FULL_SCALE_16BIT;
      }

      const compressed = this.applyDynamicCompressor(work, sampleRate, channels, level);
      if (level.key === 'podcast_boost') {
        for (let i = 0; i < compressed.length; i++) {
          compressed[i] = Math.tanh(compressed[i] * 1.15);
        }
      }
      const normalized = this.applyPeakNormalization(compressed, level.targetPeakDbfs);
      const limitedShorts = this.applyLimiterAndQuantize(normalized, level.targetPeakDbfs);
      return { sampleRate, channels, samples: limitedShorts };
    },

    applyDynamicCompressor(samples, sampleRate, channels, level, kneeWidthDb = 6.0) {
      const frameCount = Math.floor(samples.length / channels);
      if (frameCount <= 0) return samples;
      const attackCoeff = Math.exp(-1.0 / Math.max(1.0, sampleRate * (level.attackMs / 1000.0)));
      const releaseCoeff = Math.exp(-1.0 / Math.max(1.0, sampleRate * (level.releaseMs / 1000.0)));
      const halfKnee = kneeWidthDb / 2.0;
      const slope = 1.0 / Math.max(1.0, level.ratio) - 1.0;
      const out = new Float64Array(samples.length);

      let envelope = 0.0;
      for (let frame = 0; frame < frameCount; frame++) {
        const base = frame * channels;
        let framePeak = 0.0;
        for (let ch = 0; ch < channels; ch++) {
          const a = Math.abs(samples[base + ch]);
          if (a > framePeak) framePeak = a;
        }
        envelope = framePeak > envelope
          ? attackCoeff * envelope + (1.0 - attackCoeff) * framePeak
          : releaseCoeff * envelope + (1.0 - releaseCoeff) * framePeak;

        const envDb = 20.0 * Math.log10(Math.max(1e-6, envelope));
        const overshoot = envDb - level.thresholdDb;
        let gainReductionDb = 0.0;
        if (overshoot >= halfKnee) gainReductionDb = slope * overshoot;
        else if (overshoot > -halfKnee) {
          const x = overshoot + halfKnee;
          gainReductionDb = (slope * x * x) / (2.0 * kneeWidthDb);
        }
        const totalGain = Math.pow(10.0, (gainReductionDb + level.makeupGainDb) / 20.0);
        for (let ch = 0; ch < channels; ch++) {
          out[base + ch] = samples[base + ch] * totalGain;
        }
      }
      return out;
    },

    applyPeakNormalization(samples, targetPeakDbfs = -1.0) {
      let maxPeak = 0.0;
      for (let i = 0; i < samples.length; i++) {
        const a = Math.abs(samples[i]);
        if (a > maxPeak) maxPeak = a;
      }
      if (maxPeak < 1e-5) return new Float64Array(samples);
      const targetLinear = Math.max(0.1, Math.min(0.995, Math.pow(10.0, targetPeakDbfs / 20.0)));
      const gainFactor = Math.min(this.MAX_NORMALIZATION_GAIN, targetLinear / maxPeak);
      const out = new Float64Array(samples.length);
      for (let i = 0; i < samples.length; i++) out[i] = samples[i] * gainFactor;
      return out;
    },

    applyLimiterAndQuantize(samples, ceilingDbfs = -1.0) {
      const softCeiling = Math.max(0.5, Math.min(0.98, Math.pow(10.0, ceilingDbfs / 20.0)));
      const headroom = Math.max(0.02, 1.0 - softCeiling);
      const out = new Int16Array(samples.length);
      for (let i = 0; i < samples.length; i++) {
        const x = samples[i];
        const absX = Math.abs(x);
        let shaped = x;
        if (absX > softCeiling) {
          const excess = (absX - softCeiling) / headroom;
          const limitedMag = softCeiling + headroom * Math.tanh(excess);
          shaped = x >= 0 ? limitedMag : -limitedMag;
        }
        out[i] = Math.max(-32768, Math.min(32767, Math.round(shaped * 32767)));
      }
      return out;
    }
  };

  // -------------------- PCM16 WAV Encoder --------------------
  function encodeWavFromPcm16(pcm) {
    const sampleRate = pcm.sampleRate || DEFAULT_SAMPLE_RATE;
    const channels = pcm.channels || 1;
    const numSamples = pcm.samples.length;
    const dataByteLength = numSamples * 2;
    const buffer = new ArrayBuffer(44 + dataByteLength);
    const view = new DataView(buffer);

    const writeStr = (offset, str) => {
      for (let i = 0; i < str.length; i++) view.setUint8(offset + i, str.charCodeAt(i));
    };

    writeStr(0, 'RIFF');
    view.setUint32(4, 36 + dataByteLength, true);
    writeStr(8, 'WAVE');
    writeStr(12, 'fmt ');
    view.setUint32(16, 16, true);
    view.setUint16(20, 1, true); // PCM
    view.setUint16(22, channels, true);
    view.setUint32(24, sampleRate, true);
    view.setUint32(28, sampleRate * channels * 2, true);
    view.setUint16(32, channels * 2, true);
    view.setUint16(34, 16, true);
    writeStr(36, 'data');
    view.setUint32(40, dataByteLength, true);

    let offset = 44;
    for (let i = 0; i < numSamples; i++) {
      view.setInt16(offset, pcm.samples[i], true);
      offset += 2;
    }
    return new Uint8Array(buffer);
  }

  function decodeWavToPcm16(input) {
    const view = ArrayBuffer.isView(input)
      ? new DataView(input.buffer, input.byteOffset, input.byteLength)
      : new DataView(input);
    if (view.byteLength < 44) throw new Error('WAV too short');
    const channels = view.getUint16(22, true);
    const sampleRate = view.getUint32(24, true);
    let offset = 12;
    while (offset + 8 <= view.byteLength) {
      const id = String.fromCharCode(
        view.getUint8(offset),
        view.getUint8(offset + 1),
        view.getUint8(offset + 2),
        view.getUint8(offset + 3)
      );
      const size = view.getUint32(offset + 4, true);
      if (id === 'data') {
        const count = Math.floor(Math.min(size, view.byteLength - (offset + 8)) / 2);
        const samples = new Int16Array(count);
        for (let i = 0; i < count; i++) {
          samples[i] = view.getInt16(offset + 8 + i * 2, true);
        }
        return { sampleRate, channels, samples };
      }
      offset += 8 + size;
    }
    throw new Error('WAV missing data chunk');
  }

  async function decodeAudioBlobToPcm16(blob, targetRate = DEFAULT_SAMPLE_RATE) {
    const ab = await blob.arrayBuffer();
    try {
      const ctx = ensureAudioContext(targetRate);
      const decoded = await ctx.decodeAudioData(ab.slice(0));
      return audioBufferToMonoPcm16(decoded, targetRate);
    } catch (_) {
      return decodeWavToPcm16(ab);
    }
  }

  // -------------------- Direct Edge Neural WebSocket + Cloud & Proxy TTS Tiers --------------------
  const EDGE_TRUSTED_TOKEN = '6A5AA1D4EAFF4E9FB37E23D68491D6F4';
  const EDGE_SEC_MS_GEC_VERSION = '1-143.0.3650.75';
  const WIN_EPOCH_SECONDS = 11644473600;
  const EDGE_WSS_ENDPOINTS = [
    'wss://speech.platform.bing.com/consumer/speech/synthesize/readaloud/edge/v1',
    'wss://api.msedgeservices.com/tts/cognitiveservices/websocket/v1'
  ];
  let preferredEdgeEndpointIndex = 0;

  function randomHex32() {
    if (typeof crypto !== 'undefined' && typeof crypto.randomUUID === 'function') {
      return crypto.randomUUID().replace(/-/g, '').toLowerCase();
    }
    let hex = '';
    for (let i = 0; i < 32; i++) hex += Math.floor(Math.random() * 16).toString(16);
    return hex;
  }

  function escapeXml(text) {
    return String(text || '')
      .replace(/[\u0000-\u0008\u000B\u000C\u000E-\u001F]/g, ' ')
      .replace(/&/g, '&amp;')
      .replace(/</g, '&lt;')
      .replace(/>/g, '&gt;')
      .replace(/"/g, '&quot;')
      .replace(/'/g, '&apos;');
  }

  async function generateSecMsGec() {
    if (typeof crypto === 'undefined' || !crypto.subtle) {
      throw new Error('Web Crypto API unavailable for Sec-MS-GEC.');
    }
    const unixSeconds = Math.floor(Date.now() / 1000);
    let ticks = unixSeconds + WIN_EPOCH_SECONDS;
    ticks -= ticks % 300;
    const fileTimeTicks = BigInt(ticks) * 10000000n;
    const payload = `${fileTimeTicks.toString()}${EDGE_TRUSTED_TOKEN}`;
    const bytes = new TextEncoder().encode(payload);
    const digest = await crypto.subtle.digest('SHA-256', bytes);
    return Array.from(new Uint8Array(digest))
      .map((b) => b.toString(16).padStart(2, '0').toUpperCase())
      .join('');
  }

  async function buildEdgeWsUrl(endpointIndex) {
    const connId = randomHex32();
    const secMsGec = await generateSecMsGec();
    const base = EDGE_WSS_ENDPOINTS[endpointIndex % EDGE_WSS_ENDPOINTS.length];
    if (endpointIndex % 2 === 0) {
      return `${base}?TrustedClientToken=${EDGE_TRUSTED_TOKEN}&ConnectionId=${connId}&Sec-MS-GEC=${secMsGec}&Sec-MS-GEC-Version=${EDGE_SEC_MS_GEC_VERSION}`;
    }
    return `${base}?Ocp-Apim-Subscription-Key=${EDGE_TRUSTED_TOKEN}&ConnectionId=${connId}&Sec-MS-GEC=${secMsGec}&Sec-MS-GEC-Version=${EDGE_SEC_MS_GEC_VERSION}`;
  }

  function synthesizeViaSingleEdgeWs({ text, voice, ratePercent, endpointIndex, timeoutMs = 8500 }, signal) {
    return new Promise(async (resolve, reject) => {
      if (typeof WebSocket === 'undefined') {
        reject(new Error('WebSocket not supported'));
        return;
      }
      if (signal && signal.aborted) {
        reject(new DOMException('Aborted', 'AbortError'));
        return;
      }

      let wsUrl;
      try {
        wsUrl = await buildEdgeWsUrl(endpointIndex);
      } catch (e) {
        reject(e);
        return;
      }

      let ws;
      let settled = false;
      let completed = false;
      const chunks = [];

      const cleanup = () => {
        if (timer) clearTimeout(timer);
        if (signal && onAbort) signal.removeEventListener('abort', onAbort);
      };

      const finishErr = (err) => {
        if (settled) return;
        settled = true;
        cleanup();
        try { if (ws && ws.readyState < 2) ws.close(); } catch (_) {}
        reject(err);
      };

      const onAbort = () => finishErr(new DOMException('Aborted', 'AbortError'));
      if (signal) signal.addEventListener('abort', onAbort, { once: true });

      const timer = setTimeout(() => {
        finishErr(new Error('Edge WebSocket timeout'));
      }, timeoutMs);

      try {
        ws = new WebSocket(wsUrl);
        ws.binaryType = 'arraybuffer';
      } catch (e) {
        finishErr(e);
        return;
      }

      ws.onopen = () => {
        const ts = new Date().toUTCString().replace('GMT', 'GMT+0000 (Coordinated Universal Time)');
        const configMsg =
          `X-Timestamp:${ts}\r\n` +
          `Content-Type:application/json; charset=utf-8\r\n` +
          `Path:speech.config\r\n\r\n` +
          `{"context":{"synthesis":{"audio":{"metadataoptions":{"sentenceBoundaryEnabled":"false","wordBoundaryEnabled":"false"},"outputFormat":"audio-24khz-48kbitrate-mono-mp3"}}}}`;
        ws.send(configMsg);

        const safeRate = Math.max(-50, Math.min(100, Math.round(ratePercent || 0)));
        const rateStr = `${safeRate >= 0 ? '+' : ''}${safeRate}%`;
        const requestId = randomHex32();
        const ssml =
          `<speak version='1.0' xmlns='http://www.w3.org/2001/10/synthesis' xml:lang='en-US'>` +
          `<voice name='${escapeXml(voice)}'><prosody pitch='+0Hz' rate='${rateStr}' volume='+0%'>${escapeXml(text)}</prosody></voice></speak>`;
        const ssmlMsg =
          `X-RequestId:${requestId}\r\n` +
          `Content-Type:application/ssml+xml\r\n` +
          `X-Timestamp:${ts}\r\n` +
          `Path:ssml\r\n\r\n` +
          ssml;
        ws.send(ssmlMsg);
      };

      ws.onmessage = async (event) => {
        if (settled) return;
        if (typeof event.data === 'string') {
          if (event.data.includes('Path:turn.end')) {
            completed = true;
            try { ws.close(1000, 'done'); } catch (_) {}
            if (chunks.length === 0) {
              finishErr(new Error('Edge TTS returned empty audio stream'));
              return;
            }
            const totalBytes = chunks.reduce((acc, u) => acc + u.byteLength, 0);
            const merged = new Uint8Array(totalBytes);
            let off = 0;
            for (const c of chunks) {
              merged.set(c, off);
              off += c.byteLength;
            }
            try {
              const pcm = await decodeAudioBlobToPcm16(new Blob([merged], { type: 'audio/mpeg' }), DEFAULT_SAMPLE_RATE);
              if (settled) return;
              settled = true;
              cleanup();
              resolve(pcm);
            } catch (decErr) {
              finishErr(decErr);
            }
          }
          return;
        }

        let buf = null;
        if (event.data instanceof ArrayBuffer) {
          buf = event.data;
        } else if (event.data && typeof event.data.arrayBuffer === 'function') {
          buf = await event.data.arrayBuffer();
        }
        if (!buf || buf.byteLength < 2) return;
        const raw = new Uint8Array(buf);
        const headerLen = (raw[0] << 8) | raw[1];
        const dataStart = 2 + headerLen;
        if (dataStart >= raw.length) return;
        const headerText = new TextDecoder().decode(raw.subarray(2, dataStart));
        if (headerText.includes('Path:audio')) {
          chunks.push(raw.subarray(dataStart));
        }
      };

      ws.onerror = () => {
        finishErr(new Error('Edge WebSocket connection failed'));
      };

      ws.onclose = (ev) => {
        if (!completed && !settled) {
          finishErr(new Error(`Edge WebSocket closed early (${ev.code})`));
        }
      };
    });
  }

  async function synthesizeViaEdgeWebSocket(params, signal) {
    const first = preferredEdgeEndpointIndex;
    const second = first === 0 ? 1 : 0;
    try {
      return await synthesizeViaSingleEdgeWs({ ...params, endpointIndex: first }, signal);
    } catch (err) {
      if (err && err.name === 'AbortError') throw err;
      const pcm = await synthesizeViaSingleEdgeWs({ ...params, endpointIndex: second }, signal);
      preferredEdgeEndpointIndex = second;
      return pcm;
    }
  }

  function splitForTranslateTts(text, maxChars = 200) {
    const cleaned = String(text || '').trim().replace(/\s+/g, ' ');
    if (!cleaned) return [];
    if (cleaned.length <= maxChars) return [cleaned];
    const chunks = [];
    let remaining = cleaned;
    while (remaining.length > 0) {
      if (remaining.length <= maxChars) { chunks.push(remaining); break; }
      const win = remaining.slice(0, maxChars);
      let punctBreak = -1;
      for (const ch of ['.', '!', '?', '؟', '؛', ',', '،', ';', ':']) {
        const idx = win.lastIndexOf(ch);
        if (idx > punctBreak) punctBreak = idx;
      }
      const spaceBreak = win.lastIndexOf(' ');
      const splitAt = punctBreak >= Math.floor(maxChars / 3) ? punctBreak + 1 : spaceBreak >= 1 ? spaceBreak : maxChars;
      const head = remaining.slice(0, splitAt).trim();
      if (head) chunks.push(head);
      remaining = remaining.slice(splitAt).trim();
    }
    return chunks;
  }

  let sameOriginProxyDisabled = false;

  function getDefaultSameOriginProxyUrl() {
    if (typeof window === 'undefined' || !window.location) return '';
    if (!/^https?:$/i.test(window.location.protocol)) return '';
    try {
      return new URL('./api/tts', window.location.href).href;
    } catch (_) {
      return '';
    }
  }

  function resolveProxyCandidates(customProxyUrl) {
    const out = [];
    const custom = String(customProxyUrl || '').trim();
    if (custom) out.push(custom);
    const sameOrigin = getDefaultSameOriginProxyUrl();
    if (sameOrigin && !sameOriginProxyDisabled && !out.includes(sameOrigin)) {
      out.push(sameOrigin);
    }
    return out;
  }

  async function probeEdgeProxy(proxyUrl, timeoutMs = 4500) {
    const target = String(proxyUrl || '').trim() || getDefaultSameOriginProxyUrl();
    if (!target) return { ok: false, url: '', reason: 'unavailable' };
    const ctrl = typeof AbortController !== 'undefined' ? new AbortController() : null;
    const timer = ctrl ? setTimeout(() => ctrl.abort(), timeoutMs) : null;
    try {
      const res = await fetch(target, { method: 'GET', cache: 'no-store', signal: ctrl ? ctrl.signal : undefined });
      const ct = (res.headers.get('content-type') || '').toLowerCase();
      if (!res.ok || !ct.includes('application/json')) {
        return { ok: false, url: target, status: res.status, reason: `HTTP ${res.status}` };
      }
      const data = await res.json();
      const ok = Boolean(data && data.ok);
      if (ok && target === getDefaultSameOriginProxyUrl()) sameOriginProxyDisabled = false;
      return { ok, url: target, status: res.status, data };
    } catch (err) {
      return { ok: false, url: target, reason: err && err.message ? err.message : 'Network error' };
    } finally {
      if (timer) clearTimeout(timer);
    }
  }

  async function synthesizeViaProxy(proxyUrl, { text, voice, ratePercent, language }, signal) {
    const cleanProxy = String(proxyUrl || '').trim();
    if (!cleanProxy) throw new Error('No Edge TTS proxy URL configured.');
    const rateStr = `${ratePercent >= 0 ? '+' : ''}${ratePercent}%`;
    const res = await fetch(cleanProxy, {
      method: 'POST',
      headers: { 'Content-Type': 'application/json' },
      body: JSON.stringify({ text, voice, rate: rateStr, ratePercent, language }),
      signal
    });
    const ct = (res.headers.get('content-type') || '').toLowerCase();
    if (!res.ok) {
      const err = new Error(`Edge Proxy HTTP ${res.status}`);
      err.proxyUnavailable = res.status === 404 || res.status === 405 || res.status === 501;
      throw err;
    }
    if (ct.includes('text/html') || (!ct.includes('audio/') && !ct.includes('octet-stream'))) {
      const err = new Error('Edge Proxy endpoint returned non-audio response');
      err.proxyUnavailable = true;
      throw err;
    }
    const blob = await res.blob();
    if (!blob || blob.size < 128) throw new Error('Edge Proxy returned empty audio');
    return await decodeAudioBlobToPcm16(blob, DEFAULT_SAMPLE_RATE);
  }

  async function synthesizeViaTranslateTts({ text, language, ratePercent }, signal) {
    const tl = language === 'ar' ? 'ar' : 'en';
    const ttsSpeed = ratePercent <= -15 ? '0.8' : '1';
    const pieces = splitForTranslateTts(text, 200);
    if (pieces.length === 0) throw new Error('Empty segment');
    const pcmParts = [];
    for (const piece of pieces) {
      const url = `https://translate.google.com/translate_tts?ie=UTF-8&q=${encodeURIComponent(piece)}&tl=${tl}&client=tw-ob&ttsspeed=${ttsSpeed}`;
      const res = await fetch(url, { signal });
      if (!res.ok) throw new Error(`Cloud Translate HTTP ${res.status}`);
      const ct = (res.headers.get('content-type') || '').toLowerCase();
      if (ct.includes('text/html')) throw new Error('Cloud Translate returned HTML');
      const blob = await res.blob();
      if (!blob || blob.size < 128) throw new Error('Empty Cloud TTS chunk');
      const pcm = await decodeAudioBlobToPcm16(blob, DEFAULT_SAMPLE_RATE);
      pcmParts.push(pcm);
    }
    const totalLen = pcmParts.reduce((a, b) => a + b.samples.length, 0);
    const merged = new Int16Array(totalLen);
    let offset = 0;
    for (const p of pcmParts) {
      merged.set(p.samples, offset);
      offset += p.samples.length;
    }
    return { sampleRate: DEFAULT_SAMPLE_RATE, channels: 1, samples: merged };
  }

  function applyPostProcessingPipeline({
    dryPcm,
    bgmPcm = null,
    bgmVolumePercent = 0,
    studioMasteringEnabled = true,
    masteringLevelKey = 'standard'
  }) {
    let working = dryPcm;
    const level =
      masteringLevelKey === 'podcast_boost'
        ? Engine.MasteringLevel.PODCAST_BOOST
        : Engine.MasteringLevel.STANDARD;

    const useBgm = bgmPcm != null && bgmVolumePercent > 0;
    if (useBgm) {
      working = AudioMixer.mixPcm16(working, bgmPcm, Math.min(100, Math.max(0, bgmVolumePercent)) / 100, 2.0);
    }
    if (studioMasteringEnabled) {
      working = AudioMasteringEngine.masterPcm16(working, level);
    }

    const wavBytes = encodeWavFromPcm16(working);
    const blob = new Blob([wavBytes], { type: 'audio/wav' });
    const durationSeconds = working.samples.length / (working.sampleRate * (working.channels || 1));
    return {
      pcm: working,
      blob,
      sizeBytes: wavBytes.byteLength,
      durationSeconds,
      hasBackgroundMusicMix: useBgm
    };
  }

  // -------------------- Full Buffer Batch Synthesis (when Edge Proxy or Cloud TTS succeeds) --------------------
  async function runResilientBatchSynthesis({
    preview,
    mode,
    pacing,
    enginePreference,
    arabicVoice,
    englishVoice,
    ratePercent,
    concurrency,
    maxRetries,
    autoSilenceRemoverEnabled,
    maxSilenceMs,
    studioMasteringEnabled,
    masteringLevelKey,
    bgmBlob,
    bgmVolumePercent,
    customSfxBlob,
    edgeProxyUrl,
    signal,
    onProgress
  }) {
    const startMs = Date.now();
    const segments = preview.segments;
    const playable = segments.filter((s) => s.isPlayableAudio);
    if (playable.length === 0) throw new Error('No speakable text or sound effect segments found.');

    const chunkStates = segments.map((s) => ({
      index: s.index,
      status: s.isSfx ? 'done' : s.isSpeakable ? 'pending' : 'skipped',
      preview: s.isSfx ? s.text : s.text.slice(0, 64) + (s.text.length > 64 ? '…' : ''),
      voice: s.voice,
      language: s.isSfx ? 'sfx' : s.language,
      attempt: 0,
      bytes: 0,
      error: null
    }));

    const emit = (stage, label) => {
      const done = chunkStates.filter((c) => c.status === 'done').length;
      const skipped = chunkStates.filter((c) => c.status === 'skipped').length;
      const total = chunkStates.length;
      const pct = stage === 'completed' ? 100 : total === 0 ? 0 : Math.min(99, Math.round(((done + skipped) * 100) / total));
      onProgress({
        stage,
        label,
        completed: done,
        skipped,
        total,
        percent: pct,
        elapsedSeconds: (Date.now() - startMs) / 1000,
        chunkStates: chunkStates.map((c) => ({ ...c }))
      });
    };

    emit('segmenting', `Prepared ${playable.length} segments`);

    // Decode custom SFX if present
    let customSfxPcm = null;
    if (customSfxBlob) {
      try {
        customSfxPcm = await decodeAudioBlobToPcm16(customSfxBlob, DEFAULT_SAMPLE_RATE);
      } catch (_) {
        customSfxPcm = null;
      }
    }

    const segmentPcms = new Map();
    for (const seg of playable) {
      if (seg.isSfx) {
        const resolved = Engine.SfxCatalog.resolveTag(seg.sfxTag);
        const sfxPcm =
          resolved.id === 'custom' && customSfxPcm
            ? customSfxPcm
            : generateBuiltInSfxPcm16(resolved.id, DEFAULT_SAMPLE_RATE);
        segmentPcms.set(seg.index, sfxPcm);
        chunkStates[seg.index].bytes = sfxPcm.samples.length * 2;
      }
    }

    const speechSegments = playable.filter((s) => !s.isSfx);
    const usedTiers = new Set();

    // If mode is local-only or browser is offline, return 'live_speech_required' right away
    if (enginePreference === Engine.TtsEnginePreference.LOCAL || (typeof navigator !== 'undefined' && navigator.onLine === false)) {
      return { mode: 'live_speech_fallback', reason: 'offline_or_local_pref' };
    }

    // Attempt cloud/proxy synthesis per segment
    let cursor = 0;
    const workerCount = Math.min(concurrency || 2, Math.max(1, speechSegments.length));
    let fatalFallbackNeeded = false;

    let edgeWsBlocked = false;

    async function synthesizeOneSegment(seg) {
      for (let attempt = 1; attempt <= (maxRetries || 2); attempt++) {
        if (signal && signal.aborted) throw new DOMException('Aborted', 'AbortError');
        chunkStates[seg.index].status = attempt === 1 ? 'synthesizing' : 'retrying';
        chunkStates[seg.index].attempt = attempt;
        emit('synthesizing', `Chunk ${seg.index + 1}/${segments.length} · ${seg.voice}`);

        // Tier 1: Vercel Serverless (/api/tts) or Configured Edge CORS Proxy (Azure Neural MP3)
        const proxyCandidates = resolveProxyCandidates(edgeProxyUrl);
        for (const candidateUrl of proxyCandidates) {
          try {
            const pcm = await synthesizeViaProxy(
              candidateUrl,
              { text: seg.text, voice: seg.voice, ratePercent, language: seg.language },
              signal
            );
            usedTiers.add(candidateUrl === getDefaultSameOriginProxyUrl() ? 'Edge Neural (Vercel)' : 'Edge Proxy');
            return pcm;
          } catch (err) {
            if (err && err.name === 'AbortError') throw err;
            if (err && err.proxyUnavailable && candidateUrl === getDefaultSameOriginProxyUrl()) {
              sameOriginProxyDisabled = true;
            }
          }
        }

        // Tier 2: Direct Edge Neural WebSocket (with Bing <-> msedgeservices failover)
        if (!edgeWsBlocked) {
          try {
            const pcm = await synthesizeViaEdgeWebSocket(
              { text: seg.text, voice: seg.voice, ratePercent },
              signal
            );
            usedTiers.add('Edge Neural WS');
            return pcm;
          } catch (err) {
            if (err && err.name === 'AbortError') throw err;
            edgeWsBlocked = true;
          }
        }

        // Tier 3: Cloud Translate TTS
        try {
          const pcm = await synthesizeViaTranslateTts(
            { text: seg.text, language: seg.language, ratePercent },
            signal
          );
          usedTiers.add('Cloud TTS');
          return pcm;
        } catch (err) {
          if (err && err.name === 'AbortError') throw err;
          if (attempt < (maxRetries || 2)) {
            await new Promise((r) => setTimeout(r, 350 * attempt));
          }
        }
      }
      throw new Error('Cloud synthesis unreachable (CORS or network restriction)');
    }

    try {
      const workers = Array.from({ length: workerCount }, async () => {
        while (cursor < speechSegments.length && !fatalFallbackNeeded) {
          const seg = speechSegments[cursor++];
          try {
            const pcm = await synthesizeOneSegment(seg);
            segmentPcms.set(seg.index, pcm);
            chunkStates[seg.index].status = 'done';
            chunkStates[seg.index].bytes = pcm.samples.length * 2;
            emit('synthesizing', `Chunk ${seg.index + 1}/${segments.length} ready`);
          } catch (e) {
            if (e.name === 'AbortError') throw e;
            fatalFallbackNeeded = true;
            throw e;
          }
        }
      });
      await Promise.all(workers);
    } catch (e) {
      if (e.name === 'AbortError') throw e;
      return { mode: 'live_speech_fallback', reason: e.message };
    }

    // Merging phase
    emit('merging', autoSilenceRemoverEnabled ? 'Trimming silence & aligning timing...' : `Merging ${playable.length} segments...`);

    const interChunkPauseMs = mode === Engine.TtsMode.STRUCTURED_MEDICAL && pacing === Engine.PacingStyle.STUDY ? 260 : 120;
    const pauseSamplesCount = Math.round((DEFAULT_SAMPLE_RATE * interChunkPauseMs) / 1000);
    const timedInputs = [];
    const totalArrays = [];

    playable.forEach((seg, idx) => {
      let pcm = segmentPcms.get(seg.index);
      if (autoSilenceRemoverEnabled && !seg.isSfx) {
        pcm = SilenceTrimmer.trimLongSilences(pcm, maxSilenceMs || 300);
      }
      totalArrays.push(pcm.samples);
      const durMs = Math.max(1, Math.round((pcm.samples.length / DEFAULT_SAMPLE_RATE) * 1000));
      timedInputs.push({
        segmentIndex: seg.index,
        text: seg.text,
        durationMs: durMs,
        isSfx: Boolean(seg.isSfx)
      });
      if (idx < playable.length - 1 && pauseSamplesCount > 0) {
        totalArrays.push(new Int16Array(pauseSamplesCount));
      }
    });

    const totalSamples = totalArrays.reduce((acc, a) => acc + a.length, 0);
    const drySamples = new Int16Array(totalSamples);
    let writePos = 0;
    for (const arr of totalArrays) {
      drySamples.set(arr, writePos);
      writePos += arr.length;
    }
    const dryPcm = { sampleRate: DEFAULT_SAMPLE_RATE, channels: 1, samples: drySamples };
    const dryWavBytes = encodeWavFromPcm16(dryPcm);
    const dryBlob = new Blob([dryWavBytes], { type: 'audio/wav' });

    let bgmPcm = null;
    if (bgmBlob && bgmVolumePercent > 0) {
      emit('merging', `Mixing background music (${bgmVolumePercent}%) with 2s fade-out...`);
      bgmPcm = await decodeAudioBlobToPcm16(bgmBlob, DEFAULT_SAMPLE_RATE);
    }

    if (studioMasteringEnabled) {
      emit('merging', 'Applying Broadcast Studio Mastering...');
    }

    const post = applyPostProcessingPipeline({
      dryPcm,
      bgmPcm,
      bgmVolumePercent,
      studioMasteringEnabled,
      masteringLevelKey
    });

    const subtitleCues = Engine.SubtitleGenerator.buildSubtitleCues(timedInputs, interChunkPauseMs);
    const tierList = Array.from(usedTiers);
    const baseEngine = tierList.length > 0 ? tierList.join(' + ') : 'Cloud Neural';
    let engineLabel = baseEngine;
    if (post.hasBackgroundMusicMix) engineLabel += ` + BGM (${bgmVolumePercent}%)`;
    if (studioMasteringEnabled) engineLabel += ` + Mastered (${masteringLevelKey})`;

    emit('completed', 'Completed');
    return {
      mode: 'wav_buffer',
      dryPcm,
      dryBlob,
      finalBlob: post.blob,
      sizeBytes: post.sizeBytes,
      durationSeconds: post.durationSeconds,
      engineUsed: engineLabel,
      hasBackgroundMusicMix: post.hasBackgroundMusicMix,
      subtitleCues,
      totalChunks: playable.length,
      elapsedSeconds: (Date.now() - startMs) / 1000,
      chunkStates
    };
  }

  // -------------------- Live Browser SpeechSynthesis Engine --------------------
  let cachedBrowserVoices = [];

  function getBrowserVoices() {
    if (typeof window === 'undefined' || !('speechSynthesis' in window)) return [];
    const list = window.speechSynthesis.getVoices() || [];
    if (list.length > 0) cachedBrowserVoices = list;
    return cachedBrowserVoices.length > 0 ? cachedBrowserVoices : list;
  }

  function waitForBrowserVoices(timeoutMs = 1500) {
    if (typeof window === 'undefined' || !('speechSynthesis' in window)) {
      return Promise.resolve([]);
    }
    const existing = window.speechSynthesis.getVoices() || [];
    if (existing.length > 0) {
      cachedBrowserVoices = existing;
      return Promise.resolve(existing);
    }
    return new Promise((resolve) => {
      let settled = false;
      const done = () => {
        if (settled) return;
        settled = true;
        clearTimeout(timer);
        window.speechSynthesis.removeEventListener('voiceschanged', onVoices);
        const list = window.speechSynthesis.getVoices() || [];
        if (list.length > 0) cachedBrowserVoices = list;
        resolve(list);
      };
      const onVoices = () => done();
      window.speechSynthesis.addEventListener('voiceschanged', onVoices);
      const timer = setTimeout(done, timeoutMs);
    });
  }

  function unlockSpeechSynthesis() {
    try {
      if (typeof window !== 'undefined' && 'speechSynthesis' in window && typeof SpeechSynthesisUtterance !== 'undefined') {
        const silent = new SpeechSynthesisUtterance('');
        silent.volume = 0;
        window.speechSynthesis.speak(silent);
        window.speechSynthesis.cancel();
      }
    } catch (_) {}
    try {
      if (getAudioContextCtor()) {
        const ctx = ensureAudioContext(DEFAULT_SAMPLE_RATE);
        if (ctx.state === 'suspended') ctx.resume().catch(() => {});
      }
    } catch (_) {}
  }

  const AR_SCRIPT_RE = /[\u0600-\u06FF\u0750-\u077F\u08A0-\u08FF\uFB50-\uFDFF\uFE70-\uFEFC]/g;
  const EN_SCRIPT_RE = /[A-Za-z]/g;
  const ARABIC_VOICE_NAME_RE = /arabic|عرب|مصر|سعود|salma|shakir|zariyah|hamed|majed|maged|tarik|laila|mariam|zeina|naayf|amira|mehdi|jamal|bassel|omar|rasha/i;

  function normalizeVoiceLang(lang) {
    return String(lang || '').replace(/_/g, '-').trim().toLowerCase();
  }

  function matchBrowserVoice(langCode, preferredId) {
    const voices = getBrowserVoices();
    if (!voices.length) return null;

    const isAr = langCode === 'ar';
    const prefLower = String(preferredId || '').toLowerCase();
    const prefParts = prefLower.split('-');
    const exactRegion = prefParts.length >= 2 ? `${prefParts[0]}-${prefParts[1]}` : '';
    const wantsMale = /shakir|hamed|majed|maged|tarik|naayf|guy|ryan|andrew|brian|christopher/i.test(prefLower);
    const wantsFemale = /salma|zariyah|laila|mariam|zeina|aria|jenny|sonia|ava/i.test(prefLower);

    const candidates = voices.filter((v) => {
      const nl = normalizeVoiceLang(v.lang);
      const vName = String(v.name || '');
      if (isAr) return nl.startsWith('ar') || ARABIC_VOICE_NAME_RE.test(vName);
      return nl.startsWith('en');
    });
    if (candidates.length === 0) return null;

    let best = candidates[0];
    let bestScore = -1;

    for (const v of candidates) {
      let score = 0;
      const nl = normalizeVoiceLang(v.lang);
      const nameLower = String(v.name || '').toLowerCase();

      if (exactRegion && nl.startsWith(exactRegion)) score += 60;
      if (isAr) {
        if (nl.startsWith('ar-sa') || nl.startsWith('ar-eg')) score += 30;
        else if (nl.startsWith('ar-')) score += 18;
        if (/majed|maged|tarik|laila|mariam|zeina|salma|shakir|zariyah|hamed/.test(nameLower)) score += 15;
      } else {
        if (nl.startsWith('en-us')) score += 45;
        else if (nl.startsWith('en-')) score += 15;
      }

      if (wantsFemale && /female|woman|salma|zariyah|laila|mariam|zeina|aria|jenny|samantha|ava|sonia|victoria/i.test(nameLower)) {
        score += 20;
      }
      if (wantsMale && /male|man|shakir|hamed|majed|maged|tarik|naayf|guy|david|alex|daniel|ryan|andrew/i.test(nameLower)) {
        score += 20;
      }
      if (v.localService === false || /natural|neural|online|google|wavenet|enhanced|premium/.test(nameLower)) {
        score += 35;
      }
      if (v.default) score += 5;

      if (score > bestScore) {
        bestScore = score;
        best = v;
      }
    }
    return best;
  }

  function detectUtteranceLanguage(text, preferredArabicVoiceId = 'ar-EG-SalmaNeural', preferredEnglishVoiceId = 'en-US-AriaNeural', hintLang = null) {
    const str = String(text || '');
    const arMatches = str.match(AR_SCRIPT_RE);
    const enMatches = str.match(EN_SCRIPT_RE);
    const arCount = arMatches ? arMatches.length : 0;
    const enCount = enMatches ? enMatches.length : 0;

    let lang = hintLang === 'ar' ? 'ar' : 'en';
    if (arCount > 0 && (enCount === 0 || arCount >= enCount)) {
      lang = 'ar';
    } else if (enCount > 0 && arCount === 0) {
      lang = 'en';
    } else if (arCount > 0) {
      lang = 'ar';
    }

    if (lang === 'ar') {
      const matched = matchBrowserVoice('ar', preferredArabicVoiceId);
      const matchedLangNorm = normalizeVoiceLang(matched && matched.lang);
      const prefWantsEg = /^ar-eg\b/i.test(String(preferredArabicVoiceId || ''));
      let utterLang = prefWantsEg ? 'ar-EG' : 'ar-SA';
      if (matchedLangNorm.startsWith('ar-eg')) utterLang = 'ar-EG';
      else if (matchedLangNorm.startsWith('ar-sa')) utterLang = 'ar-SA';
      return { language: 'ar', utterLang, voice: matched };
    }

    const matchedEn = matchBrowserVoice('en', preferredEnglishVoiceId);
    return { language: 'en', utterLang: 'en-US', voice: matchedEn };
  }

  async function auditionVoice({ text, voiceId, langCode, ratePercent = 0, edgeProxyUrl = '' }) {
    unlockSpeechSynthesis();
    const detected = detectUtteranceLanguage(text, langCode === 'ar' ? voiceId : '', langCode === 'en' ? voiceId : '', langCode);

    // Tier 1 & 2: Try Vercel Proxy / Custom Proxy, then Direct Edge Neural WebSocket
    if (typeof navigator === 'undefined' || navigator.onLine !== false) {
      const proxies = resolveProxyCandidates(edgeProxyUrl);
      for (const candidateUrl of proxies) {
        try {
          const pcm = await synthesizeViaProxy(candidateUrl, { text, voice: voiceId, ratePercent, language: detected.language });
          const wav = encodeWavFromPcm16(pcm);
          const url = URL.createObjectURL(new Blob([wav], { type: 'audio/wav' }));
          const audio = new Audio(url);
          audio.onended = () => URL.revokeObjectURL(url);
          await audio.play();
          return 'neural';
        } catch (err) {
          if (err && err.proxyUnavailable && candidateUrl === getDefaultSameOriginProxyUrl()) {
            sameOriginProxyDisabled = true;
          }
        }
      }
      try {
        const pcm = await synthesizeViaEdgeWebSocket({ text, voice: voiceId, ratePercent, timeoutMs: 4500 });
        const wav = encodeWavFromPcm16(pcm);
        const url = URL.createObjectURL(new Blob([wav], { type: 'audio/wav' }));
        const audio = new Audio(url);
        audio.onended = () => URL.revokeObjectURL(url);
        await audio.play();
        return 'neural';
      } catch (_) {
        // Fall back smoothly to local SpeechSynthesis audition
      }
    }

    if (typeof window !== 'undefined' && 'speechSynthesis' in window && typeof SpeechSynthesisUtterance !== 'undefined') {
      await waitForBrowserVoices(1200);
      const postLoad = detectUtteranceLanguage(text, langCode === 'ar' ? voiceId : '', langCode === 'en' ? voiceId : '', langCode);
      window.speechSynthesis.cancel();
      const utter = new SpeechSynthesisUtterance(text);
      utter.lang = postLoad.utterLang;
      if (postLoad.voice) utter.voice = postLoad.voice;
      utter.rate = Math.max(0.5, Math.min(2.0, 1 + (ratePercent || 0) / 100));
      utter.onerror = (ev) => {
        if (postLoad.language === 'ar' && ev && (ev.error === 'language-unavailable' || ev.error === 'voice-unavailable')) {
          const fb = new SpeechSynthesisUtterance(Engine.ArabicPhoneticTransliterator.transliterate(text));
          fb.lang = 'en-US';
          const enVoice = matchBrowserVoice('en', 'en-US-JennyNeural');
          if (enVoice) fb.voice = enVoice;
          fb.rate = utter.rate;
          window.speechSynthesis.speak(fb);
        }
      };
      window.speechSynthesis.speak(utter);
      return 'local';
    }
    throw new Error('Speech synthesis is unavailable in this browser.');
  }

  function splitMixedLiveText(text) {
    const str = String(text || '').trim();
    if (!str) return [];
    const hasAr = /[\u0600-\u06FF\u0750-\u077F\u08A0-\u08FF\uFB50-\uFDFF\uFE70-\uFEFC]/.test(str);
    const hasEn = /[A-Za-z]/.test(str);
    if (!hasAr || !hasEn) {
      return [{ text: str, language: hasAr ? 'ar' : 'en' }];
    }

    const tokens = str.match(/(\s+|[\p{L}\p{N}_-]+|[^\s\p{L}\p{N}_-]+)/gu) || [str];
    const runs = [];
    let current = '';
    let currentLang = '';

    for (const tok of tokens) {
      const tokAr = /[\u0600-\u06FF\u0750-\u077F\u08A0-\u08FF\uFB50-\uFDFF\uFE70-\uFEFC]/.test(tok);
      const tokEn = /[A-Za-z]/.test(tok);
      const tokLang = tokAr ? 'ar' : tokEn ? 'en' : 'neutral';
      if (tokLang === 'neutral') {
        current += tok;
      } else if (!currentLang || currentLang === tokLang) {
        current += tok;
        if (!currentLang) currentLang = tokLang;
      } else {
        const trimmed = current.trim();
        if (trimmed) runs.push({ text: trimmed, language: currentLang });
        current = tok;
        currentLang = tokLang;
      }
    }
    const tail = current.trim();
    if (tail) runs.push({ text: tail, language: currentLang || 'en' });
    return runs.length > 0 ? runs : [{ text: str, language: hasAr ? 'ar' : 'en' }];
  }

  function splitLiveSpeechText(text, maxChars = 170) {
    const cleaned = String(text || '').trim().replace(/\s+/g, ' ');
    if (!cleaned) return [];
    if (cleaned.length <= maxChars) return [cleaned];
    const parts = [];
    let remaining = cleaned;
    while (remaining.length > 0) {
      if (remaining.length <= maxChars) {
        parts.push(remaining);
        break;
      }
      const win = remaining.slice(0, maxChars);
      let punctBreak = -1;
      for (const ch of ['.', '!', '?', '؟', '؛', '،', ',', ';', ':']) {
        const idx = win.lastIndexOf(ch);
        if (idx > punctBreak) punctBreak = idx;
      }
      const spaceBreak = win.lastIndexOf(' ');
      const splitAt = punctBreak >= Math.floor(maxChars / 3)
        ? punctBreak + 1
        : spaceBreak >= 1
          ? spaceBreak
          : maxChars;
      const head = remaining.slice(0, splitAt).trim();
      if (head) parts.push(head);
      remaining = remaining.slice(splitAt).trim();
    }
    return parts;
  }

  function expandLiveSegments(segments) {
    const expanded = [];
    for (const seg of segments || []) {
      if (seg.isSfx) {
        expanded.push({ ...seg });
        continue;
      }
      const langRuns = splitMixedLiveText(seg.text);
      for (const run of langRuns) {
        const pieces = splitLiveSpeechText(run.text, 170);
        for (const piece of pieces) {
          const wc = piece.split(/\s+/).filter(Boolean).length;
          expanded.push({
            ...seg,
            text: piece,
            language: run.language,
            wordCount: Math.max(1, wc)
          });
        }
      }
    }
    return expanded;
  }

  // -------------------- Unified Player & Sleep Timer --------------------
  class StudioAudioPlayerController {
    constructor(onStateChange) {
      this.onStateChange = onStateChange;
      this.audioEl = typeof Audio !== 'undefined' ? new Audio() : null;
      this.currentUrl = null;
      this.liveSegments = null;
      this.liveIndex = 0;
      this.liveTimer = null;
      this.liveWatchdogTimer = null;
      this.liveTickInterval = null;
      this.liveKeepAliveInterval = null;
      this.sleepInterval = null;
      this.sleepEndEpoch = 0;
      this._speakGeneration = 0;
      this._activeSfxAbort = null;

      this.state = {
        mode: 'none', // 'buffer' | 'live' | 'none'
        isPlaying: false,
        currentPositionMs: 0,
        durationMs: 0,
        playbackSpeed: 1.0,
        volume: 1.0,
        isMuted: false,
        error: null,
        sleepTimerMode: 'off', // 'off' | 'fixed' | 'end_of_track'
        sleepTimerMinutes: null,
        sleepTimerRemainingMs: 0,
        isSleepTimerFadingOut: false
      };

      if (this.audioEl) {
        this.audioEl.addEventListener('timeupdate', () => {
          if (this.state.mode !== 'buffer') return;
          this.state.currentPositionMs = Math.round((this.audioEl.currentTime || 0) * 1000);
          this.state.durationMs = Number.isFinite(this.audioEl.duration)
            ? Math.round(this.audioEl.duration * 1000)
            : this.state.durationMs;
          this._emit();
        });
        this.audioEl.addEventListener('ended', () => {
          this.state.isPlaying = false;
          this.state.currentPositionMs = this.state.durationMs;
          if (this.state.sleepTimerMode === 'end_of_track') {
            this.cancelSleepTimer();
          }
          this._emit();
        });
        this.audioEl.addEventListener('error', () => {
          this.state.isPlaying = false;
          this.state.error = 'Audio playback error';
          this._emit();
        });
      }
    }

    _emit() {
      if (this.onStateChange) this.onStateChange({ ...this.state });
    }

    _effectiveVolume() {
      if (this.state.isMuted) return 0;
      let fade = 1.0;
      if (this.state.sleepTimerMode === 'fixed' && this.state.sleepTimerRemainingMs > 0 && this.state.sleepTimerRemainingMs < 10000) {
        fade = Math.max(0, Math.min(1, this.state.sleepTimerRemainingMs / 10000));
      }
      return this.state.volume * fade;
    }

    _applyAudioProps() {
      if (!this.audioEl) return;
      this.audioEl.volume = this._effectiveVolume();
      this.audioEl.playbackRate = this.state.playbackSpeed;
    }

    _stopLiveOutputs() {
      this._speakGeneration++;
      if (this.liveTimer) {
        clearTimeout(this.liveTimer);
        this.liveTimer = null;
      }
      if (this.liveWatchdogTimer) {
        clearTimeout(this.liveWatchdogTimer);
        this.liveWatchdogTimer = null;
      }
      if (this.liveTickInterval) {
        clearInterval(this.liveTickInterval);
        this.liveTickInterval = null;
      }
      if (this.liveKeepAliveInterval) {
        clearInterval(this.liveKeepAliveInterval);
        this.liveKeepAliveInterval = null;
      }
      if (this._activeSfxAbort) {
        this._activeSfxAbort();
        this._activeSfxAbort = null;
      }
      if (typeof window !== 'undefined' && 'speechSynthesis' in window) {
        try { window.speechSynthesis.cancel(); } catch (_) {}
      }
    }

    _startLiveProgressTicker() {
      if (this.liveTickInterval) clearInterval(this.liveTickInterval);
      if (this.liveKeepAliveInterval) clearInterval(this.liveKeepAliveInterval);
      this.liveTickInterval = setInterval(() => {
        if (this.state.mode !== 'live' || !this.state.isPlaying || !this.liveSegments) return;
        const nextSegStart = Math.round(((this.liveIndex + 1) / Math.max(1, this.liveSegments.length)) * this.state.durationMs);
        const stepMs = Math.round(200 * this.state.playbackSpeed);
        this.state.currentPositionMs = Math.min(nextSegStart, this.state.currentPositionMs + stepMs);
        this._emit();
      }, 200);
      // Guard against Chrome stalling speechSynthesis on longer queues
      this.liveKeepAliveInterval = setInterval(() => {
        if (
          this.state.mode === 'live' &&
          this.state.isPlaying &&
          typeof window !== 'undefined' &&
          'speechSynthesis' in window &&
          window.speechSynthesis.paused
        ) {
          try { window.speechSynthesis.resume(); } catch (_) {}
        }
      }, 4500);
    }

    loadBlob(blob, durationHintSec = 0, autoPlay = false) {
      this.stopAndUnload();
      if (!this.audioEl || !blob) return;
      this.currentUrl = URL.createObjectURL(blob);
      this.audioEl.src = this.currentUrl;
      this.audioEl.load();
      this.state.mode = 'buffer';
      this.state.durationMs = Math.round((durationHintSec || 0) * 1000);
      this.state.currentPositionMs = 0;
      this.state.error = null;
      this._applyAudioProps();
      this._emit();
      if (autoPlay) this.play();
    }

    loadLiveSpeechSegments(segments, prefs, customSfxBlob, autoPlay = false) {
      this.stopAndUnload();
      this.state.mode = 'live';
      this.liveSegments = expandLiveSegments(segments);
      this.livePrefs = prefs;
      this.liveCustomSfxBlob = customSfxBlob;
      this.liveIndex = 0;
      const estTotalMs = this.liveSegments.reduce((acc, s) => {
        if (s.isSfx) return acc + (s.sfxId === 'pause' ? 1500 : 500);
        return acc + Math.max(900, Math.round((s.wordCount || 3) * 420));
      }, 0);
      this.state.durationMs = Math.max(1000, estTotalMs);
      this.state.currentPositionMs = 0;
      this.state.error = null;
      this._emit();
      if (autoPlay) this.play();
    }

    play() {
      if (this.state.mode === 'buffer' && this.audioEl) {
        if (this.audioEl.currentTime >= this.audioEl.duration && this.audioEl.duration > 0) {
          this.audioEl.currentTime = 0;
        }
        this._applyAudioProps();
        this.audioEl.play().then(() => {
          this.state.isPlaying = true;
          this._emit();
        }).catch((err) => {
          this.state.error = err.message;
          this._emit();
        });
      } else if (this.state.mode === 'live' && this.liveSegments) {
        if (this.liveIndex >= this.liveSegments.length) {
          this.liveIndex = 0;
          this.state.currentPositionMs = 0;
        }
        this.state.isPlaying = true;
        this.state.error = null;
        this._startLiveProgressTicker();
        this._emit();
        this._speakNextLiveSegment();
      }
    }

    async _speakNextLiveSegment() {
      if (this.state.mode !== 'live' || !this.state.isPlaying || !this.liveSegments) return;
      if (this.liveIndex >= this.liveSegments.length) {
        this._stopLiveOutputs();
        this.state.isPlaying = false;
        this.state.currentPositionMs = this.state.durationMs;
        if (this.state.sleepTimerMode === 'end_of_track') this.cancelSleepTimer();
        this._emit();
        return;
      }

      const gen = ++this._speakGeneration;
      const seg = this.liveSegments[this.liveIndex];
      const pct = this.liveIndex / Math.max(1, this.liveSegments.length);
      this.state.currentPositionMs = Math.round(pct * this.state.durationMs);
      this._emit();

      if (seg.isSfx) {
        await playBuiltInOrCustomSfxLive(seg.sfxTag, this.liveCustomSfxBlob, this);
        if (gen !== this._speakGeneration || this.state.mode !== 'live' || !this.state.isPlaying) return;
        this.liveIndex++;
        this._speakNextLiveSegment();
        return;
      }

      if (typeof window === 'undefined' || !('speechSynthesis' in window) || typeof SpeechSynthesisUtterance === 'undefined') {
        this._stopLiveOutputs();
        this.state.isPlaying = false;
        this.state.error = 'SpeechSynthesis unavailable';
        this._emit();
        return;
      }

      await waitForBrowserVoices(1200);
      if (gen !== this._speakGeneration || this.state.mode !== 'live' || !this.state.isPlaying) return;

      try { window.speechSynthesis.cancel(); } catch (_) {}

      const detected = detectUtteranceLanguage(
        seg.text,
        this.livePrefs.arabicVoice,
        this.livePrefs.englishVoice,
        seg.language
      );

      const baseRate = Math.max(0.5, Math.min(2.0, 1 + (this.livePrefs.ratePercent || 0) / 100));
      const effectiveRate = Math.max(0.5, Math.min(2.0, baseRate * this.state.playbackSpeed));
      const effectiveVol = this._effectiveVolume();

      const advance = () => {
        if (this.liveWatchdogTimer) {
          clearTimeout(this.liveWatchdogTimer);
          this.liveWatchdogTimer = null;
        }
        if (gen !== this._speakGeneration || this.state.mode !== 'live' || !this.state.isPlaying) return;
        this.liveIndex++;
        const pauseMs =
          this.livePrefs.mode === 'structured_medical' && this.livePrefs.pacing === 'study' ? 240 : 80;
        this.liveTimer = setTimeout(() => {
          if (gen === this._speakGeneration) this._speakNextLiveSegment();
        }, pauseMs);
      };

      const speakWithUtterance = (textToSpeak, langTag, voiceObj, allowPhoneticFallback) => {
        const utter = new SpeechSynthesisUtterance(textToSpeak);
        utter.lang = langTag;
        if (voiceObj) utter.voice = voiceObj;
        utter.rate = effectiveRate;
        utter.volume = effectiveVol;

        utter.onend = advance;
        utter.onerror = (ev) => {
          if (ev && (ev.error === 'interrupted' || ev.error === 'canceled')) return;
          if (
            allowPhoneticFallback &&
            ev &&
            (ev.error === 'language-unavailable' || ev.error === 'voice-unavailable')
          ) {
            const translit = Engine.ArabicPhoneticTransliterator.transliterate(seg.text);
            const enVoice = matchBrowserVoice('en', this.livePrefs.englishVoice);
            speakWithUtterance(translit, 'en-US', enVoice, false);
            return;
          }
          advance();
        };

        // Inactivity failsafe in case the browser engine drops onend silently
        if (this.liveWatchdogTimer) clearTimeout(this.liveWatchdogTimer);
        const maxWaitMs = Math.max(12000, Math.round(textToSpeak.length * 140 / utter.rate));
        this.liveWatchdogTimer = setTimeout(() => {
          if (gen !== this._speakGeneration || this.state.mode !== 'live' || !this.state.isPlaying) return;
          try { window.speechSynthesis.cancel(); } catch (_) {}
          advance();
        }, maxWaitMs);

        window.speechSynthesis.speak(utter);
      };

      speakWithUtterance(seg.text, detected.utterLang, detected.voice, detected.language === 'ar');
    }

    pause() {
      if (this.state.mode === 'buffer' && this.audioEl) {
        this.audioEl.pause();
      } else if (this.state.mode === 'live') {
        this._stopLiveOutputs();
      }
      this.state.isPlaying = false;
      this._emit();
    }

    togglePlayPause() {
      if (this.state.isPlaying) this.pause();
      else this.play();
    }

    seekTo(posMs) {
      const clamped = Math.max(0, Math.min(this.state.durationMs, posMs));
      if (this.state.mode === 'buffer' && this.audioEl) {
        this.audioEl.currentTime = clamped / 1000;
        this.state.currentPositionMs = clamped;
        this._emit();
      } else if (this.state.mode === 'live' && this.liveSegments) {
        const ratio = this.state.durationMs > 0 ? clamped / this.state.durationMs : 0;
        const maxIdx = Math.max(0, this.liveSegments.length - 1);
        this.liveIndex = Math.max(0, Math.min(maxIdx, Math.floor(ratio * this.liveSegments.length)));
        this.state.currentPositionMs = clamped;
        if (this.state.isPlaying) {
          this._stopLiveOutputs();
          this._startLiveProgressTicker();
          this._speakNextLiveSegment();
        } else {
          this._emit();
        }
      }
    }

    skipBy(deltaMs) {
      this.seekTo(this.state.currentPositionMs + deltaMs);
    }

    setSpeed(speed) {
      this.state.playbackSpeed = Math.max(0.5, Math.min(2.0, speed));
      this._applyAudioProps();
      if (this.state.mode === 'live' && this.state.isPlaying && this.liveSegments) {
        this._stopLiveOutputs();
        this._startLiveProgressTicker();
        this._speakNextLiveSegment();
      }
      this._emit();
    }

    setVolume(vol) {
      this.state.volume = Math.max(0, Math.min(1, vol));
      if (vol > 0) this.state.isMuted = false;
      this._applyAudioProps();
      this._emit();
    }

    toggleMute() {
      this.state.isMuted = !this.state.isMuted;
      this._applyAudioProps();
      this._emit();
    }

    startSleepTimerMinutes(minutes) {
      this.cancelSleepTimer(true);
      this.state.sleepTimerMode = 'fixed';
      this.state.sleepTimerMinutes = minutes;
      this.sleepEndEpoch = Date.now() + minutes * 60 * 1000;
      this.state.sleepTimerRemainingMs = minutes * 60 * 1000;
      this.state.isSleepTimerFadingOut = false;
      this._emit();

      this.sleepInterval = setInterval(() => {
        const rem = Math.max(0, this.sleepEndEpoch - Date.now());
        this.state.sleepTimerRemainingMs = rem;
        this.state.isSleepTimerFadingOut = rem > 0 && rem <= 10000;
        this._applyAudioProps();
        if (rem <= 0) {
          this.pause();
          this.cancelSleepTimer();
          return;
        }
        this._emit();
      }, 500);
    }

    startSleepTimerEndOfTrack() {
      this.cancelSleepTimer(true);
      this.state.sleepTimerMode = 'end_of_track';
      this.state.sleepTimerMinutes = null;
      this.state.sleepTimerRemainingMs = Math.max(0, this.state.durationMs - this.state.currentPositionMs);
      this.state.isSleepTimerFadingOut = false;
      this._emit();
      this.sleepInterval = setInterval(() => {
        if (this.state.sleepTimerMode !== 'end_of_track') return;
        this.state.sleepTimerRemainingMs = Math.max(0, this.state.durationMs - this.state.currentPositionMs);
        this._emit();
      }, 500);
    }

    cancelSleepTimer(silent = false) {
      if (this.sleepInterval) {
        clearInterval(this.sleepInterval);
        this.sleepInterval = null;
      }
      this.state.sleepTimerMode = 'off';
      this.state.sleepTimerMinutes = null;
      this.state.sleepTimerRemainingMs = 0;
      this.state.isSleepTimerFadingOut = false;
      this._applyAudioProps();
      if (!silent) this._emit();
    }

    stopAndUnload() {
      this.pause();
      this.cancelSleepTimer(true);
      if (this.currentUrl) {
        URL.revokeObjectURL(this.currentUrl);
        this.currentUrl = null;
      }
      if (this.audioEl) {
        this.audioEl.removeAttribute('src');
        this.audioEl.load();
      }
      this.liveSegments = null;
      this.liveIndex = 0;
      this.state.mode = 'none';
      this.state.isPlaying = false;
      this.state.currentPositionMs = 0;
      this.state.durationMs = 0;
      this._emit();
    }

    static formatSleepCountdown(remainingMs) {
      if (!remainingMs || remainingMs <= 0) return '00:00';
      const totalSeconds = Math.floor((remainingMs + 999) / 1000);
      const mins = Math.floor(totalSeconds / 60);
      const secs = totalSeconds % 60;
      return `${String(mins).padStart(2, '0')}:${String(secs).padStart(2, '0')}`;
    }
  }

  return {
    DEFAULT_SAMPLE_RATE,
    SilenceTrimmer,
    AudioMixer,
    AudioMasteringEngine,
    encodeWavFromPcm16,
    decodeWavToPcm16,
    decodeAudioBlobToPcm16,
    generateBuiltInSfxPcm16,
    playBuiltInOrCustomSfxLive,
    applyPostProcessingPipeline,
    runResilientBatchSynthesis,
    synthesizeViaEdgeWebSocket,
    synthesizeViaProxy,
    probeEdgeProxy,
    getDefaultSameOriginProxyUrl,
    getBrowserVoices,
    waitForBrowserVoices,
    unlockSpeechSynthesis,
    matchBrowserVoice,
    detectUtteranceLanguage,
    splitMixedLiveText,
    auditionVoice,
    expandLiveSegments,
    StudioAudioPlayerController
  };
});
