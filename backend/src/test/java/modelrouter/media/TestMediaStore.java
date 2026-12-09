/**
 * File Name: TestMediaStore.java
 * Description: Tests of the place where generated pictures and videos are kept.
 */

package modelrouter.media;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertThrows;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.Before;
import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.TemporaryFolder;

/**
 * Tests of MediaStore. The files go to a temporary folder that JUnit removes after every test.
 */
public class TestMediaStore {

    private static final byte[] CONTENT = "not really a picture".getBytes(StandardCharsets.UTF_8);

    /** A folder of its own for every test. */
    @Rule
    public final TemporaryFolder temporary = new TemporaryFolder();

    private Path folder;
    private MediaStore store;

    /**
     * Before every test: a store whose folder does not exist yet. The store has to create it.
     *
     * @throws IOException if the folder cannot be created
     */
    @Before
    public void setUp() throws IOException {
        folder = temporary.getRoot().toPath().resolve("data").resolve("media");
        store = new MediaStore(folder);
    }

    /**
     * A kept file gets an address of our own, and the bytes can be read back from the folder.
     * Two files never get the same address, even with the same content.
     */
    @Test
    public void testAKeptFileIsFoundUnderItsAddress() throws IOException {
        String address = store.save(CONTENT, "png");
        String other = store.save(CONTENT, "png");

        assertTrue(address.startsWith(MediaStore.ADDRESS_PREFIX));
        assertTrue(address.endsWith(".png"));
        String name = address.substring(MediaStore.ADDRESS_PREFIX.length());
        assertArrayEquals(CONTENT, Files.readAllBytes(folder.resolve(name)));
        assertNotEquals(address, other);
    }

    /**
     * The store decides the file name itself. An extension that could change the place of the
     * file is refused, and so is a file without content.
     */
    @Test
    public void testAStrangeExtensionAndAnEmptyFileAreRefused() {
        assertThrows(IllegalArgumentException.class, () -> store.save(CONTENT, "../png"));
        assertThrows(IllegalArgumentException.class, () -> store.save(CONTENT, null));
        assertThrows(IllegalArgumentException.class, () -> store.save(new byte[0], "png"));
    }

}
