/**
 * File Name: MediaStore.java
 * Description: Keeps the generated pictures and videos as files and hands out their addresses.
 */

package modelrouter.media;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.UUID;

/**
 * The place where generated pictures and videos are kept.
 * A provider hands the bytes it received to the store and gets back an address of our own.
 * The result of a request carries only this address, never the bytes.
 */
public final class MediaStore {

    /** The start of every address this store hands out. The web server serves the folder there. */
    public static final String ADDRESS_PREFIX = "/media/";

    // The folder the files are written to. Never changes.
    private final Path folder;

    /**
     * Create a store and make sure its folder exists.
     *
     * @param folder where the files are kept
     * @throws IOException if the folder cannot be created
     */
    public MediaStore(Path folder) throws IOException {
        if (folder == null) {
            throw new IllegalArgumentException("folder is required");
        }
        Files.createDirectories(folder);
        this.folder = folder;
    }

    /**
     * Keep one generated file.
     *
     * @param content the bytes of the picture or video
     * @param extension the file type without a dot, for example png or mp4
     * @return the address under which the file can be fetched
     * @throws IOException if the file cannot be written
     */
    public String save(byte[] content, String extension) throws IOException {
        if (content == null || content.length == 0) {
            throw new IllegalArgumentException("content is required");
        }
        if (extension == null || !extension.matches("[a-z0-9]{1,5}")) {
            throw new IllegalArgumentException("not a file extension: " + extension);
        }
        // A random name: nobody can guess the address of somebody else's file.
        String name = UUID.randomUUID() + "." + extension;
        Files.write(folder.resolve(name), content);
        return ADDRESS_PREFIX + name;
    }

}
