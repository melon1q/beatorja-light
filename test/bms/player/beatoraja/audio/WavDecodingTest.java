package bms.player.beatoraja.audio;

import java.io.ByteArrayInputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

public final class WavDecodingTest {
    public static void main(String[] args) throws Exception {
        com.badlogic.gdx.utils.GdxNativesLoader.load();
        check("PCM16", 1, 16, false, new byte[]{1, 2, 3, 4}, new byte[]{1, 2, 3, 4});
        byte[] floats = words(Float.floatToIntBits(.5f), Float.floatToIntBits(-1f));
        check("float32", 3, 32, false, floats, floats);
        check("PCM32", 1, 32, false, words(0x40000000, 0x80000000), floats);
        check("PCM8 tail", 1, 8, false, new byte[]{10, 0, -128, -128}, new byte[]{10, 0});
        check("odd JUNK", 1, 16, true, new byte[]{1, 2}, new byte[]{1, 2});
    }

    private static byte[] words(int... values) {
        var bytes = ByteBuffer.allocate(values.length * 4).order(ByteOrder.LITTLE_ENDIAN);
        for (int value : values) bytes.putInt(value);
        return bytes.array();
    }

    private static void check(String name, int type, int bits, boolean odd, byte[] data, byte[] expected)
            throws Exception {
        var wave = ByteBuffer.allocate(44 + (odd ? 10 : 0) + data.length).order(ByteOrder.LITTLE_ENDIAN);
        wave.put("RIFF".getBytes(StandardCharsets.US_ASCII)).putInt(wave.capacity() - 8);
        wave.put("WAVEfmt ".getBytes(StandardCharsets.US_ASCII)).putInt(16);
        wave.putShort((short) type).putShort((short) 1).putInt(44100).putInt(44100 * bits / 8);
        wave.putShort((short) (bits / 8)).putShort((short) bits);
        if (odd) wave.put("JUNK".getBytes(StandardCharsets.US_ASCII)).putInt(1).putShort((short) 0);
        wave.put("data".getBytes(StandardCharsets.US_ASCII)).putInt(data.length).put(data);
        var loader = new PCM.PCMLoader(null);
        loader.loadPCM(new ByteArrayInputStream(wave.array()), name + ".wav");
        byte[] actual = new byte[loader.pcm.limit()];
        loader.pcm.duplicate().rewind().get(actual);
        if (!Arrays.equals(actual, expected) || loader.channels != 1 || loader.sampleRate != 44100
                || loader.bitsPerSample != bits) throw new AssertionError(name + " " + Arrays.toString(actual));
        System.out.println(name + " passed");
    }
}
