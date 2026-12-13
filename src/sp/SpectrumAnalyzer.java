package sp;

/** Hann-windowed FFT over the actual decoded stereo/mono PCM, published as 24 logarithmic bands. */
public final class SpectrumAnalyzer {
    private static final int SIZE = 2048, BANDS = 24;
    private final double[][] pending = new double[2][SIZE];
    private int activeChannels = 1;
    private final double[] real = new double[SIZE], imag = new double[SIZE];
    private int filled;
    private volatile float[] published = new float[BANDS];
    private volatile long publishedAt;

    public void accept(byte[] pcm, int length, AudioFormatInfo format) {
        int frameBytes = format.channels * 2;
        if (format.channels < 1 || format.sampleRate < 1) return;
        activeChannels = Math.min(2, format.channels);
        for (int offset = 0; offset + frameBytes <= length; offset += frameBytes) {
            for (int channel = 0; channel < activeChannels; channel++) {
                int i = offset + channel * 2;
                pending[channel][filled] = (short) ((pcm[i] & 255) | pcm[i + 1] << 8) / 32768.0;
            }
            if (++filled == SIZE) { transform(format.sampleRate); filled = 0; }
        }
    }
    public record AudioFormatInfo(int channels, double sampleRate) { }
    private void transform(double rate) {
        float[] combined = new float[BANDS];
        for (int channel = 0; channel < activeChannels; channel++) {
            transformChannel(rate, channel);
            for (int i = 0; i < BANDS; i++) combined[i] = Math.max(combined[i], channelBands[i]);
        }
        published = combined;
        publishedAt = System.nanoTime();
    }
    private float[] channelBands;
    private void transformChannel(double rate, int channel) {
        for (int i = 0; i < SIZE; i++) {
            real[i] = pending[channel][i] * (0.5 - 0.5 * Math.cos(2 * Math.PI * i / (SIZE - 1)));
            imag[i] = 0;
        }
        for (int i = 1, j = 0; i < SIZE; i++) {
            int bit = SIZE >> 1;
            for (; (j & bit) != 0; bit >>= 1) j ^= bit;
            j ^= bit;
            if (i < j) { double a = real[i]; real[i] = real[j]; real[j] = a; }
        }
        for (int size = 2; size <= SIZE; size <<= 1) {
            double angle = -2 * Math.PI / size;
            double wr = Math.cos(angle), wi = Math.sin(angle);
            for (int start = 0; start < SIZE; start += size) {
                double ur = 1, ui = 0;
                for (int j = 0; j < size / 2; j++) {
                    int a = start + j, b = a + size / 2;
                    double br = real[b] * ur - imag[b] * ui;
                    double bi = real[b] * ui + imag[b] * ur;
                    real[b] = real[a] - br; imag[b] = imag[a] - bi;
                    real[a] += br; imag[a] += bi;
                    double next = ur * wr - ui * wi;
                    ui = ur * wi + ui * wr; ur = next;
                }
            }
        }
        float[] bands = new float[BANDS];
        double maxFrequency = Math.min(16000, rate / 2);
        for (int band = 0; band < BANDS; band++) {
            double low = 35 * Math.pow(maxFrequency / 35, band / (double) BANDS);
            double high = 35 * Math.pow(maxFrequency / 35, (band + 1) / (double) BANDS);
            int first = Math.max(1, (int) Math.floor(low * SIZE / rate));
            int last = Math.min(SIZE / 2, Math.max(first + 1, (int) Math.ceil(high * SIZE / rate)));
            double peak = 0;
            for (int bin = first; bin < last; bin++) peak = Math.max(peak, Math.hypot(real[bin], imag[bin]) * 4 / SIZE);
            double db = 20 * Math.log10(Math.max(1e-7, peak));
            bands[band] = (float) Math.max(0, Math.min(1, (db + 66) / 66));
        }
        channelBands = bands;
    }
    public float[] snapshot(boolean active) {
        float[] result = published.clone();
        double ageMs = (System.nanoTime() - publishedAt) / 1_000_000.0;
        double decay = !active ? 0 : Math.max(0, 1 - Math.max(0, ageMs - 120) / 550);
        for (int i = 0; i < result.length; i++) result[i] *= (float) decay;
        return result;
    }
}
