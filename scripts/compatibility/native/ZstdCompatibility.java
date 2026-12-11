import com.github.luben.zstd.Zstd;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;

class ZstdCompatibility {
    public static void main(String[] args) {
        byte[] original = "common-lib-jdk25-native-compatibility".repeat(1024).getBytes(StandardCharsets.UTF_8);
        byte[] compressed = Zstd.compress(original);
        if (!Arrays.equals(original, Zstd.decompress(compressed, original.length))) {
            throw new AssertionError("Zstd round trip failed");
        }
        System.out.println("Zstd native round trip passed: " + args[0]);
    }
}
