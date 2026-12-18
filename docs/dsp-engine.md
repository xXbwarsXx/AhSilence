# DSP Engine

## Ambient frequency analysis

The app requests microphone permission before scanning. AudioRecord captures mono PCM audio at 48 kHz and feeds 8192-sample blocks to the Kotlin Radix-2 FFT. The detected frequency is used as the reference frequency for the native narrow-band controller.

The current detector selects the dominant spectral peak. It is a coarse estimate, not a sound classifier: speech, music or another strong signal can be mistaken for a persistent hum. A scan returning 0 Hz means no usable peak was found.

## Native real-time path

The foreground service owns the native engine lifecycle. Oboe opens shared low-latency mono input and output streams and calls the C++ processing callback. Shared mode is deliberately used instead of requiring Exclusive/MMAP access, which is not supported on every Android device or USB audio adapter.

The controller generates a local sine/cosine reference at the detected frequency, applies the user gain and phase controls, and updates a two-coefficient FxNLMS filter from the microphone error signal. The audio callback is intended to remain allocation-free.

## Important experimental limitation

The filtered-reference calculation uses SecondaryPathModel, whose current default is a single impulse at a fixed 200-sample delay. That is a placeholder, not a measurement of the actual DAC → headphone driver → acoustic space → microphone → ADC path. There is no user calibration routine in this version. FxNLMS stability and cancellation depth can therefore vary widely between devices and may diverge when the assumed secondary path is far from the real one.

AhSilence currently targets one tonal component in a narrow frequency range. It is not broadband ANC and should not be treated as hearing protection. Stop playback if feedback, whistling or unexpected loudness occurs.
