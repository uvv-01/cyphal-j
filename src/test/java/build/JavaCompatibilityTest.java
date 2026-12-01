package build;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.io.IOException;
import java.io.InputStream;
import org.junit.jupiter.api.Test;

/**
 * Guards the configured Java 8 class-file target for compiled test sources.
 */
class JavaCompatibilityTest {

    private static final int JAVA_8_CLASS_FILE_MAJOR_VERSION = 52;

    @Test
    void testClassesAreCompiledForJava8() throws IOException {
        InputStream input = JavaCompatibilityTest.class.getResourceAsStream("JavaCompatibilityTest.class");
        assertNotNull(input, "The compiled test class must be available as a classpath resource");

        try (InputStream classFile = input) {
            int magic0 = classFile.read();
            int magic1 = classFile.read();
            int magic2 = classFile.read();
            int magic3 = classFile.read();

            assertEquals(0xCA, magic0, "Invalid class-file magic");
            assertEquals(0xFE, magic1, "Invalid class-file magic");
            assertEquals(0xBA, magic2, "Invalid class-file magic");
            assertEquals(0xBE, magic3, "Invalid class-file magic");

            classFile.read();
            classFile.read();
            int majorHigh = classFile.read();
            int majorLow = classFile.read();
            int majorVersion = (majorHigh << 8) | majorLow;

            assertEquals(
                    JAVA_8_CLASS_FILE_MAJOR_VERSION,
                    majorVersion,
                    "Compiled test classes must target Java 8 (class-file major version 52)");
        }
    }
}
