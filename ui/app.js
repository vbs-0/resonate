"use strict";

const presets = {
  water: { frequency: "165 Hz", url: "/audio/water.wav" },
  dust: { frequency: "280–720 Hz", url: "/audio/dust.wav" },
};
const status = document.querySelector("#status");
const timer = document.querySelector("#timer");
const dial = document.querySelector("#dial");
const frequency = document.querySelector("#frequency");
const play = document.querySelector("#play");
const playLabel = document.querySelector("#play-label");
const playNote = document.querySelector("#play-note");
const presetGroup = document.querySelector("#preset-group");
const durationGroup = document.querySelector("#duration-group");
const volume = document.querySelector("#volume");
const volumeValue = document.querySelector("#volume-value");

const fadeSeconds = 0.07;
const buffers = new Map();
let context;
let currentCycle;

function selected(name) {
  return document.querySelector(`input[name="${name}"]:checked`).value;
}

function updateDial(remaining, progress) {
  const seconds = Math.ceil(remaining);
  const minutesPart = String(Math.floor(seconds / 60)).padStart(2, "0");
  const secondsPart = String(seconds % 60).padStart(2, "0");
  const display = `${minutesPart}:${secondsPart}`;
  if (timer.textContent !== display) {
    timer.textContent = display;
    timer.setAttribute("aria-label", `${seconds} seconds remaining`);
  }
  dial.style.setProperty("--angle", `${progress * 360}deg`);
}

function showState(state, note = "The cycle stops automatically.") {
  const labels = { ready: "Ready", loading: "Preparing", active: "Playing", complete: "Complete", error: "Error" };
  const busy = state === "loading" || state === "active";
  status.dataset.state = state;
  status.textContent = labels[state];
  playLabel.textContent = busy ? "Stop cleaning" : state === "complete" ? "Start again" : "Start cleaning";
  play.classList.toggle("stoppable", busy);
  dial.classList.toggle("playing", state === "active");
  presetGroup.disabled = busy;
  durationGroup.disabled = busy;
  playNote.textContent = note;
  playNote.dataset.error = String(state === "error");
}

function updateSettings() {
  frequency.textContent = presets[selected("preset")].frequency;
  updateDial(Number(selected("duration")), 0);
  showState("ready");
}

function updateVolume() {
  const value = volume.valueAsNumber;
  volumeValue.value = `${value}%`;
  volume.style.setProperty("--level", `${value}%`);
  volume.setAttribute("aria-valuetext", `${value} percent`);
  currentCycle?.level?.gain.setTargetAtTime(value / 100, context.currentTime, 0.02);
}

async function getBuffer(preset, signal) {
  if (buffers.has(preset)) return buffers.get(preset);

  const response = await fetch(presets[preset].url, { signal });
  if (!response.ok) throw new Error("Audio request failed");

  const buffer = await context.decodeAudioData(await response.arrayBuffer());
  buffers.set(preset, buffer);
  return buffer;
}

function updateProgress(cycle) {
  if (currentCycle !== cycle) return;

  const elapsed = Math.max(0, context.currentTime - cycle.startedAt);
  const remaining = Math.max(0, cycle.duration - elapsed);
  updateDial(remaining, 1 - remaining / cycle.duration);
  cycle.frame = requestAnimationFrame(() => updateProgress(cycle));
}

function disposeAudio(cycle) {
  cycle.source?.disconnect();
  cycle.envelope?.disconnect();
  cycle.level?.disconnect();
}

function finishCycle(cycle) {
  disposeAudio(cycle);
  if (currentCycle !== cycle) return;

  currentCycle = undefined;
  cancelAnimationFrame(cycle.frame);
  updateDial(0, 1);
  showState("complete", "Cleaning cycle finished.");
}

function stopCycle() {
  const cycle = currentCycle;
  if (!cycle) return;

  currentCycle = undefined;
  cycle.controller.abort();
  cancelAnimationFrame(cycle.frame);
  if (cycle.source) {
    const now = context.currentTime;
    const gain = cycle.envelope.gain;
    if (gain.cancelAndHoldAtTime) {
      gain.cancelAndHoldAtTime(now);
    } else {
      const current = gain.value;
      gain.cancelScheduledValues(now);
      gain.setValueAtTime(current, now);
    }
    const stopAt = Math.min(now + fadeSeconds, cycle.startedAt + cycle.duration);
    gain.linearRampToValueAtTime(0, Math.max(now, stopAt));
    cycle.source.stop(Math.max(now, stopAt));
  }
  updateSettings();
}

async function startCycle() {
  const cycle = {
    duration: Number(selected("duration")),
    controller: new AbortController(),
  };
  const preset = selected("preset");

  currentCycle = cycle;
  updateDial(cycle.duration, 0);
  showState("loading", "Getting the tone ready…");

  try {
    const AudioEngine = window.AudioContext || window.webkitAudioContext;
    if (!AudioEngine) throw new Error("Web Audio is unavailable");
    context ??= new AudioEngine();

    const [, buffer] = await Promise.all([
      context.resume(),
      getBuffer(preset, cycle.controller.signal),
    ]);
    if (currentCycle !== cycle) return;

    const level = context.createGain();
    const envelope = context.createGain();
    const source = context.createBufferSource();
    cycle.level = level;
    cycle.envelope = envelope;
    source.buffer = buffer;
    source.loop = true;
    source.connect(envelope).connect(level).connect(context.destination);
    level.gain.value = volume.valueAsNumber / 100;

    const start = context.currentTime;
    const end = start + cycle.duration;
    envelope.gain.setValueAtTime(0, start);
    envelope.gain.linearRampToValueAtTime(1, start + fadeSeconds);
    envelope.gain.setValueAtTime(1, end - fadeSeconds);
    envelope.gain.linearRampToValueAtTime(0, end);
    source.onended = () => finishCycle(cycle);
    source.start(start);
    cycle.source = source;
    cycle.startedAt = start;
    source.stop(end);

    showState("active");
    updateProgress(cycle);
  } catch (error) {
    if (currentCycle !== cycle) return;

    currentCycle = undefined;
    cycle.controller.abort();
    disposeAudio(cycle);
    showState("error", "Audio couldn’t start. Try again in a browser with audio playback.");
    console.error(error);
  }
}

play.addEventListener("click", () => currentCycle ? stopCycle() : startCycle());
presetGroup.addEventListener("change", updateSettings);
durationGroup.addEventListener("change", updateSettings);
volume.addEventListener("input", updateVolume);
window.addEventListener("pagehide", stopCycle);
updateSettings();
updateVolume();
