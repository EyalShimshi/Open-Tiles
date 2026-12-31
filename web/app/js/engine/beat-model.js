// Beat This! (Foscarin, Schlüter and Widmer, ISMIR 2024; github.com/CPJKU/beat_this, MIT), the
// "small0" model the app runs (analysis/BeatThisModel.kt), on an AnalysisJob's 30-second windows
// with ONNX Runtime: onnxruntime-web in the browser's worker (worker.js), onnxruntime-node when
// the starter songs' charts are made ahead (scripts/precompute.mjs). Both have the same API.

/** The model's input: [1, frames, 128] mel bands; its outputs [1, frames] logits. */
const BANDS = 128;

/**
 * Opens the model ([model]: its bytes, or a path for Node) with [ort] (onnxruntime-web or
 * -node) and session [options]. Resolves to { run(job, count, onWindow, signal), release() }.
 */
export async function openBeatModel(ort, model, options = {}) {
  // As the app: the attention matrices are large, so their memory isn't kept in an arena or planned
  // ahead (WebAssembly memory never shrinks: this keeps the analysis's peak, and the tab, lighter).
  const session = await ort.InferenceSession.create(model, { graphOptimizationLevel: 'all', enableCpuMemArena: false, enableMemPattern: false, ...options });
  const input = session.inputNames[0];
  const outputs = session.outputNames;
  const beat = outputs.includes('beat') ? 'beat' : outputs[0];
  const downbeat = outputs.includes('downbeat') ? 'downbeat' : outputs[1];
  return {
    /**
     * Runs the model on the [count] windows of [job] (an AnalysisJob after prepare) and gives
     * each output to job.acceptWindow; awaits [onWindow](done) after each (it may rest).
     * [signal] stops it between windows (throws its reason).
     */
    async run(job, count, onWindow = () => {}, signal = null) {
      for (let i = 0; i < count; i++) {
        signal?.throwIfAborted();
        const frames = job.windowLength(i);
        const tensor = new ort.Tensor('float32', job.windowInput(i), [1, frames, BANDS]);
        const result = await session.run({ [input]: tensor });
        // Copies: the job keeps them, and ONNX Runtime may reuse its output buffers.
        const beats = Float32Array.from(result[beat].data);
        const downbeats = Float32Array.from(result[downbeat].data);
        // A GPU that computes nonsense (it happens) fails here rather than making a wrong grid.
        if (beats.some(Number.isNaN) || downbeats.some(Number.isNaN)) throw new Error('The beat model gave NaN');
        job.acceptWindow(i, beats, downbeats);
        tensor.dispose?.();
        for (const name of Object.keys(result)) result[name].dispose?.();
        await onWindow(i + 1);
      }
    },
    release: () => session.release(),
  };
}

/** The share of the analysis done after [done] of [count] windows (as the app: the model runs from 0.10 to 0.92). */
export function modelShare(done, count) {
  return 0.1 + 0.82 * (count > 0 ? done / count : 1);
}
